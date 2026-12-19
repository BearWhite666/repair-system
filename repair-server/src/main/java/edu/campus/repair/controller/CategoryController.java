package edu.campus.repair.controller;

import edu.campus.repair.common.dto.CategoryCreateRequest;
import edu.campus.repair.common.dto.CategoryUpdateRequest;
import edu.campus.repair.common.dto.CategoryStatusRequest;
import edu.campus.repair.common.dto.CategoryView;
import edu.campus.repair.common.dto.CategoryOption;
import edu.campus.repair.common.dto.CurrentUser;
import edu.campus.repair.common.response.ApiResponse;
import edu.campus.repair.common.response.PageResult;
import edu.campus.repair.service.CategoryService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import java.util.List;

/** 分类接口，管理路径由全局 ADMIN 规则保护。 */
@RestController
@RequiredArgsConstructor
public class CategoryController {
    private final CategoryService service;

    /** @return 当前启用分类 */
    @GetMapping("/api/categories")
    public ApiResponse<List<CategoryOption>> options() {
        return ApiResponse.ok(service.listEnabled());
    }

    /** @param page 页码 @param size 页大小 @param q 名称 @param status 状态 @return 管理分页 */
    @GetMapping("/api/admin/categories")
    public ApiResponse<PageResult<CategoryView>> page(@RequestParam(defaultValue = "1") int page,
                                                     @RequestParam(defaultValue = "20") int size,
                                                     @RequestParam(defaultValue = "") String q,
                                                     @RequestParam(defaultValue = "") String status) {
        return ApiResponse.ok(service.page(page, size, q, status));
    }

    /** @param request 输入 @param user 操作人 @return 新分类 */
    @PostMapping("/api/admin/categories")
    public ResponseEntity<ApiResponse<CategoryView>> create(@RequestBody CategoryCreateRequest request,
                                                            @AuthenticationPrincipal CurrentUser user) {
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.ok(service.create(request, user.id())));
    }

    /** @param id ID @param request 输入 @param user 操作人 @return 保存结果 */
    @PutMapping("/api/admin/categories/{id}")
    public ApiResponse<CategoryView> update(@PathVariable long id, @RequestBody CategoryUpdateRequest request,
                                            @AuthenticationPrincipal CurrentUser user) {
        return ApiResponse.ok(service.update(id, request, user.id()));
    }

    /** @param id ID @param request 目标状态 @param user 操作人 @return 空响应 */
    @PatchMapping("/api/admin/categories/{id}/status")
    public ResponseEntity<Void> status(@PathVariable long id, @RequestBody CategoryStatusRequest request,
                                       @AuthenticationPrincipal CurrentUser user) {
        service.changeStatus(id, request.status(), request.version(), user.id());
        return ResponseEntity.noContent().build();
    }

    /** @param id ID @param version 版本 @param user 操作人 @return 空响应 */
    @DeleteMapping("/api/admin/categories/{id}")
    public ResponseEntity<Void> delete(@PathVariable long id, @RequestParam long version,
                                       @AuthenticationPrincipal CurrentUser user) {
        service.delete(id, version, user.id());
        return ResponseEntity.noContent().build();
    }
}
