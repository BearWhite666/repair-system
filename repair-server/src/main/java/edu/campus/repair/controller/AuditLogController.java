package edu.campus.repair.controller;

import com.fasterxml.jackson.databind.JsonNode;
import edu.campus.repair.common.dto.AuditModels.Detail;
import edu.campus.repair.common.dto.AuditModels.Page;
import edu.campus.repair.common.dto.CurrentUser;
import edu.campus.repair.common.error.BizException;
import edu.campus.repair.common.response.ApiResponse;
import edu.campus.repair.common.response.BizCode;
import edu.campus.repair.service.AuditQueryService;
import java.util.LinkedHashMap;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** 管理端操作审计，只读查询及独立授权导出。 */
@RestController
@RequestMapping("/api/admin/audit-logs")
@RequiredArgsConstructor
public class AuditLogController {
    private final AuditQueryService service;

    /** 返回审计列表，不返还历史原始快照。 */
    @GetMapping
    public ResponseEntity<ApiResponse<Page>> list(@AuthenticationPrincipal CurrentUser user, @RequestParam Map<String, String> query) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(ApiResponse.ok(service.list(user, query)));
    }

    /** 返回按主键脱敏投影的审计详情。 */
    @GetMapping("/{id}")
    public ResponseEntity<ApiResponse<Detail>> detail(@AuthenticationPrincipal CurrentUser user, @PathVariable String id) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(ApiResponse.ok(service.detail(user, id)));
    }

    /** 在范围和审计校验均通过后发送 UTF-8 CSV 下载。 */
    @PostMapping("/export")
    public ResponseEntity<byte[]> export(@AuthenticationPrincipal CurrentUser user, @RequestBody JsonNode body) {
        byte[] data;
        try {
            data = service.export(user, filters(body));
        } catch (BizException ex) {
            service.recordExportFailure(ex.code());
            throw ex;
        } catch (RuntimeException ex) {
            service.recordExportFailure(BizCode.INTERNAL);
            throw ex;
        }
        return ResponseEntity.ok().contentType(MediaType.parseMediaType("text/csv;charset=UTF-8"))
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"audit-logs.csv\"")
                .header(HttpHeaders.CACHE_CONTROL, "no-store")
                .header("X-Content-Type-Options", "nosniff")
                .body(data);
    }

    /** 仅把 JSON 字符串或整数投影给统一筛选校验器。 */
    private Map<String, String> filters(JsonNode input) {
        if (input == null || !input.isObject() || input.size() > 8) {
            throw invalid();
        }
        Map<String, String> fields = new LinkedHashMap<>();
        input.fields().forEachRemaining(field -> {
            JsonNode value = field.getValue();
            if (value == null || !(value.isTextual() || value.isIntegralNumber())) {
                throw invalid();
            }
            fields.put(field.getKey(), value.asText());
        });
        return fields;
    }

    /** 返回统一参数错误，不回显原始输入。 */
    private BizException invalid() {
        return new BizException(BizCode.VALIDATION, "AUDIT_FILTER_INVALID", "导出筛选条件格式不正确");
    }
}
