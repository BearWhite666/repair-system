package edu.campus.repair.controller;

import edu.campus.repair.common.dto.CurrentUser;
import edu.campus.repair.common.dto.UserAdminModels.Actor;
import edu.campus.repair.common.dto.UserAdminModels.Edit;
import edu.campus.repair.common.dto.UserAdminModels.Job;
import edu.campus.repair.common.dto.UserAdminModels.Organization;
import edu.campus.repair.common.dto.UserAdminModels.BuildingOption;
import edu.campus.repair.common.dto.UserAdminModels.Reset;
import edu.campus.repair.common.dto.UserAdminModels.Row;
import edu.campus.repair.common.dto.UserAdminModels.Status;
import edu.campus.repair.common.dto.UserAdminModels.User;
import edu.campus.repair.common.dto.UserAdminModels.Version;
import edu.campus.repair.common.error.BizException;
import edu.campus.repair.common.response.ApiResponse;
import edu.campus.repair.common.response.BizCode;
import edu.campus.repair.common.response.PageResult;
import edu.campus.repair.service.UserAdminService;
import edu.campus.repair.service.UserImportService;
import edu.campus.repair.util.TraceIdUtil;
import edu.campus.repair.util.UserCsv;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.util.List;

/** User administration; global security configuration gates /api/admin paths. */
@RestController
@RequestMapping("/api/admin/users")
@RequiredArgsConstructor
public class UserAdminController {
    private final UserAdminService service;
    private final UserImportService imports;

    /** List users with filters. */
    @GetMapping
    public ApiResponse<PageResult<User>> list(@RequestParam(defaultValue = "") String role,
            @RequestParam(defaultValue = "") String status, @RequestParam(defaultValue = "") String q,
            @RequestParam(defaultValue = "") String personType, @RequestParam(defaultValue = "") String department,
            @RequestParam(defaultValue = "1") int page, @RequestParam(defaultValue = "20") int size) {
        return ApiResponse.ok(service.list(role, status, q, personType, department, page, size));
    }

    /** Load profile details for editing. */
    @GetMapping("/{id}")
    public ApiResponse<User> details(@PathVariable long id) {
        return ApiResponse.ok(service.detail(id));
    }

    /** List permitted organization codes for number issuance. */
    @GetMapping("/numbering-options")
    public ApiResponse<List<Organization>> options() {
        return ApiResponse.ok(service.organizations());
    }

    @GetMapping("/building-options")
    public ApiResponse<List<BuildingOption>> buildingOptions() {
        return ApiResponse.ok(service.buildingOptions());
    }

    /** Create an account. */
    @PostMapping
    public ResponseEntity<ApiResponse<User>> create(@RequestBody Edit edit,
            @AuthenticationPrincipal CurrentUser current, HttpServletRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.ok(service.create(edit, actor(current, request))));
    }

    /** Edit a versioned record. */
    @PutMapping("/{id}")
    public ApiResponse<User> edit(@PathVariable long id, @RequestBody Edit edit,
            @AuthenticationPrincipal CurrentUser current, HttpServletRequest request) {
        return ApiResponse.ok(service.edit(id, edit, actor(current, request)));
    }

    /** Change account status. */
    @PatchMapping("/{id}/status")
    public ResponseEntity<Void> status(@PathVariable long id, @RequestBody Status status,
            @AuthenticationPrincipal CurrentUser current, HttpServletRequest request) {
        service.changeStatus(id, status.status(), status.version(), actor(current, request));
        return ResponseEntity.noContent().build();
    }

    /** Reset a password and require a fresh password at the next login. */
    @PostMapping("/{id}/reset-password")
    public ApiResponse<Reset> reset(@PathVariable long id, @RequestBody Version body,
            @AuthenticationPrincipal CurrentUser current, HttpServletRequest request) {
        return ApiResponse.ok(service.reset(id, body.version(), actor(current, request)));
    }

    /** Start a background import. */
    @PostMapping("/import")
    public ResponseEntity<ApiResponse<Job>> start(@RequestParam MultipartFile file,
            @RequestHeader(value = "Idempotency-Key", required = false) String key,
            @AuthenticationPrincipal CurrentUser current, HttpServletRequest request) throws IOException {
        if (file.getSize() > UserCsv.MAX_BYTES) {
            throw new BizException(BizCode.VALIDATION, "FILE_TOO_LARGE", "CSV file must not exceed 2 MiB");
        }
        return ResponseEntity.accepted()
                .body(ApiResponse.ok(imports.submit(file.getBytes(), key, actor(current, request))));
    }

    /** List this administrator's import history. */
    @GetMapping("/imports")
    public ApiResponse<PageResult<Job>> jobs(@AuthenticationPrincipal CurrentUser current,
            @RequestParam(defaultValue = "1") int page, @RequestParam(defaultValue = "20") int size) {
        return ApiResponse.ok(imports.list(current.id(), page, size));
    }

    /** Read import progress. */
    @GetMapping("/imports/{id}")
    public ApiResponse<Job> progress(@PathVariable String id, @AuthenticationPrincipal CurrentUser current) {
        return ApiResponse.ok(imports.state(id, current.id()));
    }

    /** Page the result of each imported row. */
    @GetMapping("/imports/{id}/rows")
    public ApiResponse<PageResult<Row>> rows(@PathVariable String id, @AuthenticationPrincipal CurrentUser current,
            @RequestParam(defaultValue = "1") int page, @RequestParam(defaultValue = "20") int size) {
        return ApiResponse.ok(imports.rows(id, current.id(), false, page, size));
    }

    /** Page the CSV row errors. */
    @GetMapping("/imports/{id}/errors")
    public ApiResponse<PageResult<Row>> errors(@PathVariable String id, @AuthenticationPrincipal CurrentUser current,
            @RequestParam(defaultValue = "1") int page, @RequestParam(defaultValue = "20") int size) {
        return ApiResponse.ok(imports.rows(id, current.id(), true, page, size));
    }

    /** Capture trusted request metadata without accepting a forwarded address from the client. */
    private Actor actor(CurrentUser current, HttpServletRequest request) {
        return new Actor(current.id(), cap(request.getRemoteAddr(), 45), cap(request.getHeader("User-Agent"), 512),
                cap(TraceIdUtil.current(), 64));
    }

    /** Bound data destined for the audit table. */
    private String cap(String value, int n) {
        return value == null || value.length() <= n ? value : value.substring(0, n);
    }
}
