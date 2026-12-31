package edu.campus.repair.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import edu.campus.repair.common.dto.AssistantModels.AgentRequest;
import edu.campus.repair.common.dto.AssistantModels.AgentResult;
import edu.campus.repair.common.dto.AssistantModels.TurnRequest;
import edu.campus.repair.common.dto.CurrentUser;
import edu.campus.repair.common.dto.KnowledgeModels.FaqDetail;
import edu.campus.repair.common.dto.KnowledgeModels.FaqItem;
import edu.campus.repair.common.dto.KnowledgeModels.SafeStep;
import edu.campus.repair.common.dto.KnowledgeModels.SearchResult;
import edu.campus.repair.common.error.BizException;
import edu.campus.repair.entity.Category;
import edu.campus.repair.mapper.CategoryMapper;
import edu.campus.repair.util.AssistantImage;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Base64;
import java.util.List;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

/** 合成夹具验证诊断授权、危险短路、只读知识及本地会话边界。 */
class AssistantServiceTest {
    private final CurrentUser reporter = new CurrentUser(3, "account-3", "张三", List.of("REPORTER"), List.of(), false);
    private final CurrentUser worker = new CurrentUser(4, "worker-4", "李四", List.of("WORKER"), List.of(), false);
    private final PublishedKnowledgeReader reader = mock(PublishedKnowledgeReader.class);
    private final CategoryMapper categories = mock(CategoryMapper.class);
    private final AssistantAgentClient agent = mock(AssistantAgentClient.class);
    private final AssistantService service = new AssistantService(reader, categories, new KnowledgeSafetyPolicy(), agent,
            Clock.fixed(Instant.parse("2026-12-31T00:00:00Z"), ZoneOffset.UTC));
    private final SafeStep step = new SafeStep("9", 2, "观察状态", "从安全距离记录已经可见的现象");

    /** 只定义只读合成知识与分类，不启动 Spring、数据库或外部模型。 */
    @BeforeEach
    void prepare() {
        Category category = new Category();
        category.setId(2L);
        category.setName("照明");
        category.setStatus("ENABLED");
        when(categories.selectById(2L)).thenReturn(category);
        when(categories.enabled()).thenReturn(List.of(category));
        when(reader.search(anyLong(), anyString(), anyInt(), anyInt())).thenReturn(new SearchResult(
                List.of(new FaqItem("7", 1, "灯不亮", "2")), 1, 1, 5, "KEYWORD", false, null, List.of(), null, null));
        when(reader.faqDetail(7)).thenReturn(detail(1));
        when(reader.allowedActions(List.of(9L), 2L)).thenReturn(List.of(step));
    }

    /** 已发布知识构造器。 */
    private FaqDetail detail(int version) {
        return new FaqDetail("7", version, "灯不亮", "2", "FAQ", true, List.of(step), "", null, null);
    }

    /** 有效模型输出夹具。 */
    private AgentResult answer(String status, List<String> actions) {
        return new AgentResult(status, "何时出现故障", List.of("灯具故障"), actions, "照明异常", "灯具不亮", 0.9, "AI", "诊断建议");
    }

    /** 基础用户请求，只需本地 Bearer 绑定。 */
    private TurnRequest request(String session, String text) {
        return new TurnRequest(session, text, List.of(), null, false);
    }

    /** 报修人角色、身份与当前令牌不可跨越；取消立即失效。 */
    @Test
    void sessionAuthorizationAndCancellation() {
        assertThatThrownBy(() -> service.turn(worker, "Bearer worker", request(null, "照明故障")))
                .isInstanceOf(BizException.class);
        when(agent.infer(any())).thenReturn(answer("ASK_USER", List.of()));
        var first = service.turn(reporter, "Bearer one", request(null, "灯不亮"));
        assertThat(first.status()).isEqualTo("ASK_USER");
        assertThatThrownBy(() -> service.turn(reporter, "Bearer different", request(first.sessionId(), "进一步描述")))
                .isInstanceOf(BizException.class);
        service.cancel(reporter, "Bearer one", first.sessionId());
        assertThatThrownBy(() -> service.turn(reporter, "Bearer one", request(first.sessionId(), "继续")))
                .isInstanceOf(BizException.class);
    }

