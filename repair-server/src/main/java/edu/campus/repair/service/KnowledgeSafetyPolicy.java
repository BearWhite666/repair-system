package edu.campus.repair.service;

import edu.campus.repair.common.dto.KnowledgeModels.SafeStep;
import edu.campus.repair.common.error.BizException;
import edu.campus.repair.common.response.BizCode;
import edu.campus.repair.entity.KnowledgeRows.PublicAction;
import edu.campus.repair.entity.KnowledgeRows.Version;
import java.text.Normalizer;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Pattern;
import org.springframework.stereotype.Component;

/** 只渲染低风险、无工具的固定观察动作；默认拒绝不认识的动作。 */
@Component
public class KnowledgeSafetyPolicy {
    /** 固定内联观察步骤，只允许服务端持有的安全模板。 */
    public Optional<SafeStep> inlineStep(long faqId, int version, int order, String key) {
        if (key == null || order <= 0) {
            return Optional.empty();
        }
        return Optional.ofNullable(TEMPLATES.get(key)).map(template ->
                new SafeStep("faq-step:" + faqId + ":" + version + ":" + order, version,
                        template.title(), template.instruction()));
    }

    /** 渲染只使用这里批准的固定标题和句子。 */
    private record Template(String title, String instruction) {
    }

    private static final Map<String, Template> TEMPLATES = Map.of(
            "OBSERVE_LOCATION", new Template("确认发生位置", "从安全位置记录问题所在楼栋、楼层和房间号。"),
            "OBSERVE_VISIBLE_STATUS", new Template("观察可见状态", "从安全距离记录已能看到的现象，不触碰设备。"),
            "READ_VISIBLE_LABEL", new Template("记录可见标识", "仅记录原本清晰可见的设备标识，不靠近或移开遮挡。")
    );
    private static final Pattern UNSAFE_PUBLIC_TITLE = Pattern.compile(
            "[<>\\p{Cntrl}]|(?:请|可以|如何|怎么|自行|尝试|直接).{0,20}(?:拆卸|拆开|断开电源|接线|登高|爬高|"
            + "开阀|关阀|短接|跳线|点火|引燃|旁路|触碰|撬开|接触配电|打开配电|调节燃气)");

    // 明确险情只允许发布报修提示；不需要用户观察、接近或操作现场。
    private static final Pattern DANGER = Pattern.compile("燃气|煤气|漏电|触电|冒烟|火灾|电弧|高压|配电|危险|紧急|疑似起火|强烈异味|电池鼓包");

    /** 仅服务端固定危险场景说明可被发布。 */
    public static final String DANGER_NOTICE = "请远离危险区域并立即报修。";
    private static final Pattern DANGEROUS_ANSWER = Pattern.compile(
            "拆(?:卸|开|除|解|装)(?:电器|电气|设备|开关|插座|配电|电箱|电源|燃气|管道|灯具|外壳)|"
            + "拆装|(?<!连)接线|短接|跨接|旁路|撬开|打开(?:配电箱|电箱|电表箱|电气柜|燃气阀|煤气阀)|"
            + "操作(?:总闸|配电柜|燃气阀)|调节(?:燃气|煤气|减压阀)|切断(?:总闸|电源)|"
            + "通电测试|带电|攀爬|登高|爬梯|接触裸露|剥线|拔(?:电线|导线)");
    private static final Pattern SAFE_WARNING = Pattern.compile(
            "(?:请勿|不要|禁止|切勿)(?:自行)?(?:拆卸设备|拆开设备|接线|攀爬|登高|接触裸露电线|操作总闸|带电操作|"
            + "靠近(?:危险区域|现场|设备)?|触碰(?:设备|电线)?|触摸(?:设备|电线)?|接触(?:带电设备|设备|电线)?|"
            + "拔掉?插头|插拔(?:设备|插头))");
    private static final Pattern DANGEROUS_CONTEXT_ACTION = Pattern.compile(
            "靠近|触碰|触摸|接触|拔(?:掉|下)?(?:电源|电器)?插头|插拔|"
            + "检查(?:危险|故障)?(?:现场|配电箱|电线|插座|漏电|冒烟|燃气|设备)|"
            + "观察(?:冒烟|漏电)现场|移动(?:带电)?设备|重新供电");

