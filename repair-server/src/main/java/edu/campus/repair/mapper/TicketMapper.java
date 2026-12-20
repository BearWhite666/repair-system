package edu.campus.repair.mapper;

import edu.campus.repair.common.dto.ReportModels.Building;
import edu.campus.repair.common.dto.ReportModels.Choice;
import edu.campus.repair.common.dto.ReportModels.Form;
import edu.campus.repair.entity.Ticket;
import java.util.List;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

/** 建单目录及工单持久化。 */
public interface TicketMapper {
    /** 返回可选分类。 */
    @Select("SELECT id,name FROM category WHERE status='ENABLED' ORDER BY sort_order,id")
    List<Choice> categories();

    /** 返回启用的楼栋。 */
    @Select("SELECT building_code,building_name,campus_name,zone_name FROM user_building_option WHERE active=true ORDER BY building_code")
    List<Building> buildings();

    /** 锁定分类以避免与停用操作交错。 */
    @Select("SELECT status FROM category WHERE id=#{id} FOR UPDATE")
    String lockCategory(long id);

    /** 精确匹配启用楼栋。 */
    @Select("SELECT building_code FROM user_building_option WHERE active=true AND building_name=#{name} "
            + "AND (#{code} IS NULL OR building_code=#{code}) FOR UPDATE")
    List<String> resolve(@Param("name") String name, @Param("code") String code);

    /** 读取幂等回执。 */
    @Select("SELECT * FROM ticket WHERE reporter_id=#{uid} AND request_key=#{key}")
    Ticket find(@Param("uid") long uid, @Param("key") String key);

    /** 保存创建瞬间的目录快照及截止时间。 */
    @Insert("""
            INSERT INTO ticket(ticket_no,reporter_id,category_id,building_code,building,room,title,description,
                priority,status,source,accepted,created_at,sla_deadline,request_key,request_hash)
            VALUES(#{t.ticketNo},#{uid},#{f.categoryId},#{code},#{f.building},#{f.room},#{f.title},#{f.description},
                #{t.priority},#{t.status},#{t.source},#{f.accepted},#{t.createdAt},#{t.slaDeadline},#{key},#{t.requestHash})
            """)
    @Options(useGeneratedKeys = true, keyProperty = "t.id")
    void insert(@Param("t") Ticket ticket, @Param("uid") long uid, @Param("f") Form form,
                @Param("code") String code, @Param("key") String key);
}
