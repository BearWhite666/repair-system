package edu.campus.repair.controller;

import edu.campus.repair.common.dto.CurrentUser;
import edu.campus.repair.common.dto.EmergencyModels.Decision;
import edu.campus.repair.common.dto.EmergencyModels.Submission;
import edu.campus.repair.common.error.BizException;
import edu.campus.repair.common.response.ApiResponse;
import edu.campus.repair.common.response.BizCode;
import edu.campus.repair.service.EmergencyService;
import edu.campus.repair.util.TraceIdUtil;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Profile;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Isolated emergency API; routing outcomes cannot be supplied by clients. */
@RestController
@Profile("emergency-simulation & test")
@RequiredArgsConstructor
public class EmergencyController {
    private final EmergencyService service;

    /** Register a new report or escalate an owned ticket. */
    @PostMapping("/api/emergencies")
    public ResponseEntity<?> submit(@AuthenticationPrincipal CurrentUser user, @RequestBody Submission submission,
            @RequestHeader(value = "Idempotency-Key", required = false) String key) {
        ReportController.requireReporter(user);
        try {
            return ResponseEntity.accepted().body(ApiResponse.ok(service.submit(user.id(), key, submission)));
        } catch (BizException ex) {
            if (ex.code() != BizCode.TOO_MANY_REQUESTS) {
                throw ex;
            }
            return ResponseEntity.status(429).body(new ApiResponse<>(ex.code().code(), ex.getMessage(),
                    Map.of("submitted", false), TraceIdUtil.current()));
        }
    }

    /** Authorized duty queue. */
    @GetMapping("/api/admin/emergencies")
    public ApiResponse<?> list(@AuthenticationPrincipal CurrentUser user, @RequestParam(defaultValue = "1") int page) {
        return ApiResponse.ok(service.list(user, page));
    }

    /** Viewing a simulated receipt does not claim a case. */
    @GetMapping("/api/admin/emergencies/inbox")
    public ApiResponse<?> inbox(@AuthenticationPrincipal CurrentUser user) {
        return ApiResponse.ok(service.inbox(user));
    }

    /** Review text and duty state. */
    @GetMapping("/api/admin/emergencies/{id}")
    public ApiResponse<?> detail(@AuthenticationPrincipal CurrentUser user, @PathVariable long id) {
        return ApiResponse.ok(service.detail(user, id));
    }

    /** Explicit claim, review, or correction. */
    @PostMapping("/api/admin/emergencies/{id}/{action:claim|review|correct}")
    public ApiResponse<?> decide(@AuthenticationPrincipal CurrentUser user, @PathVariable long id,
            @PathVariable String action, @RequestBody Decision decision) {
        return ApiResponse.ok(service.decide(user, id, action, decision));
    }
}
