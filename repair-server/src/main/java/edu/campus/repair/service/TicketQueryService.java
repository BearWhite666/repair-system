package edu.campus.repair.service;

import edu.campus.repair.common.dto.CurrentUser;
import edu.campus.repair.common.dto.InventoryModels.MaterialView;
import edu.campus.repair.common.dto.TicketQueryModels.Filter;
import edu.campus.repair.common.dto.TicketQueryModels.Detail;
import edu.campus.repair.common.dto.TicketQueryModels.Event;
import edu.campus.repair.common.dto.TicketQueryModels.EventData;
import edu.campus.repair.common.dto.TicketQueryModels.ManagementDetail;
import edu.campus.repair.common.dto.TicketQueryModels.ManagementFilter;
import edu.campus.repair.common.dto.TicketQueryModels.RepairEvidence;
import edu.campus.repair.common.dto.TicketQueryModels.Row;
import edu.campus.repair.common.dto.TicketQueryModels.Scope;
import edu.campus.repair.common.error.BizException;
import edu.campus.repair.common.response.BizCode;
import edu.campus.repair.common.response.PageResult;
import edu.campus.repair.mapper.SlaMapper;
import edu.campus.repair.mapper.TicketQueryMapper;
import edu.campus.repair.mapper.TicketChatMapper;
import edu.campus.repair.mapper.FileAttachmentMapper;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeParseException;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/** 工单进度读取与数据范围检查。 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class TicketQueryService {
    private final TicketQueryMapper mapper;
    private final TicketChatMapper chats;
    private final FileAttachmentMapper files;
    private final Environment environment;
    private final Clock clock;
    private final DispatchRepository dispatch;
    private final SlaMapper sla;
    private final CompletionInventoryService inventory;
    private static final String PENDING_REVIEW = "PENDING_REVIEW";
    private static final Duration REVIEW_WINDOW = Duration.ofHours(72);
    private static final Set<String> STATES = Set.of("PENDING", "ASSIGNED", "PROCESSING", "IN_PROGRESS",
            "PENDING_CONFIRM", "COMPLETED", "CANCELLED", "REJECTED", "NEEDS_DISPATCH", "PENDING_APPROVAL");

    /** 参数错误。 */
    private BizException invalid() {
        return new BizException(BizCode.VALIDATION, "INVALID_QUERY", "请检查查询条件");
    }

    /** 授权失败。 */
    private BizException denied() {
        return new BizException(BizCode.FORBIDDEN, "TICKET_DENIED", "无权查看此工单");
    }

    /** 用户端只允许本人范围。 */
    public Scope scope(CurrentUser user, String scope) {
        if (scope != null && !"mine".equals(scope)) {
            throw invalid();
        }
        var roles = user.roles();
        if (scope != null && !roles.contains("REPORTER")) {
            throw denied();
        }
        boolean admin = scope == null && roles.contains("ADMIN");
        boolean reporter = roles.contains("REPORTER");
        boolean worker = scope == null && roles.contains("WORKER");
        boolean production = production();
        Instant reviewCutoff = production && reporter && !admin && !worker
                ? clock.instant().minus(REVIEW_WINDOW).truncatedTo(ChronoUnit.MILLIS) : null;
        return new Scope(user.id(), admin, reporter, worker, production, reviewCutoff);
    }

    /** 维修工作台仅有本人维修范围，且正常环境才提供正式险情及完成信息。 */
    public Scope workerScope(CurrentUser user) {
        return new Scope(user.id(), false, false, true, production(), null);
    }

    private boolean production() {
        return environment.acceptsProfiles(Profiles.of("!emergency-simulation"));
    }

    /** 校验正整数主键。 */
    private long positive(String raw) {
        try {
            long value = Long.parseLong(raw);
            if (value > 0) {
                return value;
            }
        } catch (NumberFormatException ex) {
            throw invalid();
        }
        throw invalid();
    }

    /** 校验筛选条件并读取同一快照。 */
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public Map<String, Object> list(Scope s, Map<String, String> query) {
        try {
            int page = Integer.parseInt(query.getOrDefault("page", "1"));
            int size = Integer.parseInt(query.getOrDefault("size", "10"));
            String status = query.get("status");
            String bucket = query.get("bucket");
            Long category = query.containsKey("categoryId") ? positive(query.get("categoryId")) : null;
            Instant from = query.containsKey("from") ? Instant.parse(query.get("from")) : null;
            Instant to = query.containsKey("to") ? Instant.parse(query.get("to")) : null;
            if (page < 1 || size < 1 || size > 50 || (status != null && !STATES.contains(status)
                    && !(PENDING_REVIEW.equals(status) && s.reviewCutoff() != null))
                    || (bucket != null && (!Set.of("active", "history").contains(bucket) || s.admin() || s.reporter() && s.worker()))
                    || (from != null && to != null && !from.isBefore(to))) {
                throw invalid();
            }
            var f = new Filter(page, size, (page - 1L) * size, status, category, from, to, bucket);
            return Map.of("result", new PageResult<>(mapper.rows(s, f), mapper.count(s, f), page, size),
                    "categories", mapper.options(s, f));
        } catch (NumberFormatException | DateTimeParseException ex) {
            throw invalid();
        }
    }

    /** 管理目录拒绝借用其他身份访问全量工单。 */
    private Scope managementScope(CurrentUser user) {
        if (user == null || !user.hasRole("ADMIN") || !dispatch.hasActiveRole(user.id(), "ADMIN")) {
            throw denied();
        }
        return new Scope(user.id(), true, false, false, production(), null);
    }

    /** 全量目录参数独立校验，所有筛选在同一快照、分页前完成。 */
    public Map<String, Object> managementList(CurrentUser user, Map<String, String> query) {
        var scope = managementScope(user);
        try {
            int page = Integer.parseInt(query.getOrDefault("page", "1"));
            int size = Integer.parseInt(query.getOrDefault("size", "10"));
            String status = query.get("status");
            String bucket = query.get("bucket");
            String exception = query.get("exception");
            String keyword = query.getOrDefault("keyword", "").strip();
            Long category = query.containsKey("categoryId") ? positive(query.get("categoryId")) : null;
            if (page < 1 || size < 1 || size > 50 || keyword.length() > 100
                    || (status != null && !STATES.contains(status))
                    || (bucket != null && !Set.of("active", "history").contains(bucket))
                    || (exception != null && !Set.of("all", "rework", "overdue", "overdue_all").contains(exception))) {
                throw invalid();
            }
            String metric = query.get("metric");
            if (metric != null && !Set.of("pending", "processing", "confirming", "overdue").contains(metric)) {
                throw invalid();
            }
            // 管理目录的“待派单”与工作台同口径，包含旧待处理状态；不改变其他端查询。
            if ("NEEDS_DISPATCH".equals(status) && metric == null) {
                metric = "pending";
                status = null;
            }
            ZoneId campus = ZoneId.of("Asia/Shanghai");
            Instant from = query.containsKey("from") ? LocalDate.parse(query.get("from")).atStartOfDay(campus).toInstant() : null;
            Instant to = query.containsKey("to") ? LocalDate.parse(query.get("to")).plusDays(1).atStartOfDay(campus).toInstant() : null;
            if (from != null && to != null && !from.isBefore(to)) {
                throw invalid();
            }
            Long worker = query.containsKey("workerId") ? positive(query.get("workerId")) : null;
            var paging = new Filter(page, size, (page - 1L) * size, status, category, from, to, bucket);
            var filter = new ManagementFilter(paging, literalPattern(keyword), exception,
                    clock.instant().truncatedTo(ChronoUnit.MILLIS), metric, query.get("buildingCode"), worker,
                    query.get("categoryName"));
            return Map.of("result", new PageResult<>(mapper.managementRows(scope, filter, paging),
                    mapper.managementCount(scope, filter, paging), page, size),
                    "categories", mapper.options(scope, paging));
        } catch (NumberFormatException | java.time.DateTimeException ex) {
            throw invalid();
        }
    }

    /** 搜索词按字面匹配，用户提供的百分号和下划线不是通配符。 */
    private String literalPattern(String keyword) {
        return keyword.isEmpty() ? null : "%" + keyword.toLowerCase(Locale.ROOT)
                .replace("!", "!!").replace("%", "!%").replace("_", "!_") + "%";
    }

    /** 详情和真实材料以同一工单关联，不读取聊天记录。 */
    public ManagementDetail managementDetail(CurrentUser user, String raw) {
        var scope = managementScope(user);
        long id = positive(raw);
        var row = mapper.detail(scope, id);
        if (row == null) {
            throw new BizException(BizCode.NOT_FOUND, "TICKET_MISSING", "工单不存在");
        }
        var now = clock.instant().truncatedTo(ChronoUnit.MILLIS);
        var flags = mapper.managementRow(scope, new ManagementFilter(null, null, null, now, null, null, null, null), id);
        var detail = new Detail(row, mapper.reporterName(scope, id), mapper.photographs(scope, id), false, false);
        var timeline = timeline(scope,id);
        return new ManagementDetail(detail, timeline, flags.rework(), flags.overdue(),
                "PENDING".equals(row.status()) && dispatch.queueOne(id).isPresent(),
                scope.production() && row.assigneeName() != null && Set.of("ASSIGNED", "PROCESSING").contains(row.status()),
                sla.summary(id));
    }

    /** 通知仅按维修身份读取单个目标；不存在与已失权使用相同的不可区分反馈。 */
    public Object readWorkerTarget(CurrentUser user, String raw) {
        long id = positive(raw);
        var scope = workerScope(user);
        return detail(scope, id, readWorkerRow(scope, id), !user.hasRole("ADMIN"));
    }

    /** 维修工流转记录采用完全相同的工作台范围及失权状态。 */
    public Object readWorkerTimeline(CurrentUser user, String raw) {
        long id = positive(raw);
        var scope = workerScope(user);
        readWorkerRow(scope, id);
        return timeline(scope,id);
    }

    /** 工单不存在与维修范围外不可区分。 */
    private Row readWorkerRow(Scope scope, long id) {
        var row = mapper.detail(scope, id);
        if (row == null) {
            throw new BizException(BizCode.NOT_FOUND, "TASK_TARGET_MISSING", "该任务不存在或无法查看");
        }
        return row;
    }

    /** 扩展真实报修信息并只提供本人当前有资格的会话能力；不在列表暴露正文。 */
    private Detail detail(Scope scope, long id, Row row, boolean chatAllowed) {
        var participants = chats.participants(id);
        boolean available = chatAllowed && !scope.admin() && participants.stream()
                .anyMatch(me -> me.id() == scope.uid()
                    && ("REPORTER".equals(me.role()) ? scope.reporter() : scope.worker())
                    && (participants.stream().anyMatch(other -> other.id() != me.id() && !other.role().equals(me.role()))
                        || chats.latest(id) > 0));
        return new Detail(row, mapper.reporterName(scope, id), mapper.photographs(scope, id), available, scope.production());
    }

    /** 已有工单权限过滤后，批量加载本工单真实完工日志所对应的用料快照。 */
    private List<Event> timeline(Scope scope,long id) {
        var rows = mapper.timeline(scope,id);
        var completed = rows.stream().filter(log -> "REPAIR_COMPLETED".equals(log.action()))
                .map(EventData::id).toList();
        Map<Long,List<MaterialView>> materials = !scope.production() || completed.isEmpty()
                ? Map.of() : inventory.materialsByLogIds(completed);
        return rows.stream().map(row -> event(scope,id,row,materials)).toList();
    }

    /** 同一轮完成资料只对当前真实权限提供，历史轮独立，未提供的旧日志不伪造证据。 */
    private Event event(Scope scope,long ticket,EventData row,Map<Long,List<MaterialView>> materials) {
        RepairEvidence evidence = null;
        List<MaterialView> used = List.of();
        if (("REPAIR_COMPLETED".equals(row.action()) || "TICKET_REWORK_REQUESTED".equals(row.action())
                || "TASK_COLLABORATION_PHOTO".equals(row.action()))
                && files.canReadRepair(ticket,row.id(),scope.uid(),
                scope.reporter(),scope.worker(),scope.admin()) == 1) {
            var photos = mapper.repairPhotographs(scope,ticket,row.id());
            if ("REPAIR_COMPLETED".equals(row.action())) {
                used = materials.getOrDefault(row.id(),List.of());
            }
            if (row.repairNote() != null || !photos.isEmpty()) {
                evidence = new RepairEvidence(row.repairNote(),photos);
            }
        }
        return new Event(row.action(),row.fromStatus(),row.toStatus(),row.createdAt(),row.actorName(),row.remark(),evidence,used);
    }

    /** 每个入口都重新校验归属。 */
    public Object read(Scope s, String raw, boolean timeline) {
        long id = positive(raw);
        var row = mapper.detail(s, id);
        if (row == null) {
            if (mapper.exists(id)) {
                throw denied();
            }
            throw new BizException(BizCode.NOT_FOUND, "TICKET_MISSING", "工单不存在");
        }
        if (timeline) {
            return timeline(s,id);
        }
        return s.reporter() && !s.worker() && !s.admin() ? detail(s, id, row, true) : row;
    }
}
