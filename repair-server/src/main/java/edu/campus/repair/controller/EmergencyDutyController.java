package edu.campus.repair.controller;

import edu.campus.repair.common.dto.CurrentUser;
import edu.campus.repair.common.dto.EmergencyDutyModels.Command;
import edu.campus.repair.common.response.ApiResponse;
import edu.campus.repair.service.DispatchWorkerService;
import edu.campus.repair.service.EmergencyDutyService;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** 管理员的险情值班安排入口；与日常派单配置接口分离。 */
@RestController
@RequiredArgsConstructor
public class EmergencyDutyController {
    private final EmergencyDutyService duty;

    /** 查询排班列表、星期筛选和全周缺班区间。 */
    @GetMapping("/api/admin/dispatch/duty")
    public ApiResponse<?> list(@AuthenticationPrincipal CurrentUser user,
            @RequestParam(required = false) Boolean enabled, @RequestParam(required = false) Integer day,
            @RequestParam(defaultValue = "1") int page, @RequestParam(defaultValue = "10") int size) {
        return ApiResponse.ok(duty.list(user, enabled, day, page, size));
    }

    /** 只返回主备岗允许选择的启用维修工。 */
    @GetMapping("/api/admin/dispatch/duty/workers")
    public ApiResponse<?> workers(@AuthenticationPrincipal CurrentUser user) {
        return ApiResponse.ok(duty.workers(user));
    }

    /** 新建班次。 */
    @PostMapping("/api/admin/dispatch/duty")
    public ApiResponse<?> create(@AuthenticationPrincipal CurrentUser user, @RequestBody Command command) {
        return ApiResponse.ok(duty.save(user, null, command));
    }

    /** 版本化编辑或停用班次。 */
    @PutMapping("/api/admin/dispatch/duty/{id}")
    public ApiResponse<?> update(@AuthenticationPrincipal CurrentUser user, @PathVariable String id,
            @RequestBody Command command) {
        return ApiResponse.ok(duty.save(user, DispatchWorkerService.id(id), command));
    }
}
