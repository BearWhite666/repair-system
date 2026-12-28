package edu.campus.repair.service;

/** 险情通知通道边界。本期仅持久站内通知，不配置外部发送器。 */
public interface EmergencyNoticeChannel {
    /** 告警通知类型与普通自动派单记录明确区分。 */
    enum Kind {
        EMERGENCY_PRIMARY, EMERGENCY_BACKUP, EMERGENCY_UNCLAIMED, EMERGENCY_HANDOVER, EMERGENCY_SUPPLEMENT
    }

    /** 在事件事务内登记通知，按事件、版本、序号、类型与接收人去重。 */
    void enqueue(long caseId, int version, int reminder, long receiver, Kind kind);
}
