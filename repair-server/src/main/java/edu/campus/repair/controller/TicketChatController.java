package edu.campus.repair.controller;

import edu.campus.repair.common.dto.ChatModels.Message;
import edu.campus.repair.common.dto.ChatModels.Messages;
import edu.campus.repair.common.dto.ChatModels.Read;
import edu.campus.repair.common.dto.ChatModels.ReadResult;
import edu.campus.repair.common.dto.ChatModels.Send;
import edu.campus.repair.common.dto.ChatModels.Unread;
import edu.campus.repair.common.dto.CurrentUser;
import edu.campus.repair.common.response.ApiResponse;
import edu.campus.repair.service.TicketChatService;
import java.io.IOException;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/** 报修人与真实维修参与者共用的工单通信入口。 */
@RestController
@RequiredArgsConstructor
public class TicketChatController {
    private final TicketChatService service;

    /** 仅当前本人有效参与工单的会话未读数。 */
    @GetMapping("/api/chat/unread")
    public ApiResponse<Unread> unread(@AuthenticationPrincipal CurrentUser user) {
        return ApiResponse.ok(service.unread(user));
    }

    /** 最近页、前页或恢复增量，且每次重新验证参与关系。 */
    @GetMapping("/api/tickets/{id}/chat/messages")
    public ApiResponse<Messages> messages(@AuthenticationPrincipal CurrentUser user, @PathVariable String id,
            @RequestParam(required = false) String before, @RequestParam(required = false) String after,
            @RequestParam(defaultValue = "30") int limit) {
        return ApiResponse.ok(service.messages(user, id, before, after, limit));
    }

    /** 真实参与者发送一条持久消息。 */
    @PostMapping("/api/tickets/{id}/chat/messages")
    public ApiResponse<Message> send(@AuthenticationPrincipal CurrentUser user, @PathVariable String id, @RequestBody Send command) {
        return ApiResponse.ok(service.send(user, id, command));
    }

    /** 本人的会话游标与通知已读独立。 */
    @PutMapping("/api/tickets/{id}/chat/read")
    public ApiResponse<ReadResult> read(@AuthenticationPrincipal CurrentUser user, @PathVariable String id, @RequestBody Read command) {
        return ApiResponse.ok(service.read(user, id, command));
    }

    /** 一张当前会话用途的受控临时图片，成功绑定前不写消息。 */
    @PostMapping("/api/tickets/{id}/chat/uploads")
    public ApiResponse<Map<String, String>> upload(@AuthenticationPrincipal CurrentUser user, @PathVariable String id,
            @RequestParam MultipartFile file) throws IOException {
        return ApiResponse.ok(service.upload(user, id, file));
    }
}
