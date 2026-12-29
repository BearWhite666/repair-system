package edu.campus.repair.controller;

import edu.campus.repair.common.dto.CurrentUser;
import edu.campus.repair.common.dto.TicketReviewData.Availability;
import edu.campus.repair.common.dto.TicketReviewData.Followup;
import edu.campus.repair.common.dto.TicketReviewData.FollowupPage;
import edu.campus.repair.common.dto.TicketReviewData.Review;
import edu.campus.repair.common.dto.TicketReviewData.Summary;
import edu.campus.repair.common.response.ApiResponse;
import edu.campus.repair.service.DispatchWorkerService;
import edu.campus.repair.service.ReviewFollowupService;
import edu.campus.repair.service.TicketReviewService;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Profile;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** 报修人评价及管理员内部回访入口。 */
@RestController
@RequestMapping("/api/tickets")
@Profile("!emergency-simulation")
@RequiredArgsConstructor
public class TicketReviewController {
    private final TicketReviewService reviews;
    private final ReviewFollowupService followups;

    /** 报修人及管理员按授权读取评分。 */
    @GetMapping("/{id}/review")
    public ApiResponse<Availability> review(@AuthenticationPrincipal CurrentUser user, @PathVariable String id) {
        return ApiResponse.ok(reviews.findVisible(user, DispatchWorkerService.id(id)));
    }

    /** 报修人仅可对本人已完成的工单补评一次。 */
    @PostMapping("/{id}/review")
    public ApiResponse<Review> submit(@AuthenticationPrincipal CurrentUser user, @PathVariable String id,
            @RequestBody(required = false) TicketReviewService.Command command) {
        return ApiResponse.ok(reviews.submitAfterCompletion(user, DispatchWorkerService.id(id), command));
    }

    /** 管理员查看指定回访状态的队列与数量。 */
    @GetMapping("/management/review-followups")
    public ApiResponse<FollowupPage> followups(@AuthenticationPrincipal CurrentUser user,
            @RequestParam(defaultValue = "OPEN") String status, @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "20") int size) {
        return ApiResponse.ok(followups.list(user, status, page, size));
    }

    /** 管理员提交回访结果并关闭工作项。 */
    @PostMapping("/management/review-followups/{id}/close")
    public ApiResponse<Followup> close(@AuthenticationPrincipal CurrentUser user, @PathVariable String id,
            @RequestBody(required = false) ReviewFollowupService.CloseCommand command) {
        return ApiResponse.ok(followups.close(user, DispatchWorkerService.id(id), command));
    }

    /** 读取已评价样本数、均分与分布。 */
    @GetMapping("/management/review-summary")
    public ApiResponse<Summary> summary(@AuthenticationPrincipal CurrentUser user) {
        return ApiResponse.ok(followups.summary(user));
    }
}