    /** 明确文字风险在模型与知识前短路，高优草稿不是正式工单。 */
    @Test
    void independentRiskShortCircuit() {
        var result = service.turn(reporter, "Bearer one", request(null, "插座冒烟漏电"));
        assertThat(result.status()).isEqualTo("EMERGENCY");
        assertThat(result.steps()).isEmpty();
        assertThat(result.draft().priority()).isEqualTo("HIGH");
        verify(agent, never()).infer(any());
        verify(reader, never()).search(anyLong(), anyString(), anyInt(), anyInt());
    }

    /** 模型视觉疑似危险不能作为确认现场事实，但必须禁止自助。 */
    @Test
    void modelRiskSuppressesStepsWithoutAutomaticHighPriority() {
        when(agent.infer(any())).thenReturn(answer("EMERGENCY", List.of("9")));
        var result = service.turn(reporter, "Bearer one", request(null, "灯不亮"));
        assertThat(result.status()).isEqualTo("EMERGENCY");
        assertThat(result.steps()).isEmpty();
        assertThat(result.draft().priority()).isEqualTo("NORMAL");
    }

    /** AI 分类与步骤只能来自现行已发布知识和准确动作版本。 */
    @Test
    void publishedActionsAndCategoryAreRechecked() {
        when(agent.infer(any())).thenReturn(answer("SELF_SERVICE", List.of("9")));
        var result = service.turn(reporter, "Bearer one", request(null, "灯不亮"));
        assertThat(result.status()).isEqualTo("SELF_SERVICE");
        assertThat(result.steps()).containsExactly(step);
        assertThat(result.draft().categoryId()).isEqualTo("2");
        when(reader.faqDetail(7)).thenReturn(detail(1), detail(2));
        var stale = service.turn(reporter, "Bearer one", request(result.sessionId(), "照明故障再次出现"));
        assertThat(stale.status()).isEqualTo("NEEDS_DISPATCH");
        assertThat(stale.steps()).isEmpty();
    }

    /** 不向模型发送账号姓名、联系方式或明确房间号。 */
    @Test
    void identityAndLocationRedaction() {
        when(agent.infer(any())).thenReturn(answer("ASK_USER", List.of()));
        service.turn(reporter, "Bearer secret-token", request(null, "张三 account-3 教学楼A 203室 13812345678 灯不亮"));
        var capture = ArgumentCaptor.forClass(AgentRequest.class);
        verify(agent).infer(capture.capture());
        assertThat(capture.getValue().description()).doesNotContain("张三", "account-3", "教学楼", "203室", "13812345678", "secret-token");
    }

    /** 追问受安全问题词表和会话去重约束，主动转报修无需再次推理。 */
    @Test
    void boundedFollowupAndDraft() {
        when(agent.infer(any())).thenReturn(answer("ASK_USER", List.of()));
        var first = service.turn(reporter, "Bearer one", request(null, "灯不亮"));
        var second = service.turn(reporter, "Bearer one", request(first.sessionId(), "昨天开始"));
        assertThat(second.question()).isNotEqualTo(first.question());
        var draft = service.turn(reporter, "Bearer one", new TurnRequest(first.sessionId(), "", List.of(), null, true));
        assertThat(draft.status()).isEqualTo("USER_REQUESTED_REPORT");
        assertThat(draft.steps()).isEmpty();
    }

    /** 无效图片不会进入模型，合法合成图片只转为安全尺寸 JPEG 副本。 */
    @Test
    void imageValidationAndBudgetStatus() throws Exception {
        assertThatThrownBy(() -> AssistantImage.sanitize(List.of("https://example.test/image.jpg")))
                .isInstanceOf(BizException.class);
        var bytes = new ByteArrayOutputStream();
        ImageIO.write(new BufferedImage(10, 10, BufferedImage.TYPE_INT_RGB), "jpeg", bytes);
        String image = "data:image/jpeg;base64," + Base64.getEncoder().encodeToString(bytes.toByteArray());
        when(agent.infer(any())).thenReturn(new AgentResult("BUDGET_EXHAUSTED", null, List.of(), List.of(),
                "", "", 0.0, "OFFLINE", "timeout"));
        var result = service.turn(reporter, "Bearer one", new TurnRequest(null, "", List.of(image), null, false));
        assertThat(result.status()).isEqualTo("BUDGET_EXHAUSTED");
        var capture = ArgumentCaptor.forClass(AgentRequest.class);
        verify(agent).infer(capture.capture());
        assertThat(capture.getValue().description()).isEqualTo("仅根据所选图片诊断");
        assertThat(capture.getValue().images()).hasSize(1).first().asString().startsWith("data:image/jpeg;base64,");
    }
}
