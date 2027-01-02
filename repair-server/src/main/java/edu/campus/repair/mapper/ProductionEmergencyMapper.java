package edu.campus.repair.mapper;

import edu.campus.repair.common.dto.EmergencyDutyModels.Roster;
import edu.campus.repair.common.error.BizException;
import edu.campus.repair.common.response.BizCode;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import lombok.Builder;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/** 正式险情数据及事务内状态更新；所有事件操作与历史模拟严格隔离。 */
@Repository
@RequiredArgsConstructor
public class ProductionEmergencyMapper {
    public static final String CLOSED_BY_REPAIR = "CLOSED_BY_REPAIR";
    private static final String ACTIVE_TICKET_STATES = "('PENDING','ASSIGNED','PROCESSING','IN_PROGRESS')";
    private static final String MODE = "workflow_mode='PRODUCTION'";
    private final JdbcTemplate db;

    /** 正式事件的业务阶段、责任、租约及提醒状态，彼此独立。 */
    @Builder(toBuilder = true)
    public record State(String phase, String summary, String dutyState, Long primary, Long backup, Long owner,
                        Long claimant, int level, Timestamp deadline, Long shiftId, Integer shiftVersion,
                        Timestamp shiftStart, int generation, String token, Timestamp lease,
                        Timestamp reminderAt, int reminderNumber) { }

    /** 事件 ID、工单及报告人不随状态迁移改变。 */
    public record Incident(long id, long ticket, long reporter, int version, Timestamp createdAt, State state) { }

    /** 账号级限流与同一事件受理串行化。 */
    public void lockReporter(long user) {
        if (!db.queryForList("SELECT status FROM user_account WHERE id=? FOR UPDATE", String.class, user)
                .contains("ACTIVE") || db.queryForObject("""
                SELECT COUNT(*) FROM user_role ur JOIN `role` r ON r.id=ur.role_id
                WHERE ur.user_id=? AND r.code='REPORTER'
                """, Integer.class, user) == 0) {
            throw new BizException(BizCode.FORBIDDEN, "REPORTER_INVALID", "报修账号不可用");
        }
    }

    /** 无论事件是否结案都能回放；模式冲突由调用者明确拒绝。 */
    public Map<String, Object> replay(long reporter, String key) {
        return db.queryForList("""
                SELECT r.case_id,r.fingerprint,c.ticket_id,c.workflow_mode FROM emergency_report r
                JOIN emergency_case c ON c.id=r.case_id WHERE r.reporter=? AND r.request_key=?
                """, reporter, key).stream().findFirst().orElse(null);
    }

    /** 仅正式未结事件允许合并。 */
    public Incident active(long reporter, String key, Long ticket) {
        var ids = db.queryForList("""
                SELECT id FROM emergency_case WHERE workflow_mode='PRODUCTION'
                AND reporter=? AND (active_key=? OR active_ticket=?) FOR UPDATE
                """, Long.class, reporter, key, ticket);
        if (ids.size() > 1) {
            throw conflict("EVENT_CONFLICT", "事件编号与工单不一致");
        }
        return ids.isEmpty() ? null : get(ids.get(0), true);
    }

    /** 按当前工单查询正式未结事件；维修完成先使用事件锁，再使用工单锁。 */
    public Incident activeForTicket(long ticket, boolean lock) {
        return db.query("SELECT * FROM emergency_case WHERE " + MODE
                + " AND active_ticket=?" + (lock ? " FOR UPDATE" : ""),
                (row, n) -> read(row), ticket).stream().findFirst().orElse(null);
    }

    /** 历史模拟事件占用的唯一键不会被正式流程静默接管或改写。 */
    public boolean legacyConflict(long reporter, String key, Long ticket) {
        return db.queryForObject("""
                SELECT COUNT(*) FROM emergency_case WHERE workflow_mode<>'PRODUCTION'
                AND reporter=? AND (active_key=? OR active_ticket=?)
                """, Integer.class, reporter, key, ticket) > 0;
    }

    /** 仅统计正式新事件，重放和补报不消耗新事件配额。 */
    public int recent(long reporter, Timestamp since) {
        return db.queryForObject("SELECT COUNT(*) FROM emergency_case WHERE " + MODE
                + " AND reporter=? AND created_at>?", Integer.class, reporter, since);
    }

