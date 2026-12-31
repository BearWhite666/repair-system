package edu.campus.repair.service;

import edu.campus.repair.common.dto.AuditEvent;
import edu.campus.repair.common.dto.AuditFailure;
import edu.campus.repair.common.dto.CurrentUser;
import edu.campus.repair.common.dto.KnowledgeModels.ActionRef;
import edu.campus.repair.common.dto.KnowledgeModels.AdminDetail;
import edu.campus.repair.common.dto.KnowledgeModels.AdminItem;
import edu.campus.repair.common.dto.KnowledgeModels.AdminVersion;
import edu.campus.repair.common.dto.KnowledgeModels.DraftRequest;
import edu.campus.repair.common.dto.KnowledgeModels.IndexItem;
import edu.campus.repair.common.dto.KnowledgeModels.Kind;
import edu.campus.repair.common.dto.KnowledgeModels.StatGroup;
import edu.campus.repair.common.dto.KnowledgeModels.Stats;
import edu.campus.repair.common.error.BizException;
import edu.campus.repair.common.response.BizCode;
import edu.campus.repair.common.response.PageResult;
import edu.campus.repair.entity.KnowledgeRows.Entry;
import edu.campus.repair.entity.KnowledgeRows.IndexJob;
import edu.campus.repair.entity.KnowledgeRows.PublicAction;
import edu.campus.repair.entity.KnowledgeRows.Reference;
import edu.campus.repair.entity.KnowledgeRows.Version;
import edu.campus.repair.mapper.KnowledgeAdminMapper;
import edu.campus.repair.mapper.KnowledgeFeedbackMapper;
import edu.campus.repair.mapper.KnowledgeIndexMapper;
import edu.campus.repair.util.TraceIdUtil;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;
import java.util.function.Supplier;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

/** 管理员版本维护；同一事务内写快照、索引出箱与真实成功审计。 */
@Service
@Slf4j
public class KnowledgeAdminService {
    private static final Set<String> STATES = Set.of("DRAFT", "PUBLISHED", "DISABLED");
    private static final Set<String> TEMPLATES = Set.of("OBSERVE_LOCATION", "OBSERVE_VISIBLE_STATUS", "READ_VISIBLE_LABEL");
    private static final Set<String> RISKS = Set.of("LOW", "PROFESSIONAL");
    private final KnowledgeAdminMapper mapper;
    private final KnowledgeIndexMapper index;
    private final KnowledgeFeedbackMapper feedback;
    private final KnowledgeSafetyPolicy safety;
    private final CriticalAuditWriter audit;
    private final SecurityAuditReporter failure;
    private final Clock clock;
    private final TransactionTemplate tx;

    /** 注入真实审计端口，没有仅日志替代方案。 */
    public KnowledgeAdminService(KnowledgeAdminMapper mapper, KnowledgeIndexMapper index, KnowledgeFeedbackMapper feedback,
            KnowledgeSafetyPolicy safety, CriticalAuditWriter audit, SecurityAuditReporter failure, Clock clock,
            PlatformTransactionManager tm) {
        this.mapper = mapper;
        this.index = index;
        this.feedback = feedback;
        this.safety = safety;
        this.audit = audit;
        this.failure = failure;
        this.clock = clock;
        this.tx = new TransactionTemplate(tm);
        this.tx.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
    }

    /** 实际管理角色与权限校验，独立于前端导航。 */
    public void requireAdmin(CurrentUser user) {
        if (user == null || !user.hasRole("ADMIN") || !user.hasPermission("KB_MANAGE")) {
            throw new BizException(BizCode.FORBIDDEN, "KB_FORBIDDEN", "无权管理知识库");
        }
    }

    /** 管理分页。 */
    public PageResult<AdminItem> page(CurrentUser user, Kind kind, String status, String q, String categoryId,
            int page, int size) {
        requireAdmin(user);
        bounds(page, size);
        String filter = status == null ? "" : status;
        String term = safety.normalize(q);
        if ((!filter.isEmpty() && !STATES.contains(filter)) || term.codePointCount(0, term.length()) > 50) {
            throw invalid("筛选条件无效");
        }
        long category = categoryId == null || categoryId.isBlank() ? 0 : id(categoryId);
        return new PageResult<>(mapper.page(kind.name(), filter, category, term, size, offset(page, size))
                .stream().map(this::item).toList(), mapper.count(kind.name(), filter, category, term), page, size);
    }

