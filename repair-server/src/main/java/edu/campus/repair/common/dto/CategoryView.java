package edu.campus.repair.common.dto;

import java.time.Instant;

/**
 * 管理端分类视图，ID 使用字符串防止精度损失。
 * @param id 分类 ID
 * @param name 名称
 * @param description 说明
 * @param icon 预设图标标识
 * @param sortOrder 排序
 * @param status 状态
 * @param version 版本
 * @param createdAt 创建时间
 * @param updatedAt 更新时间
 */
public record CategoryView(String id, String name, String description, String icon, int sortOrder, String status,
                           long version, Instant createdAt, Instant updatedAt) {
}
