package edu.campus.repair.common.dto;

import edu.campus.repair.common.dto.KnowledgeModels.SafeStep;
import edu.campus.repair.common.dto.ReportModels.Choice;
import java.util.List;

/** 诊断助手公开与内部只读契约。 */
public final class AssistantModels {
    /** 禁止实例化契约集合。 */
    private AssistantModels() { }

    /** 报修人输入；图片仅参与当前诊断。 */
    public record TurnRequest(String sessionId, String description, List<String> images, String categoryId,
            Boolean requestReport) { }

    /** 只生成前端可编辑的报修建议，不写入工单。 */
    public record Draft(String title, String description, String categoryId, String priority, String buildingCode,
            String room, boolean createdByAgent) { }

    /** Agent 可读取真实楼栋名称及当轮目录引用。 */
    public record LocationOption(String ref, String label) { }

    /** 限时草稿工具参数；没有任何实际工单、附件或提交字段。 */
    public record DraftInput(String title, String description, String categoryId, String locationRef,
            String priority, String room) { }

    /** 工具回执仅含草稿字段及当轮楼栋引用及房间。 */
    public record DraftReceipt(String title, String description, String categoryId, String locationRef,
            String priority, String room, boolean createdByAgent) { }

    /** 与原报修单同一启用目录提供当前可选择分类和实际启用楼栋目录。 */
    public record ReportOptions(List<Choice> categories, List<LocationOption> locations, DraftReceipt previousDraft) { }

    /** 独立诊断结果；步骤只能来自实时公开知识。 */
    public record TurnResult(String sessionId, String status, String question, List<String> causes,
            List<SafeStep> steps, Draft draft, String source, String notice, String traceId, FaqGuidance faqGuidance,
            String reply, int followupCount, boolean canAsk) { }

    /** 当前权威 FAQ 的正文原文，不由模型生成。 */
    public record FaqGuidance(String faqId, int version, String question, String answer) { }

    /** 发送给内网推理服务的脱敏历史。 */
    public record History(String role, String content) { }

    /** 只读回调返回的当前发布 FAQ，正文为管理员批准的原文。 */
    public record Knowledge(String faqId, int version, String question, String answer, String categoryId) { }

    /** 只读检索的唯一模型可控参数。 */
    public record FaqSearchRequest(String query) { }

    /** 内网推理契约，回调端口和短期能力仅交给 Python 服务层，不进入模型消息。 */
    public record AgentRequest(String description, List<History> history, List<String> images, int followupCount,
            int callbackPort, String callbackGrant, boolean locationKnown) {
        /** 避免调试字符串泄露正文、图片或短期能力。 */
        @Override
        public String toString() {
            return "AgentRequest[redacted]";
        }
    }

    /** 推理结果为待核验的结构化建议，FAQ 版本极短时变化亦不得返回旧正文。 */
    public record AgentResult(String status, String question, List<String> causes, List<String> actionIds,
            String title, String description, Double confidence, String source, String notice, String faqId,
            Integer faqVersion, String reply, Integer followupCount, Boolean canAsk, Boolean draftCreated) {
        /** 兼容不携带草稿回执标记的旧内部夹具；服务端仍只信任真实工具回调。 */
        public AgentResult(String status, String question, List<String> causes, List<String> actionIds,
                String title, String description, Double confidence, String source, String notice, String faqId,
                Integer faqVersion, String reply, Integer followupCount, Boolean canAsk) {
            this(status, question, causes, actionIds, title, description, confidence, source, notice, faqId,
                    faqVersion, reply, followupCount, canAsk, false);
        }
    }
}
