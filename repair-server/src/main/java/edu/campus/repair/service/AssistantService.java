package edu.campus.repair.service;

import edu.campus.repair.common.dto.AssistantModels.Action;
import edu.campus.repair.common.dto.AssistantModels.AgentRequest;
import edu.campus.repair.common.dto.AssistantModels.AgentResult;
import edu.campus.repair.common.dto.AssistantModels.Draft;
import edu.campus.repair.common.dto.AssistantModels.History;
import edu.campus.repair.common.dto.AssistantModels.Knowledge;
import edu.campus.repair.common.dto.AssistantModels.TurnRequest;
import edu.campus.repair.common.dto.AssistantModels.TurnResult;
import edu.campus.repair.common.dto.CurrentUser;
import edu.campus.repair.common.dto.KnowledgeModels.FaqDetail;
import edu.campus.repair.common.dto.KnowledgeModels.FaqItem;
import edu.campus.repair.common.dto.KnowledgeModels.SafeStep;
import edu.campus.repair.common.error.BizException;
import edu.campus.repair.common.response.BizCode;
import edu.campus.repair.mapper.CategoryMapper;
import edu.campus.repair.util.AssistantImage;
import edu.campus.repair.util.TraceIdUtil;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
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
    private static final Set<String> STATES = Set.of("ASK_USER", "SELF_SERVICE", "NEEDS_DISPATCH", "EMERGENCY",
            "USER_REQUESTED_REPORT", "BUDGET_EXHAUSTED");
    private static final Pattern DANGER = Pattern.compile("漏电|触电|冒烟|燃气|煤气|爆管|爆裂|起火|火灾|电弧|高压|"
            + "配电|危险|紧急|烧焦|焦糊|火花|电池鼓包|强烈异味|燃烧|爆炸|有明火|水淹|gas leak|smoke|electric shock|fire",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern UNSAFE_OUTPUT = Pattern.compile("[<>\\p{Cntrl}]|https?://|(?:请|可以|尝试|建议|应当|必须|自行|先|再|去|直接).{0,20}"
            + "(?:拆卸|拆开|接线|断电|通电|登高|爬高|开阀|关阀|点火|短接|触碰|维修|撬开|打开|接触|操作|检查|测试|靠近|启动|使用)|"
            + "拆卸|拆开|接线|登高|爬高|短接|点火|撬开|触碰|开阀|关阀");
    private static final Pattern CAUSE_OPERATION = Pattern.compile("请|尝试|建议|应当|必须|自行|首先|然后|打开|关闭|切断|接触|接线|"
            + "通电|断电|操作|检查|测试|靠近|启动|使用|拆|爬|拔出|插入|旋转|按压|拉动|抬起|移开|冲洗|清理|拧|[。；;！？!?：:]|\\d+[、.)]");
    private static final Pattern PRIVATE_TEXT = Pattern.compile("(?i)https?://\\S+|[\\w.+-]+@[\\w.-]+\\.[a-z]{2,}|"
            + "(?:\\+?86[- ]?)?1[3-9]\\d{9}|\\b\\d{6,}\\b|(?:姓名|学号|工号|地址|电话|房间号|宿舍号)[:： ]*[^，。；\\s]{1,30}|"
            + "[\\p{IsHan}A-Za-z0-9]{0,15}(?:楼栋|宿舍楼|教学楼|公寓|房间|寝室)(?:-?[A-Za-z0-9]{1,5})?|[A-Za-z0-9]{1,8}(?:栋|幢|室|房|号楼|层)");
    private final PublishedKnowledgeReader reader;
    private final CategoryMapper categories;
    private final KnowledgeSafetyPolicy safety;
    private final AssistantAgentClient agent;
    private final Clock clock;
    private final Map<String, Session> sessions = new HashMap<>();
    private final Map<Long, List<Instant>> accountCalls = new HashMap<>();

    /** 会话限时保留脱敏文字，图片和凭证明文不保留。 */
    private static final class Session {
        private final long owner;
        private final String binding;
        private final Instant expires;
        private final List<History> history = new ArrayList<>();
        private final AtomicBoolean busy = new AtomicBoolean();
        private volatile boolean cancelled;
        private int turns;
        private long category;
        private boolean dangerous;
        private boolean suspectedDanger;
        private String lastTitle;
        private String lastDescription;
        private String observations = "";
        private String lastSource = "OFFLINE";
        private String previousInput;
        private final Set<String> asked = new HashSet<>();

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

    /** 单次诊断最多一次有界模型调用；请求由当前会话串行处理。 */
    public TurnResult turn(CurrentUser user, String authorization, TurnRequest request) {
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
        if (!session.busy.compareAndSet(false, true)) {
            throw new BizException(BizCode.CONFLICT, "ASSISTANT_BUSY", "正在诊断，请稍后或取消");
        }
        try {
            if (!report) {
                consumeQuota(user.id());
            }
            TurnResult result = diagnose(user, id, session, request, input, report);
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
        synchronized (sessions) {
            session.cancelled = true;
            sessions.remove(id, session);
        }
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

    /** 风险与预算检查位于模型之前，发布知识与结果校验位于模型之后。 */
    private TurnResult diagnose(CurrentUser user, String id, Session session, TurnRequest request, String input,
            boolean report) {
        String description = sanitize(input, user);
        List<String> images = AssistantImage.sanitize(request.images());
        if (request.categoryId() != null) {
            session.category = validateCategory(request.categoryId());
        }
        if (danger(input) || danger(description)) {
            session.dangerous = true;
        }
        if (!description.isBlank() && !description.equals(session.previousInput)) {
            session.observations = limit((session.observations.isBlank() ? "" : session.observations + "；") + description, 500);
            session.lastDescription = session.observations;
        }
        if (report || session.dangerous || session.suspectedDanger) {
            return result(id, session, session.dangerous || session.suspectedDanger ? "EMERGENCY" : "USER_REQUESTED_REPORT", null,
                    List.of(), List.of(), session.dangerous ? "OFFLINE" : session.lastSource,
                    session.dangerous || session.suspectedDanger
                            ? emergencyNotice(session.dangerous) : "已准备草稿，请自行核对并提交");
        }
        if (session.turns >= MAX_TURNS) {
            return result(id, session, "BUDGET_EXHAUSTED", null, List.of(), List.of(), "OFFLINE",
                    "本次诊断轮次已用完，请检查帮助中心或继续报修");
        }
        if (images.isEmpty() && !description.isBlank() && description.equals(session.previousInput)) {
            return result(id, session, "NEEDS_DISPATCH", null, List.of(), List.of(), "OFFLINE",
                    "未收到新的故障信息，可继续报修");
        }
        session.previousInput = description;
        session.turns++;
        List<FaqDetail> candidates = candidates(session.category, description, user);
        if (session.category == 0) {
            session.category = suggestCategory(candidates, description);
        }
        String modelInput = description.isBlank() ? "仅根据所选图片诊断" : description;
        List<Knowledge> knowledge = candidates.stream().map(f -> new Knowledge(f.id(), sanitize(f.question(), user),
                f.steps().stream().limit(8).filter(s -> safeLength(s.instruction(), 500))
                        .map(s -> new Action(s.actionId(), s.version(), s.instruction())).toList())).toList();
        ensureActive(session);
        AgentResult response = agent.infer(new AgentRequest(modelInput, List.copyOf(session.history), images, knowledge));
        ensureActive(session);
        if (!valid(response)) {
            return fallback(id, session, candidates, modelInput);
        }
        // 模型中的危险信号也应阻止步骤，但不伪装成已完成物理核验。
        if (danger(response.question()) || danger(response.description()) || danger(response.title())
                || response.causes().stream().anyMatch(this::danger)
                || "EMERGENCY".equals(response.status())) {
            // 模型发现可能风险即停止自助，不能仅凭模型标签自动提高报修优先级。
            session.suspectedDanger = true;
            return result(id, session, "EMERGENCY", null, List.of(), List.of(), "AI", emergencyNotice(false));
        }
        if (!"AI".equals(response.source())) {
            if ("BUDGET_EXHAUSTED".equals(response.status())) {
                appendHistory(session, modelInput, "诊断时间或资源已达上限");
                return result(id, session, "BUDGET_EXHAUSTED", null, List.of(), List.of(), "OFFLINE",
                        "诊断时间或资源已达上限，可查看帮助中心或继续报修");
            }
            return fallback(id, session, candidates, modelInput);
        }
        if (safeText(response.title(), 100)) {
            session.lastTitle = sanitize(response.title(), user);
        }
        if (safeText(response.description(), 500) && !"仅根据所选图片诊断".equals(response.description())) {
            session.lastDescription = sanitize(response.description(), user);
        }
        List<String> causes = response.causes().stream().filter(value -> safeText(value, 80) && !CAUSE_OPERATION.matcher(value).find())
                .map(value -> sanitize(value, user)).limit(3).toList();
        if (session.category == 0) {
            // 仅用候选知识或实际启用分类匹配，不接受模型杜撰分类。
            session.category = suggestCategory(candidates, String.join(" ", causes));
        }
        if ("ASK_USER".equals(response.status()) && session.turns < MAX_TURNS) {
            String question = chooseQuestion(session, response.question());
            if (question != null) {
                appendHistory(session, modelInput, question);
                return result(id, session, "ASK_USER", question, List.of(), List.of(), "AI", "可补充说明或直接报修");
            }
        }
        if ("SELF_SERVICE".equals(response.status()) && response.confidence() >= 0.75 && !causes.isEmpty()) {
            List<SafeStep> steps = confirmed(candidates, response.actionIds());
            if (!steps.isEmpty()) {
                if (session.category == 0) {
                    session.category = inferCategory(candidates, steps);
                }
                appendHistory(session, modelInput, "已提供核验的安全观察步骤");
                return result(id, session, "SELF_SERVICE", null, causes, steps, "AI", "仅供参考，不代表故障已排除");
            }
        }
        String status = session.turns >= MAX_TURNS || "BUDGET_EXHAUSTED".equals(response.status())
                ? "BUDGET_EXHAUSTED" : "NEEDS_DISPATCH";
        appendHistory(session, modelInput, "建议联系维修人员");
        return result(id, session, status, null, causes, List.of(), "AI", "未找到可靠的自助步骤，可继续报修");
    }

    /** 模型选择追问方向；实际问题仅从安全观察词表选择，已问问题不重复。 */
    private String chooseQuestion(Session session, String hint) {
        String normalized = safety.normalize(hint);
        List<String> questions = List.of("请描述你已经看到或听到的具体故障现象，无需接触设备。",
                "故障大概从什么时间开始？", "故障持续发生，还是偶尔出现？",
                "故障是否伴随已经注意到的其他异常现象？");
        int preferred = normalized.contains("频率") || normalized.contains("持续") || normalized.contains("偶尔") ? 2
                : normalized.contains("时间") || normalized.contains("多久") ? 1
                : normalized.contains("其他") || normalized.contains("伴随") ? 3 : 0;
        for (int i = 0; i < questions.size(); i++) {
            String question = questions.get((preferred + i) % questions.size());
            if (session.asked.add(question)) {
                return question;
            }
        }
        return null;
    }

    /** 查询只读知识；不调用真人反馈服务、不使用零命中推荐来推断故障。 */
    private List<FaqDetail> candidates(long category, String description, CurrentUser user) {
        if (description.isBlank()) {
            return List.of();
        }
        try {
            String query = safety.normalize(description);
            String keyword = List.of("灯不亮", "断网", "漏水", "照明", "水管", "网络", "门锁", "桌椅", "插座", "空调")
                    .stream().filter(query::contains).findFirst().orElseGet(() -> limit(query, 50));
            var found = reader.search(category, keyword, 1, 5);
            List<FaqDetail> result = new ArrayList<>();
            for (FaqItem item : found.items()) {
                if (result.size() >= 3) {
                    break;
                }
                FaqDetail detail = reader.faqDetail(Long.parseLong(item.id()));
                if (detail.version() == item.version() && !danger(detail.question())
                        && (category == 0 || Long.toString(category).equals(detail.categoryId()))
                        && sanitize(detail.question(), user).equals(detail.question())) {
                    result.add(detail);
                }
            }
            return List.copyOf(result);
        } catch (RuntimeException ex) {
            return List.of();
        }
    }

    /** 重新验证每个确切动作版本、FAQ 发布版本及全套步骤，拒绝混入未知项。 */
    private List<SafeStep> confirmed(List<FaqDetail> candidates, List<String> ids) {
        if (ids == null || ids.isEmpty() || ids.size() > 8 || new HashSet<>(ids).size() != ids.size()) {
            return List.of();
        }
        try {
            for (FaqDetail candidate : candidates) {
                List<String> expected = candidate.steps().stream().map(SafeStep::actionId).toList();
                if (expected.size() != ids.size() || !new HashSet<>(expected).equals(new HashSet<>(ids))) {
                    continue;
                }
                FaqDetail fresh = reader.faqDetail(Long.parseLong(candidate.id()));
                List<SafeStep> allowed = reader.allowedActions(ids.stream().map(Long::valueOf).toList(),
                        Long.parseLong(candidate.categoryId()));
                if (fresh.selfHelpAllowed() && fresh.version() == candidate.version()
                        && fresh.steps().equals(candidate.steps()) && new HashSet<>(allowed).equals(new HashSet<>(fresh.steps()))) {
                    return fresh.steps();
                }
            }
        } catch (RuntimeException ex) {
            return List.of();
        }
        return List.of();
    }

    /** 不可用时仅降级至权威 FAQ 或空草稿，不伪造生成推断。 */
    private TurnResult fallback(String id, Session session, List<FaqDetail> candidates, String description) {
        if (!candidates.isEmpty()) {
            FaqDetail candidate = candidates.get(0);
            List<SafeStep> steps = confirmed(candidates,
                    candidate.steps().stream().map(SafeStep::actionId).toList());
            if (!steps.isEmpty()) {
                appendHistory(session, description, "已提供帮助中心安全观察步骤");
                if (session.category == 0) {
                    session.category = validateCategory(candidate.categoryId());
                }
                session.lastTitle = limit(candidate.question(), 100);
                return result(id, session, "SELF_SERVICE", null, List.of(), steps, "FAQ", "模型暂不可用，已显示帮助中心内容");
            }
        }
        appendHistory(session, description, "模型暂不可用");
        return result(id, session, "NEEDS_DISPATCH", null, List.of(), List.of(), "OFFLINE", "诊断暂不可用，请直接报修");
    }

    /** 保存最多三轮脱敏上下文；不保存模型任意追问或图片。 */
    private void appendHistory(Session session, String input, String answer) {
        session.history.add(new History("user", input));
        session.history.add(new History("assistant", answer));
        while (session.history.size() > 6) {
            session.history.remove(0);
        }
    }

    /** 模型响应必须具有完整的有限结构。 */
    private boolean valid(AgentResult response) {
        return response != null && response.status() != null && STATES.contains(response.status()) && response.causes() != null
                && response.causes().size() <= 3 && response.causes().stream().allMatch(c -> c != null && c.length() <= 100)
                && response.actionIds() != null && response.actionIds().size() <= 8
                && response.actionIds().stream().allMatch(v -> v != null && v.matches("[1-9][0-9]{0,18}"))
                && response.confidence() != null && Double.isFinite(response.confidence()) && response.confidence() >= 0
                && response.confidence() <= 1 && response.source() != null && safeLength(response.title(), 100)
                && safeLength(response.description(), 500) && safeLength(response.question(), 500)
                && safeLength(response.notice(), 500);
    }

    /** 拒绝越界文字并过滤操作指令；步骤文本绝不取自模型。 */
    private boolean safeText(String value, int max) {
        return value != null && !value.isBlank() && safeLength(value, max) && !UNSAFE_OUTPUT.matcher(value).find();
    }

    /** 验证文字字段长度。 */
    private boolean safeLength(String value, int max) {
        return value == null || value.codePointCount(0, value.length()) <= max;
    }

    /** 独立风险策略保守阻断，不能将无危险关键词视为安全证明。 */
    private boolean danger(String value) {
        return DANGER.matcher(safety.normalize(value)).find();
    }

    /** 对外发文字先移除已知身份、地点、联系方式及控制字符。 */
    private String sanitize(String text, CurrentUser user) {
        String value = text == null ? "" : text;
        if (user.displayName() != null && !user.displayName().isBlank()) {
            value = value.replace(user.displayName(), "[已隐藏]");
        }
        if (user.username() != null && !user.username().isBlank()) {
            value = value.replace(user.username(), "[已隐藏]");
        }
        value = PRIVATE_TEXT.matcher(value).replaceAll("[已隐藏]");
        return limit(value.replaceAll("\\p{Cntrl}", " ").strip(), 500);
    }

    /** 从唯一现行 FAQ 分类或实际启用分类名称匹配建议，歧义交给用户选择。 */
    private long suggestCategory(List<FaqDetail> candidates, String input) {
        List<String> matched = candidates.stream().map(FaqDetail::categoryId).distinct().toList();
        if (matched.size() == 1) {
            return validateCategory(matched.get(0));
        }
        if (!matched.isEmpty() || input == null || input.isBlank()) {
            return 0;
        }
        try {
            String text = safety.normalize(input);
            var selected = categories.enabled().stream().filter(c -> c.getName() != null && !c.getName().isBlank()
                    && text.contains(safety.normalize(c.getName()))).toList();
            return selected.size() == 1 ? selected.get(0).getId() : 0;
        } catch (RuntimeException ex) {
            return 0;
        }
    }

    /** 仅从实际选中的 FAQ 关联分类，多个分类或停用时由用户选择。 */
    private long inferCategory(List<FaqDetail> candidates, List<SafeStep> steps) {
        List<String> ids = candidates.stream().filter(candidate -> candidate.steps().equals(steps))
                .map(FaqDetail::categoryId).distinct().toList();
        return ids.size() == 1 ? validateCategory(ids.get(0)) : 0;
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

    /** 返回固定危险安全提示，不生成现场操作指令或派单。 */
    private String emergencyNotice(boolean independentlyDetected) {
        return "现场可能有危险，请远离危险区域并联系校园安全值班渠道；系统不能确认现场安全。"
                + (independentlyDetected ? "可核对高优报修草稿。" : "请核对现场描述，并按实际情况选择报修优先级。");
    }

    /** 输出临时草稿与授权知识步骤，无工单创建副作用。 */
    private TurnResult result(String id, Session session, String status, String question, List<String> causes,
            List<SafeStep> steps, String source, String notice) {
        String description = session.lastDescription == null || session.lastDescription.isBlank()
                ? "请补充实际故障现象" : session.lastDescription;
        String title = session.lastTitle == null || session.lastTitle.isBlank() ? limit(description, 100) : session.lastTitle;
        String categoryId = session.category > 0 ? Long.toString(session.category) : null;
        session.lastSource = source;
        return new TurnResult(id, status, question, causes, steps, new Draft(title, description, categoryId,
                session.dangerous ? "HIGH" : "NORMAL"), source, notice, TraceIdUtil.current());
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
