package edu.campus.repair.common.security;

/**
 * 数据范围。
 */
public enum DataScope {
    /** 仅本人报修的工单。 */
    SELF_REPORTED,
    /** 负责人或协办人的工单。 */
    ASSIGNED_OR_CO_ASSIGNED,
    /** 全部工单。 */
    ALL
}