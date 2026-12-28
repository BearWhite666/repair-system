package edu.campus.repair.service;

import edu.campus.repair.common.dto.CurrentUser;
import edu.campus.repair.common.dto.TicketQueryModels.Filter;
import edu.campus.repair.common.dto.TicketQueryModels.Detail;
import edu.campus.repair.common.dto.TicketQueryModels.Event;
import edu.campus.repair.common.dto.TicketQueryModels.EventData;
import edu.campus.repair.common.dto.TicketQueryModels.RepairEvidence;
import edu.campus.repair.common.dto.TicketQueryModels.Row;
import edu.campus.repair.common.dto.TicketQueryModels.Scope;
import edu.campus.repair.common.error.BizException;
import edu.campus.repair.common.response.BizCode;
import edu.campus.repair.common.response.PageResult;
import edu.campus.repair.mapper.TicketQueryMapper;
import edu.campus.repair.mapper.TicketChatMapper;
import edu.campus.repair.mapper.FileAttachmentMapper;
import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.Map;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;
import org.springframework.stereotype.Service;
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
        return new Scope(user.id(), scope == null && roles.contains("ADMIN"), roles.contains("REPORTER"),
                scope == null && roles.contains("WORKER"), production());
    }

    /** 维修工作台仅有本人维修范围，且正常环境才提供正式险情及完成信息。 */
    public Scope workerScope(CurrentUser user) {
        return new Scope(user.id(), false, false, true, production());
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
    public Map<String, Object> list(Scope s, Map<String, String> query) {
        try {
            int page = Integer.parseInt(query.getOrDefault("page", "1"));
            int size = Integer.parseInt(query.getOrDefault("size", "10"));
            String status = query.get("status");
            String bucket = query.get("bucket");
            Long category = query.containsKey("categoryId") ? positive(query.get("categoryId")) : null;
            Instant from = query.containsKey("from") ? Instant.parse(query.get("from")) : null;
            Instant to = query.containsKey("to") ? Instant.parse(query.get("to")) : null;
            if (page < 1 || size < 1 || size > 50 || (status != null && !STATES.contains(status))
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
        return mapper.timeline(scope,id).stream().map(row -> event(scope,id,row)).toList();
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

    /** 同一轮完成资料只对当前真实权限提供，历史轮独立，未提供的旧日志不伪造证据。 */
    private Event event(Scope scope,long ticket,EventData row) {
        RepairEvidence evidence = null;
        if (("REPAIR_COMPLETED".equals(row.action()) || "TICKET_REWORK_REQUESTED".equals(row.action()))
                && files.canReadRepair(ticket,row.id(),scope.uid(),
                scope.reporter(),scope.worker(),scope.admin()) == 1) {
            var photos = mapper.repairPhotographs(scope,ticket,row.id());
            if (row.repairNote() != null || !photos.isEmpty()) {
                evidence = new RepairEvidence(row.repairNote(),photos);
            }
        }
        return new Event(row.action(),row.fromStatus(),row.toStatus(),row.createdAt(),row.actorName(),row.remark(),evidence);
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
            return mapper.timeline(s,id).stream().map(log -> event(s,id,log)).toList();
        }
        return s.reporter() && !s.worker() && !s.admin() ? detail(s, id, row, true) : row;
    }
}