    /** 返回发布版及独立草稿。 */
    public AdminDetail detail(CurrentUser user, Kind kind, long id) {
        requireAdmin(user);
        return detail(load(kind, id));
    }

    /** 曾发布的不可变版本。 */
    public List<AdminVersion> versions(CurrentUser user, Kind kind, long id) {
        requireAdmin(user);
        load(kind, id);
        return mapper.history(id).stream().map(this::view).toList();
    }

    /** 创建新的草稿和名称占位。 */
    public AdminDetail create(CurrentUser user, Kind kind, DraftRequest request) {
        return write(user, "KB_CREATE_DRAFT", resource(kind), null, () -> {
            Input input = validate(kind, request);
            categories(input.categories());
            lockedRefs(null, input.refs());
            draftRefs(input.refs());
            reserve(kind, input.category(), input.normal(), 0);
            Instant now = clock.instant();
            long id = mapper.create(kind.name(), input.category(), input.normal(), input.sort(), now);
            insert(input, id, 1, user.id(), now);
            Entry current = load(kind, id);
            audited("KB_CREATE_DRAFT", resource(kind), id, null, current);
            return detail(current);
        });
    }

    /** 草稿仅追加快照，不改变原发布名、活跃指针与索引。 */
    public AdminDetail saveDraft(CurrentUser user, Kind kind, long id, DraftRequest request) {
        return write(user, "KB_UPDATE_DRAFT", resource(kind), id, () -> {
            Input in = validate(kind, request);
            categories(in.categories());
            Entry prior = checked(lockedRefs(id, in.refs()), kind, requireRevision(request.expectedRevision()));
            draftRefs(in.refs());
            reserve(kind, in.category(), in.normal(), id);
            Instant now = clock.instant();
            Version v = insert(in, id, prior.latestVersion() + 1, user.id(), now);
            affected(mapper.draft(prior, v, now));
            Entry current = load(kind, id);
            audited("KB_UPDATE_DRAFT", resource(kind), id, prior, current);
            return detail(current);
        });
    }

    /** 发布当前草稿，重新进行安全审核。 */
    public AdminDetail publish(CurrentUser user, Kind kind, long id, Integer expected) {
        return publishFrom(user, kind, id, expected, null, false);
    }

    /** 恢复历史发布版本时新建版本，仍保留尚未发布的独立草稿。 */
    public AdminDetail restore(CurrentUser user, Kind kind, long id, Integer expected, Integer sourceVersion) {
        return publishFrom(user, kind, id, expected, sourceVersion, true);
    }

    /** 下线优先，不要求已停用分类恢复。 */
    public AdminDetail disable(CurrentUser user, Kind kind, long id, Integer expected) {
        return write(user, "KB_DISABLE", resource(kind), id, () -> {
            Entry prior = checked(lockedRefs(id, List.of()), kind, requireRevision(expected));
            if (prior.activeVersion() == null) {
                throw invalid("条目当前未发布");
            }
            Instant now = clock.instant();
            affected(mapper.disable(prior, now));
            Entry current = load(kind, id);
            enqueue(current, "REMOVE", now);
            audited("KB_DISABLE", resource(kind), id, prior, current);
            return detail(current);
        });
    }

    /** 只允许逻辑删除未公开、未引用的草稿。 */
    public void deleteDraft(CurrentUser user, Kind kind, long id, Integer expected) {
        write(user, "KB_DELETE_DRAFT", resource(kind), id, () -> {
            Entry prior = checked(lockedRefs(id, List.of()), kind, requireRevision(expected));
            if (!"DRAFT".equals(prior.lifecycle()) || mapper.deletionProtected(id)) {
                throw new BizException(BizCode.VALIDATION, "KB_IN_USE", "条目曾被使用，请停用而不是删除");
            }
            affected(mapper.delete(prior, clock.instant()));
            audited("KB_DELETE_DRAFT", resource(kind), id, prior, mapper.entry(id).orElseThrow(this::notFound));
            return null;
        });
    }

    /** 索引页只展示当前目标代数。 */
    public PageResult<IndexItem> indexPage(CurrentUser user, int page, int size) {
        requireAdmin(user);
        bounds(page, size);
        return new PageResult<>(index.page(size, offset(page, size)).stream().map(this::indexItem).toList(),
                index.count(), page, size);
    }

