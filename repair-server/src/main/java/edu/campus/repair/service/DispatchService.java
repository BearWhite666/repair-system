package edu.campus.repair.service;

import edu.campus.repair.common.dto.TaskRequestModels.LoadConfirmation;
import edu.campus.repair.common.error.BizException;
import edu.campus.repair.common.response.BizCode;
import edu.campus.repair.util.TraceIdUtil;
import java.math.RoundingMode;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/** Assigns a pending ticket and persists the dispatch, public history and notification intent atomically. */
@Service
@RequiredArgsConstructor
public class DispatchService {
    private static final String NO_CANDIDATE = "NO_CANDIDATE";
    private static final String UPDATE_JOB = "UPDATE dispatch_job SET state=:state, reason=:reason WHERE ticket_id=:id";
    private static final Set<String> REASONS = Set.of("WAITING", NO_CANDIDATE, "FAILED");
    private final JdbcClient db;
    private final DispatchRepository repository;
    private final Clock clock;

    /** Persisted with the original ticket; only committed records become visible to the processor. */
    public void enqueue(long ticketId, Instant createdAt) {
        enqueue(ticketId, createdAt, false);
    }

    /** 险情新单在同一建单事务内初始冻结，普通单仍进入 READY。 */
    void enqueue(long ticketId, Instant createdAt, boolean held) {
        db.sql("INSERT INTO dispatch_job(ticket_id,state,available_at) VALUES (:id,:state,:now)")
                .param("id", ticketId).param("state", held ? "HOLD" : "READY")
                .param("now", new Timestamp(createdAt.toEpochMilli())).update();
    }

    /** Show explainable candidates to the administrator. */
    public Map<String, Object> candidates(long id) {
        var ticket = order(id, false);
        ensurePending(ticket, ticket.version());
        if (repository.held(id)) {
            throw conflict();
        }
        Long returned = repository.returnedBy(ticket.id());
        var list = new java.util.ArrayList<Map<String, Object>>();
        var manual = new java.util.ArrayList<Map<String, Object>>();
        for (var rank : ranked(ticket, false)) {
            boolean previous = java.util.Objects.equals(rank.worker().id(), returned);
            if (previous || rank.worker().full()) {
                var item = new java.util.LinkedHashMap<>(dto(rank));
                item.put("manualOnly", true);
                item.put("returned", previous);
                manual.add(item);
            } else {
                list.add(dto(rank));
            }
        }
        boolean automaticAvailable = !list.isEmpty();
        list.addAll(manual);
        return Map.of("version", ticket.version(), "items", list,
                "reason", automaticAvailable ? "CANDIDATES_AVAILABLE" : NO_CANDIDATE);
    }

    /** Recent successful assignments, including the original decision explanation. */
    public List<Map<String, Object>> history() {
        return db.sql("""
                SELECT t.id,t.ticket_no,t.title,p.display_name,d.mode,d.score,d.reason,d.created_at,d.rule_version
                FROM dispatch_record d JOIN ticket t ON t.id=d.ticket_id
                JOIN user_profile p ON p.user_id=d.worker_id
                ORDER BY d.created_at DESC,d.ticket_id DESC,d.ticket_version DESC LIMIT 30
                """).query((rs, row) -> {
                    Map<String, Object> item = new java.util.LinkedHashMap<>(Map.of("ticketId", rs.getString(1),
                            "ticketNo", rs.getString(2), "title", rs.getString(3) == null ? "未命名工单" : rs.getString(3),
                            "workerName", rs.getString(4), "mode", rs.getString(5),
                            "score", rs.getBigDecimal(6).setScale(1, RoundingMode.HALF_UP),
                            "reason", rs.getString(7), "createdAt", rs.getTimestamp(8).toInstant()));
                    if ("sla-v1".equals(rs.getString(9))) {
                        item.put("source", "SLA_REASSIGNMENT");
                    }
                    return item;
                }).list();
    }

    /** Query pending tickets without changing their assignment state. */
    public Map<String, Object> queue(String reason, Long category, int page, int size) {
        require(page >= 1 && page <= 100000 && size >= 1 && size <= 50, "PAGE_INVALID", "分页参数无效");
        require(reason == null || REASONS.contains(reason), "REASON_INVALID", "筛选条件无效");
        return Map.of("items", repository.queue(reason, category, (page - 1) * size, size),
                "page", page, "size", size, "total", repository.queueCount(reason, category));
    }

    /** 读取仍在待调度列表内的确切目标，失效等同于不存在。 */
    public Map<String, Object> queueOne(long ticketId) {
        return repository.queueOne(ticketId).orElseThrow(() ->
                new BizException(BizCode.NOT_FOUND, "DISPATCH_TARGET_MISSING", "该工单已不在待派单队列"));
    }

