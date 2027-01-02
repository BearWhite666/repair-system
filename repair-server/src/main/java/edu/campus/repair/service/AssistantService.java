package edu.campus.repair.service;

import edu.campus.repair.common.dto.AssistantModels.FaqGuidance;
import edu.campus.repair.common.dto.AssistantModels.AgentRequest;
import edu.campus.repair.common.dto.AssistantModels.AgentResult;
import edu.campus.repair.common.dto.AssistantModels.Draft;
import edu.campus.repair.common.dto.AssistantModels.DraftInput;
import edu.campus.repair.common.dto.AssistantModels.DraftReceipt;
import edu.campus.repair.common.dto.AssistantModels.LocationOption;
import edu.campus.repair.common.dto.AssistantModels.ReportOptions;
import edu.campus.repair.common.dto.ReportModels.Building;
import edu.campus.repair.common.dto.ReportModels.Choice;
import edu.campus.repair.common.dto.AssistantModels.History;
import edu.campus.repair.common.dto.AssistantModels.Knowledge;
import edu.campus.repair.common.dto.AssistantModels.TurnRequest;
import edu.campus.repair.common.dto.AssistantModels.TurnResult;
import edu.campus.repair.common.dto.CurrentUser;
import edu.campus.repair.common.dto.KnowledgeModels.FaqDetail;
import edu.campus.repair.common.dto.KnowledgeModels.FaqItem;
import edu.campus.repair.common.error.BizException;
import edu.campus.repair.common.response.BizCode;
import edu.campus.repair.mapper.CategoryMapper;
import edu.campus.repair.mapper.TicketMapper;
import edu.campus.repair.util.AssistantImage;
import edu.campus.repair.util.TraceIdUtil;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.text.Normalizer;
import java.util.Locale;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.regex.Pattern;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/** 报修人会话与草稿建议：只读知识，不连接任何工单写入口。 */
@Service
@RequiredArgsConstructor
public class AssistantService {
    private static final int MAX_TURNS = 5;
    private static final int MAX_SESSIONS = 128;
    private static final long TTL_SECONDS = 300;
    private static final Set<String> STATES = Set.of("ASK_USER", "FAQ_GUIDANCE", "NEEDS_DISPATCH", "EMERGENCY",
            "USER_REQUESTED_REPORT", "BUDGET_EXHAUSTED");
    private static final int MAX_FOLLOWUPS = 2;
    private static final int MAX_CALLBACKS = 2;
    private static final SecureRandom RANDOM = new SecureRandom();
    private static final String UNCERTAIN = "暂时无法确认故障原因，需要维修工现场检查。";
    private static final String REPORT_READY = "已整理目前的信息，可以提交工单给维修工。";
    private static final String EMERGENCY_NOTICE = "请勿自行处理，请远离危险区域并联系校园安全值班人员。";
    private static final Pattern FALSE_DRAFT = Pattern.compile("(?:已(?:创建|提交|派单|修复|确认安全)|保证.{0,5}安全|绝对安全)");
    private final PublishedKnowledgeReader reader;
    private final CategoryMapper categories;
    private final TicketMapper reportDirectory;
    private final KnowledgeSafetyPolicy safety;
    private final AssistantAgentClient agent;
    private final Clock clock;
    private final Map<String, Session> sessions = new HashMap<>();
    private final Map<Long, List<Instant>> accountCalls = new HashMap<>();
    private final Map<String, Grant> grants = new ConcurrentHashMap<>();

    /** 每次推理独立签发短期只读能力，记录真实检索证据与次数。 */
    private static final class Grant {
        private final Session session;
        private final CurrentUser user;
        private final Instant expires;
        private final String input;
        private final Map<String, FaqDetail> evidence = new HashMap<>();
        private int searches;
        private int optionCalls;
        private int draftCalls;
        private final Map<String, String> locations = new HashMap<>();
        private Set<String> offeredCategories = Set.of();

        /** 绑定本次活动会话和独立过期时间。 */
        private Grant(Session session, CurrentUser user, Instant expires, String input) {
            this.session = session;
            this.user = user;
            this.expires = expires;
            this.input = input;
        }
    }

