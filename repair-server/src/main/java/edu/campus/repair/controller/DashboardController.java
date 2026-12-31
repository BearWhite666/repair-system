package edu.campus.repair.controller;

import edu.campus.repair.common.dto.CurrentUser;
import edu.campus.repair.common.dto.DashboardModels.Options;
import edu.campus.repair.common.dto.DashboardModels.Overview;
import edu.campus.repair.common.response.ApiResponse;
import edu.campus.repair.service.DashboardService;
import java.util.HashMap;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** 工单看板与受相同授权、筛选约束的导出。 */
@RestController
@RequestMapping("/api/admin/dashboard")
@RequiredArgsConstructor
public class DashboardController {
    private final DashboardService service;

    /** 返回可筛选维度。 */
    @GetMapping("/options")
    public ResponseEntity<ApiResponse<Options>> options(@AuthenticationPrincipal CurrentUser actor) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(ApiResponse.ok(service.options(actor)));
    }

    /** 返回唯一工单统计与趋势。 */
    @GetMapping
    public ResponseEntity<ApiResponse<Overview>> overview(@AuthenticationPrincipal CurrentUser actor, @RequestParam Map<String, String> query) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(ApiResponse.ok(service.overview(actor, query)));
    }

    /** 返回真正的 XLSX 或 UTF-8 CSV；不可缓存。 */
    @GetMapping("/export")
    public ResponseEntity<byte[]> export(@AuthenticationPrincipal CurrentUser actor, @RequestParam Map<String, String> query) {
        var filters = new HashMap<>(query);
        String format = filters.getOrDefault("format", "csv");
        filters.remove("format");
        byte[] content = service.export(actor, filters, format);
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .contentType(MediaType.parseMediaType("csv".equals(format) ? "text/csv;charset=UTF-8"
                        : "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"))
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"dashboard-tickets." + format + "\"")
                .header("X-Content-Type-Options", "nosniff").body(content);
    }
}
