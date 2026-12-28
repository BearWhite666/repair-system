package edu.campus.repair.mapper;

import edu.campus.repair.common.dto.ChatModels.Message;
import edu.campus.repair.common.dto.ChatModels.Photograph;
import edu.campus.repair.common.dto.ChatModels.UnreadItem;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.util.List;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.stereotype.Repository;

/** 工单内聊天的最小持久访问；修改前由服务锁定工单并确认当前参与角色。 */
@Repository
@RequiredArgsConstructor
public class TicketChatMapper {
    private static final String PROJECTION = """
            SELECT m.id,m.sender_id,m.sender_role,m.body,m.attachment_id,m.created_at,
                   p.display_name,f.original_name,f.mime
            FROM ticket_chat_message m LEFT JOIN user_profile p ON p.user_id=m.sender_id
            LEFT JOIN file_attachment f ON f.id=m.attachment_id
            """;
    private static final String ROLE = """
            CASE WHEN a.id=t.reporter_id AND EXISTS (SELECT 1 FROM user_role z JOIN role r ON r.id=z.role_id
                   WHERE z.user_id=a.id AND r.code='REPORTER') THEN 'REPORTER'
                 WHEN (a.id=t.assignee_id OR EXISTS(SELECT 1 FROM ticket_collaborator c WHERE c.ticket_id=t.id AND c.worker_id=a.id))
                   AND EXISTS(SELECT 1 FROM user_role z JOIN role r ON r.id=z.role_id
                       WHERE z.user_id=a.id AND r.code='WORKER') THEN 'WORKER'
            END
            """;
    private static final String ACTIVE_NON_ADMIN = """
            a.status='ACTIVE' AND NOT EXISTS(SELECT 1 FROM user_role ar JOIN role rr ON rr.id=ar.role_id
                WHERE ar.user_id=a.id AND rr.code='ADMIN')
            """;
    private final JdbcClient jdbc;

    /** 当前责任关系和业务状态。 */
    public record Ticket(long id, long reporter, Long assignee, String status) { }

    /** 当前拥有真实会话角色的人员。 */
    public record Participant(long id, String role) { }

    /** 授权对象行，写事务使用当前锁定读；只读事务保持快照。 */
    public Optional<Ticket> ticket(long id, boolean lock) {
        return jdbc.sql("SELECT id,reporter_id,assignee_id,status FROM ticket WHERE id=:id" + (lock ? " FOR UPDATE" : ""))
                .param("id", id).query((r, n) -> new Ticket(r.getLong(1), r.getLong(2),
                        r.getObject(3, Long.class), r.getString(4))).optional();
    }

    /** 只承认当前启用的本人报修人及负责或已生效协办的维修工，管理员不通配聊天。 */
    public List<Participant> participants(long ticket) {
        return jdbc.sql("SELECT id,role_code FROM (SELECT a.id," + ROLE + """
                AS role_code FROM ticket t JOIN user_account a ON (a.id=t.reporter_id OR a.id=t.assignee_id OR EXISTS (
                    SELECT 1 FROM ticket_collaborator c WHERE c.ticket_id=t.id AND c.worker_id=a.id))
                WHERE t.id=:ticket AND
                """ + ACTIVE_NON_ADMIN + ") participants WHERE role_code IS NOT NULL ORDER BY id")
                .param("ticket", ticket).query((r,n) -> new Participant(r.getLong(1), r.getString(2))).list();
    }

    /** 同一发送人的重放必须使用原消息记录，不重复落箱。 */
    public Optional<Message> byRequest(long ticket, long sender, String request) {
        return jdbc.sql(PROJECTION + " WHERE m.ticket_id=:ticket AND m.sender_id=:sender AND m.client_message_id=:request")
                .param("ticket", ticket).param("sender", sender).param("request", request).query(TicketChatMapper::message).optional();
    }

    /** 读取当前工单单条消息或验证游标归属。 */
    public Optional<Message> byId(long ticket, long id) {
        return jdbc.sql(PROJECTION + " WHERE m.ticket_id=:ticket AND m.id=:id")
                .param("ticket", ticket).param("id", id).query(TicketChatMapper::message).optional();
    }

    /** 在工单锁内顺序写入消息，使用数据库生成的全局消息编号。 */
    public long insert(long ticket, long sender, String role, String key, String body, Long attachment, Timestamp now) {
        var holder = new GeneratedKeyHolder();
        jdbc.sql("""
                INSERT INTO ticket_chat_message(ticket_id,sender_id,sender_role,client_message_id,body,attachment_id,created_at)
                VALUES (:ticket,:sender,:role,:key,:body,:attachment,:now)
                """).param("ticket", ticket).param("sender", sender).param("role", role).param("key", key)
                .param("body", body).param("attachment", attachment).param("now", now).update(holder, "id");
        return holder.getKey().longValue();
    }

    /** 最近页或向前、向后有序补拉。 */
    public List<Message> page(long ticket, Long before, Long after, int limit) {
        var query = jdbc.sql(PROJECTION + " WHERE m.ticket_id=:ticket"
                + (before == null ? "" : " AND m.id<:before") + (after == null ? "" : " AND m.id>:after")
                + " ORDER BY m.id " + (after == null ? "DESC" : "ASC") + " LIMIT :limit").param("ticket", ticket).param("limit", limit);
        if (before != null) {
            query.param("before", before);
        }
        if (after != null) {
            query.param("after", after);
        }
        return query.query(TicketChatMapper::message).list();
    }

