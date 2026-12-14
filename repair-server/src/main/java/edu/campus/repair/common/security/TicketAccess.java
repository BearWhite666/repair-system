package edu.campus.repair.common.security;

import java.util.Set;

/**
 * 工单数据范围的最小投影。
 *
 * <p>report 功能的 Ticket 实现该接口；auth 不依赖报修模块。</p>
 */
public interface TicketAccess {
    /**
     * 返回工单 ID。
     *
     * @return 工单 ID
     */
    Long getId();

    /**
     * 返回报修人 ID。
     *
     * @return 报修人 ID
     */
    Long getRequesterId();

    /**
     * 返回负责人 ID。
     *
     * @return 负责人 ID
     */
    Long getAssigneeId();

    /**
     * 返回协办人 ID 集合。
     *
     * @return 协办人 ID 集合
     */
    Set<Long> getCoAssigneeIds();
}