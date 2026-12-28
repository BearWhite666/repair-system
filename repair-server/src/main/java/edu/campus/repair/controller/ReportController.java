package edu.campus.repair.controller;

import edu.campus.repair.common.dto.CurrentUser;
import edu.campus.repair.common.dto.ReportModels.Form;
import edu.campus.repair.common.error.BizException;
import edu.campus.repair.common.response.ApiResponse;
import edu.campus.repair.common.response.BizCode;
import edu.campus.repair.service.ReportService;
import edu.campus.repair.service.RulePrefillService;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** 报修人接口。 */
@RestController
@RequestMapping("/api/reports")
@RequiredArgsConstructor
public class ReportController {
    private final ReportService reports;
    private final RulePrefillService prefill;
    private final org.springframework.core.env.Environment environment;

    /** 校验报修角色。 */
    static void requireReporter(CurrentUser user) {
        if (user == null || !user.roles().contains("REPORTER")) {
            throw new BizException(BizCode.FORBIDDEN, "REPORTER_REQUIRED", "仅报修人可以提交");
        }
    }

    /** 表单初始化。 */
    @GetMapping("/form-options")
    public ApiResponse<?> options(@AuthenticationPrincipal CurrentUser user) {
        requireReporter(user);
        return ApiResponse.ok(reports.options());
    }

    /** 只读预填。 */
    @PostMapping("/prefill")
    public ApiResponse<?> suggest(@RequestBody Map<String, String> body, @AuthenticationPrincipal CurrentUser user) {
        requireReporter(user);
        return ApiResponse.ok(prefill.suggest(body.get("description")));
    }

    /** 提交工单。 */
    @PostMapping
    public ResponseEntity<ApiResponse<Map<String, Object>>> create(@RequestBody Form form, @AuthenticationPrincipal CurrentUser user,
            @RequestHeader(value = "Idempotency-Key", required = false) String key) {
        requireReporter(user);
        // 仅保持既有双 profile 隔离演练的历史协议；正式普通入口不能绕过紧急确认。
        if ("HIGH".equals(form.priority()) && !environment.acceptsProfiles(
                org.springframework.core.env.Profiles.of("test & emergency-simulation"))) {
            throw new BizException(BizCode.VALIDATION, "EMERGENCY_CONFIRM_REQUIRED", "请确认紧急报修");
        }
        return ResponseEntity.status(201).body(ApiResponse.ok(reports.create(user.id(), form, key)));
    }
}