    /** 会话限时保留脱敏文字、明确地点和实际工具草稿，图片和凭证明文不保留。 */
    private static final class Session {
        private final long owner;
        private final String binding;
        private final Instant expires;
        private final List<History> history = new ArrayList<>();
        private final AtomicBoolean busy = new AtomicBoolean();
        private volatile boolean cancelled;
        private int turns;
        private volatile int followups;
        private volatile Draft agentDraft;
        private volatile long category;
        private volatile boolean dangerous;
        private volatile boolean suspectedDanger;
        private volatile String lastTitle;
        private volatile String lastDescription;
        private volatile String observations = "";
        private volatile String lastSource = "OFFLINE";
        private String previousInput;

        /** 固定所有者、登录凭证摘要和硬过期时间。 */
        private Session(long owner, String binding, Instant expires) {
            this.owner = owner;
            this.binding = binding;
            this.expires = expires;
        }
    }

    /** 双层验证：只有报修人角色能使用诊断。 */
    public void authorize(CurrentUser user) {
        if (user == null) {
            throw new BizException(BizCode.UNAUTHORIZED, "ASSISTANT_AUTH", "请先登录");
        }
        if (!user.hasRole("REPORTER")) {
            throw new BizException(BizCode.FORBIDDEN, "ASSISTANT_FORBIDDEN", "仅报修人可使用诊断助手");
        }
    }

    /** 本地单元测试和旧内部调用沿用默认运行端口。 */
    public TurnResult turn(CurrentUser user, String authorization, TurnRequest request) {
        return turn(user, authorization, request, 8080);
    }

    /** 当前用户请求由本会话串行处理；主动转报修无需等待模型。 */
    public TurnResult turn(CurrentUser user, String authorization, TurnRequest request, int callbackPort) {
        authorize(user);
        if (request == null) {
            throw invalid("请输入故障描述");
        }
        boolean report = Boolean.TRUE.equals(request.requestReport());
        String input = request.description() == null ? "" : request.description().strip();
        if (input.codePointCount(0, input.length()) > 500 || (!report && input.isBlank()
                && (request.images() == null || request.images().isEmpty()))) {
            throw invalid("请描述故障（最多 500 字）或选择图片");
        }
        if (report && request.sessionId() == null) {
            throw invalid("请先开始诊断");
        }
        String id = request.sessionId() == null ? UUID.randomUUID().toString() : request.sessionId();
        Session session = acquire(user.id(), binding(authorization), id, request.sessionId() == null);
        if (report) {
            if (request.categoryId() != null) {
                session.category = validateCategory(request.categoryId());
            }
            remember(session, sanitize(input, user));
            String status = session.dangerous || session.suspectedDanger ? "EMERGENCY" : "USER_REQUESTED_REPORT";
            String reply = "EMERGENCY".equals(status) ? EMERGENCY_NOTICE : REPORT_READY;
            TurnResult result = result(id, session, status, null, session.lastSource, reply, null, false);
            closeSession(id, session);
            return result;
        }
        if (!session.busy.compareAndSet(false, true)) {
            throw new BizException(BizCode.CONFLICT, "ASSISTANT_BUSY", "正在诊断，请稍后或取消");
        }
        try {
            consumeQuota(user.id());
            TurnResult result = converse(user, id, session, request, input, callbackPort);
            ensureActive(session);
            return result;
        } finally {
            session.busy.set(false);
        }
    }

    /** 取消立即作废正在执行的会话，不再返回其结果。 */
    public void cancel(CurrentUser user, String authorization, String id) {
        authorize(user);
        Session session = acquire(user.id(), binding(authorization), id, false);
        closeSession(id, session);
    }

    /** 立即作废会话与仍在活动的工具能力，迟到模型结果不得覆盖新状态。 */
    private void closeSession(String id, Session session) {
        synchronized (sessions) {
            session.cancelled = true;
            sessions.remove(id, session);
        }
        grants.entrySet().removeIf(entry -> entry.getValue().session == session);
    }

