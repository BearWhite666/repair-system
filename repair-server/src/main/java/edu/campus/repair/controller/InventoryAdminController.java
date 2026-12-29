package edu.campus.repair.controller;

import edu.campus.repair.common.dto.CurrentUser;
import edu.campus.repair.common.dto.InventoryModels.ItemCreate;
import edu.campus.repair.common.dto.InventoryModels.ItemPatch;
import edu.campus.repair.common.dto.InventoryModels.ItemView;
import edu.campus.repair.common.dto.InventoryModels.MovementCommand;
import edu.campus.repair.common.dto.InventoryModels.MovementView;
import edu.campus.repair.common.response.ApiResponse;
import edu.campus.repair.common.response.PageResult;
import edu.campus.repair.service.InventoryService;
import java.time.Instant;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Profile;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** 管理员库存档案与不可变台账；权限由服务与管理路由共同验证。 */
@RestController
@Profile("!emergency-simulation")
@RequestMapping("/api/admin/inventory")
@RequiredArgsConstructor
public class InventoryAdminController {
    private final InventoryService service;

    /** 分页读库存台账与当前低库存列表。 */
    @GetMapping("/items")
    public ApiResponse<PageResult<ItemView>> items(@AuthenticationPrincipal CurrentUser actor,
            @RequestParam(defaultValue = "") String q, @RequestParam(required = false) Boolean enabled,
            @RequestParam(defaultValue = "false") boolean lowOnly, @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "20") int size) {
        return ApiResponse.ok(service.items(actor, q, enabled, lowOnly, page, size));
    }

    /** 新建物品规格，不允许通过此入口设置库存。 */
    @PostMapping("/items")
    public ApiResponse<ItemView> create(@AuthenticationPrincipal CurrentUser actor, @RequestBody ItemCreate command) {
        return ApiResponse.ok(service.create(actor, command));
    }

    /** 按版本修改名称、规格、阈值或启停状态。 */
    @PatchMapping("/items/{id}")
    public ApiResponse<ItemView> patch(@AuthenticationPrincipal CurrentUser actor, @PathVariable String id, @RequestBody ItemPatch command) {
        return ApiResponse.ok(service.patch(actor, InventoryService.id(id), command));
    }

    /** 按类型、SKU、工单或时间范围分页读取管理员流水。 */
    @GetMapping("/movements")
    public ApiResponse<PageResult<MovementView>> movements(@AuthenticationPrincipal CurrentUser actor,
            @RequestParam(required = false) String itemId, @RequestParam(required = false) String ticketId,
            @RequestParam(required = false) String type, @RequestParam(required = false) Instant from,
            @RequestParam(required = false) Instant to, @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "20") int size) {
        return ApiResponse.ok(service.movements(actor, itemId, ticketId, type, from, to, page, size));
    }

    /** 幂等登记一次实际出入库、盘点更正或退料。 */
    @PostMapping("/movements")
    public ApiResponse<MovementView> move(@AuthenticationPrincipal CurrentUser actor, @RequestBody MovementCommand command) {
        return ApiResponse.ok(service.move(actor, command));
    }
}