    /** 重建终态任务；正在处理的目标直接合并。 */
    public IndexItem rebuild(CurrentUser user, String entryId) {
        return write(user, "KB_INDEX_REBUILD", "KB_INDEX", null, () -> {
            long id = id(entryId);
            Entry e = lockedRefs(id, List.of());
            if (e.projectionRevision() == null) {
                throw invalid("尚未发布，无索引目标");
            }
            IndexJob job = index.locked(id, e.projectionRevision()).orElseThrow(this::notFound);
            if (!"PENDING".equals(job.status())) {
                index.rebuild(job, TraceIdUtil.current(), clock.instant());
                audit.appendInTransaction(new AuditEvent("KB_INDEX_REBUILD", "KB_INDEX", null,
                        "kb:index:" + id + ":" + UUID.randomUUID(), state(e), state(e)));
            }
            return indexItem(index.current(id, e.projectionRevision()).orElseThrow(this::notFound));
        });
    }

    /** 默认近三十日，允许一年以内的半开统计区间。 */
    public Stats stats(CurrentUser user, Instant from, Instant to) {
        requireAdmin(user);
        Instant end = to == null ? clock.instant() : to;
        Instant start = from == null ? end.minus(30, ChronoUnit.DAYS) : from;
        if (!end.isAfter(start) || start.isBefore(end.minus(366, ChronoUnit.DAYS))) {
            throw invalid("时间范围须为一年以内有效区间");
        }
        List<StatGroup> rows = feedback.stats(start, end).stream().map(row ->
                new StatGroup(row.eventType(), row.categoryId() == null ? null : Long.toString(row.categoryId()),
                        row.topicCode(), row.total())).toList();
        return new Stats(start, end, rows);
    }

    /** 发布时先根据不可变来源确定分类锁，再统一排序条目锁，最终复查 CAS 及当前引用。 */
    private AdminDetail publishFrom(CurrentUser user, Kind kind, long id, Integer expected, Integer history, boolean restore) {
        String action = restore ? "KB_RESTORE" : "KB_PUBLISH";
        return write(user, action, resource(kind), id, () -> {
            Entry observed = checked(load(kind, id), kind, requireRevision(expected));
            Integer source = restore ? history : observed.draftVersion();
            if (source == null || source <= 0) {
                throw invalid("没有可发布的来源");
            }
            Version old = version(id, source);
            if (restore && old.publishedAt() == null) {
                throw notFound();
            }
            List<Long> cats = mapper.categories(id, source);
            List<Reference> refs = mapper.references(id, source);
            TreeSet<Long> lockCats = new TreeSet<>(cats);
            for (Reference ref : refs) {
                lockCats.add(version(ref.actionId(), ref.actionVersion()).primaryCategoryId());
            }
            categories(List.copyOf(lockCats));
            Entry prior = checked(lockedRefs(id, refs), kind, requireRevision(expected));
            reserve(kind, old.primaryCategoryId(), old.normalizedTitle(), id);
            safety.authorizePublication(kind.name(), old);
            if (kind == Kind.FAQ && !refs.isEmpty() && !safety.allowsSelfHelp(old.title())) {
                throw safety.unsafe("明确险情仅允许直接报修提示");
            }
            for (Reference ref : refs) {
                verifyRef(old, ref);
            }
            Instant now = clock.instant();
            Version v = new Version(id, prior.latestVersion() + 1, old.title(), old.normalizedTitle(),
                    old.primaryCategoryId(), old.sortOrder(), old.sourceReference(), old.verificationNote(),
                    old.actionTemplate(), old.actionRisk(), old.toolsUsed(), old.userDoable(), old.approved(),
                    user.id(), now, now);
            mapper.addVersion(v, cats, mapper.terms(id, source), refs);
            affected(mapper.publish(prior, v, !restore, now));
            Entry current = load(kind, id);
            enqueue(current, "UPSERT", now);
            audited(action, resource(kind), id, prior, current);
            return detail(current);
        });
    }

    /** 按稳定 ID 加锁，并允许新建时只有引用行。 */
    private Entry lockedRefs(Long target, List<Reference> refs) {
        TreeSet<Long> ids = new TreeSet<>();
        if (target != null) {
            ids.add(target);
        }
        refs.forEach(ref -> ids.add(ref.actionId()));
        List<Entry> locked = ids.isEmpty() ? List.of() : mapper.lockEntries(List.copyOf(ids));
        if (locked.size() != ids.size()) {
            throw notFound();
        }
        return target == null ? null : locked.stream().filter(e -> e.id() == target).findFirst().orElseThrow(this::notFound);
    }

