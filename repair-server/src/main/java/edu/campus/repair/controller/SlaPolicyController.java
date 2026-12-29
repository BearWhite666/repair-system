package edu.campus.repair.controller;

import edu.campus.repair.common.dto.CurrentUser;
import edu.campus.repair.common.response.ApiResponse;
import edu.campus.repair.service.SlaService;
import edu.campus.repair.service.SlaService.PolicyUpdate;
import edu.campus.repair.service.SlaService.PolicyView;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Profile;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** 管理员在已有调度页面读写自动改派开关。 */
@RestController
@Profile("!emergency-simulation")
@RequestMapping("/api/admin/dispatch/sla-policy")
@RequiredArgsConstructor
public class SlaPolicyController {
    private final SlaService service;

    /** 返回持久开关、当前生效时点及页面所需版本。 */
    @GetMapping
    public ApiResponse<PolicyView> settings(@AuthenticationPrincipal CurrentUser user) {
        return ApiResponse.ok(service.settings(user));
    }

    /** 更改开关不会追溯生效前过期的工单。 */
    @PutMapping
    public ApiResponse<PolicyView> update(@AuthenticationPrincipal CurrentUser user, @RequestBody PolicyUpdate command) {
        return ApiResponse.ok(service.updateSettings(user, command));
    }
}