    /** 保存草稿允许空，发布新版本必须包含审核通过的普通正文。 */
    public void authorizeAnswer(String title, String answer, boolean historical) {
        if (answer == null || answer.isBlank()) {
            if (!historical) {
                throw unsafe("发布前请填写解决说明");
            }
            return;
        }
        if (!safeAnswer(title, answer)) {
            throw unsafe("解决说明含不安全操作；危险场景仅允许固定安全告知：" + DANGER_NOTICE);
        }
    }

    /** 公共读端再次检查当前版本批准、来源、核验及安全正文，失败时不展示。 */
    public String publicAnswer(String title, String answer, boolean approved, String source, String verification) {
        if (!approved || source == null || source.isBlank() || verification == null || verification.isBlank()
                || !allowsSelfHelp(title) || !safeAnswer(title, answer)) {
            return null;
        }
        return answer;
    }

    /** 普通网络设置、重连等答复可用；危险维修指令拒绝。 */
    private boolean safeAnswer(String title, String answer) {
        if (answer == null || answer.isBlank() || answer.codePointCount(0, answer.length()) > 2000
                || answer.indexOf('<') >= 0 || answer.indexOf('>') >= 0
                || answer.codePoints().anyMatch(ch -> Character.isISOControl(ch) && ch != '\n' && ch != '\r' && ch != '\t')) {
            return false;
        }
        if (!allowsSelfHelp(title)) {
            return DANGER_NOTICE.equals(answer);
        }
        String normalized = SAFE_WARNING.matcher(normalize(answer)).replaceAll("");
        return !DANGEROUS_ANSWER.matcher(normalized).find()
                && (!DANGER.matcher(normalized).find() || !DANGEROUS_CONTEXT_ACTION.matcher(normalized).find());
    }

    /** 明确险情问题不提供自助观察步骤。 */
    public boolean allowsSelfHelp(String title) {
        return !DANGER.matcher(normalize(title)).find();
    }

    /** 共享归一化，不解释搜索中的通配字符。 */
    public String normalize(String text) {
        return Normalizer.normalize(text == null ? "" : text.strip(), Normalizer.Form.NFKC)
                .strip().toLowerCase(Locale.ROOT);
    }

    /** 分类、版本及引用检查由业务事务完成；这里只校验策略。 */
    public void authorizePublication(String kind, Version v) {
        if (v.sourceReference().isBlank() || v.verificationNote().isBlank() || !v.approved()) {
            throw unsafe("发布前需要管理员核准来源和核验说明");
        }
        if ("FAQ".equals(kind)) {
            if (UNSAFE_PUBLIC_TITLE.matcher(normalize(v.title())).find()) {
                throw unsafe("问题标题不能提供操作指令");
            }
        } else if (v.userDoable() && step(new PublicAction(v.entryId(), v.version(), v.actionTemplate(),
                v.actionRisk(), v.toolsUsed(), true, v.approved())).isEmpty()) {
            throw unsafe("只有已审核、无需工具的安全观察才能面向报修人");
        }
    }

    /** 动作响应只输出固定安全模板，任意内部标题或描述不对外。 */
    public Optional<SafeStep> step(PublicAction action) {
        if (action.actionTemplate() == null || !"LOW".equals(action.actionRisk()) || !action.toolsUsed().isEmpty()
                || !action.approved() || !action.userDoable()) {
            return Optional.empty();
        }
        return Optional.ofNullable(TEMPLATES.get(action.actionTemplate())).map(template ->
                new SafeStep(Long.toString(action.actionId()), action.actionVersion(), template.title(),
                        template.instruction()));
    }

    /** 使用受限错误码，不在失败日志回显管理员内容。 */
    public BizException unsafe(String message) {
        return new BizException(BizCode.VALIDATION, "KB_UNSAFE", message);
    }
}
