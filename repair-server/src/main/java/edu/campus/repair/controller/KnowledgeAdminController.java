package edu.campus.repair.controller;

import edu.campus.repair.common.dto.CurrentUser;
import edu.campus.repair.common.dto.KnowledgeModels.AdminDetail;
import edu.campus.repair.common.dto.KnowledgeModels.AdminItem;
import edu.campus.repair.common.dto.KnowledgeModels.AdminVersion;
import edu.campus.repair.common.dto.KnowledgeModels.DraftRequest;
import edu.campus.repair.common.dto.KnowledgeModels.ImportResult;
import edu.campus.repair.common.dto.KnowledgeModels.IndexItem;
import edu.campus.repair.common.dto.KnowledgeModels.Kind;
import edu.campus.repair.common.dto.KnowledgeModels.RebuildRequest;
import edu.campus.repair.common.dto.KnowledgeModels.RestoreRequest;
import edu.campus.repair.common.dto.KnowledgeModels.RevisionRequest;
import edu.campus.repair.common.dto.KnowledgeModels.Stats;
import edu.campus.repair.common.error.BizException;
import edu.campus.repair.common.response.ApiResponse;
import edu.campus.repair.common.response.BizCode;
import edu.campus.repair.common.response.PageResult;
import edu.campus.repair.service.KnowledgeAdminService;
import edu.campus.repair.service.KnowledgeImportService;
import edu.campus.repair.util.UserCsv;
import java.io.IOException;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/** 管理员知识入口，角色和领域权限双重验证。 */
@RestController
@RequiredArgsConstructor
@RequestMapping("/api/admin/kb")
public class KnowledgeAdminController {
    private final KnowledgeAdminService admin;
    private final KnowledgeImportService files;

    /** 管理分页。 */
    @GetMapping("/{kind:faqs|actions}")
    public ApiResponse<PageResult<AdminItem>> page(@AuthenticationPrincipal CurrentUser actor, @PathVariable String kind,
            @RequestParam(defaultValue = "1") int page, @RequestParam(defaultValue = "20") int size,
            @RequestParam(defaultValue = "") String status, @RequestParam(defaultValue = "") String q,
            @RequestParam(required = false) String categoryId) {
        return ApiResponse.ok(admin.page(actor, kind(kind), status, q, categoryId, page, size));
    }

    /** 获取独立草稿、发布版。 */
    @GetMapping("/{kind:faqs|actions}/{id}")
    public ApiResponse<AdminDetail> detail(@AuthenticationPrincipal CurrentUser actor, @PathVariable String kind, @PathVariable long id) {
        return ApiResponse.ok(admin.detail(actor, kind(kind), id));
    }

