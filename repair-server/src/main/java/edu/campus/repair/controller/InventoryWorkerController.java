package edu.campus.repair.controller;

import edu.campus.repair.common.dto.CurrentUser;
import edu.campus.repair.common.dto.InventoryModels.ItemOption;
import edu.campus.repair.common.response.ApiResponse;
import edu.campus.repair.common.response.PageResult;
import edu.campus.repair.service.InventoryService;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Profile;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** 工单范围内只读的备件选料；没有独立扣减入口。 */
@RestController
@Profile("!emergency-simulation")
@RequiredArgsConstructor
public class InventoryWorkerController {
    private final InventoryService service;

    /** 只允许当前真实受派维修工分页查可选规格和即时余量。 */
    @GetMapping("/api/worker/tasks/{id}/inventory-options")
    public ApiResponse<PageResult<ItemOption>> options(@AuthenticationPrincipal CurrentUser actor, @PathVariable String id,
            @RequestParam(defaultValue = "") String q, @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "20") int size) {
        return ApiResponse.ok(service.options(actor, InventoryService.id(id), q, page, size));
    }
}
