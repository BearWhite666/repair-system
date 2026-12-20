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
    @Insert("INSERT INTO file_attachment(owner_id,storage_key,original_name,mime,size_bytes,state,created_at,expires_at) "
            + "VALUES(#{ownerId},#{storageKey},#{originalName},#{mime},#{sizeBytes},'TEMP',#{createdAt},#{expiresAt})")
    @Options(useGeneratedKeys = true, keyProperty = "id")
    void insert(FileAttachment file);

    /** 查询元数据。 */
    @Select("SELECT * FROM file_attachment WHERE id=#{id}")
    FileAttachment find(long id);

    /** 仅当前指派人可预览工单附件。 */
    @Select("SELECT assignee_id FROM ticket WHERE id=#{ticketId}")
    Long assignee(long ticketId);

    /** 更新同时取得行锁并检查归属和期限。 */
    @Update("UPDATE file_attachment SET state='BOUND',ticket_id=#{ticket},stage='CREATE',expires_at=NULL "
            + "WHERE id=#{id} AND owner_id=#{owner} AND state='TEMP' AND expires_at>#{now}")
    int bind(@Param("id") long id, @Param("owner") long owner, @Param("ticket") long ticket, @Param("now") Instant now);

    /** 每批最多清理一百条。 */
    @Select("SELECT * FROM file_attachment WHERE state='TEMP' AND expires_at<=#{now} ORDER BY expires_at LIMIT 100")
    List<FileAttachment> expired(Instant now);

    /** 与绑定竞争时只允许一方成功。 */
    @Delete("DELETE FROM file_attachment WHERE id=#{id} AND state='TEMP'")
    int remove(long id);
}