    /** 创建草稿。 */
    @PostMapping("/{kind:faqs|actions}")
    public ResponseEntity<ApiResponse<AdminDetail>> create(@AuthenticationPrincipal CurrentUser actor,
            @PathVariable String kind, @RequestBody DraftRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.ok(admin.create(actor, kind(kind), request)));
    }

    /** 更新草稿。 */
    @PutMapping("/{kind:faqs|actions}/{id}/draft")
    public ApiResponse<AdminDetail> draft(@AuthenticationPrincipal CurrentUser actor, @PathVariable String kind,
            @PathVariable long id, @RequestBody DraftRequest request) {
        return ApiResponse.ok(admin.saveDraft(actor, kind(kind), id, request));
    }

    /** 发布草稿。 */
    @PostMapping("/{kind:faqs|actions}/{id}/publish")
    public ApiResponse<AdminDetail> publish(@AuthenticationPrincipal CurrentUser actor, @PathVariable String kind,
            @PathVariable long id, @RequestBody RevisionRequest request) {
        return ApiResponse.ok(admin.publish(actor, kind(kind), id, request.expectedRevision()));
    }

    /** 停用当前发布版。 */
    @PostMapping("/{kind:faqs|actions}/{id}/disable")
    public ApiResponse<AdminDetail> disable(@AuthenticationPrincipal CurrentUser actor, @PathVariable String kind,
            @PathVariable long id, @RequestBody RevisionRequest request) {
        return ApiResponse.ok(admin.disable(actor, kind(kind), id, request.expectedRevision()));
    }

    /** 只读的历史发布版本。 */
    @GetMapping("/{kind:faqs|actions}/{id}/versions")
    public ApiResponse<List<AdminVersion>> versions(@AuthenticationPrincipal CurrentUser actor, @PathVariable String kind,
            @PathVariable long id) {
        return ApiResponse.ok(admin.versions(actor, kind(kind), id));
    }

    /** 恢复历史内容至新版本。 */
    @PostMapping("/{kind:faqs|actions}/{id}/restore")
    public ApiResponse<AdminDetail> restore(@AuthenticationPrincipal CurrentUser actor, @PathVariable String kind,
            @PathVariable long id, @RequestBody RestoreRequest request) {
        return ApiResponse.ok(admin.restore(actor, kind(kind), id, request.expectedRevision(), request.sourceVersion()));
    }

    /** 仅未发布草稿逻辑删除。 */
    @DeleteMapping("/{kind:faqs|actions}/{id}")
    public ResponseEntity<Void> delete(@AuthenticationPrincipal CurrentUser actor, @PathVariable String kind,
            @PathVariable long id, @RequestParam Integer version) {
        admin.deleteDraft(actor, kind(kind), id, version);
        return ResponseEntity.noContent().build();
    }

    /** 安全统计分组。 */
    @GetMapping("/stats")
    public ApiResponse<Stats> stats(@AuthenticationPrincipal CurrentUser actor, @RequestParam(required = false) Instant from,
            @RequestParam(required = false) Instant to) {
        return ApiResponse.ok(admin.stats(actor, from, to));
    }

    /** 当前索引出箱状态。 */
    @GetMapping("/index")
    public ApiResponse<PageResult<IndexItem>> index(@AuthenticationPrincipal CurrentUser actor,
            @RequestParam(defaultValue = "1") int page, @RequestParam(defaultValue = "20") int size) {
        return ApiResponse.ok(admin.indexPage(actor, page, size));
    }

    /** 重建索引。 */
    @PostMapping("/index/rebuild")
    public ApiResponse<IndexItem> rebuild(@AuthenticationPrincipal CurrentUser actor, @RequestBody RebuildRequest request) {
        return ApiResponse.ok(admin.rebuild(actor, request.entryId()));
    }

    /** 单文件导入，服务端限制尺寸。 */
    @PostMapping(value = "/imports", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ApiResponse<ImportResult> imports(@AuthenticationPrincipal CurrentUser actor, @RequestParam String kind,
            @RequestParam MultipartFile file) throws IOException {
        admin.requireAdmin(actor);
        if (file.isEmpty() || file.getSize() > UserCsv.MAX_BYTES) {
            throw invalid();
        }
        String name = file.getOriginalFilename();
        String lower = name == null ? "" : name.toLowerCase(Locale.ROOT);
        if (!lower.endsWith(".csv") && !lower.endsWith(".md")) {
            throw invalid();
        }
        return ApiResponse.ok(files.importDrafts(actor, kind(kind), file.getBytes(), lower.endsWith(".md")));
    }

    /** 导出与统计不含原始阅读者数据。 */
    @GetMapping("/exports")
    public ResponseEntity<byte[]> exports(@AuthenticationPrincipal CurrentUser actor, @RequestParam String kind,
            @RequestParam(required = false) Instant from, @RequestParam(required = false) Instant to) {
        return ResponseEntity.ok().header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=knowledge.csv")
                .contentType(MediaType.parseMediaType("text/csv;charset=UTF-8"))
                .body(files.export(actor, "stats".equals(kind) ? null : kind(kind), from, to));
    }

    /** 固定路由种类。 */
    private Kind kind(String name) {
        return switch (name) {
            case "faqs" -> Kind.FAQ;
            case "actions" -> Kind.ACTION;
            default -> throw invalid();
        };
    }

    /** 文件或资源类型不合法。 */
    private BizException invalid() {
        return new BizException(BizCode.VALIDATION, "KB_INVALID", "类型或文件不符合要求");
    }
}
