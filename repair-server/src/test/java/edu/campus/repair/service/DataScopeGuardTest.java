package edu.campus.repair.service;

import edu.campus.repair.common.error.BizException;
import edu.campus.repair.common.dto.CurrentUser;
import edu.campus.repair.common.security.DataScope;
import edu.campus.repair.common.security.TicketAccess;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * DataScopeGuard 单元测试。
 */
class DataScopeGuardTest {
    private final DataScopeGuard guard = new DataScopeGuard();

    /**
     * 构造指定角色的当前用户。
     *
     * @param id 用户 ID
     * @param roles 角色
     * @return 当前用户
     */
    private CurrentUser user(long id, String... roles) {
        return new CurrentUser(id, "u" + id, "U" + id, List.of(roles), List.of(), false);
    }

    /**
     * 构造工单投影。
     *
     * @param requesterId 报修人
     * @param assigneeId 负责人
     * @param coAssignees 协办人
     * @return 工单投影
     */
    private TicketAccess ticket(long requesterId, Long assigneeId, Set<Long> coAssignees) {
        return new TicketAccess() {
            @Override
            public Long getId() {
                return 900L;
            }

            @Override
            public Long getRequesterId() {
                return requesterId;
            }

            @Override
            public Long getAssigneeId() {
                return assigneeId;
            }

            @Override
            public Set<Long> getCoAssigneeIds() {
                return coAssignees;
            }
        };
    }

    /**
     * 报修人只能访问本人报修的工单。
     */
    @Test
    void reporterSeesOnlyOwnTickets() {
        CurrentUser reporter = user(100, "REPORTER");
        assertThat(guard.scopeOf(reporter)).isEqualTo(DataScope.SELF_REPORTED);
        assertThat(guard.canAccess(ticket(100, 200L, Set.of()), reporter)).isTrue();
        assertThat(guard.canAccess(ticket(101, 200L, Set.of()), reporter)).isFalse();
    }

    /**
     * 维修工可访问负责人或协办人工单。
     */
    @Test
    void workerSeesAssignedAndCoAssigned() {
        CurrentUser worker = user(200, "WORKER");
        assertThat(guard.scopeOf(worker)).isEqualTo(DataScope.ASSIGNED_OR_CO_ASSIGNED);
        assertThat(guard.canAccess(ticket(100, 200L, Set.of()), worker)).isTrue();
        assertThat(guard.canAccess(ticket(100, 201L, Set.of(200L)), worker)).isTrue();
        assertThat(guard.canAccess(ticket(100, 201L, Set.of(202L)), worker)).isFalse();
    }

    /**
     * 管理员可访问全部工单；多角色取最高范围。
     */
    @Test
    void adminSeesAllTickets() {
        CurrentUser admin = user(1, "ADMIN");
        assertThat(guard.scopeOf(admin)).isEqualTo(DataScope.ALL);
        assertThat(guard.canAccess(ticket(100, 200L, Set.of()), admin)).isTrue();

        CurrentUser adminAndWorker = user(1, "ADMIN", "WORKER");
        assertThat(guard.scopeOf(adminAndWorker)).isEqualTo(DataScope.ALL);
        assertThat(guard.canAccess(ticket(100, 202L, Set.of()), adminAndWorker)).isTrue();
    }

    /**
     * 无角色用户被拒绝。
     */
    @Test
    void userWithoutRoleIsForbidden() {
        assertThatThrownBy(() -> guard.scopeOf(user(999)))
                .isInstanceOf(BizException.class)
                .extracting("reason")
                .isEqualTo("FORBIDDEN");
    }
}