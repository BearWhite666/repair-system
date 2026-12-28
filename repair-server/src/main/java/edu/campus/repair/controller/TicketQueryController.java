package edu.campus.repair.controller;

import edu.campus.repair.common.dto.CurrentUser;
import edu.campus.repair.common.response.ApiResponse;
import edu.campus.repair.service.TicketQueryService;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** 工单查询入口。 */
@RestController
@RequestMapping("/api/tickets")
@RequiredArgsConstructor
public class TicketQueryController {
    private final TicketQueryService service;

    /** 工单列表。 */
    @GetMapping
    public ApiResponse<?> list(@AuthenticationPrincipal CurrentUser user, @RequestParam Map<String, String> query) {
        return ApiResponse.ok(service.list(service.scope(user, query.get("scope")), query));
    }

    /** 管理员的全量与历史查询，不能利用本人接口参数突破范围。 */
    @GetMapping("/management")
    public ApiResponse<?> managementList(@AuthenticationPrincipal CurrentUser user,
            @RequestParam Map<String, String> query) {
        return ApiResponse.ok(service.managementList(user, query));
    }

    /** 旧版服务没有管理能力端点，前端不显示尚不可用的入口。 */
    @GetMapping("/management/capability")
    public ApiResponse<?> managementCapability(@AuthenticationPrincipal CurrentUser user) {
        return ApiResponse.ok(Map.of("enabled", user.hasRole("ADMIN")));
    }

    /** 管理员的只读完整详情。 */
    @GetMapping("/management/{id}")
    public ApiResponse<?> managementDetail(@AuthenticationPrincipal CurrentUser user, @PathVariable String id) {
        return ApiResponse.ok(service.managementDetail(user, id));
    }

    /** 报修详情。 */
    @GetMapping("/{id}")
    public ApiResponse<?> detail(@AuthenticationPrincipal CurrentUser user, @PathVariable String id,
            @RequestParam(required = false) String scope) {
        return ApiResponse.ok(service.read(service.scope(user, scope), id, false));
    }

    /** 流转历史。 */
    @GetMapping("/{id}/timeline")
    public ApiResponse<?> timeline(@AuthenticationPrincipal CurrentUser user, @PathVariable String id,
            @RequestParam(required = false) String scope) {
        return ApiResponse.ok(service.read(service.scope(user, scope), id, true));
    }
}
