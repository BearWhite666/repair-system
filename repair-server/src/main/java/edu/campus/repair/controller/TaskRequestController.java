package edu.campus.repair.controller;

import edu.campus.repair.common.dto.CurrentUser;
import edu.campus.repair.common.dto.TaskRequestModels.Decision;
import edu.campus.repair.common.dto.TaskRequestModels.Evidence;
import edu.campus.repair.common.dto.TaskRequestModels.Reassign;
import edu.campus.repair.common.dto.TaskRequestModels.ReturnTask;
import edu.campus.repair.common.dto.TaskRequestModels.Submit;
import edu.campus.repair.common.response.ApiResponse;
import edu.campus.repair.service.TaskRequestService;
import java.io.IOException;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Profile;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/** 转派、协办与直接改派入口；所有鉴权和事务状态校验由应用服务统一执行。 */
@RestController
@Profile("!emergency-simulation")
@RequiredArgsConstructor
public class TaskRequestController {
    private final TaskRequestService service;

    /** 允许旧版前端和后端并存，不以请求报错冒充可用能力。 */
    @GetMapping("/api/worker/tasks/assignment/capability")
    public ApiResponse<?> workerCapability(@AuthenticationPrincipal CurrentUser user) {
        return ApiResponse.ok(Map.of("enabled", user.hasRole("WORKER") && !user.hasRole("ADMIN")));
    }

    /** 管理调度页仅在此版本提供可办理分段。 */
    @GetMapping("/api/admin/task-requests/capability")
    public ApiResponse<?> adminCapability() {
        return ApiResponse.ok(Map.of("enabled", true));
    }

    /** 当前负责人查询本人申请与候选。 */
    @GetMapping("/api/worker/tasks/{id}/assignment")
    public ApiResponse<?> worker(@AuthenticationPrincipal CurrentUser user, @PathVariable String id) {
        return ApiResponse.ok(service.worker(user, TaskRequestService.id(id)));
    }

    /** 提交当前工单的转派或者协办申请。 */
    @PostMapping("/api/worker/tasks/{id}/requests")
    public ApiResponse<?> submit(@AuthenticationPrincipal CurrentUser user, @PathVariable String id,
            @RequestBody Submit command) {
        return ApiResponse.ok(service.submit(user, TaskRequestService.id(id), command));
    }

    /** 退回当前工单并恢复待派。 */
    @PostMapping("/api/worker/tasks/{id}/return")
    public ApiResponse<?> returnTask(@AuthenticationPrincipal CurrentUser user, @PathVariable String id,
            @RequestBody ReturnTask command) {
        return ApiResponse.ok(service.returnTask(user, TaskRequestService.id(id), command));
    }

    /** 读取待审批队列。 */
    @GetMapping("/api/admin/task-requests")
    public ApiResponse<?> approvals(@AuthenticationPrincipal CurrentUser user,
            @RequestParam(required = false) String type, @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "15") int size) {
        return ApiResponse.ok(service.approvalQueue(user, type, page, size));
    }

    /** 读取一个精确待审目标或其当前只读结果。 */
    @GetMapping("/api/admin/task-requests/{id}")
    public ApiResponse<?> approval(@AuthenticationPrincipal CurrentUser user, @PathVariable String id) {
        return ApiResponse.ok(service.approval(user, TaskRequestService.id(id)));
    }

    /** 审批按钮提交展示过的工单版本。 */
    @PostMapping("/api/admin/task-requests/{id}/decision")
    public ApiResponse<?> decide(@AuthenticationPrincipal CurrentUser user, @PathVariable String id,
            @RequestBody Decision command) {
        return ApiResponse.ok(service.decide(user, TaskRequestService.id(id), command));
    }

    /** 拿到在办改派目录。 */
    @GetMapping("/api/admin/task-reassignments")
    public ApiResponse<?> reassignments(@AuthenticationPrincipal CurrentUser user,
            @RequestParam(defaultValue = "1") int page, @RequestParam(defaultValue = "15") int size) {
        return ApiResponse.ok(service.reassignQueue(user, page, size));
    }

    /** 查一个在办工单，包括待审冲突与当前合规候选。 */
    @GetMapping("/api/admin/task-reassignments/{id}")
    public ApiResponse<?> reassignable(@AuthenticationPrincipal CurrentUser user, @PathVariable String id) {
        return ApiResponse.ok(service.reassignable(user, TaskRequestService.id(id)));
    }

    /** 管理员不经过申请直接替换当前负责人。 */
    @PostMapping("/api/admin/task-reassignments/{id}")
    public ApiResponse<?> reassign(@AuthenticationPrincipal CurrentUser user, @PathVariable String id,
            @RequestBody Reassign command) {
        return ApiResponse.ok(service.reassign(user, TaskRequestService.id(id), command));
    }

    /** 当前协办人暂存一张图片；没有归属则拒绝。 */
    @PostMapping("/api/worker/tasks/{id}/collaboration/uploads")
    public ApiResponse<?> upload(@AuthenticationPrincipal CurrentUser user, @PathVariable String id,
            @RequestParam int version, @RequestParam("file") MultipartFile file) throws IOException {
        return ApiResponse.ok(service.upload(user, TaskRequestService.id(id), version, file));
    }

    /** 将协办照片绑定在独立的处理日志，不申请完工。 */
    @PostMapping("/api/worker/tasks/{id}/collaboration/evidence")
    public ApiResponse<?> evidence(@AuthenticationPrincipal CurrentUser user, @PathVariable String id,
            @RequestBody Evidence command) {
        return ApiResponse.ok(service.evidence(user, TaskRequestService.id(id), command));
    }
}
