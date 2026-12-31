package edu.campus.repair.controller;

import edu.campus.repair.common.dto.AssessmentModels.Page;
import edu.campus.repair.common.dto.CurrentUser;
import edu.campus.repair.common.response.ApiResponse;
import edu.campus.repair.service.AssessmentService;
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

/** 管理端只读考核入口；月度目录和看板绩效共用同一查询。 */
@RestController
@RequestMapping("/api/admin/assessment")
@RequiredArgsConstructor
public class AssessmentController {
    private final AssessmentService service;

    /** 分页查询同一事实口径下的考核指标与样本数。 */
    @GetMapping("/performance")
    public ResponseEntity<ApiResponse<Page>> performance(@AuthenticationPrincipal CurrentUser user,
            @RequestParam Map<String, String> query) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(ApiResponse.ok(service.page(user, query)));
    }

    /** 导出匹配人员全部数据，并禁止浏览器缓存敏感业务结果。 */
    @GetMapping("/export.csv")
    public ResponseEntity<byte[]> export(@AuthenticationPrincipal CurrentUser user, @RequestParam Map<String, String> query) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).contentType(MediaType.parseMediaType("text/csv;charset=UTF-8"))
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"worker-assessment.csv\"")
                .header("X-Content-Type-Options", "nosniff").body(service.csv(user, query));
    }
}
