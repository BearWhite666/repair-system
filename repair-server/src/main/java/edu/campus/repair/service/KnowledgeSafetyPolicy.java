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
