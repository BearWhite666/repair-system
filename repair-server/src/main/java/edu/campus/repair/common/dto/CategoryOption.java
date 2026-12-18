package edu.campus.repair.common.dto;

/**
 * 已启用分类选项。
 * @param id 分类 ID
 * @param name 名称
 * @param description 说明
 * @param sortOrder 排序
 */
public record CategoryOption(String id, String name, String description, int sortOrder) {
}
