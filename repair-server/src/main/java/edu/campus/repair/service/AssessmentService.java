package edu.campus.repair.service;

import edu.campus.repair.common.dto.AssessmentModels.Completion;
import edu.campus.repair.common.dto.AssessmentModels.Dispatch;
import edu.campus.repair.common.dto.AssessmentModels.Filter;
import edu.campus.repair.common.dto.AssessmentModels.Page;
import edu.campus.repair.common.dto.AssessmentModels.Ratings;
import edu.campus.repair.common.dto.AssessmentModels.Row;
import edu.campus.repair.common.dto.AssessmentModels.Worker;
import edu.campus.repair.common.dto.CurrentUser;
import edu.campus.repair.common.error.BizException;
import edu.campus.repair.common.response.BizCode;
import edu.campus.repair.mapper.AssessmentMapper;
import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.time.DateTimeException;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/** 同一输入快照产生同一考核结果，不写分数、不影响工单及派单。 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
public class AssessmentService {
    private static final ZoneId ZONE = ZoneId.of("Asia/Shanghai");
    private static final MathContext PRECISION = MathContext.DECIMAL128;
    private static final int EXPORT_LIMIT = 2000;
    private static final Set<String> ALLOWED = Set.of("from", "to", "workerId", "categoryId", "buildingCode",
            "q", "page", "pageSize");
    private final AssessmentMapper mapper;

    /** 先校验真实授权，再读人员与事实；页外数据不载入。 */
    public Page page(CurrentUser user, Map<String, String> query) {
        authorize(user);
        Filter f = filter(query);
        int page = integer(query.getOrDefault("page", "1"), 1_000_000);
        int size = integer(query.getOrDefault("pageSize", "20"), 100);
        long total = mapper.count(f);
        return new Page(rows(f, mapper.workers(f, size, (long) (page - 1) * size)), total, page, size);
    }

    /** 导出一致快照中的全部匹配行；超限直接拒绝，不偷偷截断。 */
    public byte[] csv(CurrentUser user, Map<String, String> query) {
        authorize(user);
        Filter f = filter(query);
        long count = mapper.count(f);
        if (count > EXPORT_LIMIT) {
            throw invalid("最多导出 2000 位维修工，请缩小范围");
        }
        StringBuilder out = new StringBuilder("\uFEFF工号,维修工,派单量,完工量,SLA样本,超时工单,超时率(%),返工工单,返工率(%),评价数,满意度(星),有效耗时轮次,平均处理时长(小时),评分\r\n");
        for (int offset = 0; offset < count; offset += 100) {
            for (Row r : rows(f, mapper.workers(f, 100, offset))) {
                out.append(cell("'" + r.employeeNo())).append(',').append(cell(r.workerName()));
                for (Object value : new Object[]{r.assignedCount(), r.completedCount(), r.slaSampleCount(), r.overdueCount(),
                        r.overdueRate(), r.reworkCount(), r.reworkRate(), r.reviewCount(), r.satisfaction(),
                        r.timedRounds(), r.avgProcessingHours(), r.score()}) {
                    out.append(',').append(value == null ? "" : value);
                }
                out.append("\r\n");
            }
        }
        return out.toString().getBytes(StandardCharsets.UTF_8);
    }

    /** 文本字段即使恶意以空白加公式起始也不得在表格软件中执行。 */
    private String cell(String value) {
        String safe = value.replaceAll("[\\p{Cc}\\uFEFF]", " ");
        if (safe.stripLeading().matches("(?s)^[=+@\\-＝＋＠－].*")) {
            safe = "'" + safe;
        }
        return "\"" + safe.replace("\"", "\"\"") + "\"";
    }

    /** 人员按稳定标识排序；每种事实只执行一次分组查询。 */
    private List<Row> rows(Filter f, List<Worker> workers) {
        if (workers.isEmpty()) {
            return List.of();
        }
        List<Long> ids = workers.stream().map(Worker::id).toList();
        var d = mapper.dispatch(f, ids).stream().collect(Collectors.toMap(Dispatch::worker, Function.identity()));
        var c = mapper.completions(f, ids).stream().collect(Collectors.toMap(Completion::worker, Function.identity()));
        var v = mapper.ratings(f, ids).stream().collect(Collectors.toMap(Ratings::worker, Function.identity()));
        return workers.stream().map(w -> row(w, d.getOrDefault(w.id(), new Dispatch(w.id(), 0, 0, 0)),
                c.getOrDefault(w.id(), new Completion(w.id(), 0, 0, 0, BigDecimal.ZERO)),
                v.getOrDefault(w.id(), new Ratings(w.id(), 0, 0)))).toList();
    }

    /** 按原始计数一次计算，不从已圆整的显示值反推分数。 */
    private Row row(Worker w, Dispatch d, Completion c, Ratings v) {
        BigDecimal late = ratio(BigDecimal.valueOf(d.overdue()), d.samples());
        BigDecimal redo = ratio(BigDecimal.valueOf(c.reworked()), c.completed());
        BigDecimal stars = ratio(BigDecimal.valueOf(v.sum()), v.count());
        BigDecimal hours = ratio(c.micros().divide(BigDecimal.valueOf(3_600_000_000L), PRECISION), c.timed());
        BigDecimal score = late == null || redo == null || stars == null ? null
                : BigDecimal.ONE.subtract(late).multiply(BigDecimal.valueOf(40))
                    .add(BigDecimal.ONE.subtract(redo).multiply(BigDecimal.valueOf(30)))
                    .add(stars.multiply(BigDecimal.valueOf(6)));
        return new Row(Long.toString(w.id()), w.displayName(), w.employeeNo(), d.assigned(), c.completed(),
                d.samples(), d.overdue(), percent(late), c.reworked(), percent(redo), v.count(), rounded(stars),
                c.timed(), rounded(hours), rounded(score));
    }

    /** 无样本不给分。 */
    private BigDecimal ratio(BigDecimal numerator, long denominator) {
        return denominator == 0 ? null : numerator.divide(BigDecimal.valueOf(denominator), PRECISION);
    }

    /** 对外显示百分制比率。 */
    private BigDecimal percent(BigDecimal value) {
        return value == null ? null : rounded(value.movePointRight(2));
    }

    /** 两位小数对齐；没有来源维持 null。 */
    private BigDecimal rounded(BigDecimal value) {
        return value == null ? null : value.setScale(2, RoundingMode.HALF_UP);
    }

    /** 校验角色、令牌权限及当前数据库权限三者，不信任前端隐藏按钮。 */
    private void authorize(CurrentUser user) {
        if (user == null) {
            throw new BizException(BizCode.UNAUTHORIZED, "UNAUTHENTICATED", "请先登录");
        }
        if (!user.hasRole("ADMIN") || !user.permissions().contains("ASSESSMENT_VIEW") || !mapper.mayView(user.id())) {
            throw new BizException(BizCode.FORBIDDEN, "FORBIDDEN", "无权查看维修工考核");
        }
    }

    /** 仅接受已知筛选，不因拼写错误把请求扩大到无条件查询。 */
    private Filter filter(Map<String, String> q) {
        if (!ALLOWED.containsAll(q.keySet())) {
            throw invalid("未知考核筛选项");
        }
        try {
            LocalDate from = LocalDate.parse(q.getOrDefault("from", ""));
            LocalDate to = LocalDate.parse(q.getOrDefault("to", ""));
            if (from.getYear() < 1970 || to.getYear() > 9998 || to.isBefore(from)
                    || ChronoUnit.DAYS.between(from, to) >= 366) {
                throw invalid("请选择最多 366 天的有效日期范围");
            }
            return new Filter(from.atStartOfDay(ZONE).toInstant(), to.plusDays(1).atStartOfDay(ZONE).toInstant(),
                    id(q.get("categoryId")), text(q.get("buildingCode"), 64), id(q.get("workerId")), text(q.get("q"), 64));
        } catch (DateTimeException ex) {
            throw invalid("日期格式应为 YYYY-MM-DD");
        }
    }

    /** 可选文本不允许控制字符；空白筛选按未设置处理。 */
    private String text(String s, int max) {
        if (s == null || s.isBlank()) {
            return null;
        }
        if (s.length() > max || s.codePoints().anyMatch(Character::isISOControl)) {
            throw invalid("筛选值长度或格式不正确");
        }
        return s.strip();
    }

    /** 只接受正整数 ID；不将非法值默认为全部。 */
    private Long id(String value) {
        if (value == null) {
            return null;
        }
        try {
            long id = Long.parseLong(value);
            if (id <= 0) {
                throw invalid("编号必须为正整数");
            }
            return id;
        } catch (NumberFormatException ex) {
            throw invalid("编号格式不正确");
        }
    }

    /** 限制页号与单页规模。 */
    private int integer(String value, int max) {
        Long v = id(value);
        if (v == null || v > max) {
            throw invalid("分页值超出范围");
        }
        return v.intValue();
    }

    /** 使用项目统一校验错误。 */
    private BizException invalid(String message) {
        return new BizException(BizCode.VALIDATION, "ASSESSMENT_FILTER_INVALID", message);
    }
}