    /** 严格限制全局和单账号会话数量，异账号无法查询存在性。 */
    private Session acquire(long owner, String binding, String id, boolean fresh) {
        if (id == null || !id.matches("[a-f0-9]{8}-[a-f0-9]{4}-[a-f0-9]{4}-[a-f0-9]{4}-[a-f0-9]{12}")) {
            throw expired();
        }
        synchronized (sessions) {
            Instant now = clock.instant();
            sessions.entrySet().removeIf(e -> !e.getValue().expires.isAfter(now) && !e.getValue().busy.get());
            if (!fresh) {
                Session session = sessions.get(id);
                if (session == null || session.owner != owner || !session.binding.equals(binding)
                        || !session.expires.isAfter(now) || session.cancelled) {
                    throw expired();
                }
                return session;
            }
            long owned = sessions.values().stream().filter(s -> s.owner == owner).count();
            if (sessions.size() >= MAX_SESSIONS || owned >= 3) {
                throw new BizException(BizCode.TOO_MANY_REQUESTS, "ASSISTANT_LIMIT", "诊断会话过多，请结束旧会话后重试");
            }
            Session session = new Session(owner, binding, now.plusSeconds(TTL_SECONDS));
            sessions.put(id, session);
            return session;
        }
    }

    /** 限制账号诊断频率，即使用户不断新建或取消会话仍然有效。 */
    private void consumeQuota(long owner) {
        synchronized (sessions) {
            Instant now = clock.instant();
            accountCalls.values().forEach(times -> times.removeIf(time -> !time.plusSeconds(60).isAfter(now)));
            accountCalls.values().removeIf(List::isEmpty);
            if (!accountCalls.containsKey(owner) && accountCalls.size() >= 1024) {
                throw new BizException(BizCode.TOO_MANY_REQUESTS, "ASSISTANT_LIMIT", "诊断请求过多，请稍后重试");
            }
            List<Instant> times = accountCalls.computeIfAbsent(owner, key -> new ArrayList<>());
            if (times.size() >= 8) {
                throw new BizException(BizCode.TOO_MANY_REQUESTS, "ASSISTANT_LIMIT", "诊断请求过于频繁，请稍后重试");
            }
            times.add(now);
        }
    }

    /** 登录令牌仅在 Java 内散列，永不发送给模型。 */
    private String binding(String authorization) {
        if (authorization == null || !authorization.startsWith("Bearer ") || authorization.length() > 8192) {
            throw new BizException(BizCode.UNAUTHORIZED, "ASSISTANT_AUTH", "请先登录");
        }
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(authorization.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 unavailable", ex);
        }
    }

    /** 取消或超时的工作不覆盖新会话。 */
    private void ensureActive(Session session) {
        if (session.cancelled || !session.expires.isAfter(clock.instant())) {
            throw expired();
        }
    }

    /** 保留已收到的脱敏原始事实，支持模型处理中随时交接。 */
    private void remember(Session session, String description) {
        synchronized (session) {
            if (!description.isBlank() && !description.equals(session.previousInput)) {
                session.observations = limit((session.observations.isBlank() ? ""
                        : session.observations + "；") + description, 500);
                session.lastDescription = session.observations;
                session.previousInput = description;
            }
        }
    }