    /** 在与派单共用的工单锁中核验本人未结工单。 */
    public boolean eligibleTicket(long reporter, long ticket) {
        return !db.queryForList("SELECT id FROM ticket WHERE id=? AND reporter_id=? AND status IN "
                + ACTIVE_TICKET_STATES + " FOR UPDATE", ticket, reporter).isEmpty();
    }

    /** 事件已经加锁时，按工单阶段阻止迟到的路由、提醒和人工处置。 */
    public boolean ticketAllowsEmergency(long ticket) {
        return !db.queryForList("SELECT id FROM ticket WHERE id=? AND status IN "
                + ACTIVE_TICKET_STATES, Long.class, ticket).isEmpty();
    }

    /** 同一事件编号只能补报原位置及分类；新地点使用新的事件编号。 */
    public boolean sameLocation(long ticket, edu.campus.repair.common.dto.ReportModels.Form form) {
        String sql = "SELECT COUNT(*) FROM ticket WHERE id=? AND category_id=? AND room=? AND ";
        if (form.buildingCode() != null) {
            return db.queryForObject(sql + "building_code=?",Integer.class,ticket,form.categoryId(),form.room(),
                    form.buildingCode()) == 1;
        }
        return db.queryForObject(sql + "building=?",Integer.class,ticket,form.categoryId(),form.room(),
                form.building()) == 1;
    }

    /** 登记正式事件，所有值班 ID 初始可空，绝不填充监督岗。 */
    public Incident create(long reporter, long ticket, String activeKey, Timestamp now, Timestamp due) {
        db.update("""
                INSERT INTO emergency_case(ticket_id,reporter,active_key,active_ticket,phase,summary,workflow_mode,
                    duty_state,created_at,deadline)
                VALUES (?,?,?,?,'ROUTING','','PRODUCTION','ROUTING',?,?)
                """, ticket, reporter, activeKey, ticket, now, due);
        return active(reporter, activeKey, ticket);
    }

    /** 保存补报原文与请求指纹；不向外部系统复制。 */
    public void append(long reporter, String key, long id, String fingerprint, String text, Timestamp now) {
        db.update("""
                INSERT INTO emergency_report(reporter,request_key,case_id,fingerprint,description,created_at)
                VALUES (?,?,?,?,?,?)
                """, reporter, key, id, fingerprint, text, now);
    }

    /** 按提交次序建立照片与险情登记记录的关系。 */
    public void attachReportPhoto(long reporter, String key, long attachmentId, int position) {
        db.update("""
                INSERT INTO emergency_report_attachment(reporter,request_key,attachment_id,photo_position)
                VALUES (?,?,?,?)
                """, reporter, key, attachmentId, position);
    }

    /** 只为真实已绑定的图片定位其所属险情。 */
    public Long photoCase(long id, long reporter, long ticket) {
        return db.queryForList("""
                SELECT r.case_id FROM emergency_report_attachment a
                JOIN emergency_report r ON r.reporter=a.reporter AND r.request_key=a.request_key
                JOIN emergency_case c ON c.id=r.case_id
                WHERE a.attachment_id=? AND r.reporter=? AND c.ticket_id=? AND c.workflow_mode='PRODUCTION'
                """, Long.class, id, reporter, ticket).stream().findFirst().orElse(null);
    }

    /** 一个提交轮次的对外视图，不包含客户端幂等键。 */
    public record ReportEntry(String description, Instant createdAt, List<Map<String, String>> photos) { }

    /** 一次查询按提交轮次和照片顺序聚合；无照片的原始记录也保留。 */
    public List<ReportEntry> reportEntries(long incident, long ticket) {
        return db.query("""
                SELECT r.request_key,r.description,r.created_at,f.id,f.original_name
                FROM emergency_report r
                LEFT JOIN emergency_report_attachment a ON a.reporter=r.reporter AND a.request_key=r.request_key
                LEFT JOIN file_attachment f ON f.id=a.attachment_id AND f.owner_id=r.reporter
                   AND f.ticket_id=? AND f.stage='EMERGENCY' AND f.state='BOUND' AND f.expires_at IS NULL
                WHERE r.case_id=? ORDER BY r.created_at,r.request_key,a.photo_position
                """, rows -> {
                    Map<String, ReportEntry> entries = new LinkedHashMap<>();
                    while (rows.next()) {
                        String key = rows.getString("request_key");
                        ReportEntry entry = entries.get(key);
                        if (entry == null) {
                            entry = new ReportEntry(rows.getString("description"),
                                    rows.getTimestamp("created_at").toInstant(), new ArrayList<>());
                            entries.put(key, entry);
                        }
                        String id = rows.getString("id");
                        if (id != null) {
                            entry.photos().add(Map.of("id", id, "name", rows.getString("original_name"),
                                    "url", "/api/files/" + id));
                        }
                    }
                    return List.copyOf(entries.values());
                }, ticket, incident);
    }

