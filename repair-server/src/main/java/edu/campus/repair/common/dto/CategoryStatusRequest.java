package edu.campus.repair.common.dto;

/**
 * 分类状态修改输入。
 * @param status 目标状态
 * @param version 原版本
 */
public record CategoryStatusRequest(String status, Long version) {
}