    /** Java 仅做会话和业务数据校验，将所有对话、故障理解和检索决策交给 Python。 */
    private TurnResult converse(CurrentUser user, String id, Session session, TurnRequest request, String input,
            int callbackPort) {
        // 保留故障地点原话交由 Agent 理解，不再由 Java 推断或遮蔽楼栋、房间。
        String description = sanitize(input, user);
        Draft oldDraft = session.agentDraft;
        List<String> images = AssistantImage.sanitize(request.images());
        if (request.categoryId() != null) {
            session.category = validateCategory(request.categoryId());
        }
        remember(session, description);
        if (session.dangerous || session.suspectedDanger) {
            return result(id, session, "EMERGENCY", null, session.lastSource, EMERGENCY_NOTICE, null, false);
        }
        if (session.turns >= MAX_TURNS) {
            return result(id, session, "BUDGET_EXHAUSTED", null, "OFFLINE", REPORT_READY, null, false);
        }
        session.turns++;
        String modelInput = description.isBlank() ? "仅根据所选图片诊断" : description;
        ensureActive(session);
        if (callbackPort < 1 || callbackPort > 65535) {
            return fallback(id, session, modelInput);
        }
        byte[] random = new byte[32];
        RANDOM.nextBytes(random);
        String capability = HexFormat.of().formatHex(random);
        Grant grant = new Grant(session, user, clock.instant().plusSeconds(10), modelInput);
        grants.put(capability, grant);
        AgentResult response;
        try {
            response = agent.infer(new AgentRequest(modelInput, List.copyOf(session.history), images,
                    session.followups, callbackPort, capability, oldDraft != null && oldDraft.buildingCode() != null
                             && oldDraft.room() != null));
        } finally {
            grants.remove(capability, grant);
        }
        ensureActive(session);
        if (!valid(response, session)) {
            return fallback(id, session, modelInput);
        }
        if ("EMERGENCY".equals(response.status())) {
            // 确定文字险情由 Python 独立检查；模型视觉疑似险情不自动提升优先级。
            session.dangerous |= "SAFETY".equals(response.source());
            session.suspectedDanger = true;
            appendHistory(session, modelInput, EMERGENCY_NOTICE);
            return result(id, session, "EMERGENCY", null, response.source(), EMERGENCY_NOTICE, null, false);
        }
        if ("OFFLINE".equals(response.source()) || "SAFETY".equals(response.source())) {
            String status = "BUDGET_EXHAUSTED".equals(response.status()) ? "BUDGET_EXHAUSTED" : "NEEDS_DISPATCH";
            String reply = "BUDGET_EXHAUSTED".equals(status) ? REPORT_READY : UNCERTAIN;
            appendHistory(session, modelInput, reply);
            return result(id, session, status, null, response.source(), reply, null, false);
        }
        if ("FAQ_GUIDANCE".equals(response.status())) {
            FaqDetail faq = confirmed(grant, response.faqId(), response.faqVersion());
            if (faq == null) {
                return fallback(id, session, modelInput);
            }
            FaqGuidance guidance = new FaqGuidance(faq.id(), faq.version(), faq.question(), faq.answer());
            appendHistory(session, modelInput, "已提供常见问题：" + faq.question() + "。" + faq.answer());
            return result(id, session, "FAQ_GUIDANCE", null, "FAQ", faq.answer(), guidance, response.canAsk());
        }
        if ("ASK_USER".equals(response.status())) {
            // 独立防护核验计数，而不替模型决定问什么。
            session.followups++;
            String question = safeAgentText(response.question(), user, 200);
            String reply = safeAgentText(response.reply(), user, 500);
            if (question.isBlank() || reply.isBlank()) {
                return fallback(id, session, modelInput);
            }
            appendHistory(session, modelInput, reply);
            return result(id, session, "ASK_USER", question, "AI", reply, null, session.followups < MAX_FOLLOWUPS);
        }
        String reply = safeAgentText(response.reply(), user, 500);
        if (reply.isBlank()) {
            reply = UNCERTAIN;
        }
        appendHistory(session, modelInput, reply);
        return result(id, session, response.status(), null, "AI", reply, null,
                response.canAsk() && session.followups < MAX_FOLLOWUPS);
    }

    /** 读取已经授权的同次短期回调能力。 */
    private Grant activeGrant(String capability) {
        if (capability == null || !capability.matches("[a-f0-9]{64}")) {
            throw callbackDenied();
        }
        Grant grant = grants.get(capability);
        if (grant == null || !grant.expires.isAfter(clock.instant())) {
            throw callbackDenied();
        }
        ensureActive(grant.session);
        return grant;
    }

    /** 与报修表单同一当前目录，返回可用分类与不含原始地点数据的引用。 */
    public ReportOptions getReportOptions(String capability) {
        Grant grant = activeGrant(capability);
        synchronized (grant) {
            if (++grant.optionCalls > 1) {
                throw new BizException(BizCode.TOO_MANY_REQUESTS, "ASSISTANT_OPTIONS_LIMIT", "选项查询次数已用完");
            }
            List<Choice> options = reportDirectory.categories().stream()
                    .filter(item -> item.id() != null && item.id().matches("[1-9][0-9]{0,18}")
                            && item.name() != null && !item.name().isBlank()).limit(100).toList();
            grant.offeredCategories = options.stream().map(Choice::id).collect(java.util.stream.Collectors.toSet());
            Session session = grant.session;
            List<LocationOption> locations = new ArrayList<>();
            String previousRef = null;
            Draft previous = session.agentDraft;
            List<Building> buildings = reportDirectory.buildings();
            if (buildings.size() > 500) {
                throw invalid("楼栋目录过大，暂不能获取完整选项");
            }
            for (Building building : buildings) {
                if (building.code() == null || building.name() == null || building.name().isBlank()) {
                    continue;
                }
                String ref = UUID.randomUUID().toString();
                grant.locations.put(ref, building.code());
                String label = String.join(" / ", java.util.stream.Stream.of(building.campus(), building.zone(), building.name())
                        .filter(value -> value != null && !value.isBlank()).toList());
                locations.add(new LocationOption(ref, limit(label, 200)));
                if (previous != null && building.code().equals(previous.buildingCode())) {
                    previousRef = ref;
                }
            }
            DraftReceipt receipt = previous == null ? null : new DraftReceipt(previous.title(), previous.description(),
                    grant.offeredCategories.contains(previous.categoryId()) ? previous.categoryId() : null,
                    previousRef, previous.priority(), previous.room(), true);
            activeGrant(capability);
            return new ReportOptions(options, locations, receipt);
        }
    }

