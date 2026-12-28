package edu.campus.repair.common.dto;

/** 持久通知投递接口，仅携带事件身份及关联 ID，不携带工单正文或用户凭证。 */
public final class NotificationDeliveryModels {
    /** 工具类不实例化。 */
    private NotificationDeliveryModels() {
    }

    /** Broker 事件信封；消费时必须与数据库中的原始落箱记录核对。 */
    public record Envelope(int schemaVersion, String eventKey, long receiverId, long ticketId, String type, Long caseId) { }

    /** 某次申领的凭证；只允许本次回执推进落箱状态。 */
    public record Claim(Envelope envelope, String token, int attempt) { }
}
