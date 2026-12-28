package edu.campus.repair.service;

import edu.campus.repair.common.dto.ChatModels.ChatChanged;
import edu.campus.repair.common.dto.ChatModels.Message;
import edu.campus.repair.common.dto.ChatModels.Messages;
import edu.campus.repair.common.dto.ChatModels.Read;
import edu.campus.repair.common.dto.ChatModels.ReadResult;
import edu.campus.repair.common.dto.ChatModels.Send;
import edu.campus.repair.common.dto.ChatModels.Unread;
import edu.campus.repair.common.dto.CurrentUser;
import edu.campus.repair.common.error.BizException;
import edu.campus.repair.common.response.BizCode;
import edu.campus.repair.mapper.FileAttachmentMapper;
import edu.campus.repair.mapper.TicketChatMapper;
import edu.campus.repair.mapper.TicketChatMapper.Participant;
import edu.campus.repair.mapper.TicketChatMapper.Ticket;
import edu.campus.repair.util.ChatCursorTokens;
import java.io.IOException;
import java.sql.Timestamp;
import java.time.Clock;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

/** 工单真实参与者之间的持久聊天；通信操作不改变工单、险情或通知已读。 */
@Service
@RequiredArgsConstructor
public class TicketChatService {
    private static final Set<String> CLOSED = Set.of("COMPLETED", "CANCELLED", "REJECTED");
    private final TicketChatMapper mapper;
    private final FileAttachmentMapper files;
    private final FileStorageService storage;
    private final ChatCursorTokens tokens;
    private final ApplicationEventPublisher events;
    private final Clock clock;

    /** 当前事务内加载的真实成员及本人角色。 */
    private record Context(Ticket ticket, List<Participant> participants, String role) { }

    /** 只返回本人员工或报修人的权威未读数，不允许管理员通配。 */
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public Unread unread(CurrentUser user) {
        if (!enabled(user)) {
            return new Unread(false, List.of());
        }
        return new Unread(true, mapper.unreadList(user.id(), user.hasRole("REPORTER"), user.hasRole("WORKER")));
    }

    /** 初次定位首未读或最近页，前后分页与短期签发标读边界保持一致。 */
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public Messages messages(CurrentUser user, String rawTicket, String rawBefore, String rawAfter, int limit) {
        long ticket = positive(rawTicket);
        var context = context(user, ticket, false);
        require(limit >= 1 && limit <= 50 && (rawBefore == null || rawAfter == null), "无效的会话分页条件");
        Long before = rawBefore == null ? null : positive(rawBefore);
        Long after = rawAfter == null ? null : nonnegative(rawAfter);
        if (before != null && mapper.byId(ticket, before).isEmpty()
                || after != null && after > 0 && mapper.byId(ticket, after).isEmpty()) {
            throw invalid("无效的会话分页条件");
        }
        long through = mapper.readThrough(ticket, user.id());
        long latest = mapper.latest(ticket);
        if (before == null && after == null) {
            Long first = mapper.firstUnread(ticket, user.id(), through);
            if (first != null) {
                after = first - 1;
            }
        }
        boolean forward = after != null;
        List<Message> result = new ArrayList<>(mapper.page(ticket, before, after, limit));
        result.sort(Comparator.comparingLong(m -> Long.parseLong(m.id())));
        long low = result.isEmpty() ? (before == null ? latest : before) : Long.parseLong(result.get(0).id());
        long high = result.isEmpty() ? (after == null ? latest : after) : Long.parseLong(result.get(result.size() - 1).id());
        boolean older = low > 0 && mapper.hasOlder(ticket, low);
        boolean newer = latest > high;
        String token = result.isEmpty() ? null : tokens.issue(user.id(), ticket, high);
        return new Messages(result, text(through), text(latest), mapper.unread(ticket, user.id(), through),
                forward ? newer : older, canSend(context, user.id()), older, newer, token);
    }