    /** Agent 工具生成可编辑草稿，仅保存认证短期会话内存，不写入工单或附件。 */
    public DraftReceipt createReportDraft(String capability, DraftInput input) {
        Grant grant = activeGrant(capability);
        synchronized (grant) {
            if (++grant.draftCalls > 2) {
                throw new BizException(BizCode.TOO_MANY_REQUESTS, "ASSISTANT_DRAFT_LIMIT", "草稿生成次数已用完");
            }
            if (input == null || !safeLength(input.title(), 100) || !safeLength(input.description(), 1000)) {
                throw invalid("草稿标题或描述无效");
            }
            String title = draftText(input.title(), grant.user, 100);
            String description = draftText(input.description(), grant.user, 1000);
            if (title.isBlank() || description.isBlank() || FALSE_DRAFT.matcher(title + description).find()) {
                throw invalid("草稿须为已有故障事实");
            }
            Session session = grant.session;
            Draft previous = session.agentDraft;
            String category = input.categoryId();
            if (category != null && (!grant.offeredCategories.contains(category) || validateCategory(category) == 0)) {
                throw invalid("请选择工具当前返回的分类");
            }
            if (category == null && previous != null && validateCategory(previous.categoryId()) != 0) {
                category = previous.categoryId();
            }
            String ref = input.locationRef();
            String code = ref == null ? null : grant.locations.get(ref);
            if (ref != null && (code == null
                    || reportDirectory.buildings().stream().noneMatch(item -> code.equals(item.code())))) {
                throw invalid("请选择工具当前返回的楼栋引用");
            }
            String room = input.room() == null ? null : safeAgentText(input.room(), grant.user, 100).strip();
            if (room != null && (room.isBlank() || !safeLength(input.room(), 100)
                    || !hasRoomEvidence(grant, room))) {
                throw invalid("房间或位置必须来自用户已提供的原话");
            }
            String priority = input.priority();
            if (priority == null) {
                priority = previous == null ? "NORMAL" : previous.priority();
            }
            if (!List.of("NORMAL", "LOW", "HIGH").contains(priority)
                    || ("HIGH".equals(priority) && !session.dangerous)) {
                throw invalid("优先级建议无效");
            }
            activeGrant(capability);
            session.agentDraft = new Draft(title, description, category, priority, code, room, true);
            return new DraftReceipt(title, description, category, ref, priority, room, true);
        }
    }

    private boolean hasRoomEvidence(Grant grant, String room) {
        String needle = normalizeEvidence(room);
        return normalizeEvidence(grant.input).contains(needle)
                || grant.session.history.stream().anyMatch(item -> "user".equals(item.role())
                    && normalizeEvidence(item.content()).contains(needle))
                || (grant.session.agentDraft != null && room.equals(grant.session.agentDraft.room()));
    }

    /** 仅校验模型填写的房间能在用户文字中找到，不替模型提取地点。 */
    private String normalizeEvidence(String text) {
        return Normalizer.normalize(text == null ? "" : text, Normalizer.Form.NFKC)
                .toLowerCase(Locale.ROOT).replaceAll("\\s+", "");
    }

    /** 草稿保留故障地点，仅去除无关身份及技术占位符。 */
    private String draftText(String text, CurrentUser user, int max) {
        return limit(safeAgentText(text, user, max).replace("[已隐藏]", "").replace("[编号已隐藏]", "")
                .replaceAll("\\s+", " ").strip(), max);
    }

