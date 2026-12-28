package edu.campus.repair.service;

import edu.campus.repair.mapper.EmergencyDutyMapper;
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
    private final EmergencyDutyMapper duty;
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
        var incident = db.sql("""
                SELECT ticket_id,version,duty_state,owner_id,primary_id,backup_id FROM emergency_case
                WHERE id=:id AND workflow_mode='PRODUCTION' FOR UPDATE
                """).param("id", caseId).query((r, i) -> new NoticeCase(r.getLong(1), r.getInt(2), r.getString(3),
                        r.getObject(4, Long.class), r.getObject(5, Long.class), r.getObject(6, Long.class)))
                .optional().orElseThrow(DispatchService::conflict);
        if (incident.version() != version) {
            throw DispatchService.conflict();
        }
        // 管理员仅收无人接管提醒；工人仅收本人当前事件责任通知。
        boolean eligible = switch (kind) {
            case EMERGENCY_UNCLAIMED -> "UNCLAIMED".equals(incident.state()) && accounts.admins().contains(receiver);
            case EMERGENCY_PRIMARY -> "PRIMARY".equals(incident.state())
                    && Objects.equals(incident.owner(), receiver) && Objects.equals(incident.primary(), receiver)
                    && duty.eligible(receiver);
            case EMERGENCY_BACKUP -> "BACKUP".equals(incident.state())
                    && Objects.equals(incident.owner(), receiver) && Objects.equals(incident.backup(), receiver)
                    && duty.eligible(receiver);
            case EMERGENCY_HANDOVER -> Objects.equals(incident.owner(), receiver) && duty.eligible(receiver);
            case EMERGENCY_SUPPLEMENT -> ("UNCLAIMED".equals(incident.state()) && accounts.admins().contains(receiver))
                    || (Objects.equals(incident.owner(), receiver) && duty.eligible(receiver));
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

    private record NoticeCase(long ticket, int version, String state, Long owner, Long primary, Long backup) { }

    /** 两岗均不可用时通知启用管理员，但不为其赋予第三责任岗。 */
    @Transactional(propagation = Propagation.MANDATORY)
    public void remindAdmins(long caseId, int version, int reminder) {
        for (long administrator : accounts.admins()) {
            enqueue(caseId, version, reminder, administrator, Kind.EMERGENCY_UNCLAIMED);
        }
    }
}