    /** 管理员点名时允许确认超限，重试自动派单仍严格限额。 */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public Map<String, Object> manual(long id, int version, Long workerId, long administrator,
            LoadConfirmation confirmedLoad) {
        var ticket = order(id, true);
        ensurePending(ticket, version);
        if (repository.held(id)) {
            throw conflict();
        }
        return assign(ticket, workerId, administrator, confirmedLoad);
    }

    /** A replay or stale batch entry is skipped under the same lock as manual dispatch. */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void automatic(long id) {
        var ticket = order(id, true);
        if (!"PENDING".equals(ticket.status()) || !repository.unassigned(id)) {
            finishJob(id, "DONE", null);
            return;
        }
        if (repository.held(id) || db.sql("""
                SELECT COUNT(*) FROM dispatch_job WHERE ticket_id=:id AND state IN ('READY','WAITING') AND available_at<=:now
                """).param("id", id).param("now", now()).query(Integer.class).single() != 1) {
            return;
        }
        assign(ticket, null, null, null);
    }

    /** 在账号锁内按当前负载复核，不能用先前的确认放行新的超限幅度。 */
    static void verifyLoad(DispatchCandidateScorer.Input worker, LoadConfirmation confirmed) {
        if (worker.full() && (confirmed == null || !Integer.valueOf(worker.load()).equals(confirmed.load())
                || !Integer.valueOf(worker.maxLoad()).equals(confirmed.maxLoad()))) {
            throw new BizException(BizCode.CONFLICT, "LOAD_CONFIRMATION_REQUIRED",
                    "目标维修工已达自动派单上限，请刷新后重新确认在办数量");
        }
    }

    /** 按固定顺序锁定账号并复核最终人选，仅点名时接受负载确认。 */
    private Map<String, Object> assign(DispatchRepository.Order ticket, Long selected, Long administrator,
            LoadConfirmation confirmedLoad) {
        // Lock candidate accounts in stable order across different tickets. Config and duty use the same lock.
        // 自动尝试（包括管理员请求自动推荐）不把刚退回的同一轮工单派回原负责人。
        // 管理员明确选择该维修工仍走原资格校验；下一次真实派单/返工后历史退回不再影响。
        Long returned = selected == null ? repository.returnedBy(ticket.id()) : null;
        var ids = selected == null ? ranked(ticket, true).stream().map(row -> row.worker().id())
                .filter(id -> !java.util.Objects.equals(id, returned)).sorted().toList() : List.of(selected);
        for (long id : ids) {
            repository.lockAccount(id);
        }
        var winner = ranked(ticket, selected == null).stream().filter(row -> ids.contains(row.worker().id())).findFirst();
        if (winner.isEmpty()) {
            require(selected == null, "WORKER_NOT_ELIGIBLE", "该维修工已不符合派单条件，请重新选择");
            finishJob(ticket.id(), "WAITING", NO_CANDIDATE);
            for (long admin : repository.admins()) {
                emit("pending:" + ticket.id(), admin, ticket.id(), "DISPATCH_PENDING");
            }
            return Map.of("status", "PENDING", "reason", NO_CANDIDATE, "version", ticket.version());
        }
        var rank = winner.orElseThrow();
        if (selected != null) {
            verifyLoad(rank.worker(), confirmedLoad);
        }
        long worker = rank.worker().id();
        String detail = "技能匹配；" + (rank.worker().buildingMatch() ? "负责楼栋匹配" : "跨楼栋支援")
                + "；负载 " + rank.worker().load() + "/" + rank.worker().maxLoad()
                + (rank.worker().rating() == null ? "；暂无评分" : "；历史评分 " + rank.worker().rating())
                + rank.worker().overloadDetail();
        if (db.sql("""
                UPDATE ticket SET assignee_id=:worker,status='ASSIGNED',version=version+1
                WHERE id=:id AND version=:version AND status='PENDING' AND assignee_id IS NULL
                """).param("worker", worker).param("id", ticket.id()).param("version", ticket.version()).update() != 1) {
            throw conflict();
        }
        int next = ticket.version() + 1;
        Timestamp time = now();
        db.sql("""
                INSERT INTO dispatch_record(ticket_id,ticket_version,worker_id,mode,actor_id,
                  rule_version,score,reason,created_at,trace_id)
                VALUES (:id,:version,:worker,:mode,:actor,'v1',:score,:reason,:at,:trace)
                """).param("id", ticket.id()).param("version", next).param("worker", worker)
                .param("mode", administrator == null ? "AUTO" : "MANUAL").param("actor", administrator)
                .param("score", rank.total()).param("reason", detail).param("at", time)
                .param("trace", TraceIdUtil.current()).update();
        db.sql("""
                INSERT INTO ticket_log(ticket_id,actor_id,actor_role,action,from_status,to_status,created_at,remark)
                VALUES (:id,:actor,:role,'DISPATCH','PENDING','ASSIGNED',:at,:remark)
                """).param("id", ticket.id()).param("actor", administrator)
                .param("role", administrator == null ? "SYSTEM" : "ADMIN").param("at", time)
                .param("remark", "已分配维修工：" + rank.worker().name()).update();
        if (administrator != null) {
            audit(administrator, "DISPATCH", "TICKET", ticket.id(), "{\"assigneeId\":" + worker + "}");
        }
        emit("assigned:" + ticket.id() + ":" + next, worker, ticket.id(), "DISPATCH_ASSIGNED");
        finishJob(ticket.id(), "DONE", null);
        return Map.of("status", "ASSIGNED", "version", next, "workerId", Long.toString(worker),
                "workerName", rank.worker().name(), "reason", detail);
    }