    /** 只允许持有活动短期能力的回调执行当轮最多两次只读关键词检索。 */
    public List<Knowledge> searchFaq(String capability, String queryText) {
        Grant grant = activeGrant(capability);
        String query = safety.normalize(queryText);
        if (query.isBlank() || query.codePointCount(0, query.length()) > 50
                || query.codePoints().anyMatch(Character::isISOControl)) {
            throw invalid("检索词限 1 至 50 字");
        }
        synchronized (grant) {
            if (grant.searches >= MAX_CALLBACKS) {
                throw new BizException(BizCode.TOO_MANY_REQUESTS, "ASSISTANT_SEARCH_LIMIT", "检索次数已用完");
            }
            grant.searches++;
        }
        List<Knowledge> result = new ArrayList<>();
        try {
            // 不使用零命中推荐、不写真人反馈、不添加故障关键词或操作规则。
            var found = reader.search(0, query, 1, 5);
            for (FaqItem item : found.items()) {
                FaqDetail faq;
                try {
                    faq = reader.assistantFaqDetail(Long.parseLong(item.id()));
                } catch (BizException failure) {
                    if (failure.code() == BizCode.NOT_FOUND) {
                        continue;
                    }
                    throw failure;
                }
                if (faq.version() == item.version() && faq.id().equals(item.id())
                        && faq.answer() != null && !faq.answer().isBlank()) {
                    synchronized (grant) {
                        grant.evidence.put(faq.id(), faq);
                    }
                    result.add(new Knowledge(faq.id(), faq.version(), faq.question(), faq.answer(), faq.categoryId()));
                }
            }
        } catch (RuntimeException ex) {
            // 权威知识暂不可用不是检索零命中；让 Python 区分失败与真实空结果。
            throw new BizException(BizCode.INTERNAL, "ASSISTANT_SEARCH_UNAVAILABLE", "知识检索暂不可用");
        }
        ensureActive(grant.session);
        if (grants.get(capability) != grant || !grant.expires.isAfter(clock.instant())) {
            throw callbackDenied();
        }
        return List.copyOf(result);
    }

    /** 确认选中条目在当轮真实命中，并再次读取当前同版本权威正文。 */
    private FaqDetail confirmed(Grant grant, String selected, Integer version) {
        if (selected == null || version == null || !selected.matches("[1-9][0-9]{0,18}")) {
            return null;
        }
        FaqDetail candidate;
        synchronized (grant) {
            candidate = grant.evidence.get(selected);
        }
        if (candidate == null || candidate.version() != version) {
            return null;
        }
        try {
            FaqDetail fresh = reader.assistantFaqDetail(Long.parseLong(selected));
            if (fresh.id().equals(candidate.id()) && fresh.version() == candidate.version()
                    && fresh.categoryId().equals(candidate.categoryId()) && fresh.question().equals(candidate.question())
                    && candidate.answer().equals(fresh.answer())) {
                return fresh;
            }
        } catch (RuntimeException ex) {
            return null;
        }
        return null;
    }

    /** 固定拒绝响应，不透露能力是否曾存在。 */
    private BizException callbackDenied() {
        return new BizException(BizCode.UNAUTHORIZED, "ASSISTANT_CALLBACK_DENIED", "只读检索不可用");
    }

    /** 不可用时保留原文建议并诚实说明需要维修工。 */
    private TurnResult fallback(String id, Session session, String description) {
        appendHistory(session, description, UNCERTAIN);
        return result(id, session, "NEEDS_DISPATCH", null, "OFFLINE", UNCERTAIN, null, false);
    }

    /** Java 仅维护认证会话中有限脱敏消息，Python 负责理解其内容及决定追问。 */
    private void appendHistory(Session session, String input, String answer) {
        session.history.add(new History("user", limit(input, 500)));
        session.history.add(new History("assistant", limit(answer, 500)));
        while (session.history.size() > 12) {
            session.history.remove(0);
        }
    }

