package edu.campus.repair.mapper;

import edu.campus.repair.entity.FileAttachment;
import java.time.Instant;
import java.util.List;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

/** 文件元数据与条件绑定。 */
public interface FileAttachmentMapper {
    /** 新建临时文件。 */
    @Insert("INSERT INTO file_attachment(owner_id,storage_key,original_name,mime,size_bytes,state,created_at,expires_at,"
            + "ticket_id,stage,repair_version) VALUES(#{ownerId},#{storageKey},#{originalName},#{mime},#{sizeBytes},"
            + "'TEMP',#{createdAt},#{expiresAt},#{ticketId},#{stage},#{repairVersion})")
    @Options(useGeneratedKeys = true, keyProperty = "id")
    void insert(FileAttachment file);

    /** 查询元数据。 */
    @Select("SELECT * FROM file_attachment WHERE id=#{id}")
    @Options(useCache = false, flushCache = Options.FlushCachePolicy.TRUE)
    FileAttachment find(long id);

    /** 仅当前指派人可预览工单附件。 */
    @Select("SELECT assignee_id FROM ticket WHERE id=#{ticketId}")
    @Options(useCache = false, flushCache = Options.FlushCachePolicy.TRUE)
    Long assignee(long ticketId);

    /** 更新同时取得行锁并检查归属和期限。 */
    @Update("UPDATE file_attachment SET state='BOUND',ticket_id=#{ticket},stage='CREATE',expires_at=NULL "
            + "WHERE id=#{id} AND owner_id=#{owner} AND state='TEMP' AND expires_at>#{now} AND ticket_id IS NULL AND stage IS NULL")
    int bind(@Param("id") long id, @Param("owner") long owner, @Param("ticket") long ticket, @Param("now") Instant now);

    /** 真实工单聊天图片一次性绑定，不允许混用报修附件或跨工单文件。 */
    @Update("UPDATE file_attachment SET state='BOUND',stage='CHAT',expires_at=NULL "
            + "WHERE id=#{id} AND owner_id=#{owner} AND state='TEMP' AND stage='CHAT_TEMP' AND ticket_id=#{ticket}"
            + " AND expires_at>#{now} AND mime IN ('image/jpeg','image/png','image/webp')")
    int bindChat(@Param("id") long id, @Param("owner") long owner, @Param("ticket") long ticket, @Param("now") Instant now);

    /** 只能绑定同人同工单、未过期、未消费的险情照片。 */
    @Update("""
            UPDATE file_attachment SET state='BOUND',stage='EMERGENCY',expires_at=NULL
            WHERE id=#{id} AND owner_id=#{owner} AND state='TEMP' AND stage='EMERGENCY_TEMP'
              AND ticket_id=#{ticket} AND expires_at>#{now} AND mime IN ('image/jpeg','image/png','image/webp')
            """)
    int bindEmergency(@Param("id") long id, @Param("owner") long owner, @Param("ticket") long ticket,
            @Param("now") Instant now);

    /** 一张现场照片只可绑定本工单、本负责人、本版本的新完成日志，不能冒用其他用途。 */
    @Update("""
            UPDATE file_attachment SET state='BOUND',stage='REPAIR',repair_log_id=#{log},expires_at=NULL
            WHERE id=#{id} AND owner_id=#{owner} AND state='TEMP' AND stage='REPAIR_TEMP'
              AND ticket_id=#{ticket} AND repair_version=#{version} AND repair_log_id IS NULL
              AND expires_at>#{now} AND mime IN ('image/jpeg','image/png','image/webp')
              AND EXISTS(SELECT 1 FROM ticket_log l WHERE l.id=#{log} AND l.ticket_id=#{ticket}
                AND l.actor_id=#{owner} AND l.action='REPAIR_COMPLETED')
            """)
    int bindRepair(@Param("id") long id, @Param("owner") long owner, @Param("ticket") long ticket,
            @Param("version") int version, @Param("log") long log, @Param("now") Instant now);

    /** 只将原报修人本轮上传且未过期的照片绑定到本次返工日志。 */
    @Update("""
            UPDATE file_attachment SET state='BOUND',stage='REWORK',repair_log_id=#{log},expires_at=NULL
            WHERE id=#{id} AND owner_id=#{owner} AND state='TEMP' AND stage='REWORK_TEMP'
              AND ticket_id=#{ticket} AND repair_version=#{version} AND repair_log_id IS NULL
              AND expires_at>#{now} AND mime IN ('image/jpeg','image/png','image/webp')
              AND EXISTS(SELECT 1 FROM ticket_log l WHERE l.id=#{log} AND l.ticket_id=#{ticket}
                AND l.actor_id=#{owner} AND l.action='TICKET_REWORK_REQUESTED')
            """)
    int bindRework(@Param("id") long id, @Param("owner") long owner, @Param("ticket") long ticket,
            @Param("version") int version, @Param("log") long log, @Param("now") Instant now);

    /** 只给与上传者、工单及版本一致的协办处理日志消费图片。 */
    @Update("""
            UPDATE file_attachment SET state='BOUND',stage='COLLABORATION',repair_log_id=#{log},expires_at=NULL
            WHERE id=#{id} AND owner_id=#{owner} AND state='TEMP' AND stage='COLLAB_TEMP'
              AND ticket_id=#{ticket} AND repair_version=#{version} AND repair_log_id IS NULL
              AND expires_at>#{now} AND mime IN ('image/jpeg','image/png','image/webp')
              AND EXISTS(SELECT 1 FROM ticket_log l WHERE l.id=#{log} AND l.ticket_id=#{ticket}
                AND l.actor_id=#{owner} AND l.action='TASK_COLLABORATION_PHOTO')
            """)
    int bindCollaboration(@Param("id") long id, @Param("owner") long owner, @Param("ticket") long ticket,
            @Param("version") int version, @Param("log") long log, @Param("now") Instant now);