    /** 判断是否已有完全相同原文；不同危险描述仍记录并触发新代际。 */
    public boolean seenText(long id, String text) {
        return db.queryForList("SELECT description FROM emergency_report WHERE case_id=?",String.class,id)
                .stream().anyMatch(text::equals);
    }

    /** 获取单个正式事件，写入必须持有行锁。 */
    public Incident get(long id, boolean lock) {
        return db.query("SELECT * FROM emergency_case WHERE " + MODE + " AND id=?" + (lock ? " FOR UPDATE" : ""),
                (r,i) -> read(r), id).stream().findFirst().orElse(null);
    }

    /** 状态、版本、终态唯一键释放及审计必须在同一事务。 */
    public Incident update(Incident incident, State next, Long actor, String action, String reason, Timestamp now) {
        boolean closed = "NORMAL".equals(next.phase()) || "RESOLVED".equals(next.phase())
                || CLOSED_BY_REPAIR.equals(next.phase());
        if (db.update("""
                UPDATE emergency_case SET phase=?,summary=?,duty_state=?,primary_id=?,backup_id=?,owner_id=?,
                    claimed_by=?,escalation=?,deadline=?,shift_id=?,shift_version=?,shift_start=?,
                    routing_generation=?,route_claim_token=?,route_lease_until=?,reminder_at=?,reminder_number=?,
                    version=version+1,supervisor=NULL,active_key=CASE WHEN ? THEN NULL ELSE active_key END,
                    active_ticket=CASE WHEN ? THEN NULL ELSE active_ticket END
                WHERE workflow_mode='PRODUCTION' AND id=? AND version=?
                """, next.phase(),next.summary(),next.dutyState(),next.primary(),next.backup(),next.owner(),
                next.claimant(),next.level(),next.deadline(),next.shiftId(),next.shiftVersion(),next.shiftStart(),
                next.generation(),next.token(),next.lease(),next.reminderAt(),next.reminderNumber(),closed,closed,
                incident.id(),incident.version()) != 1) {
            throw conflict("VERSION_CONFLICT", "事件已变化，请刷新后操作");
        }
        log(incident.id(),incident.version() + 1,actor,incident.state().phase(),next.phase(),action,reason,now);
        return new Incident(incident.id(),incident.ticket(),incident.reporter(),incident.version() + 1,
                incident.createdAt(),next);
    }

    /** 保留核查史，不把随工单完工终止的记录写成现场安全确认。 */
    public void closeWithRepair(Incident incident, long worker, Timestamp now) {
        State closed = incident.state().toBuilder().phase(CLOSED_BY_REPAIR).dutyState("CLOSED")
                .owner(null).claimant(null).level(0).deadline(null)
                .reminderAt(null).token(null).lease(null).build();
        update(incident,closed,worker,"CLOSE_WITH_REPAIR","随关联工单维修完成而关闭，未作额外现场核查",now);
        cancelPendingNotices(incident.id());
    }

    /** 领取租约仅改变技术状态，不改变业务版本与通知轮次。 */
    public void lease(Incident incident, String token, Timestamp lease) {
        db.update("""
                UPDATE emergency_case SET route_claim_token=?,route_lease_until=?
                WHERE workflow_mode='PRODUCTION' AND id=? AND routing_generation=? AND phase='ROUTING'
                """, token,lease,incident.id(),incident.state().generation());
    }

    /** 追加审计记录，不将原始报告正文复制到日志。 */
    public void log(long id, int version, Long actor, String before, String after, String action,
                    String reason, Timestamp now) {
        db.update("INSERT INTO emergency_log(case_id,version,actor,previous_phase,phase,action,reason,created_at)"
                + " VALUES(?,?,?,?,?,?,?,?)", id,version,actor,before,after,action,reason,now);
    }