    /** 验证内网契约、引用与独立追问上限，不接受自由操作或写命令。 */
    private boolean valid(AgentResult response, Session session) {
        if (response == null || response.status() == null || !STATES.contains(response.status())
                || response.causes() == null || !response.causes().isEmpty()
                || (response.actionIds() != null && !response.actionIds().isEmpty())
                || response.confidence() == null || !Double.isFinite(response.confidence()) || response.confidence() < 0
                || response.confidence() > 1 || response.source() == null
                || !Set.of("AI", "FAQ", "OFFLINE", "SAFETY").contains(response.source())
                || !safeLength(response.title(), 100) || !safeLength(response.description(), 500)
                || !safeLength(response.notice(), 2500) || !safeLength(response.reply(), 2500)
                || response.reply() == null || response.reply().isBlank()
                || response.followupCount() == null || response.canAsk() == null) {
            return false;
        }
        boolean asking = "ASK_USER".equals(response.status());
        boolean faq = "FAQ_GUIDANCE".equals(response.status());
        return response.followupCount() == session.followups + (asking ? 1 : 0)
                && response.followupCount() <= MAX_FOLLOWUPS
                && (!asking || ("AI".equals(response.source()) && response.question() != null
                        && !response.question().isBlank() && safeLength(response.question(), 200)))
                && (asking || response.question() == null)
                && (!faq || ("FAQ".equals(response.source()) && response.faqId() != null
                        && response.faqVersion() != null && response.faqVersion() > 0))
                && (faq || (response.faqId() == null && response.faqVersion() == null));
    }

    /** 验证内网文字字段长度。 */
    private boolean safeLength(String value, int max) {
        return value == null || value.codePointCount(0, value.length()) <= max;
    }

    /** 对外发文字先移除已知身份、地点、联系方式及控制字符。 */
    private String sanitize(String text, CurrentUser user) {
        return safeAgentText(text, user, 500);
    }

    /** 模型回复保留通用地点问法，只抹除已知身份与明显联系方式。 */
    private String safeAgentText(String text, CurrentUser user, int max) {
        String value = text == null ? "" : text;
        if (user.displayName() != null && !user.displayName().isBlank()) {
            value = value.replace(user.displayName(), "[已隐藏]");
        }
        if (user.username() != null && !user.username().isBlank()) {
            value = value.replace(user.username(), "[已隐藏]");
        }
        value = value.replaceAll("(?i)https?://\\S+|[\\w.+-]+@[\\w.-]+\\.[a-z]{2,}|"
                + "(?:\\+?86[- ]?)?1[3-9]\\d{9}|\\b\\d{6,}\\b", "[已隐藏]");
        return limit(value.replaceAll("\\p{Cntrl}", " ").strip(), max);
    }

    /** 只复用实际启用分类；识别失败保留空分类待用户选择。 */
    private long validateCategory(String raw) {
        try {
            if (raw != null && raw.matches("[1-9][0-9]{0,18}")) {
                long id = Long.parseLong(raw);
                var category = categories.selectById(id);
                if (category != null && "ENABLED".equals(category.getStatus())) {
                    return id;
                }
            }
        } catch (RuntimeException ex) {
            return 0;
        }
        return 0;
    }

    /** 输出可编辑草稿、自然回复及原文引用，不创建工单或永久附件。 */
    private TurnResult result(String id, Session session, String status, String question, String source,
            String reply, FaqGuidance guidance, boolean canAsk) {
        String description = session.lastDescription == null || session.lastDescription.isBlank()
                ? "请补充实际故障现象" : session.lastDescription;
        String title = session.lastTitle == null || session.lastTitle.isBlank() ? limit(description, 100) : session.lastTitle;
        String categoryId = session.category > 0 ? Long.toString(session.category) : null;
        Draft draft = session.agentDraft;
        if (draft == null) {
            draft = new Draft(title, description, categoryId, session.dangerous ? "HIGH" : "NORMAL", null, null, false);
        } else if (session.dangerous) {
            draft = new Draft(draft.title(), draft.description(), draft.categoryId(), "HIGH",
                    draft.buildingCode(), draft.room(), true);
        }
        session.lastSource = source;
        return new TurnResult(id, status, question, List.of(), List.of(), draft, source, reply, TraceIdUtil.current(),
                guidance, reply, session.followups, canAsk);
    }

    /** 按 Unicode 字符限制文本，避免截断代理项。 */
    private String limit(String value, int max) {
        return value.codePointCount(0, value.length()) <= max ? value : value.substring(0, value.offsetByCodePoints(0, max));
    }

    /** 固定校验失败消息。 */
    private BizException invalid(String message) {
        return new BizException(BizCode.VALIDATION, "ASSISTANT_INVALID", message);
    }

    /** 不区分不存在、其他人所有及已取消的会话。 */
    private BizException expired() {
        return new BizException(BizCode.NOT_FOUND, "ASSISTANT_SESSION_EXPIRED", "诊断会话已失效，请重新开始或直接报修");
    }
}
