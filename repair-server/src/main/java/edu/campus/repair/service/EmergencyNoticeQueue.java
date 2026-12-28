package edu.campus.repair.service;

import edu.campus.repair.mapper.ProductionEmergencyMapper;
import edu.campus.repair.mapper.ProductionEmergencyMapper.Incident;
import java.util.LinkedHashSet;
import java.util.Objects;
import java.sql.Timestamp;
import org.springframework.beans.factory.annotation.Value;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** 使用现有生产 outbox 落箱；本类不直接发送消息或复制事件原文。 */
@Service
@RequiredArgsConstructor
public class EmergencyNoticeQueue implements EmergencyNoticeChannel {
    private final JdbcClient db;
    private final DispatchService dispatch;
    private final DispatchRepository accounts;
    private final ProductionEmergencyMapper incidents;
    private final EmergencyNoticeAccess access;
    private final NotificationFeedService feed;
    @Value("${emergency.production.supplement-notice-seconds:30}")
    private int supplementSeconds;

    /** 正式事件锁保证同一版本和接收人只登记一条通知。 */
    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void enqueue(long caseId, int version, int reminder, long receiver, Kind kind) {
        insert(caseId,version,reminder,receiver,kind,false);
    }

    /** 补报新增内容仍全部保存；同事件同责任人的频繁补报合并站内提醒。 */
    @Transactional(propagation = Propagation.MANDATORY)
    public void supplement(long caseId,int version,int reminder,long receiver) {
        insert(caseId,version,reminder,receiver,Kind.EMERGENCY_SUPPLEMENT,true);
    }

    /** 无人接管时的补报提醒也按管理员接收人合并，不影响周期性正式提醒。 */
    @Transactional(propagation = Propagation.MANDATORY)
    public void supplementAdmins(long caseId,int version,int reminder) {
        for (long admin : accounts.admins()) {
            supplement(caseId,version,reminder,admin);
        }
    }

    private void insert(long caseId,int version,int reminder,long receiver,Kind kind,boolean coalesce) {
        DispatchService.require(caseId > 0 && version >= 0 && reminder >= 0 && receiver > 0 && kind != null,
                "EMERGENCY_NOTICE_INVALID", "险情通知参数无效");
        Incident incident = incidents.get(caseId, true);
        if (incident == null || incident.version() != version) {
            throw DispatchService.conflict();
        }
        var state = incident.state();
        boolean worker = access.workerAudience(incident).contains(receiver);
        boolean admin = "UNCLAIMED".equals(state.dutyState()) && accounts.admins().contains(receiver);
        // 初次无人接管可通知当班双岗和管理员，周期提醒由 remindAdmins 独立限制。
        boolean eligible = switch (kind) {
            case EMERGENCY_UNCLAIMED -> "UNCLAIMED".equals(state.dutyState()) && (admin || worker);
            case EMERGENCY_PRIMARY -> "PRIMARY".equals(state.dutyState())
                    && Objects.equals(state.owner(), receiver) && Objects.equals(state.primary(), receiver) && worker;
            case EMERGENCY_BACKUP -> "BACKUP".equals(state.dutyState())
                    && Objects.equals(state.owner(), receiver) && Objects.equals(state.backup(), receiver) && worker;
            case EMERGENCY_HANDOVER -> "HANDOVER".equals(state.dutyState())
                    && Objects.equals(state.owner(), receiver) && worker;
            case EMERGENCY_SUPPLEMENT -> admin || worker;
        };
        if (!eligible) {
            return;
        }
        if (coalesce && mergeRecentSupplement(caseId,receiver)) {
            return;
        }
        String key = "emergency:" + caseId + ":" + version + ":" + reminder + ":" + kind.name();
        if (db.sql("SELECT COUNT(*) FROM dispatch_event WHERE event_key=:key AND receiver_user_id=:who")
                .param("key", key).param("who", receiver).query(Integer.class).single() == 0) {
            db.sql("""
                    INSERT INTO dispatch_event(event_key,receiver_user_id,ticket_id,event_type,state,
                      available_at,created_at,emergency_case_id)
                    VALUES (:key,:who,:ticket,:kind,'READY',:at,:at,:case)
                    """).param("key", key).param("who", receiver).param("ticket", incident.ticket())
                    .param("kind", kind.name()).param("at", dispatch.now()).param("case", caseId).update();
        }
    }

    // 行锁已在 insert 持有；没有对原始事件、派单或其他告警类型进行限流。
    private boolean mergeRecentSupplement(long caseId,long receiver) {
        var previous = db.sql("""
                SELECT event_key,state,created_at FROM dispatch_event
                WHERE emergency_case_id=:id AND receiver_user_id=:who AND event_type='EMERGENCY_SUPPLEMENT'
                ORDER BY created_at DESC,event_key DESC LIMIT 1 FOR UPDATE
                """).param("id",caseId).param("who",receiver).query((r,i) ->
                new Supplement(r.getString(1),r.getString(2),r.getTimestamp(3))).optional().orElse(null);
        if (previous == null) {
            return false;
        }
        if ("READY".equals(previous.state()) || "CLAIMED".equals(previous.state())
                || "PUBLISHED".equals(previous.state())) {
            return true;
        }
        Timestamp cutoff = Timestamp.from(dispatch.now().toInstant().minusSeconds(Math.max(1,supplementSeconds)));
        if (previous.createdAt().before(cutoff) || "CANCELLED".equals(previous.state())) {
            return false;
        }
        if ("DELIVERED".equals(previous.state())) {
            // 同一 caseId 链接指向最新正文，不复制历史正文；已读重新提示但不另造通知。
            feed.reopenSupplement(receiver, previous.key());
        }
        return true;
    }

    private record Supplement(String key,String state,Timestamp createdAt) { }

    /** 首次无人接管通知当班有效双岗以及管理员；不回填历史事件。 */
    @Transactional(propagation = Propagation.MANDATORY)
    public void notifyFirstUnclaimed(Incident incident) {
        var recipients = new LinkedHashSet<>(access.workerAudience(incident));
        recipients.addAll(accounts.admins());
        for (long receiver : recipients) {
            enqueue(incident.id(),incident.version(),incident.state().reminderNumber(),receiver,Kind.EMERGENCY_UNCLAIMED);
        }
    }

    /** 新现场信息、人工核查状态修订或维修跟进均发送给当前授权受众，支持补报合并。 */
    @Transactional(propagation = Propagation.MANDATORY)
    public void notifyAudience(Incident incident, boolean coalesce) {
        var recipients = new LinkedHashSet<>(access.workerAudience(incident));
        if ("UNCLAIMED".equals(incident.state().dutyState())) {
            recipients.addAll(accounts.admins());
        }
        for (long receiver : recipients) {
            insert(incident.id(),incident.version(),incident.state().reminderNumber(),receiver,
                    Kind.EMERGENCY_SUPPLEMENT,coalesce);
        }
    }

    /** 两岗均不可用时通知启用管理员，但不为其赋予第三责任岗。 */
    @Transactional(propagation = Propagation.MANDATORY)
    public void remindAdmins(long caseId, int version, int reminder) {
        for (long administrator : accounts.admins()) {
            enqueue(caseId, version, reminder, administrator, Kind.EMERGENCY_UNCLAIMED);
        }
    }
}
