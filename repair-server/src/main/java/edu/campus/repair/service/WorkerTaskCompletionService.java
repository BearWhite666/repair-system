package edu.campus.repair.service;

import edu.campus.repair.common.dto.CurrentUser;
import edu.campus.repair.common.dto.InventoryModels.MaterialCommand;
import edu.campus.repair.common.error.BizException;
import edu.campus.repair.common.response.BizCode;
import edu.campus.repair.mapper.ProductionEmergencyMapper;
import edu.campus.repair.mapper.ProductionEmergencyMapper.Incident;
import edu.campus.repair.mapper.WorkerTaskCompletionMapper;
import edu.campus.repair.mapper.FileAttachmentMapper;
import edu.campus.repair.mapper.TaskRequestMapper;
import edu.campus.repair.mapper.WorkerTaskCompletionMapper.Task;
import java.sql.Timestamp;
import java.io.IOException;
import java.util.List;
import java.util.Map;
import org.springframework.web.multipart.MultipartFile;
import java.util.Objects;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/** 维修完成与确认险情关闭的原子事务，不替代报修人验收。 */
@Service
@Profile("!emergency-simulation")
@RequiredArgsConstructor
public class WorkerTaskCompletionService {
    private static final Set<String> WORKING = Set.of("ASSIGNED","PROCESSING","IN_PROGRESS");
    private final WorkerTaskCompletionMapper tasks;
    private final DispatchRepository repository;
    private final CompletionInventoryService inventory;
    private final TaskRequestMapper requests;
    private final FileAttachmentMapper files;
    private final FileStorageService storage;
    private final ProductionEmergencyMapper incidents;
    private final DispatchService dispatch;
    private final EmergencyNoticeQueue notices;
    private final ApplicationEventPublisher events;

    /** 明确消除必须绑定交互展示过的同一事件与版本；未给选择时安全保留。 */
    public record Command(Integer version, Boolean dangerCleared, String caseId, Integer caseVersion,
            String repairNote, List<String> photoIds, List<MaterialCommand> materials) { }

    /** 本次可选完成证据，显式空文本及空列表也参与重放一致性检查。 */
    private record Evidence(String note, List<Long> photos, boolean noteProvided, boolean photosProvided) {
        private boolean explicit() {
            return noteProvided || photosProvided;
        }
    }

    /** 上传未绑定照片前，锁定工作单并验证真实负责人和仍有效的本轮维修版本。 */
    @Transactional(isolation = Isolation.READ_COMMITTED, rollbackFor = IOException.class)
    public Map<String,String> upload(CurrentUser user, long ticket, int version, MultipartFile file) throws IOException {
        requireWorker(user);
        Task task = tasks.task(ticket,true);
        requireAssigned(task,user.id());
        if (!tasks.activeWorker(user.id())) {
            throw denied();
        }
        if (version < 0 || task.version() != version || !WORKING.contains(task.status())) {
            throw DispatchService.conflict();
        }
        return storage.uploadRepair(user.id(),ticket,version,file);
    }

    /** 本人完成实际维修；正式已确认险情仅在明确消除时关闭。 */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public Map<String,Object> complete(CurrentUser user,long ticket,Command command) {
        requireWorker(user);
        long actor = user.id();
        requireAssigned(tasks.task(ticket,false),actor);
        if (command == null || command.version() == null || command.version() < 0) {
            throw new BizException(BizCode.VALIDATION,"VERSION_REQUIRED","请刷新工单后完成维修");
        }
        Evidence evidence = evidence(command);
        // 与分流、复核保持「事件→工单」锁序。无事件时，在工单锁内复查是否有并发新登记；
        // 若新登记已经成功，只读后冲突退出，不逆序等待新事件锁。
        Incident incident = incidents.activeForTicket(ticket,true);
        Task task = tasks.task(ticket,true);
        requireAssigned(task,actor);
        // 保持事件→工单→维修工账号→备件的锁序，并锁内重验当前真实权限。
        repository.lockAccount(actor);
        if (!tasks.activeWorker(actor)) {
            throw denied();
        }
        Incident current = incidents.activeForTicket(ticket,false);
        if (!Objects.equals(incident == null ? null : incident.id(),current == null ? null : current.id())) {
            throw DispatchService.conflict();
        }
        if ("PENDING_CONFIRM".equals(task.status())
                && (command.version() == task.version() || command.version() + 1 == task.version())) {
            if (Boolean.TRUE.equals(command.dangerCleared())) {
                if (current != null || command.caseId() == null || command.caseVersion() == null) {
                    throw followupRequired();
                }
                Incident closed = incidents.get(DispatchWorkerService.id(command.caseId()),false);
                if (closed == null || closed.ticket() != ticket || !"RESOLVED".equals(closed.state().phase())
                        || closed.version() <= command.caseVersion()) {
                    throw followupRequired();
                }
            }
            verifyReplay(ticket,actor,evidence);
            if (command.materials() != null) {
                var original = tasks.latestCompletion(ticket);
                if (original == null || original.actor() != actor) {
                    throw DispatchService.conflict();
                }
                inventory.verifyReplay(user,original.id(),command.materials());
            }
            return response(task.version(),current);
        }
        if (!WORKING.contains(task.status()) || command.version() != task.version()) {
            throw DispatchService.conflict();
        }
        boolean alert = current != null && "ALERT".equals(current.state().phase());
        boolean clear = Boolean.TRUE.equals(command.dangerCleared());
        boolean materialsProvided = command.materials() != null && !command.materials().isEmpty();
        if (alert && (evidence.explicit() || materialsProvided) && (command.dangerCleared() == null
                || command.caseId() == null || command.caseVersion() == null)) {
            throw new BizException(BizCode.VALIDATION,"DANGER_RESULT_REQUIRED","请选择现场危险是否解除，并使用本次险情版本");
        }
        if (clear || command.caseId() != null || command.caseVersion() != null) {
            if (!alert || command.caseId() == null || command.caseVersion() == null
                    || !Long.toString(current.id()).equals(command.caseId())
                    || current.version() != command.caseVersion()) {
                throw DispatchService.conflict();
            }
        }
        var preparedMaterials = inventory.lockAndValidate(user,command.materials());
        Timestamp now = dispatch.now();
        if (!tasks.complete(task,actor,now,TicketAcceptanceService.deadline(now))) {
            throw DispatchService.conflict();
        }
        if (requests.expire(ticket, "负责人已完成维修", now)) {
            dispatch.audit(actor, "TASK_REQUEST_EXPIRED", "TICKET", ticket, "{\"reason\":\"REPAIR_COMPLETED\"}");
        }
        String remark = "维修已完成，等待报修人确认";
        if (clear) {
            var closed = current.state().toBuilder().phase("RESOLVED").dutyState("CLOSED")
                    .owner(null).claimant(null).deadline(null).reminderAt(null).token(null).lease(null).build();
            incidents.update(current,closed,actor,"REPAIR_RESOLVE","受派维修工完成维修并确认现场危险已消除",now);
            incidents.cancelPendingNotices(current.id());
            current = null;
            remark += "；现场险情已解除";
        } else if (alert) {
            // 同事件状态、负责人、超时和持续提醒原样保留；新增审计与非合并状态提醒。
            current = incidents.update(current,current.state(),actor,"REPAIR_FOLLOWUP",
                    "维修完成但未确认现场危险已消除，继续跟踪原工单",now);
            notices.notifyAudience(current, false);
            remark += "；险情仍未解除，继续关联原工单跟踪";
        } else if (current != null) {
            remark += "；紧急情况仍待核查";
        }
        long log = tasks.log(task,actor,now,remark,evidence.note());
        for (long photo : evidence.photos()) {
            if (files.bindRepair(photo,actor,ticket,task.version(),log,now.toInstant()) != 1) {
                throw new BizException(BizCode.VALIDATION,"REPAIR_PHOTO_INVALID","现场照片已失效或不属于本轮维修，请重新选择");
            }
        }
        inventory.recordForCompletion(preparedMaterials,ticket,log,task.version(),actor,now);
        tasks.receipt(task,now);
        dispatch.audit(actor,"REPAIR_COMPLETED","TICKET",ticket,"{\"status\":\"PENDING_CONFIRM\"}");
        // 事务提交后唤醒原派单与站内 outbox，待确认不占活跃维修容量。
        events.publishEvent(new DispatchDelivery.CapacityChanged());
        return response(task.version() + 1,current);
    }