    /** 同一工单锁内完成成员核验、幂等消息、临时附件绑定、每收件人Outbox。 */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public Message send(CurrentUser user, String rawTicket, Send command) {
        long ticket = positive(rawTicket);
        var context = context(user, ticket, true);
        require(command != null && command.clientMessageId() != null && command.clientMessageId().matches("[A-Za-z0-9_-]{1,64}"),
                "发送请求编号无效");
        String body = command.text() == null ? null : command.text().strip();
        if (body != null && body.isEmpty()) {
            body = null;
        }
        Long image = command.imageId() == null ? null : positive(command.imageId());
        require(body != null || image != null, "请输入消息或选择一张图片");
        require(body == null || body.codePointCount(0, body.length()) <= 500, "消息最多500字");
        var existing = mapper.byRequest(ticket, user.id(), command.clientMessageId());
        if (existing.isPresent()) {
            Message message = existing.get();
            Long oldImage = message.image() == null ? null : Long.valueOf(message.image().id());
            if (!Objects.equals(message.text(), body) || !Objects.equals(oldImage, image)) {
                throw new BizException(BizCode.CONFLICT, "CHAT_REQUEST_REUSED", "发送内容已变化，请重新发送");
            }
            return message;
        }
        if (!canSend(context, user.id())) {
            throw new BizException(BizCode.CONFLICT, "CHAT_READ_ONLY", "当前工单不能发送消息");
        }
        Timestamp now = new Timestamp(clock.millis());
        if (image != null) {
            require(files.bindChat(image, user.id(), ticket, now.toInstant()) == 1, "图片不属于本会话或已失效");
        }
        long id = mapper.insert(ticket, user.id(), context.role(), command.clientMessageId(), body, image, now);
        for (var receiver : context.participants()) {
            if (receiver.id() != user.id()) {
                mapper.outbox(ticket, id, receiver.id(), now);
            }
            events.publishEvent(new ChatChanged(receiver.id()));
        }
        return mapper.byId(ticket, id).orElseThrow();
    }

    /** 只有当前会话权限且签发水位真实存在才可单调推进本人游标。 */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public ReadResult read(CurrentUser user, String rawTicket, Read command) {
        long ticket = positive(rawTicket);
        context(user, ticket, true);
        require(command != null, "无效的已读请求");
        long target = positive(command.throughId());
        tokens.require(command.readToken(), user.id(), ticket, target);
        require(mapper.byId(ticket, target).isPresent(), "无效的已读水位");
        long before = mapper.readThrough(ticket, user.id());
        if (target > before) {
            mapper.read(ticket, user.id(), target);
            events.publishEvent(new ChatChanged(user.id()));
        }
        long through = Math.max(before, target);
        return new ReadResult(text(through), mapper.unread(ticket, user.id(), through));
    }

    /** 聊天图片临时上传按工单当前权限及可发送状态校验，不可混入报修图。 */
    @Transactional(isolation = Isolation.READ_COMMITTED, rollbackFor = IOException.class)
    public Map<String, String> upload(CurrentUser user, String rawTicket, MultipartFile file) throws IOException {
        long ticket = positive(rawTicket);
        var context = context(user, ticket, true);
        if (!canSend(context, user.id())) {
            throw new BizException(BizCode.CONFLICT, "CHAT_READ_ONLY", "当前工单不能发送图片");
        }
        return storage.uploadChat(user.id(), ticket, file);
    }

    /** 不允许通配管理员或无关账号，由真实角色参与关系决定会话范围。 */
    private Context context(CurrentUser user, long ticket, boolean lock) {
        if (!enabled(user)) {
            throw denied();
        }
        var source = mapper.ticket(ticket, lock).orElseThrow(this::denied);
        var participants = mapper.participants(ticket);
        String role = participants.stream().filter(p -> p.id() == user.id() && user.hasRole(p.role()))
                .map(Participant::role).findFirst().orElseThrow(this::denied);
        return new Context(source, participants, role);
    }

    /** 尚无对方、已终止或完结的会话只有读取能力。 */
    private boolean canSend(Context context, long uid) {
        return !CLOSED.contains(context.ticket().status()) && context.ticket().assignee() != null
                && context.participants().stream().anyMatch(p -> p.id() != uid && !p.role().equals(context.role()));
    }

    /** 管理查看权不等于工单聊天参与。 */
    private boolean enabled(CurrentUser user) {
        return !user.hasRole("ADMIN") && (user.hasRole("REPORTER") || user.hasRole("WORKER"));
    }

    /** 不区分目标不存在或没有聊天权限。 */
    private BizException denied() {
        return new BizException(BizCode.FORBIDDEN, "CHAT_FORBIDDEN", "无权查看此工单会话");
    }

    /** 十进制消息和工单编号，无浮点转换。 */
    private long positive(String raw) {
        long id = nonnegative(raw);
        require(id > 0, "无效的编号");
        return id;
    }

    /** 仅增量起点允许零。 */
    private long nonnegative(String raw) {
        try {
            if (raw != null && raw.matches("0|[1-9][0-9]{0,18}")) {
                return Long.parseLong(raw);
            }
        } catch (NumberFormatException ex) {
            throw invalid("无效的编号");
        }
        throw invalid("无效的编号");
    }

    /** 错误统一返回40001。 */
    private BizException invalid(String message) {
        return new BizException(BizCode.VALIDATION, "CHAT_INVALID", message);
    }

    /** 校验失败不得修改任何持久状态。 */
    private void require(boolean valid, String message) {
        if (!valid) {
            throw invalid(message);
        }
    }

    /** 编号保留精度。 */
    private static String text(long value) {
        return Long.toString(value);
    }
}
