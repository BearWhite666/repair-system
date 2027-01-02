package edu.campus.repair.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.ObjectMapper;
import edu.campus.repair.common.dto.AssistantModels.AgentRequest;
import edu.campus.repair.common.dto.AssistantModels.AgentResult;
import edu.campus.repair.common.dto.AssistantModels.DraftInput;
import edu.campus.repair.common.dto.ReportModels.Building;
import edu.campus.repair.common.dto.ReportModels.Choice;
import edu.campus.repair.common.dto.AssistantModels.TurnRequest;
import edu.campus.repair.common.dto.CurrentUser;
import edu.campus.repair.common.dto.KnowledgeModels.FaqDetail;
import edu.campus.repair.common.dto.KnowledgeModels.FaqItem;
import edu.campus.repair.common.dto.KnowledgeModels.SearchResult;
import edu.campus.repair.common.error.BizException;
import edu.campus.repair.common.error.GlobalExceptionHandler;
import edu.campus.repair.controller.AssistantController;
import edu.campus.repair.entity.Category;
import edu.campus.repair.entity.KnowledgeRows.FaqRow;
import edu.campus.repair.mapper.CategoryMapper;
import edu.campus.repair.mapper.KnowledgeReadMapper;
import edu.campus.repair.mapper.TicketMapper;
import edu.campus.repair.util.AssistantImage;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Base64;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

/** 合成夹具验证诊断授权、危险短路、只读知识及本地会话边界。 */
class AssistantServiceTest {
    private final CurrentUser reporter = new CurrentUser(3, "account-3", "张三", List.of("REPORTER"), List.of(), false);
    private final CurrentUser worker = new CurrentUser(4, "worker-4", "李四", List.of("WORKER"), List.of(), false);
    private final PublishedKnowledgeReader reader = mock(PublishedKnowledgeReader.class);
    private final CategoryMapper categories = mock(CategoryMapper.class);
    private final AssistantAgentClient agent = mock(AssistantAgentClient.class);
    private final TicketMapper reportDirectory = mock(TicketMapper.class);
    private final AssistantService service = new AssistantService(reader, categories, reportDirectory, new KnowledgeSafetyPolicy(), agent,
            Clock.fixed(Instant.parse("2026-12-31T00:00:00Z"), ZoneOffset.UTC));
    private static final String FAQ_ANSWER = "通过校园帮助中心查询服务状态。";

    /** 只定义只读合成知识与分类，不启动 Spring、数据库或外部模型。 */
    @BeforeEach
    void prepare() {
        Category category = new Category();
        category.setId(2L);
        category.setName("照明");
        category.setStatus("ENABLED");
        when(categories.selectById(2L)).thenReturn(category);
        when(categories.enabled()).thenReturn(List.of(category));
        when(reportDirectory.categories()).thenReturn(List.of(new Choice("2", "照明")));
        when(reportDirectory.buildings()).thenReturn(List.of(
                new Building("fixture-north-a", "宿舍 A 栋", "北校区", "宿舍区"),
                new Building("fixture-north-b", "宿舍 B 栋", "北校区", "宿舍区"),
                new Building("fixture-teaching-a", "教学楼A", "南校区", "教学区")));
        when(reader.search(anyLong(), anyString(), anyInt(), anyInt())).thenReturn(new SearchResult(
                List.of(new FaqItem("7", 1, "灯不亮", "2")), 1, 1, 5, "KEYWORD", false, null, List.of(), null, null));
        when(reader.assistantFaqDetail(7)).thenReturn(detail(1));
    }

    /** 已发布知识构造器。 */
    private FaqDetail detail(int version) {
        return new FaqDetail("7", version, "灯不亮", "2", "FAQ", false, List.of(), null, null, null, FAQ_ANSWER);
    }