    /** 草稿仅引用存在并曾发布的动作版本。 */
    private void draftRefs(List<Reference> refs) {
        for (Reference ref : refs) {
            load(Kind.ACTION, ref.actionId());
            if (version(ref.actionId(), ref.actionVersion()).publishedAt() == null) {
                throw invalid("草稿不能引用未发布动作");
            }
        }
    }

    /** 已下线、未批准或不适用于该分类的动作一律拒绝发布。 */
    private void verifyRef(Version faq, Reference ref) {
        Entry current = load(Kind.ACTION, ref.actionId());
        Version action = version(ref.actionId(), ref.actionVersion());
        if (!Objects.equals(current.activeVersion(), ref.actionVersion())
                || !mapper.categories(action.entryId(), action.version()).contains(faq.primaryCategoryId())
                || safety.step(new PublicAction(action.entryId(), action.version(), action.actionTemplate(), action.actionRisk(),
                        action.toolsUsed(), action.userDoable(), action.approved())).isEmpty()) {
            throw safety.unsafe("引用动作已变化或不允许自助");
        }
    }

    /** 标准化有限的版本字段，禁止自行提供步骤指令。 */
    private Input validate(Kind kind, DraftRequest r) {
        if (r == null) {
            throw invalid("缺少草稿");
        }
        String title = required(r.title(), 100);
        String normal = required(safety.normalize(title), 100);
        long category = id(r.primaryCategoryId());
        TreeSet<Long> cats = new TreeSet<>(List.of(category));
        if (r.categoryIds() != null) {
            if (r.categoryIds().size() > 20) {
                throw invalid("适用分类过多");
            }
            r.categoryIds().forEach(c -> cats.add(id(c)));
        }
        int sort = r.sortOrder() == null ? 0 : r.sortOrder();
        if (sort < 0 || sort > 10000 || (kind == Kind.FAQ && cats.size() != 1)) {
            throw invalid("排序或分类无效");
        }
        List<String> tools = words(r.tools(), 10, 40, false);
        List<Reference> refs = references(r.actions());
        String template = nullable(r.actionTemplate());
        String risk = nullable(r.actionRisk());
        boolean doable = Boolean.TRUE.equals(r.userDoable());
        if (kind == Kind.FAQ && (template != null || risk != null || !tools.isEmpty() || doable)) {
            throw invalid("FAQ 只能引用审核动作");
        }
        if (kind == Kind.ACTION && (!refs.isEmpty() || (template != null && !TEMPLATES.contains(template))
                || (risk != null && !RISKS.contains(risk)) || r.userDoable() == null)) {
            throw invalid("动作类型、风险或自助权限不合法");
        }
        return new Input(title, normal, category, List.copyOf(cats), sort, words(r.keywords(), 20, 50, true),
                refs, text(r.sourceReference(), 255), text(r.verificationNote(), 500), template, risk,
                String.join("|", tools), doable, Boolean.TRUE.equals(r.approved()));
    }

    /** 追加整份草稿快照。 */
    private Version insert(Input in, long id, int number, long author, Instant now) {
        Version v = new Version(id, number, in.title(), in.normal(), in.category(), in.sort(), in.source(),
                in.verification(), in.template(), in.risk(), in.tools(), in.doable(), in.approved(), author, now, null);
        mapper.addVersion(v, in.categories(), in.words(), in.refs());
        return v;
    }

    /** 分类锁保证新旧两种名称占位不可被抢占。 */
    private void categories(List<Long> ids) {
        List<Long> keys = ids.stream().distinct().sorted().toList();
        if (keys.isEmpty() || mapper.lockCategories(keys).size() != keys.size()) {
            throw invalid("分类不存在或已停用");
        }
    }

    /** 检查草稿和正式名称预留。 */
    private void reserve(Kind kind, long category, String title, long except) {
        if (mapper.nameTaken(kind.name(), category, title, except)) {
            throw invalid("该分类已有同名条目，请改名或合并");
        }
    }

    /** 事务完全结束后独立记失败审计，不能把事务失败变成成功。 */
    private <T> T write(CurrentUser user, String action, String resource, Long id, Supplier<T> job) {
        try {
            requireAdmin(user);
            return tx.execute(status -> job.get());
        } catch (DataIntegrityViolationException ex) {
            BizException error = conflict();
            failed(action, resource, id, error);
            throw error;
        } catch (RuntimeException ex) {
            failed(action, resource, id, ex);
            if (ex instanceof BizException biz) {
                throw biz;
            }
            throw new BizException(BizCode.INTERNAL, "KB_WRITE_FAILED", "保存未完成，请参考追踪编号");
        }
    }

