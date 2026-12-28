package edu.campus.repair.service;

import edu.campus.repair.common.dto.CurrentUser;
import edu.campus.repair.common.dto.EmergencyDutyModels.Roster;
import edu.campus.repair.mapper.ProductionEmergencyMapper;
import edu.campus.repair.mapper.ProductionEmergencyMapper.Incident;
import edu.campus.repair.mapper.ProductionEmergencyMapper.State;
import java.time.Clock;
import java.util.Objects;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/** 统一正式险情的实时读取边界，使历史通知与实际处理详情使用同一判定。 */
@Service
@RequiredArgsConstructor
public class EmergencyNoticeAccess {
    private final ProductionEmergencyMapper incidents;
    private final EmergencyDutyService duty;
    private final DispatchRepository accounts;
    private final Clock clock;

    /** 管理员角色必须仍有当前启用的管理资格。 */
    boolean isAdmin(CurrentUser user) {
        return user != null && user.hasRole("ADMIN") && accounts.admins().contains(user.id());
    }

    /** 正式事件的当前责任或接管资格，不从已收到的通知推导授权。 */
    boolean canRead(CurrentUser user, long caseId, long ticketId) {
        Incident incident = incidents.get(caseId, false);
        return incident != null && incident.ticket() == ticketId
                && (isAdmin(user) || (user != null && user.hasRole("WORKER") && canReadWorker(incident, user.id())));
    }

    /** 与险情详情共用判断：接管人、当前未过期值班责任人或有效交接。 */
    boolean canReadWorker(Incident incident, long worker) {
        State state = incident.state();
        if (!("REVIEW".equals(state.phase()) || "ALERT".equals(state.phase())) || !duty.eligible(worker)) {
            return false;
        }
        if (Objects.equals(state.claimant(), worker)) {
            return true;
        }
        boolean notDue = state.deadline() == null || state.deadline().toInstant().isAfter(clock.instant());
        return Objects.equals(state.owner(), worker) && state.claimant() == null && notDue
                && ("HANDOVER".equals(state.dutyState()) || sameRoster(state, duty.current(clock.instant())));
    }

    /** 比较当前班次快照，换岗或改班不会继续赋予旧责任人的权限。 */
    static boolean sameRoster(State state, Roster roster) {
        if (roster == null) {
            return state.shiftId() == null;
        }
        return Objects.equals(state.shiftId(), roster.shiftId()) && Objects.equals(state.shiftVersion(), roster.shiftVersion())
                && state.shiftStart() != null && state.shiftStart().toInstant().equals(roster.startsAt());
    }
}