    /** 有限自然聊天结果夹具，计数由 Python 增加并由 Java 校验。 */
    private AgentResult answer(String status, String question, String reply, int count, String source) {
        return new AgentResult(status, question, List.of(), List.of(), "照明异常", "灯具不亮",
                0.9, source, reply, null, null, reply, count, count < 2);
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
        when(agent.infer(any())).thenReturn(answer("ASK_USER", "何时出现故障？", "何时出现故障？", 1, "AI"));
        var first = service.turn(reporter, "Bearer one", request(null, "灯不亮"));
        assertThat(first.status()).isEqualTo("ASK_USER");
        assertThatThrownBy(() -> service.turn(reporter, "Bearer different", request(first.sessionId(), "进一步描述")))
                .isInstanceOf(BizException.class);
        service.cancel(reporter, "Bearer one", first.sessionId());
        assertThatThrownBy(() -> service.turn(reporter, "Bearer one", request(first.sessionId(), "继续")))
                .isInstanceOf(BizException.class);
    }

    /** 普通停电同其他故障一样直接交给 Agent，不触发任何 Java 故障词分支或预检索。 */
    @Test
    void outageUsesAgentNotHardcodedRules() {
        when(agent.infer(any())).thenReturn(answer("ASK_USER", "哪个房间？", "暂时无法确认原因。哪个房间？", 1, "AI"));
        var first = service.turn(reporter, "Bearer one", request(null, "我的宿舍停电了怎么办"));
        assertThat(first.question()).isEqualTo("哪个房间？");
        assertThat(first.reply()).doesNotContain("电费余额", "停电通知");
        assertThat(first.followupCount()).isEqualTo(1);
        verify(agent).infer(any());
        verify(reader, never()).search(anyLong(), anyString(), anyInt(), anyInt());
    }

    /** Agent 安全降级不伪造诊断结果，保留用户事实。 */
    @Test
    void rejectedOutputKeepsUserDescription() {
        when(agent.infer(any())).thenReturn(answer("NEEDS_DISPATCH", null, "远离设备", 0, "SAFETY"));
        var result = service.turn(reporter, "Bearer one", request(null, "照明不亮"));
        assertThat(result.source()).isEqualTo("SAFETY");
        assertThat(result.reply()).contains("需要维修工现场检查").doesNotContain("远离设备");
        assertThat(result.draft().description()).isEqualTo("照明不亮");
        assertThat(result.causes()).isEmpty();
    }

    /** 模型不可用时保留报修路径，不向用户暴露内部降级状态。 */
    @Test
    void unavailableDiagnosisOffersDraft() {
        var result = service.turn(reporter, "Bearer one", request(null, "教室电灯不亮"));
        assertThat(result.reply()).contains("需要维修工现场检查").doesNotContain("暂不可用");
        assertThat(result.draft().description()).isEqualTo("教室电灯不亮");
    }

    /** Python 确定用户文字险情才建议高优；不等于正式创建工单。 */
    @Test
    void independentRiskIsOwnedByAgent() {
        when(agent.infer(any())).thenReturn(answer("EMERGENCY", null, "明确险情", 0, "SAFETY"));
        var result = service.turn(reporter, "Bearer one", request(null, "插座冒烟漏电"));
        assertThat(result.status()).isEqualTo("EMERGENCY");
        assertThat(result.steps()).isEmpty();
        assertThat(result.draft().priority()).isEqualTo("HIGH");
        assertThat(result.reply()).contains("请勿自行处理", "安全值班");
        verify(agent).infer(any());
        verify(reader, never()).search(anyLong(), anyString(), anyInt(), anyInt());
    }

    /** 模型视觉疑似危险不能自动提高草稿优先级。 */
    @Test
    void modelRiskDoesNotAutomaticallyRaisePriority() {
        when(agent.infer(any())).thenReturn(answer("EMERGENCY", null, "疑似险情", 0, "AI"));
        var result = service.turn(reporter, "Bearer one", request(null, "灯不亮"));
        assertThat(result.status()).isEqualTo("EMERGENCY");
        assertThat(result.steps()).isEmpty();
        assertThat(result.faqGuidance()).isNull();
        assertThat(result.draft().priority()).isEqualTo("NORMAL");
    }