    /** 暂存协办资料不因原上传者持有编号而跨过现行权限或版本。 */
    @Select("""
            SELECT COUNT(*) FROM ticket t JOIN ticket_collaborator c ON c.ticket_id=t.id
            JOIN user_account a ON a.id=c.worker_id
            WHERE t.id=#{ticket} AND c.worker_id=#{user} AND t.version=#{version} AND a.status='ACTIVE'
              AND t.status IN ('ASSIGNED','PROCESSING')
              AND EXISTS(SELECT 1 FROM user_role z JOIN `role` r ON r.id=z.role_id WHERE z.user_id=a.id AND r.code='WORKER')
              AND NOT EXISTS(SELECT 1 FROM user_role z JOIN `role` r ON r.id=z.role_id WHERE z.user_id=a.id AND r.code='ADMIN')
            """)
    @Options(useCache = false, flushCache = Options.FlushCachePolicy.TRUE)
    int canReadCollaborationTemp(@Param("ticket") long ticket, @Param("version") int version,
            @Param("user") long user);

    /** 同一轮已持久化照片用于幂等重放比较，不接触之前返修轮。 */
    @Select("SELECT id FROM file_attachment WHERE ticket_id=#{ticket} AND repair_log_id=#{log} AND stage='REPAIR' AND state='BOUND' ORDER BY id")
    List<Long> repairIds(@Param("ticket") long ticket, @Param("log") long log);

    /** 仅现有工单可读范围、认证角色及真实完成日志允许读取已绑定照片；跨 JDBC 写入后重查实时授权。 */
    @Select("""
            SELECT COUNT(*) FROM ticket t JOIN ticket_log l ON l.ticket_id=t.id AND l.id=#{log}
            JOIN user_account a ON a.id=#{user}
            WHERE t.id=#{ticket} AND l.action IN ('REPAIR_COMPLETED','TICKET_REWORK_REQUESTED','TASK_COLLABORATION_PHOTO') AND a.status='ACTIVE' AND (
              (#{admin}=TRUE AND EXISTS(SELECT 1 FROM user_role z JOIN `role` r ON r.id=z.role_id
                 WHERE z.user_id=a.id AND r.code='ADMIN'))
              OR (#{reporter}=TRUE AND t.reporter_id=a.id AND EXISTS(SELECT 1 FROM user_role z JOIN `role` r ON r.id=z.role_id
                 WHERE z.user_id=a.id AND r.code='REPORTER'))
              OR (#{worker}=TRUE AND (t.assignee_id=a.id OR EXISTS(SELECT 1 FROM ticket_collaborator c
                 WHERE c.ticket_id=t.id AND c.worker_id=a.id))
                 AND EXISTS(SELECT 1 FROM user_role z JOIN `role` r ON r.id=z.role_id
                   WHERE z.user_id=a.id AND r.code='WORKER'))
            )
            """)
    @Options(useCache = false, flushCache = Options.FlushCachePolicy.TRUE)
    int canReadRepair(@Param("ticket") long ticket, @Param("log") long log, @Param("user") long user,
            @Param("reporter") boolean reporter, @Param("worker") boolean worker, @Param("admin") boolean admin);

    /** 待完成临时照片失去当前维修版本或实际维修工角色时，不再可读。 */
    @Select("""
            SELECT COUNT(*) FROM ticket t JOIN user_account a ON a.id=#{user}
            WHERE t.id=#{ticket} AND t.assignee_id=a.id AND t.version=#{version} AND a.status='ACTIVE'
              AND t.status IN ('ASSIGNED','PROCESSING','IN_PROGRESS')
              AND EXISTS(SELECT 1 FROM user_role z JOIN `role` r ON r.id=z.role_id WHERE z.user_id=a.id AND r.code='WORKER')
              AND NOT EXISTS(SELECT 1 FROM user_role z JOIN `role` r ON r.id=z.role_id WHERE z.user_id=a.id AND r.code='ADMIN')
            """)
    @Options(useCache = false, flushCache = Options.FlushCachePolicy.TRUE)
    int canReadRepairTemp(@Param("ticket") long ticket, @Param("version") int version, @Param("user") long user);

    /** 已生效协办可读取当前负责的原始报修附件。 */
    @Select("SELECT COUNT(*) FROM ticket_collaborator WHERE ticket_id=#{ticket} AND worker_id=#{worker}")
    @Options(useCache = false, flushCache = Options.FlushCachePolicy.TRUE)
    int collaborator(@Param("ticket") long ticket, @Param("worker") long worker);

    /** 每批最多清理一百条。 */
    @Select("SELECT * FROM file_attachment WHERE state='TEMP' AND expires_at<=#{now} ORDER BY expires_at LIMIT 100")
    List<FileAttachment> expired(Instant now);

    /** 与绑定竞争时只允许一方成功。 */
    @Delete("DELETE FROM file_attachment WHERE id=#{id} AND state='TEMP'")
    int remove(long id);
}
