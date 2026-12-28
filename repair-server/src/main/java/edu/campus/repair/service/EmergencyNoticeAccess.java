package edu.campus.repair.service;

import edu.campus.repair.common.dto.CurrentUser;
import edu.campus.repair.common.dto.EmergencyDutyModels.Roster;
import edu.campus.repair.mapper.ProductionEmergencyMapper;
import edu.campus.repair.mapper.ProductionEmergencyMapper.Incident;
import edu.campus.repair.mapper.ProductionEmergencyMapper.State;
import java.time.Clock;
import java.time.Instant;
import java.util.LinkedHashSet;
import java.util.Objects;
import java.util.Set;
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

    /** 核查/告警中的当前接管资格：主岗超时不撤销主岗资格，无人接管亦保留当班双岗。 */
    Set<Long> claimableWorkers(Incident incident, Roster roster, Instant now) {
        State state = incident.state();
        if (!active(state) || state.claimant() != null) {
            return Set.of();
        }
        boolean beforeDeadline = beforeDeadline(state, now);
        if ("HANDOVER".equals(state.dutyState()) && beforeDeadline && state.owner() != null
                && duty.eligible(state.owner())) {
            return Set.of(state.owner());
        }
        // 普通未接管班次不一致时立即撤销旧权限；定时扫描完成快照切换后才开放新班次。
        if (roster == null || !sameRoster(state, roster)) {
            return Set.of();
        }
        Set<Long> result = new LinkedHashSet<>();
        if (roster.primaryId() != null) {
            result.add(roster.primaryId());
        }
        if ("PRIMARY".equals(state.dutyState()) && beforeDeadline && roster.primaryId() != null
                && Objects.equals(state.owner(), roster.primaryId())) {
            return Set.copyOf(result);
        }
        if (!Set.of("PRIMARY", "BACKUP", "UNCLAIMED", "HANDOVER").contains(state.dutyState())) {
            return Set.of();
        }
        if (roster.backupId() != null) {
            result.add(roster.backupId());
        }
        return Set.copyOf(result);
    }

    /** 列表、详情、附件及新旧通知使用相同实时判定。已接管仅接管人读取，普通换班不影响。 */
    boolean canReadWorker(Incident incident, long worker) {
        return workerAudience(incident).contains(worker);
    }

    /** 当前事件可读工人的最小集合；未接管为当前可抢占的人员。 */
    Set<Long> workerAudience(Incident incident) {
        State state = incident.state();
        if (!active(state)) {
            return Set.of();
        }
        if (state.claimant() != null) {
            return "CLAIMED".equals(state.dutyState()) && duty.eligible(state.claimant())
                    ? Set.of(state.claimant()) : Set.of();
        }
        Instant now = clock.instant();
        return claimableWorkers(incident, duty.current(now), now);
    }

    /** 接管槽位的实际截止；缺失截止不应让待接管状态无限占用。 */
    static boolean beforeDeadline(State state, Instant now) {
        return state.deadline() != null && state.deadline().toInstant().isAfter(now);
    }

    private static boolean active(State state) {
        return "REVIEW".equals(state.phase()) || "ALERT".equals(state.phase());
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