    /** 模型只选择当轮实际查到的当前真实 FAQ 编号及版本。 */
    private AgentResult guidance(String faqId, int version) {
        return new AgentResult("FAQ_GUIDANCE", null, List.of(), List.of(), "照明异常", "灯具不亮",
                0.9, "FAQ", "模型内容不可替换原文", faqId, version, "模型内容不可替换原文", 0, true);
    }

    /** 真实回调由 Agent 传入查询词，原文和分类重新核验、能力结束后立即失效。 */
    @Test
    void dynamicSearchAndCurrentFaqVerification() {
        AtomicReference<String> grant = new AtomicReference<>();
        when(agent.infer(any())).thenAnswer(invocation -> {
            AgentRequest input = invocation.getArgument(0);
            grant.set(input.callbackGrant());
            assertThat(input.callbackGrant()).hasSize(64);
            assertThat(input.toString()).doesNotContain(input.callbackGrant());
            assertThat(service.searchFaq(input.callbackGrant(), "台灯")).hasSize(1).first()
                    .satisfies(item -> assertThat(item.answer()).isEqualTo(FAQ_ANSWER));
            return guidance("7", 1);
        });
        var result = service.turn(reporter, "Bearer one", request(null, "灯不亮"), 18123);
        verify(reader).search(0, "台灯", 1, 5);
        assertThat(result.status()).isEqualTo("FAQ_GUIDANCE");
        assertThat(result.steps()).isEmpty();
        assertThat(result.reply()).isEqualTo(FAQ_ANSWER);
        assertThat(result.faqGuidance().answer()).isEqualTo(FAQ_ANSWER);
        assertThat(result.draft().categoryId()).isNull();
        assertThat(result.draft().createdByAgent()).isFalse();
        assertThatThrownBy(() -> service.searchFaq(grant.get(), "台灯")).isInstanceOf(BizException.class);
        assertThatThrownBy(() -> service.searchFaq("0".repeat(64), "台灯")).isInstanceOf(BizException.class);
        var capture = ArgumentCaptor.forClass(AgentRequest.class);
        verify(agent).infer(capture.capture());
        assertThat(capture.getValue().callbackPort()).isEqualTo(18123);
    }

    /** 已核准正文不因标题的危险词二次屏蔽；无核验来源、未获批准或空正文仍不得读取。 */
    @Test
    void approvedAssistantFaqDoesNotReapplyFaultTitleRules() {
        KnowledgeReadMapper mapper = mock(KnowledgeReadMapper.class);
        PublishedKnowledgeReader published = new PublishedKnowledgeReader(mapper, new KnowledgeSafetyPolicy(),
                Clock.systemUTC());
        String answer = "请远离危险区域并立即报修。";
        when(mapper.detail(7)).thenReturn(Optional.of(new FaqRow(
                7, 2, "如何避免漏电危险", 2, answer, true, "校园安全值班", "管理员核验")));
        assertThat(published.assistantFaqDetail(7).answer()).isEqualTo(answer);
        assertThat(published.faqDetail(7).answer()).isNull();
        when(mapper.detail(7)).thenReturn(Optional.of(new FaqRow(
                7, 2, "如何避免漏电危险", 2, answer, false, "校园安全值班", "管理员核验")));
        assertThatThrownBy(() -> published.assistantFaqDetail(7)).isInstanceOf(BizException.class);
        when(mapper.detail(7)).thenReturn(Optional.of(new FaqRow(
                7, 2, "如何避免漏电危险", 2, answer, true, "校园安全值班", "")));
        assertThatThrownBy(() -> published.assistantFaqDetail(7)).isInstanceOf(BizException.class);
        when(mapper.detail(7)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> published.assistantFaqDetail(7)).isInstanceOf(BizException.class);
    }