    /** 只改变仍待派且具有既有任务的工单，不补录旧单或撤销已派单。 */
    public boolean queue(long ticket, String state, int priority, Timestamp now) {
        if (db.queryForList("""
                SELECT id FROM ticket WHERE id=? AND status='PENDING' AND assignee_id IS NULL FOR UPDATE
                """, ticket).isEmpty()) {
            return false;
        }
        return db.update("""
                UPDATE dispatch_job SET state=?,hazard_priority=?,available_at=?,attempts=0,reason=NULL
                WHERE ticket_id=?
                """, state,priority,now,ticket) == 1;
    }

    /** 待分流事件，租约到期或硬截止后重新进入消费者候选。 */
    public List<Long> routing(Timestamp now) {
        return db.queryForList("""
                SELECT id FROM emergency_case WHERE workflow_mode='PRODUCTION' AND phase='ROUTING'
                AND (deadline<=? OR route_lease_until IS NULL OR route_lease_until<=?)
                ORDER BY deadline,id LIMIT 50
                """, Long.class,now,now);
    }

    /** 硬截止不依赖模型线程池空位；独立扫描所有已经过期的分流事件。 */
    public List<Long> expiredRouting(Timestamp now,long cursor) {
        return db.queryForList("""
                SELECT id FROM emergency_case WHERE workflow_mode='PRODUCTION' AND phase='ROUTING'
                AND deadline<=? AND id>? ORDER BY id LIMIT 100
                """,Long.class,now,cursor);
    }

    /** 扫描在办责任状态，游标避免早期等待事件阻塞后续事件。 */
    public List<Long> dutyPage(long cursor) {
        return db.queryForList("""
                SELECT id FROM emergency_case WHERE workflow_mode='PRODUCTION' AND phase IN ('ALERT','REVIEW')
                AND id>? ORDER BY id LIMIT 100
                """,Long.class,cursor);
    }

    /** 模型只接收分类名称及经服务端限制的描述，不接收报告人、工单或账号 ID。 */
    public String category(long ticket) {
        return db.queryForObject("SELECT c.name FROM ticket t JOIN category c ON c.id=t.category_id WHERE t.id=?",
                String.class,ticket);
    }

    /** 人工核查读取完整原文及补报。 */
    public List<String> descriptions(long id) {
        return db.queryForList("SELECT description FROM emergency_report WHERE case_id=? ORDER BY created_at,request_key",
                String.class,id);
    }

