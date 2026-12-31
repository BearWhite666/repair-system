package edu.campus.repair.common.dto;

import edu.campus.repair.common.dto.KnowledgeModels.SafeStep;
import java.util.List;

/** 诊断助手公开与内部只读契约。 */
public final class AssistantModels {
    /** 禁止实例化契约集合。 */
    private AssistantModels() { }

    /** 报修人输入；图片仅参与当前诊断。 */
    public record TurnRequest(String sessionId, String description, List<String> images, String categoryId,
            Boolean requestReport) { }

    /** 只生成前端可编辑的报修建议，不写入工单。 */
    public record Draft(String title, String description, String categoryId, String priority) { }

    /** 独立诊断结果；步骤只能来自实时公开知识。 */
    public record TurnResult(String sessionId, String status, String question, List<String> causes,
            List<SafeStep> steps, Draft draft, String source, String notice, String traceId) { }

    /** 发送给内网推理服务的脱敏历史。 */
    public record History(String role, String content) { }

    /** 权威已公开动作的只读快照。 */
    public record Action(String id, int version, String text) { }

    /** 权威候选 FAQ。 */
    public record Knowledge(String faqId, String question, List<Action> actions) { }

    /** 只包含推断必要的有限字段，不含认证或报修人标识。 */
    public record AgentRequest(String description, List<History> history, List<String> images,
            List<Knowledge> knowledge) { }

    /** 模型输出是待核验的候选，不是可直接信任的业务结论。 */
    public record AgentResult(String status, String question, List<String> causes, List<String> actionIds,
            String title, String description, Double confidence, String source, String notice) { }
}