    /** 模拟实际 HTTP 控制器：精确 POST 路径、回环地址、单一能力头和限时活动授权。 */
    @Test
    void callbackHttpBoundary() throws Exception {
        var mvc = MockMvcBuilders.standaloneSetup(new AssistantController(service, new ObjectMapper()))
                .setControllerAdvice(new GlobalExceptionHandler(mock(ApplicationEventPublisher.class))).build();
        String path = "/api/assistant/internal/faq-search";
        AtomicReference<String> grant = new AtomicReference<>();
        when(agent.infer(any())).thenAnswer(invocation -> {
            AgentRequest input = invocation.getArgument(0);
            grant.set(input.callbackGrant());
            String body = "{\"query\":\"照明\"}";
            mvc.perform(post(path).contentType(MediaType.APPLICATION_JSON).content(body))
                    .andExpect(status().isUnauthorized());
            mvc.perform(post(path).contentType(MediaType.APPLICATION_JSON).content(body)
                    .header("X-Repair-Assistant-Grant", grant.get())
                    .with(req -> {
                        req.setRemoteAddr("192.0.2.1");
                        req.addHeader("X-Forwarded-For", "127.0.0.1");
                        return req;
                    }))
                    .andExpect(status().isUnauthorized());
            mvc.perform(post(path).contentType(MediaType.APPLICATION_JSON).content(body)
                    .header("X-Repair-Assistant-Grant", grant.get(), grant.get()))
                    .andExpect(status().isUnauthorized());
            mvc.perform(post(path).contentType(MediaType.APPLICATION_JSON)
                    .content("{\"query\":\"照明\",\"unexpected\":true}")
                    .header("X-Repair-Assistant-Grant", grant.get()))
                    .andExpect(status().isBadRequest());
            mvc.perform(post(path).contentType(MediaType.APPLICATION_JSON).content(body)
                    .header("X-Repair-Assistant-Grant", grant.get()))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$[0].faqId").value("7"))
                    .andExpect(jsonPath("$[0].answer").value(FAQ_ANSWER));
            return guidance("7", 1);
        });
        assertThat(service.turn(reporter, "Bearer one", request(null, "灯不亮")).status()).isEqualTo("FAQ_GUIDANCE");
        mvc.perform(post(path).contentType(MediaType.APPLICATION_JSON).content("{\"query\":\"照明\"}")
                .header("X-Repair-Assistant-Grant", grant.get()))
                .andExpect(status().isUnauthorized());
        verify(reader).search(0, "照明", 1, 5);
    }

    /** 当轮证据不能跨版本复用；即使 Java 的知识查询曾有匹配也不许伪造引用。 */
    @Test
    void staleAndUnknownFaqCannotAuthorizeGuidance() {
        when(agent.infer(any())).thenReturn(guidance("7", 1));
        var forged = service.turn(reporter, "Bearer one", request(null, "灯不亮"));
        assertThat(forged.faqGuidance()).isNull();
        when(reader.assistantFaqDetail(7)).thenReturn(detail(1), detail(2));
        when(agent.infer(any())).thenAnswer(invocation -> {
            AgentRequest input = invocation.getArgument(0);
            assertThat(service.searchFaq(input.callbackGrant(), "台灯")).hasSize(1);
            return guidance("7", 1);
        });
        var stale = service.turn(reporter, "Bearer one", request(forged.sessionId(), "再次出现"));
        assertThat(stale.faqGuidance()).isNull();
        assertThat(stale.reply()).contains("需要维修工");
    }

    /** 二次搜索可改词，第三次由 Java 能力预算硬拒绝，不读推荐或写反馈。 */
    @Test
    void callbackBudget() {
        when(agent.infer(any())).thenAnswer(invocation -> {
            AgentRequest input = invocation.getArgument(0);
            service.searchFaq(input.callbackGrant(), "台灯");
            service.searchFaq(input.callbackGrant(), "照明");
            assertThatThrownBy(() -> service.searchFaq(input.callbackGrant(), "第三次")).isInstanceOf(BizException.class);
            return guidance("7", 1);
        });
        assertThat(service.turn(reporter, "Bearer one", request(null, "灯不亮")).status()).isEqualTo("FAQ_GUIDANCE");
        verify(reader, times(2)).search(anyLong(), anyString(), anyInt(), anyInt());
    }

