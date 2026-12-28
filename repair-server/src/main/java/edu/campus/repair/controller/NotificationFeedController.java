package edu.campus.repair.controller;

import edu.campus.repair.common.dto.CurrentUser;
import edu.campus.repair.common.dto.NotificationFeedModels.Changes;
import edu.campus.repair.common.dto.NotificationFeedModels.Dismissal;
import edu.campus.repair.common.dto.NotificationFeedModels.Feed;
import edu.campus.repair.common.dto.NotificationFeedModels.ReadAll;
import edu.campus.repair.common.response.ApiResponse;
import edu.campus.repair.service.NotificationFeedService;
import edu.campus.repair.service.DispatchWorkerService;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** 三端共用的本人站内通知接口；操作范围只取已认证账号。 */
@RestController
@RequestMapping("/api/notifications")
@RequiredArgsConstructor
public class NotificationFeedController {
    private final NotificationFeedService feed;

    /** 按本人的稳定顺序分页查询通知，获得本次标读快照。 */
    @GetMapping("/feed")
    public ApiResponse<Feed> feed(@AuthenticationPrincipal CurrentUser user,
            @RequestParam(defaultValue = "20") int limit, @RequestParam(required = false) String pageToken) {
        return ApiResponse.ok(feed.feed(user, limit, pageToken));
    }

    /** 读到断层时返回显式重置标记，不把空列表当作已追上。 */
    @GetMapping("/changes")
    public ApiResponse<Changes> changes(@AuthenticationPrincipal CurrentUser user,
            @RequestParam String after, @RequestParam(defaultValue = "100") int limit,
            @RequestParam(defaultValue = "false") boolean supportsHidden) {
        return ApiResponse.ok(feed.changes(user, after, limit, supportsHidden));
    }

    /** 只接受本人已获取快照的服务端令牌。 */
    public record ReadAllCommand(String snapshotToken) { }

    /** 全部已读作用于快照，不修改工单、聊天、险情或过后新到通知。 */
    @PutMapping("/read-all")
    public ApiResponse<ReadAll> readAll(@AuthenticationPrincipal CurrentUser user, @RequestBody ReadAllCommand command) {
        return ApiResponse.ok(feed.readAll(user.id(), command.snapshotToken()));
    }

    /** 只隐去本人已读的当前代际，不删除通知本体。 */
    @DeleteMapping("/{id}")
    public ApiResponse<Dismissal> dismiss(@AuthenticationPrincipal CurrentUser user, @PathVariable String id,
            @RequestParam String createdSeq) {
        return ApiResponse.ok(feed.dismiss(user.id(), DispatchWorkerService.id(id), createdSeq));
    }

    /** 清除快照水位以下全分页已读项；未读仍然保持可见。 */
    @PutMapping("/clear-read")
    public ApiResponse<Dismissal> clearRead(@AuthenticationPrincipal CurrentUser user, @RequestBody ReadAllCommand command) {
        return ApiResponse.ok(feed.clearRead(user.id(), command.snapshotToken()));
    }
}
