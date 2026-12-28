package edu.campus.repair.common.dto;

import java.time.Instant;
import java.util.List;

/** 工单通信模型，接口编号均以十进制字符串传输。 */
public final class ChatModels {
    /** 工具类不实例化。 */
    private ChatModels() { }

    /** 授权附件元数据，不暴露磁盘路径或其他工单关联。 */
    public record Photograph(String id, String name, String mime) { }

    /** 持久聊天记录和真实发送身份。 */
    public record Message(String id, String senderId, String senderName, String senderRole, String text,
            Photograph image, Instant createdAt) { }

    /** 请求方向的分页状态及本人已读边界。 */
    public record Messages(List<Message> items, String readThrough, String latestId, int unread, boolean hasMore,
            boolean canSend, boolean hasOlder, boolean hasNewer, String readToken) { }

    /** 客户端重试必须沿用同一请求标识。 */
    public record Send(String clientMessageId, String text, String imageId) { }

    /** 仅允许确认签发响应中真实显示的边界。 */
    public record Read(String throughId, String readToken) { }

    /** 已读写入后本人的权威计数。 */
    public record ReadResult(String readThrough, int unread) { }

    /** 当前参与工单的未读计数。 */
    public record UnreadItem(String ticketId, int unread) { }

    /** 已认证本人聊天能力及未读列表。 */
    public record Unread(boolean enabled, List<UnreadItem> items) { }

    /** 事务提交后跨节点通知本人重新拉取，不传递正文和工单编号。 */
    public record ChatChanged(long receiverId) { }
}