    /** 保留报修地点，不向模型发送账号姓名及联系方式。 */
    @Test
    void identityRedactionRetainsReportLocation() {
        when(agent.infer(any())).thenReturn(answer("ASK_USER", "何时出现故障？", "何时出现故障？", 1, "AI"));
        service.turn(reporter, "Bearer secret-token", request(null, "张三 account-3 教学楼A 203室 13812345678 灯不亮"));
        var capture = ArgumentCaptor.forClass(AgentRequest.class);
        verify(agent).infer(capture.capture());
        assertThat(capture.getValue().description()).doesNotContain("张三", "account-3", "13812345678", "secret-token")
                .contains("教学楼A", "203室");
    }

    /** 具体地点原话及历史交由 Agent 理解，不以 Java 预匹配替代。 */
    @Test
    void locationTextAndHistoryAreAvailableToAgent() {
        when(agent.infer(any())).thenReturn(
                answer("ASK_USER", "哪个楼栋和房间号？", "哪个楼栋和房间号？", 1, "AI"),
                answer("ASK_USER", "什么时候开始？", "什么时候开始？", 2, "AI"));
        var first = service.turn(reporter, "Bearer one", request(null, "我的寝室停电了"));
        service.turn(reporter, "Bearer one", request(first.sessionId(), "教学楼A 203室"));
        var capture = ArgumentCaptor.forClass(AgentRequest.class);
        verify(agent, times(2)).infer(capture.capture());
        var inputs = capture.getAllValues();
        assertThat(inputs.get(0).locationKnown()).isFalse();
        assertThat(inputs.get(1).locationKnown()).isFalse();
        assertThat(inputs.get(1).description()).contains("教学楼A", "203室");
        assertThat(inputs.get(1).history().get(0).content()).contains("寝室停电");
    }

    /** 权威检索异常不得伪装为返回空数组；Java 继续保留直接交接草稿能力。 */
    @Test
    void knowledgeSearchFailureIsNotZeroMatch() {
        when(reader.search(anyLong(), anyString(), anyInt(), anyInt())).thenThrow(
                new BizException(edu.campus.repair.common.response.BizCode.INTERNAL, "KB_QUERY_UNAVAILABLE", "不可用"));
        when(agent.infer(any())).thenAnswer(invocation -> {
            AgentRequest input = invocation.getArgument(0);
            assertThatThrownBy(() -> service.searchFaq(input.callbackGrant(), "故障"))
                    .isInstanceOf(BizException.class);
            return answer("NEEDS_DISPATCH", null, "需维修工检查", 0, "OFFLINE");
        });
        var result = service.turn(reporter, "Bearer one", request(null, "故障"));
        assertThat(result.source()).isEqualTo("OFFLINE");
        assertThat(result.faqGuidance()).isNull();
        var draft = service.turn(reporter, "Bearer one", new TurnRequest(
                result.sessionId(), "", List.of(), null, true));
        assertThat(draft.status()).isEqualTo("USER_REQUESTED_REPORT");
        verify(agent).infer(any());
    }