    /** 本工单当前最新可信编号。 */
    public long latest(long ticket) {
        return jdbc.sql("SELECT COALESCE(MAX(id),0) FROM ticket_chat_message WHERE ticket_id=:ticket")
                .param("ticket", ticket).query(Long.class).single();
    }

    /** 判断当前页左右是否仍有历史，避免客户端猜测分页边界。 */
    public boolean hasOlder(long ticket, long first) {
        return jdbc.sql("SELECT COUNT(*) FROM ticket_chat_message WHERE ticket_id=:ticket AND id<:first")
                .param("ticket", ticket).param("first", first).query(Long.class).single() > 0;
    }

    /** 初次进会话定位该用户的最早未读对端记录。 */
    public Long firstUnread(long ticket, long user, long through) {
        return jdbc.sql("SELECT MIN(id) FROM ticket_chat_message WHERE ticket_id=:ticket AND sender_id<>:user AND id>:through")
                .param("ticket", ticket).param("user", user).param("through", through).query(Long.class).optional().orElse(null);
    }

    /** 仅本人会话已读水位，默认未读。 */
    public long readThrough(long ticket, long user) {
        return jdbc.sql("SELECT last_read_id FROM ticket_chat_read WHERE ticket_id=:ticket AND user_id=:user")
                .param("ticket", ticket).param("user", user).query(Long.class).optional().orElse(0L);
    }

    /** 工单锁内只允许本人水位单调前进。 */
    public void read(long ticket, long user, long through) {
        jdbc.sql("""
                INSERT INTO ticket_chat_read(ticket_id,user_id,last_read_id) VALUES(:ticket,:user,:through)
                ON DUPLICATE KEY UPDATE last_read_id=GREATEST(last_read_id,:through)
                """).param("ticket", ticket).param("user", user).param("through", through).update();
    }

    /** 自己的发送不增加未读数，不隐式清除对端消息。 */
    public int unread(long ticket, long user, long through) {
        return jdbc.sql("SELECT COUNT(*) FROM ticket_chat_message WHERE ticket_id=:ticket AND sender_id<>:user AND id>:through")
                .param("ticket", ticket).param("user", user).param("through", through).query(Integer.class).single();
    }

    /** 所有当前真实参与的工单按权威本人会话游标聚合，仅返回大于零的计数。 */
    public List<UnreadItem> unreadList(long user, boolean reporter, boolean worker) {
        return jdbc.sql("SELECT v.id,COUNT(m.id) FROM (SELECT t.id," + ROLE + """
                AS role_code FROM ticket t JOIN user_account a ON a.id=:user WHERE
                """ + ACTIVE_NON_ADMIN + """
                  AND (a.id=t.reporter_id OR a.id=t.assignee_id OR EXISTS(
                      SELECT 1 FROM ticket_collaborator c WHERE c.ticket_id=t.id AND c.worker_id=a.id))
                ) v JOIN ticket_chat_message m ON m.ticket_id=v.id
                LEFT JOIN ticket_chat_read cr ON cr.ticket_id=v.id AND cr.user_id=:user
                WHERE ((:reporter=TRUE AND v.role_code='REPORTER') OR (:worker=TRUE AND v.role_code='WORKER'))
                  AND m.sender_id<>:user AND m.id>COALESCE(cr.last_read_id,0)
                GROUP BY v.id ORDER BY v.id
                """).param("user", user).param("reporter", reporter).param("worker", worker)
                .query((r,n) -> new UnreadItem(Long.toString(r.getLong(1)), r.getInt(2))).list();
    }

    /** 与消息同事务插入每个真实收件人的幂等事件；Broker正文中没有聊天内容。 */
    public void outbox(long ticket, long message, long receiver, Timestamp now) {
        jdbc.sql("""
                INSERT INTO dispatch_event(event_key,receiver_user_id,ticket_id,event_type,state,available_at,created_at)
                VALUES(:key,:receiver,:ticket,'CHAT_MESSAGE','READY',:now,:now)
                """).param("key", "chat:" + message).param("receiver", receiver).param("ticket", ticket).param("now", now).update();
    }

    /** 对应消息仍存在且实际绑定该工单的文件，不能仅凭文件owner读取。 */
    public boolean isChatFile(long ticket, long file) {
        return jdbc.sql("SELECT COUNT(*) FROM ticket_chat_message WHERE ticket_id=:ticket AND attachment_id=:file")
                .param("ticket", ticket).param("file", file).query(Integer.class).single() == 1;
    }

    /** 仅投影已绑定消息的授权图片元数据。 */
    private static Message message(ResultSet r, int index) throws SQLException {
        Long image = r.getObject("attachment_id", Long.class);
        String role = r.getString("sender_role");
        String name = r.getString("display_name");
        return new Message(Long.toString(r.getLong("id")), Long.toString(r.getLong("sender_id")),
                name == null ? ("REPORTER".equals(role) ? "报修人" : "维修工") : name, role, r.getString("body"),
                image == null ? null : new Photograph(image.toString(), r.getString("original_name"), r.getString("mime")),
                r.getTimestamp("created_at").toInstant());
    }
}