    /** 独立失败审计只使用允许的归类原因。 */
    private void failed(String action, String resource, Long id, RuntimeException ex) {
        String original = ex instanceof BizException biz ? biz.reason() : "KB_WRITE_FAILED";
        String reason = Set.of("KB_FORBIDDEN", "KB_NOT_FOUND", "KB_INVALID", "KB_CONFLICT", "KB_UNSAFE", "KB_IN_USE").contains(original)
                ? original : ("AUDIT_ACTOR_REQUIRED".equals(original) ? "KB_FORBIDDEN" : "KB_WRITE_FAILED");
        boolean denied = ex instanceof BizException biz && biz.code() != BizCode.INTERNAL && !"KB_WRITE_FAILED".equals(reason);
        try {
            failure.recordFailure(new AuditFailure(action, resource, id, UUID.randomUUID().toString(),
                    denied ? "DENIED" : "FAILURE", reason));
        } catch (RuntimeException auditError) {
            log.warn("知识库失败审计暂不可用 action={} traceId={}", action, TraceIdUtil.current());
        }
    }

    /** 业务变更与审计必须同事务成功。 */
    private void audited(String action, String resource, long id, Entry before, Entry after) {
        audit.appendInTransaction(new AuditEvent(action, resource, id, "kb:" + id + ":" + after.revision(),
                before == null ? Map.of() : state(before), state(after)));
    }

    /** 仅授权状态和版本号进入审计。 */
    private Map<String, Object> state(Entry row) {
        Map<String, Object> result = new HashMap<>();
        result.put("status", row.lifecycle());
        result.put("revision", row.revision());
        result.put("activeVersion", row.activeVersion());
        result.put("draftVersion", row.draftVersion());
        return result;
    }

    /** 发布或撤回时落独立知识出箱。 */
    private void enqueue(Entry e, String operation, Instant now) {
        index.enqueue(e.id(), e.projectionRevision(), operation, TraceIdUtil.current(), now);
    }

    /** 正确管理种类及未逻辑删除。 */
    private Entry load(Kind kind, long id) {
        return checked(mapper.entry(id).orElseThrow(this::notFound), kind, null);
    }

    /** 校验种类和 CAS；没有期望版本表示只读加载。 */
    private Entry checked(Entry row, Kind kind, Integer expected) {
        if (!kind.name().equals(row.kind()) || "DELETED".equals(row.lifecycle())) {
            throw notFound();
        }
        if (expected != null && (expected <= 0 || expected != row.revision())) {
            throw conflict();
        }
        return row;
    }

    /** 所有管理写入必须明确提供修订号。 */
    private int requireRevision(Integer revision) {
        if (revision == null || revision <= 0) {
            throw invalid("缺少修订号");
        }
        return revision;
    }

    /** 更新必须影响一行。 */
    private void affected(int count) {
        if (count != 1) {
            throw conflict();
        }
    }

    /** 管理详情。 */
    private AdminDetail detail(Entry e) {
        return new AdminDetail(item(e), at(e, e.activeVersion()), at(e, e.draftVersion()));
    }

    /** 列表优先展示草稿。 */
    private AdminItem item(Entry e) {
        int selected = e.draftVersion() != null ? e.draftVersion() : e.activeVersion() != null ? e.activeVersion() : e.latestVersion();
        Version v = version(e.id(), selected);
        return new AdminItem(Long.toString(e.id()), e.kind(), e.lifecycle(), e.revision(), e.activeVersion(),
                e.draftVersion(), v.title(), Long.toString(v.primaryCategoryId()), v.sortOrder(), e.updatedAt());
    }

    /** 可空版本指针。 */
    private AdminVersion at(Entry e, Integer number) {
        return number == null ? null : view(version(e.id(), number));
    }

    /** 唯一不可变版本。 */
    private Version version(long id, int number) {
        return mapper.version(id, number).orElseThrow(this::notFound);
    }

