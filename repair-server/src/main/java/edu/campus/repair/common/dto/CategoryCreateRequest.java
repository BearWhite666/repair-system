package edu.campus.repair.common.dto;

/**
 * 新增分类输入，可省略说明、排序和状态。
 * @param name 名称
 * @param description 说明
 * @param icon 预设图标标识
 * @param sortOrder 排序
 * @param status 状态
 */
public record CategoryCreateRequest(String name, String description, String icon, Integer sortOrder, String status) {
}