    /** 新附加内容只接受规范化的说明及最多三张互不重复的真实编号。 */
    private Evidence evidence(Command command) {
        String note = command.repairNote() == null ? null : command.repairNote().strip();
        if (note != null && note.isEmpty()) {
            note = null;
        }
        if (note != null && note.codePointCount(0,note.length()) > 500) {
            throw new BizException(BizCode.VALIDATION,"REPAIR_NOTE_TOO_LONG","维修说明最多500字");
        }
        var requested = command.photoIds() == null ? List.<String>of() : command.photoIds();
        if (requested.size() > 3 || requested.stream().anyMatch(Objects::isNull)) {
            throw new BizException(BizCode.VALIDATION,"REPAIR_PHOTO_INVALID","最多上传三张现场照片");
        }
        var photos = requested.stream().map(DispatchWorkerService::id).sorted().toList();
        if (photos.stream().distinct().count() != photos.size()) {
            throw new BizException(BizCode.VALIDATION,"REPAIR_PHOTO_INVALID","现场照片不得重复");
        }
        return new Evidence(note,photos,command.repairNote() != null,command.photoIds() != null);
    }

    /** 旧契约省略证据时保留原幂等；显式提交必须与真实完成轮完全一致。 */
    private void verifyReplay(long ticket,long actor,Evidence evidence) {
        if (!evidence.explicit()) {
            return;
        }
        var original = tasks.latestCompletion(ticket);
        if (original == null || original.actor() != actor
                || !Objects.equals(original.note(),evidence.note())
                || !files.repairIds(ticket,original.id()).equals(evidence.photos())) {
            throw new BizException(BizCode.CONFLICT,"REPAIR_EVIDENCE_CHANGED","本轮维修已完成，提交内容与原记录不一致");
        }
    }

    /** 真实账号状态及角色必须当前有效，管理员兼任也不能完成维修。 */
    private void requireWorker(CurrentUser user) {
        if (user == null || !user.hasRole("WORKER") || user.hasRole("ADMIN") || !tasks.activeWorker(user.id())) {
            throw denied();
        }
    }

    /** 只允许当前受派维修工处理。 */
    private static void requireAssigned(Task task,long actor) {
        if (task == null || !Objects.equals(task.assignee(),actor)) {
            throw denied();
        }
    }

    /** 返回新的工单版本与关联险情阶段。 */
    private static Map<String,Object> response(int version,Incident current) {
        return Map.of("status","PENDING_CONFIRM","version",version,"emergencyPhase",
                current == null ? "NONE" : current.state().phase());
    }

    /** 已完成的维修由事件入口继续跟踪独立险情。 */
    private static BizException followupRequired() {
        return new BizException(BizCode.CONFLICT,"TASK_ALREADY_COMPLETED","维修任务已完成；若险情仍未解除，请由授权人员在原事件中确认");
    }

    /** 返回维修任务归属错误。 */
    private static BizException denied() {
        return new BizException(BizCode.FORBIDDEN,"TASK_DENIED","仅当前受派维修工可完成该任务");
    }
}