    /** 内部信息不复用到公开响应。 */
    private AdminVersion view(Version v) {
        long id = v.entryId();
        int ver = v.version();
        return new AdminVersion(ver, v.title(), Long.toString(v.primaryCategoryId()),
                mapper.categories(id, ver).stream().map(String::valueOf).toList(), v.sortOrder(), mapper.terms(id, ver),
                mapper.references(id, ver).stream().map(r -> new ActionRef(Long.toString(r.actionId()), r.actionVersion())).toList(),
                v.sourceReference(), v.verificationNote(), v.actionTemplate(), v.actionRisk(),
                v.toolsUsed().isEmpty() ? List.of() : List.of(v.toolsUsed().split("\\|")),
                v.userDoable(), v.approved(), v.createdAt(), v.publishedAt());
    }

    /** 索引 DTO。 */
    private IndexItem indexItem(IndexJob job) {
        return new IndexItem(Long.toString(job.id()), Long.toString(job.entryId()), job.targetRevision(),
                job.operation(), job.status(), job.attempts(), job.errorCode(), job.updatedAt());
    }

    /** 引用顺序保留且不允许重复。 */
    private List<Reference> references(List<ActionRef> refs) {
        if (refs == null) {
            return List.of();
        }
        if (refs.size() > 12) {
            throw invalid("动作数量过多");
        }
        List<Reference> result = new ArrayList<>();
        Set<Long> seen = new TreeSet<>();
        for (ActionRef ref : refs) {
            if (ref == null || ref.version() <= 0) {
                throw invalid("引用版本无效");
            }
            long id = id(ref.actionId());
            if (!seen.add(id)) {
                throw invalid("不得重复引用动作");
            }
            result.add(new Reference(id, ref.version()));
        }
        return List.copyOf(result);
    }

    /** 校验列表和文本字段。 */
    private List<String> words(List<String> words, int max, int length, boolean normalize) {
        if (words == null) {
            return List.of();
        }
        if (words.size() > max) {
            throw invalid("字段数量过多");
        }
        return words.stream().map(w -> required(normalize ? safety.normalize(w) : w, length)).peek(w -> {
            if (w.contains("|")) {
                throw invalid("字段不得包含分隔符");
            }
        }).distinct().toList();
    }

    /** 必填字段。 */
    private String required(String raw, int max) {
        String value = text(raw, max);
        if (value.isBlank()) {
            throw invalid("必填内容为空");
        }
        return value;
    }

    /** HTML 和控制字符不作为内容导入。 */
    private String text(String raw, int max) {
        String value = raw == null ? "" : raw.strip();
        if (value.codePointCount(0, value.length()) > max || value.indexOf('<') >= 0 || value.indexOf('>') >= 0
                || value.codePoints().anyMatch(ch -> Character.isISOControl(ch) && ch != '\n' && ch != '\r' && ch != '\t')) {
            throw invalid("内容或长度无效");
        }
        return value;
    }

    /** 可空枚举字符串。 */
    private String nullable(String value) {
        return value == null || value.isBlank() ? null : value.strip();
    }

    /** 长整型十进制ID。 */
    private long id(String value) {
        try {
            if (value != null && value.matches("[1-9][0-9]{0,18}")) {
                return Long.parseLong(value);
            }
        } catch (NumberFormatException ex) {
            throw invalid("标识无效");
        }
        throw invalid("标识无效");
    }

    /** 分页界限。 */
    private void bounds(int page, int size) {
        if (page <= 0 || size <= 0 || size > 100) {
            throw invalid("分页边界无效");
        }
    }

    /** 分页偏移使用长整数。 */
    private long offset(int page, int size) {
        return ((long) page - 1) * size;
    }

    /** 固定审计资源类型。 */
    private String resource(Kind kind) {
        return kind == Kind.FAQ ? "KB_FAQ" : "KB_ACTION";
    }

    /** 内容验证错误。 */
    private BizException invalid(String message) {
        return new BizException(BizCode.VALIDATION, "KB_INVALID", message);
    }

    /** 并发或唯一名称冲突。 */
    private BizException conflict() {
        return new BizException(BizCode.CONFLICT, "KB_CONFLICT", "版本或名称冲突，请重新读取");
    }

    /** 不存在。 */
    private BizException notFound() {
        return new BizException(BizCode.NOT_FOUND, "KB_NOT_FOUND", "知识条目不存在");
    }

    /** 标准化的草稿数据。 */
    private record Input(String title, String normal, long category, List<Long> categories, int sort,
            List<String> words, List<Reference> refs, String source, String verification, String template,
            String risk, String tools, boolean doable, boolean approved) {
    }
}
