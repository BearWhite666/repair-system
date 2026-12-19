package edu.campus.repair.common.dto;

import com.fasterxml.jackson.annotation.JsonProperty;

/**
 * 分类编辑输入。
 * @param name 名称
 * @param description 可清空说明
 * @param icon 预设图标标识
 * @param sortOrder 排序
 * @param version 原版本
 */
public record CategoryUpdateRequest(
        String name, @JsonProperty(required = true) String description, String icon, Integer sortOrder, Long version) {
}
