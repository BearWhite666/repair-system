package edu.campus.repair.common.response;

import java.util.List;

/**
 * 分页结果。
 *
 * @param items 当前页数据
 * @param total 总条数
 * @param page 页码
 * @param size 每页条数
 * @param <T> 数据类型
 */
public record PageResult<T>(List<T> items, long total, int page, int size) {
}