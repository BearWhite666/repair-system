package edu.campus.repair.controller;

import edu.campus.repair.common.dto.CurrentUser;
import edu.campus.repair.common.response.ApiResponse;
import edu.campus.repair.service.NoticeSocketTickets;
import edu.campus.repair.service.NoticeSocketTickets.Ticket;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;

/** 通过现有 HTTP JWT 认证，取得独立的实时连接短票据。 */
@RestController
@RequiredArgsConstructor
public class NoticeSocketTicketController {
    private final NoticeSocketTickets tickets;

    /** 签发单次 WebSocket 票据，不允许为他人获取。 */
    @PostMapping("/api/notifications/ws-ticket")
    public ApiResponse<Ticket> issue(@AuthenticationPrincipal CurrentUser user,
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization) {
        return ApiResponse.ok(tickets.issue(user, authorization));
    }
}
