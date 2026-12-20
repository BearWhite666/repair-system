package edu.campus.repair.common.dto;

import java.util.List;

/** 报修传输模型。 */
public final class ReportModels {
    /** 提交字段，身份只从认证上下文读取。 */
    public record Form(Long categoryId, String buildingCode, String building, String room, String priority,
                       String description, String title, List<Long> fileIds, String source, boolean accepted) { }

    /** 可用分类。 */
    public record Choice(String id, String name) { }

    /** 楼栋目录叶节点。 */
    public record Building(String code, String name, String campus, String zone) { }
}