    /** 管理员或当前责任人专属在办队列；详情仍单独校验动态权限。 */
    public List<Long> list(Long worker, Roster roster, Timestamp now, int offset) {
        String sql = "SELECT e.id FROM emergency_case e WHERE " + MODE + " AND active_ticket IS NOT NULL "
                + "AND EXISTS (SELECT 1 FROM ticket t WHERE t.id=e.ticket_id AND t.status IN "
                + ACTIVE_TICKET_STATES + ") ";
        String byPhase = """
                CASE WHEN phase='ROUTING' THEN 2 WHEN phase='ALERT' AND
                    (SELECT l.action FROM emergency_log l WHERE l.case_id=e.id
                     AND l.version<=e.version AND l.action IN ('CONFIRM','CORRECT','CLEAR')
                     ORDER BY l.version DESC LIMIT 1)='CONFIRM' THEN 1 ELSE 0 END,
                """;
        if (worker == null) {
            return db.queryForList(sql + "ORDER BY " + byPhase
                            + "CASE WHEN duty_state='UNCLAIMED' THEN 0 ELSE 1 END,deadline,id LIMIT 50 OFFSET ?",
                    Long.class,offset);
        }
        // 必须先按实时资格过滤再分页。这里与 EmergencyNoticeAccess.claimableWorkers 的分支一致，
        // 已接管、独占交接及当班双岗是互斥范围；服务层再检查并发换班或接管失权。
        String handoverEligible = """
                EXISTS (SELECT 1 FROM user_account a JOIN user_profile p ON p.user_id=a.id
                    WHERE a.id=e.owner_id AND a.status='ACTIVE'
                    AND EXISTS (SELECT 1 FROM user_role ur JOIN `role` r ON r.id=ur.role_id
                                WHERE ur.user_id=a.id AND r.code='WORKER')
                    AND NOT EXISTS (SELECT 1 FROM user_role ur JOIN `role` r ON r.id=ur.role_id
                                    WHERE ur.user_id=a.id AND r.code='ADMIN'))
                """;
        StringBuilder scope = new StringBuilder("""
                AND e.phase IN ('REVIEW','ALERT') AND (
                    (e.duty_state='CLAIMED' AND e.claimed_by=?)
                    OR (e.claimed_by IS NULL AND e.duty_state='HANDOVER' AND e.owner_id=? AND e.deadline>?)
                """);
        List<Object> args = new ArrayList<>();
        args.add(worker);
        args.add(worker);
        args.add(now);
        if (roster != null && (java.util.Objects.equals(worker, roster.primaryId())
                || java.util.Objects.equals(worker, roster.backupId()))) {
            scope.append("""
                    OR (e.claimed_by IS NULL AND e.shift_id=? AND e.shift_version=? AND e.shift_start=? AND (
                        e.duty_state IN ('BACKUP','UNCLAIMED') OR (e.duty_state='PRIMARY'
                    """);
            args.add(roster.shiftId());
            args.add(roster.shiftVersion());
            args.add(Timestamp.from(roster.startsAt()));
            if (roster.primaryId() != null && !java.util.Objects.equals(worker, roster.primaryId())) {
                scope.append(" AND (e.owner_id IS NULL OR e.owner_id<>? OR e.deadline IS NULL OR e.deadline<=?)");
                args.add(roster.primaryId());
                args.add(now);
            }
            scope.append(" ) OR (e.duty_state='HANDOVER' AND (e.deadline IS NULL OR e.deadline<=? OR NOT ")
                    .append(handoverEligible).append("))))");
            args.add(now);
        }
        scope.append(") ORDER BY ").append(byPhase).append("deadline,id LIMIT 50 OFFSET ?");
        args.add(offset);
        return db.queryForList(sql + scope, Long.class, args.toArray());
    }

    /** 提供现场和既有派单状态，不返回联系方式。 */
    public Map<String, Object> ticket(long id) {
        return db.queryForMap("""
                SELECT t.ticket_no AS "ticketNo",t.building,t.room,c.name AS category,t.status,t.description,
                    j.state AS "jobState",j.hazard_priority AS priority,t.created_at AS "createdAt",
                    p.display_name AS "assigneeName",
                    (SELECT d.created_at FROM dispatch_record d
                     WHERE d.ticket_id=t.id AND d.worker_id=t.assignee_id AND d.ticket_version<=t.version
                     ORDER BY d.ticket_version DESC LIMIT 1) AS "assignedAt"
                FROM ticket t JOIN category c ON c.id=t.category_id
                LEFT JOIN dispatch_job j ON j.ticket_id=t.id
                LEFT JOIN user_profile p ON p.user_id=t.assignee_id WHERE t.id=?
                """,id);
    }

    /** 公开复用附件读取地址，仅对拥有已有附件读取权限的事件详情返回照片。 */
    public List<Map<String,Object>> photos(long ticket, Long worker) {
        return db.query("""
                SELECT f.id,f.original_name FROM file_attachment f JOIN ticket t ON t.id=f.ticket_id
                WHERE f.ticket_id=? AND f.state='BOUND' AND f.mime IN ('image/jpeg','image/png','image/webp')
                AND (f.stage IS NULL OR f.stage<>'EMERGENCY')
                AND (? IS NULL OR t.assignee_id=? OR f.owner_id=?) ORDER BY f.id
                """,(r,i) -> Map.of("id",r.getString("id"),"url","/api/files/" + r.getString("id"),
                "name",r.getString("original_name")),ticket,worker,worker,worker);
    }

    /** 从最近提交的险情补报提取详情预览。 */
    public String latestDescription(long id) {
        return db.queryForList("""
                SELECT description FROM emergency_report WHERE case_id=?
                ORDER BY created_at DESC,request_key DESC LIMIT 1
                """,String.class,id).stream().findFirst().orElse("");
    }

    /** UI 只展示事件责任人的姓名，不读取联系方式或其他档案。 */
    public String name(Long user) {
        if (user == null) {
            return null;
        }
        return db.queryForList("SELECT display_name FROM user_profile WHERE user_id=?",String.class,user)
                .stream().findFirst().orElse(null);
    }

