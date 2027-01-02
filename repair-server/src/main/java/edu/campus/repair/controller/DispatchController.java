package edu.campus.repair.controller;

import edu.campus.repair.common.dto.CurrentUser;
import edu.campus.repair.common.dto.TaskRequestModels.LoadConfirmation;
import edu.campus.repair.common.error.BizException;
import edu.campus.repair.common.response.ApiResponse;
import edu.campus.repair.common.response.BizCode;
import edu.campus.repair.service.DispatchDelivery;
import edu.campus.repair.service.DispatchService;
import edu.campus.repair.service.DispatchWorkerService;
import edu.campus.repair.service.TicketQueryService;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Admin, worker and notification entry points for the dispatch slice. */
@RestController
@RequiredArgsConstructor
public class DispatchController {
    private final DispatchService dispatch;
    private final DispatchWorkerService workers;
    private final DispatchDelivery delivery;
    private final TicketQueryService tickets;

    /** 未指定维修工时仅重试自动派单，已确认的负载仅适用于点名派单。 */
    public record Assignment(Integer version, String workerId, LoadConfirmation confirmedLoad) { }

    /** Worker self-service command; identity is never supplied by the request body. */
    public record Duty(Boolean onDuty) { }

    /** Read the administrator's pending dispatch queue. */
    @GetMapping("/api/admin/dispatch/queue")
    public ApiResponse<?> queue(@RequestParam(required = false) String reason,
            @RequestParam(required = false) String categoryId, @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "15") int size) {
        return ApiResponse.ok(dispatch.queue(reason, categoryId == null ? null : DispatchWorkerService.id(categoryId),
                page, size));
    }

    /** 通知深链接的待派工单必须仍在管理员当前队列。 */
    @GetMapping("/api/admin/dispatch/queue/{id}")
    public ApiResponse<?> queueOne(@PathVariable String id) {
        return ApiResponse.ok(dispatch.queueOne(DispatchWorkerService.id(id)));
    }

    /** Read recent committed dispatch decisions. */
    @GetMapping("/api/admin/dispatch/history")
    public ApiResponse<?> history() {
        return ApiResponse.ok(dispatch.history());
    }

    /** Read currently eligible candidates for a pending ticket. */
    @GetMapping("/api/admin/tickets/{id}/dispatch-candidates")
    public ApiResponse<?> candidates(@PathVariable String id) {
        return ApiResponse.ok(dispatch.candidates(DispatchWorkerService.id(id)));
    }

    /** Manually assign the selected candidate, or retry automatic selection for a single ticket. */
    @PostMapping("/api/admin/tickets/{id}/dispatch")
    public ApiResponse<?> assign(@AuthenticationPrincipal CurrentUser user, @PathVariable String id,
            @RequestBody Assignment command) {
        if (command.version() == null || command.version() < 0) {
            throw new BizException(BizCode.VALIDATION, "VERSION_REQUIRED", "请刷新工单后再派单");
        }
        return ApiResponse.ok(dispatch.manual(DispatchWorkerService.id(id), command.version(),
                command.workerId() == null ? null : DispatchWorkerService.id(command.workerId()), user.id(),
                command.confirmedLoad()));
    }

    /** List worker account projections for dispatch configuration. */
    @GetMapping("/api/admin/dispatch/workers")
    public ApiResponse<?> workers(@RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "30") int size) {
        return ApiResponse.ok(workers.list(page, size));
    }

    /** Read the selected worker's dispatch configuration. */
    @GetMapping("/api/admin/dispatch/workers/{id}")
    public ApiResponse<?> setup(@PathVariable String id) {
        return ApiResponse.ok(workers.setup(DispatchWorkerService.id(id)));
    }

    /** Save dispatch configuration, not identity or authorization. */
    @PutMapping("/api/admin/dispatch/workers/{id}")
    public ApiResponse<?> configure(@AuthenticationPrincipal CurrentUser user, @PathVariable String id,
            @RequestBody DispatchWorkerService.Setup command) {
        return ApiResponse.ok(workers.save(DispatchWorkerService.id(id), command, user.id()));
    }

    /** Read the actor's own worker duty state. */
    @GetMapping("/api/worker/me/duty")
    public ApiResponse<?> duty(@AuthenticationPrincipal CurrentUser user) {
        requireWorker(user);
        return ApiResponse.ok(workers.duty(user.id()));
    }

    /** Change only the actor's own duty state. */
    @PutMapping("/api/worker/me/duty")
    public ApiResponse<?> duty(@AuthenticationPrincipal CurrentUser user, @RequestBody Duty command) {
        requireWorker(user);
        return ApiResponse.ok(workers.changeDuty(user.id(), command.onDuty()));
    }

    /** Reuse the existing work-order query with worker-only scope, even for users with multiple roles. */
    @GetMapping("/api/worker/tasks")
    public ApiResponse<?> tasks(@AuthenticationPrincipal CurrentUser user, @RequestParam Map<String, String> query) {
        requireWorker(user);
        return ApiResponse.ok(tickets.list(tickets.workerScope(user), query));
    }

    /** 精确返回该维修工有权查看的目标，不受同账号其他角色的权限扩大。 */
    @GetMapping("/api/worker/tasks/{id}")
    public ApiResponse<?> task(@AuthenticationPrincipal CurrentUser user, @PathVariable String id) {
        requireWorker(user);
        return ApiResponse.ok(tickets.readWorkerTarget(user, id));
    }

    /** 维修工流转记录使用与当前任务详情完全相同的授权范围。 */
    @GetMapping("/api/worker/tasks/{id}/timeline")
    public ApiResponse<?> taskTimeline(@AuthenticationPrincipal CurrentUser user, @PathVariable String id) {
        requireWorker(user);
        return ApiResponse.ok(tickets.readWorkerTimeline(user, id));
    }

    /** Read only the actor's own notifications. */
    @GetMapping("/api/notifications")
    public ApiResponse<?> notifications(@AuthenticationPrincipal CurrentUser user) {
        return ApiResponse.ok(delivery.notifications(user));
    }

    /** 标记本人通知已读；自动标读可指定点击时的代际，旧请求仍保持兼容。 */
    @PutMapping("/api/notifications/{id}/read")
    public ApiResponse<?> read(@AuthenticationPrincipal CurrentUser user, @PathVariable String id,
            @RequestParam(required = false) String createdSeq) {
        delivery.markRead(DispatchWorkerService.id(id), user.id(), createdSeq);
        return ApiResponse.ok(Map.of("read", true));
    }

    private static void requireWorker(CurrentUser user) {
        if (user == null || !user.hasRole("WORKER")) {
            throw new BizException(BizCode.FORBIDDEN, "WORKER_REQUIRED", "仅维修工可访问");
        }
    }
}
