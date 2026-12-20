package edu.campus.repair.mapper;

import edu.campus.repair.entity.TicketLog;
import org.apache.ibatis.annotations.Insert;

/** 事务内记录流转和审计。 */
public interface TicketLogMapper {
    /** 初始状态。 */
    @Insert("INSERT INTO ticket_log(ticket_id,actor_id,action,to_status,created_at) VALUES(#{ticketId},#{actorId},'CREATE','PENDING',#{createdAt})")
    void create(TicketLog entry);

    /** 写建单审计。 */
    @Insert("INSERT INTO audit_log(actor_user_id,action,resource_type,resource_id,result,trace_id,created_at) "
            + "VALUES(#{actorId},'REPORT_CREATE','TICKET',#{ticketId},'SUCCESS',#{traceId},#{createdAt})")
    void audit(TicketLog entry);
}