    void audit(long actor, String action, String resource, long id, String after) {
        db.sql("""
                INSERT INTO audit_log(actor_user_id,action,resource_type,resource_id,result,after_data,trace_id)
                VALUES (:actor,:action,:resource,:id,'SUCCESS',:after,:trace)
                """).param("actor", actor).param("action", action).param("resource", resource).param("id", id)
                .param("after", after).param("trace", TraceIdUtil.current()).update();
    }

    private void finishJob(long id, String state, String reason) {
        if (db.sql(UPDATE_JOB).param("state", state).param("reason", reason).param("id", id).update() == 0
                && db.sql("SELECT COUNT(*) FROM dispatch_job WHERE ticket_id=:id").param("id", id)
                        .query(Integer.class).single() == 0) {
            db.sql("INSERT INTO dispatch_job(ticket_id,state,reason,available_at) VALUES (:id,:state,:reason,:at)")
                    .param("id", id).param("state", state).param("reason", reason).param("at", now()).update();
        }
    }

    private void emit(String key, long receiver, long ticketId, String type) {
        db.sql("""
                INSERT INTO dispatch_event(event_key,receiver_user_id,ticket_id,event_type,state,available_at,created_at)
                SELECT :event,:receiver,:ticket,:type,'READY',:at,:at
                WHERE NOT EXISTS(SELECT 1 FROM dispatch_event WHERE event_key=:event AND receiver_user_id=:receiver)
                """).param("event", key).param("receiver", receiver).param("ticket", ticketId).param("type", type)
                .param("at", new Timestamp(now().getTime())).update();
    }

    private DispatchRepository.Order order(long id, boolean lock) {
        var found = repository.order(id, lock);
        if (found == null) {
            throw new BizException(BizCode.NOT_FOUND, "TICKET_NOT_FOUND", "工单不存在");
        }
        return found;
    }

    /** 自动选人只给未满载人员评分，人工选人将满载人员排在后面。 */
    private List<DispatchCandidateScorer.Ranked> ranked(DispatchRepository.Order order, boolean automatic) {
        return repository.candidates(order, automatic, false).stream().map(DispatchCandidateScorer::score)
                .sorted(automatic ? DispatchCandidateScorer.order() : DispatchCandidateScorer.manualOrder()).toList();
    }

    private static Map<String, Object> dto(DispatchCandidateScorer.Ranked rank) {
        var worker = rank.worker();
        return Map.of("workerId", Long.toString(worker.id()), "name", worker.name(),
                "score", rank.total().setScale(1, RoundingMode.HALF_UP), "load", worker.load(),
                "maxLoad", worker.maxLoad(), "buildingMatch", worker.buildingMatch(),
                "historicalRating", worker.rating() == null ? "" : worker.rating().toPlainString(),
                "capacityPoints", rank.capacityPoints().setScale(1, RoundingMode.HALF_UP),
                "ratingPoints", rank.ratingPoints());
    }

    /** 与数据库 TIMESTAMP(3) 精度一致，避免新入队时间被舍入到扫描截止之后。 */
    Timestamp now() {
        return new Timestamp(clock.instant().toEpochMilli());
    }

    private static void ensurePending(DispatchRepository.Order order, int version) {
        if (!"PENDING".equals(order.status()) || version != order.version()) {
            throw conflict();
        }
    }

    static BizException conflict() {
        return new BizException(BizCode.CONFLICT, "VERSION_CONFLICT", "工单或配置已更新，请刷新后重试");
    }

    static void require(boolean condition, String reason, String message) {
        if (!condition) {
            throw new BizException(BizCode.VALIDATION, reason, message);
        }
    }
}