    /** 判断最近一次人工定性是否为确认险情，纠错后不沿用旧结论。 */
    public boolean confirmed(Incident incident) {
        return db.queryForList("""
                SELECT action FROM emergency_log WHERE case_id=? AND version<=?
                AND action IN ('CONFIRM','CORRECT','CLEAR')
                ORDER BY version DESC LIMIT 1
                """,String.class,incident.id(),incident.version()).contains("CONFIRM");
    }

    /** 最近一次模型生成或补报，区分旧概述和最新现场信息。 */
    public boolean hasNewInformation(Incident incident) {
        return db.queryForList("""
                SELECT action FROM emergency_log WHERE case_id=? AND version<=?
                AND action IN ('CLASSIFY','SUPPLEMENT') ORDER BY version DESC LIMIT 1
                """,String.class,incident.id(),incident.version()).contains("SUPPLEMENT");
    }

    /** 责任变更、补报和人工审核历史。 */
    public List<Map<String, Object>> history(long id) {
        return db.queryForList("""
                SELECT version,action,reason,actor,created_at AS "at" FROM emergency_log
                WHERE case_id=? ORDER BY version DESC
                """,id);
    }

    /** 技术通知失败与落箱状态独立可见，不泄露其他接收人的通知。 */
    public List<Map<String, Object>> receipts(long id, Long worker) {
        String sql = """
                SELECT event_type AS "kind",state,created_at AS "at",attempts FROM dispatch_event
                WHERE emergency_case_id=?
                """;
        if (worker == null) {
            return db.queryForList(sql + " ORDER BY created_at DESC,event_key DESC LIMIT 50",id);
        }
        return db.queryForList(sql + " AND receiver_user_id=? ORDER BY created_at DESC,event_key DESC LIMIT 50",id,worker);
    }

    /** 事件结案后停止尚未落箱的正式通知，已落箱历史不删除。 */
    public void cancelPendingNotices(long id) {
        db.update("""
                UPDATE dispatch_event SET state='CANCELLED',lease_owner=NULL,lease_token=NULL,lease_until=NULL
                WHERE emergency_case_id=? AND state IN ('READY','CLAIMED','PUBLISHED','FAILED')
                """,id);
    }

    /** 同事件、同接收人、同通知类型的后续成功落箱可解除此前投递异常；原失败记录不变。 */
    public boolean notificationFailed(long id) {
        return db.queryForObject("""
                SELECT COUNT(*) FROM dispatch_event failed
                WHERE failed.emergency_case_id=? AND failed.state='FAILED'
                AND NOT EXISTS (
                    SELECT 1 FROM dispatch_event recovered
                    WHERE recovered.emergency_case_id=failed.emergency_case_id
                      AND recovered.receiver_user_id=failed.receiver_user_id
                      AND recovered.event_type=failed.event_type
                      AND recovered.state='DELIVERED'
                      AND recovered.created_at>failed.created_at
                )
                """, Integer.class,id) > 0;
    }

    private Incident read(ResultSet r) throws SQLException {
        var state = State.builder().phase(r.getString("phase")).summary(r.getString("summary"))
                .dutyState(r.getString("duty_state")).primary(r.getObject("primary_id",Long.class))
                .backup(r.getObject("backup_id",Long.class)).owner(r.getObject("owner_id",Long.class))
                .claimant(r.getObject("claimed_by",Long.class)).level(r.getInt("escalation"))
                .deadline(r.getTimestamp("deadline")).shiftId(r.getObject("shift_id",Long.class))
                .shiftVersion(r.getObject("shift_version",Integer.class)).shiftStart(r.getTimestamp("shift_start"))
                .generation(r.getInt("routing_generation")).token(r.getString("route_claim_token"))
                .lease(r.getTimestamp("route_lease_until")).reminderAt(r.getTimestamp("reminder_at"))
                .reminderNumber(r.getInt("reminder_number")).build();
        return new Incident(r.getLong("id"),r.getLong("ticket_id"),r.getLong("reporter"),r.getInt("version"),
                r.getTimestamp("created_at"),state);
    }

    private static BizException conflict(String reason,String message) {
        return new BizException(BizCode.CONFLICT,reason,message);
    }
}
