package edu.campus.repair.service;

import edu.campus.repair.common.error.BizException;
import edu.campus.repair.common.dto.CurrentUser;
import edu.campus.repair.common.security.DataScope;
import edu.campus.repair.common.response.BizCode;
import edu.campus.repair.common.security.TicketAccess;
import edu.campus.repair.entity.RoleCode;

/**
 * 数据范围守卫：按角色与归属判断工单访问权限。
 */
public class DataScopeGuard {
    /**
     * 返回用户的数据范围。
     *
     * @param user 当前用户
     * @return 数据范围
     */
    public DataScope scopeOf(CurrentUser user) {
        if (user.hasRole(RoleCode.ADMIN.name())) {
            return DataScope.ALL;
        }
        if (user.hasRole(RoleCode.WORKER.name())) {
            return DataScope.ASSIGNED_OR_CO_ASSIGNED;
        }
        if (user.hasRole(RoleCode.REPORTER.name())) {
            return DataScope.SELF_REPORTED;
        }
        throw new BizException(BizCode.FORBIDDEN, "FORBIDDEN", "无可用角色");
    }

    /**
     * 判断用户能否访问指定工单。
     *
     * @param ticket 工单投影
     * @param user 当前用户
     * @return 是否可访问
     */
    public boolean canAccess(TicketAccess ticket, CurrentUser user) {
        DataScope scope = scopeOf(user);
        if (scope == DataScope.ALL) {
            return true;
        }
        if (scope == DataScope.SELF_REPORTED) {
            return ticket.getRequesterId() != null && ticket.getRequesterId() == user.id();
        }
        if (ticket.getAssigneeId() != null && ticket.getAssigneeId() == user.id()) {
            return true;
        }
        return ticket.getCoAssigneeIds() != null && ticket.getCoAssigneeIds().contains(user.id());
    }

    /**
     * 要求用户拥有指定权限。
     *
     * @param user 当前用户
     * @param permission 权限码
     */
    public void requirePermission(CurrentUser user, String permission) {
        if (!user.permissions().contains(permission)) {
            throw new BizException(BizCode.FORBIDDEN, "FORBIDDEN", "无权限：" + permission);
        }
    }
}