    /** 用户真实楼栋与房号经唯一目录解析，只有 Agent 实际草稿工具可选取。 */
    @Test
    void realDraftToolsResolveNormalizedLocationAndPreserveCleanDescription() {
        AtomicReference<String> ref = new AtomicReference<>();
        when(agent.infer(any())).thenAnswer(invocation -> {
            AgentRequest input = invocation.getArgument(0);
            assertThat(input.locationKnown()).isFalse();
            assertThat(input.description()).contains("301室", "宿舍A栋");
            var options = service.getReportOptions(input.callbackGrant());
            assertThat(options.categories()).containsExactly(new Choice("2", "照明"));
            assertThat(options.locations()).hasSize(3);
            ref.set(options.locations().stream().filter(item -> item.label().contains("宿舍 A 栋")).findFirst().orElseThrow().ref());
            assertThat(options.locations().toString()).contains("宿舍 A 栋", "宿舍 B 栋", "教学楼A").doesNotContain("fixture-north-a");
            assertThatThrownBy(() -> service.createReportDraft(input.callbackGrant(),
                    new DraftInput("停电", "刚刚发生停电，仅本寝室受影响。", "999", ref.get(), "NORMAL", "301室")))
                    .isInstanceOf(BizException.class);
            var receipt = service.createReportDraft(input.callbackGrant(),
                    new DraftInput("寝室供电中断", "刚刚发生停电，仅本寝室受影响。", "2", ref.get(), "NORMAL", "301室"));
            assertThat(receipt.createdByAgent()).isTrue();
            assertThat(receipt.toString()).doesNotContain("fixture-north-a").contains("301室");
            // 即使模型最后回包损坏，真实工具草稿已经保留。
            return null;
        });
        var result = service.turn(reporter, "Bearer one", request(null, "宿舍A栋301室，刚刚，只有我们停电了"));
        assertThat(result.draft().createdByAgent()).isTrue();
        assertThat(result.draft().title()).isEqualTo("寝室供电中断");
        assertThat(result.draft().description()).isEqualTo("刚刚发生停电，仅本寝室受影响。");
        assertThat(result.draft().categoryId()).isEqualTo("2");
        assertThat(result.draft().buildingCode()).isEqualTo("fixture-north-a");
        assertThat(result.draft().room()).isEqualTo("301室");
        assertThatThrownBy(() -> service.getReportOptions(ref.get())).isInstanceOf(BizException.class);
        var transfer = service.turn(reporter, "Bearer one", new TurnRequest(result.sessionId(), "", List.of(), null, true));
        assertThat(transfer.draft()).isEqualTo(result.draft());
        verify(reportDirectory, never()).insert(any(), anyLong(), any(), anyString(), any());
        verify(agent).infer(any());
    }

    /** 现场简称 A栋301室 来自后续回答，必须唯一解析并通过真实工具写入草稿。 */
    @Test
    void shortBuildingAliasUpdatesPreviousDraft() {
        when(agent.infer(any())).thenAnswer(invocation -> {
            AgentRequest input = invocation.getArgument(0);
            var options = service.getReportOptions(input.callbackGrant());
            if (input.history().isEmpty()) {
                assertThat(input.locationKnown()).isFalse();
                assertThat(options.locations()).hasSize(3);
                service.createReportDraft(input.callbackGrant(),
                        new DraftInput("宿舍停电", "宿舍停电。", "2", null, "NORMAL", null));
                return answer("ASK_USER", "请补充位置。", "请补充位置。", 1, "AI");
            }
            assertThat(input.locationKnown()).isFalse();
            assertThat(input.description()).contains("A栋", "301室");
            assertThat(options.locations()).hasSize(3);
            String ref = options.locations().stream().filter(item -> item.label().contains("宿舍 A 栋")).findFirst().orElseThrow().ref();
            assertThatThrownBy(() -> service.createReportDraft(input.callbackGrant(),
                    new DraftInput("宿舍停电", "仅本寝室断电。", "2", ref, "NORMAL", "999室")))
                    .isInstanceOf(BizException.class);
            service.createReportDraft(input.callbackGrant(),
                    new DraftInput("宿舍停电", "刚刚，仅本寝室断电。", "2", ref, "NORMAL", "301室"));
            return answer("NEEDS_DISPATCH", null, "可报修", 1, "AI");
        });
        var first = service.turn(reporter, "Bearer one", request(null, "我的宿舍停电了"));
        var second = service.turn(reporter, "Bearer one", request(first.sessionId(), "A栋301室，刚刚，只有我们停电"));
        assertThat(second.draft().buildingCode()).isEqualTo("fixture-north-a");
        assertThat(second.draft().room()).isEqualTo("301室");
        assertThat(second.draft().description()).isEqualTo("刚刚，仅本寝室断电。");
        var transfer = service.turn(reporter, "Bearer one", new TurnRequest(second.sessionId(), "", List.of(), null, true));
        assertThat(transfer.draft()).isEqualTo(second.draft());
    }

