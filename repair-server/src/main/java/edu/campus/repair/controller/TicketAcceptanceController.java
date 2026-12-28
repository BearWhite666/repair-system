package edu.campus.repair.controller;

import edu.campus.repair.common.dto.CurrentUser;
import edu.campus.repair.common.response.ApiResponse;
import edu.campus.repair.service.DispatchWorkerService;
import edu.campus.repair.service.TicketAcceptanceService;
import edu.campus.repair.service.TicketAcceptanceService.Confirmation;
import edu.campus.repair.service.TicketAcceptanceService.Result;
import edu.campus.repair.service.TicketAcceptanceService.Rework;
import java.io.IOException;
import java.util.Map;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.multipart.MultipartFile;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Profile;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** 正式应用的原报修人工单验收入口。 */
@RestController
@RequestMapping("/api/tickets/{id}")
@Profile("!emergency-simulation")
@RequiredArgsConstructor
public class TicketAcceptanceController {
    private final TicketAcceptanceService service;

    /** 验收当前轮次并完成工单。 */
    @PostMapping("/confirm")
    public ApiResponse<Result> confirm(@AuthenticationPrincipal CurrentUser user, @PathVariable String id,
            @RequestBody(required = false) Confirmation command) {
        return ApiResponse.ok(service.confirm(user, DispatchWorkerService.id(id), command));
    }

    /** 暂存当前验收轮次的返工照片，仅原报修人可上传。 */
    @PostMapping("/rework/uploads")
    public ApiResponse<Map<String,String>> upload(@AuthenticationPrincipal CurrentUser user, @PathVariable String id,
            @RequestParam int version, @RequestParam MultipartFile file) throws IOException {
        return ApiResponse.ok(service.upload(user, DispatchWorkerService.id(id), version, file));
    }

    /** 将工单退回原维修工处理。 */
    @PostMapping("/rework")
    public ApiResponse<Result> rework(@AuthenticationPrincipal CurrentUser user, @PathVariable String id,
            @RequestBody(required = false) Rework command) {
        return ApiResponse.ok(service.rework(user, DispatchWorkerService.id(id), command));
    }
}
