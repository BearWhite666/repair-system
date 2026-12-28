package edu.campus.repair.controller;

import edu.campus.repair.common.dto.CurrentUser;
import edu.campus.repair.common.dto.ProductionEmergencyModels.Decision;
import edu.campus.repair.common.dto.ProductionEmergencyModels.Submission;
import edu.campus.repair.common.error.BizException;
import edu.campus.repair.common.response.ApiResponse;
import edu.campus.repair.common.response.BizCode;
import edu.campus.repair.service.DispatchWorkerService;
import edu.campus.repair.service.ProductionEmergencyService;
import edu.campus.repair.util.TraceIdUtil;
import java.io.IOException;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Profile;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/** 正式险情入口，与仅供历史隔离演练的 Controller 互斥。 */
@RestController
@Profile("!emergency-simulation")
@RequiredArgsConstructor
public class ProductionEmergencyController {
    private final ProductionEmergencyService service;

    /** 正常客户端先读取实际业务能力，不以构建模式猜测服务是否可用。 */
    @GetMapping("/api/emergencies/capability")
    public ApiResponse<?> capability(@AuthenticationPrincipal CurrentUser user) {
        return ApiResponse.ok(service.capability(user));
    }

    /** 为本人原工单上传一张尚未随险情提交的现场照片。 */
    @PostMapping(path = "/api/emergencies/tickets/{ticketId}/photos", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ApiResponse<?> uploadPhoto(@AuthenticationPrincipal CurrentUser user, @PathVariable String ticketId,
            @RequestParam("file") MultipartFile file) throws IOException {
        ReportController.requireReporter(user);
        return ApiResponse.ok(service.uploadPhoto(user.id(), DispatchWorkerService.id(ticketId), file));
    }

    /** 明确紧急确认后登记；限流失败必须明确返回未提交。 */
    @PostMapping("/api/emergencies")
    public ResponseEntity<?> submit(@AuthenticationPrincipal CurrentUser user,@RequestBody Submission submission,
            @RequestHeader(value = "Idempotency-Key",required = false) String key) {
        ReportController.requireReporter(user);
        try {
            return ResponseEntity.accepted().body(ApiResponse.ok(service.submit(user.id(),key,submission)));
        } catch (BizException ex) {
            if (ex.code() != BizCode.TOO_MANY_REQUESTS) {
                throw ex;
            }
            return ResponseEntity.status(429).body(new ApiResponse<>(ex.code().code(),ex.getMessage(),
                    Map.of("submitted",false),TraceIdUtil.current()));
        }
    }

    /** 管理员全量在办列表；当前责任维修工仅获本人范围。 */
    @GetMapping("/api/admin/emergencies")
    public ApiResponse<?> list(@AuthenticationPrincipal CurrentUser user,@RequestParam(defaultValue = "1") int page) {
        return ApiResponse.ok(service.list(user,page));
    }

    /** 维修工工作台的本人险情责任任务。 */
    @GetMapping("/api/worker/me/emergencies")
    public ApiResponse<?> worker(@AuthenticationPrincipal CurrentUser user,@RequestParam(defaultValue = "1") int page) {
        if (user == null || !user.hasRole("WORKER") || user.hasRole("ADMIN")) {
            throw new BizException(BizCode.FORBIDDEN,"WORKER_REQUIRED","仅维修工可访问");
        }
        return ApiResponse.ok(service.list(user,page));
    }

    /** 本人真实站内通知，读取不是接管。 */
    @GetMapping("/api/admin/emergencies/inbox")
    public ApiResponse<?> inbox(@AuthenticationPrincipal CurrentUser user) {
        return ApiResponse.ok(service.inbox(user));
    }

    /** 各管理页读取本人真实险情红点和收件列表，保留独立导入通知。 */
    @GetMapping("/api/admin/emergencies/notifications")
    public ApiResponse<?> notificationSummary(@AuthenticationPrincipal CurrentUser user) {
        return ApiResponse.ok(service.notificationSummary(user));
    }

    /** 事件详情按实时责任授权。 */
    @GetMapping("/api/admin/emergencies/{id}")
    public ApiResponse<?> detail(@AuthenticationPrincipal CurrentUser user,@PathVariable String id) {
        return ApiResponse.ok(service.detail(user,DispatchWorkerService.id(id)));
    }

    /** 当前已授权交接者所用的最小维修工候选目录。 */
    @GetMapping("/api/admin/emergencies/{id}/handover-targets")
    public ApiResponse<?> handoverTargets(@AuthenticationPrincipal CurrentUser user,@PathVariable String id) {
        return ApiResponse.ok(service.handoverTargets(user,DispatchWorkerService.id(id)));
    }

    /** 需版本化的接管、审核、纠正或明确交接。 */
    @PostMapping("/api/admin/emergencies/{id}/{action:claim|review|correct|handover}")
    public ApiResponse<?> decide(@AuthenticationPrincipal CurrentUser user,@PathVariable String id,
            @PathVariable String action,@RequestBody Decision decision) {
        return ApiResponse.ok(service.decide(user,DispatchWorkerService.id(id),action,decision));
    }
}