    /** 同名简称对应多个真实楼栋时绝不擅自选择。 */
    @Test
    void ambiguousShortAliasDoesNotChooseBuilding() {
        when(reportDirectory.buildings()).thenReturn(List.of(
                new Building("fixture-a", "宿舍 A 栋", "北校区", "宿舍区"),
                new Building("fixture-b", "公寓 A 栋", "南校区", "宿舍区")));
        when(agent.infer(any())).thenAnswer(invocation -> {
            AgentRequest input = invocation.getArgument(0);
            assertThat(input.locationKnown()).isFalse();
            assertThat(service.getReportOptions(input.callbackGrant()).locations()).hasSize(2);
            service.createReportDraft(input.callbackGrant(),
                    new DraftInput("停电", "用户报告断电。", "2", null, "NORMAL", "301室"));
            return answer("NEEDS_DISPATCH", null, "可报修", 0, "AI");
        });
        var result = service.turn(reporter, "Bearer one", request(null, "A栋301室停电了"));
        assertThat(result.draft().buildingCode()).isNull();
        assertThat(result.draft().room()).isEqualTo("301室");
    }

    /** FAQ 命中或其它会话线索不能替代 Agent 的实际分类选择。 */
    @Test
    void draftWithoutSelectedCategoryRemainsBlankAfterFaq() {
        when(agent.infer(any())).thenAnswer(invocation -> {
            AgentRequest input = invocation.getArgument(0);
            if (input.history().isEmpty()) {
                service.searchFaq(input.callbackGrant(), "照明");
                return guidance("7", 1);
            }
            service.getReportOptions(input.callbackGrant());
            var receipt = service.createReportDraft(input.callbackGrant(),
                    new DraftInput("照明故障", "灯具不亮。", null, null, "NORMAL", null));
            assertThat(receipt.categoryId()).isNull();
            return answer("NEEDS_DISPATCH", null, "可报修", 0, "AI");
        });
        var first = service.turn(reporter, "Bearer one", request(null, "灯不亮"));
        var second = service.turn(reporter, "Bearer one", request(first.sessionId(), "仍未恢复"));
        assertThat(second.draft().createdByAgent()).isTrue();
        assertThat(second.draft().categoryId()).isNull();
        assertThat(second.draft().buildingCode()).isNull();
        assertThat(second.draft().room()).isNull();
    }

    /** 已生成草稿的地点引用每一轮重新签发；不会暴露旧能力或原始地点。 */
    @Test
    void previousDraftUsesCurrentOpaqueReference() {
        AtomicReference<String> oldRef = new AtomicReference<>();
        when(agent.infer(any())).thenAnswer(invocation -> {
            AgentRequest input = invocation.getArgument(0);
            var options = service.getReportOptions(input.callbackGrant());
            String reference = options.locations().get(0).ref();
            if (oldRef.get() == null) {
                oldRef.set(reference);
                assertThat(options.previousDraft()).isNull();
            } else {
                assertThat(reference).isNotEqualTo(oldRef.get());
                assertThat(options.previousDraft().locationRef()).isEqualTo(reference);
                assertThat(options.previousDraft().room()).isEqualTo("301室");
                assertThat(input.locationKnown()).isTrue();
            }
            service.createReportDraft(input.callbackGrant(), new DraftInput("停电",
                    "用户报告寝室供电中断，并已补充情况。", "2", reference, "NORMAL", "301室"));
            return answer("NEEDS_DISPATCH", null, "可报修", 0, "AI");
        });
        var first = service.turn(reporter, "Bearer one", request(null, "宿舍A栋301室停电"));
        var second = service.turn(reporter, "Bearer one", request(first.sessionId(), "刚刚发生"));
        assertThat(second.draft().createdByAgent()).isTrue();
        assertThat(second.draft().buildingCode()).isEqualTo("fixture-north-a");
        assertThat(second.draft().room()).isEqualTo("301室");
    }

