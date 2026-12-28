package edu.campus.repair.common.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.databind.JsonNode;
import java.util.List;

/** 正式险情入口合同：紧急确认与幂等均由后端明确验证。 */
public final class ProductionEmergencyModels {
    private ProductionEmergencyModels() { }

    /** 新单或本人已有工单补报；不得在客户端指定模型结果。 */
    public record Submission(String eventKey, String ticketId, ReportModels.Form form, String description,
                             Boolean urgentConfirmed, Boolean newDanger,
                             @JsonInclude(JsonInclude.Include.NON_EMPTY) List<JsonNode> attachmentIds) { }

    /** 操作须携带事件版本；确认险情与排除异常的核查备注可省略。 */
    public record Decision(Integer version, String outcome, String reason, String workerId) { }
}