    /** 未生成草稿的模型总结不能伪装为真正工具生成的结果。 */
    @Test
    void modelSummaryWithoutToolIsNotAgentDraft() {
        when(agent.infer(any())).thenReturn(answer("NEEDS_DISPATCH", null, "可报修", 0, "AI"));
        var result = service.turn(reporter, "Bearer one", request(null, "宿舍A栋301室停电"));
        assertThat(result.draft().createdByAgent()).isFalse();
        assertThat(result.draft().buildingCode()).isNull();
        assertThat(result.draft().room()).isNull();
        assertThat(result.draft().categoryId()).isNull();
    }

    /** 第二次主动追问允许发送回答；第三次主动追问不被 Java 接受，转报修不再调用 Agent。 */
    @Test
    void boundedFollowupAndDraft() {
        when(agent.infer(any())).thenReturn(
                answer("ASK_USER", "何时出现故障？", "何时出现故障？", 1, "AI"),
                answer("ASK_USER", "方便提供现场照片吗？", "方便提供现场照片吗？", 2, "AI"),
                answer("ASK_USER", "还需要补充什么？", "还需要补充什么？", 3, "AI"));
        var first = service.turn(reporter, "Bearer one", request(null, "灯不亮"));
        var second = service.turn(reporter, "Bearer one", request(first.sessionId(), "昨天开始"));
        assertThat(second.status()).isEqualTo("ASK_USER");
        assertThat(second.followupCount()).isEqualTo(2);
        assertThat(second.canAsk()).isFalse();
        var third = service.turn(reporter, "Bearer one", request(first.sessionId(), "没有照片，持续故障"));
        assertThat(third.followupCount()).isEqualTo(2);
        assertThat(third.status()).isNotEqualTo("ASK_USER");
        var draft = service.turn(reporter, "Bearer one", new TurnRequest(first.sessionId(), "", List.of(), null, true));
        assertThat(draft.status()).isEqualTo("USER_REQUESTED_REPORT");
        assertThat(draft.steps()).isEmpty();
        verify(agent, times(3)).infer(any());
    }

    /** 无效图片不会进入模型，合法合成图片只转为安全尺寸 JPEG 副本。 */
    @Test
    void imageValidationAndBudgetStatus() throws Exception {
        assertThatThrownBy(() -> AssistantImage.sanitize(List.of("https://example.test/image.jpg")))
                .isInstanceOf(BizException.class);
        var bytes = new ByteArrayOutputStream();
        ImageIO.write(new BufferedImage(10, 10, BufferedImage.TYPE_INT_RGB), "jpeg", bytes);
        String image = "data:image/jpeg;base64," + Base64.getEncoder().encodeToString(bytes.toByteArray());
        when(agent.infer(any())).thenReturn(answer("BUDGET_EXHAUSTED", null, "timeout", 0, "OFFLINE"));
        var result = service.turn(reporter, "Bearer one", new TurnRequest(null, "", List.of(image), null, false));
        assertThat(result.status()).isEqualTo("BUDGET_EXHAUSTED");
        var capture = ArgumentCaptor.forClass(AgentRequest.class);
        verify(agent).infer(capture.capture());
        assertThat(capture.getValue().description()).isEqualTo("仅根据所选图片诊断");
        assertThat(capture.getValue().images()).hasSize(1).first().asString().startsWith("data:image/jpeg;base64,");
    }
}
