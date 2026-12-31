package edu.campus.repair.service;

import edu.campus.repair.common.dto.CurrentUser;
import edu.campus.repair.common.dto.DashboardModels.Count;
import edu.campus.repair.common.dto.DashboardModels.Filter;
import edu.campus.repair.common.dto.DashboardModels.Options;
import edu.campus.repair.common.dto.DashboardModels.Overview;
import edu.campus.repair.common.dto.DashboardModels.Ticket;
import edu.campus.repair.common.error.BizException;
import edu.campus.repair.common.response.BizCode;
import edu.campus.repair.mapper.DashboardMapper;
import edu.campus.repair.util.DashboardWorkbook;
import java.time.Clock;
import java.time.DateTimeException;
import java.time.Duration;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 只读看板：汇总与导出共享过滤与授权，绩效由考核模块负责。 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class DashboardService {
    private static final ZoneId CAMPUS = ZoneId.of("Asia/Shanghai");
    private static final DateTimeFormatter DISPLAY = DateTimeFormatter.ofPattern("uuuu-MM-dd HH:mm").withZone(CAMPUS);
    private final DashboardMapper mapper;
    private final Clock clock;

    /** 返回已授权的真实筛选选项。 */
    public Options options(CurrentUser actor) {
        authorize(actor);
        return mapper.options();
    }

    /** 单遍统计同一批工单；耗时和评价分别维护真实分母。 */
    public Overview overview(CurrentUser actor, Map<String, String> query) {
        authorize(actor);
        LocalDate today = LocalDate.now(clock.withZone(CAMPUS));
        Filter f = filter(query, today);
        var totals = new Totals(today, f);
        mapper.each(f, false, totals::add);
        return totals.result();
    }

    /** 导出明确筛选下的最小工单列；绝不截断或导出所有报修原文。 */
    public byte[] export(CurrentUser actor, Map<String, String> query, String format) {
        authorize(actor);
        if (!Set.of("csv", "xlsx").contains(format)) {
            throw invalid("请选择 CSV 或 Excel 格式");
        }
        Filter f = filter(query, LocalDate.now(clock.withZone(CAMPUS)));
        List<List<String>> rows = new ArrayList<>();
        rows.add(List.of("工单号", "创建时间（上海）", "故障分类", "楼栋", "当前负责人", "当前状态", "超时", "确认完成时间（上海）", "评分"));
        mapper.each(f, true, r -> {
            if (rows.size() > 10000) {
                throw invalid("超过一万张工单，请缩短日期范围后导出");
            }
            rows.add(List.of(r.number(), DISPLAY.format(r.created()), r.category(), r.building(), r.worker() == null ? "" : r.worker(),
                    status(r.status()), r.overdue() ? "是" : "否", r.completed() == null ? "" : DISPLAY.format(r.completed()),
                    r.score() == null ? "" : r.score().toString()));
        });
        return DashboardWorkbook.encode(rows, format);
    }

    /** 旧状态兼容但不与完成混淆。 */
    private static String status(String code) {
        return switch (code) {
            case "PENDING", "NEEDS_DISPATCH" -> "待派单";
            case "ASSIGNED" -> "已派单";
            case "PROCESSING", "IN_PROGRESS" -> "维修中";
            case "PENDING_CONFIRM" -> "待确认";
            case "COMPLETED" -> "已完成";
            case "CANCELLED", "CANCELED" -> "已取消";
            default -> code;
        };
    }

    /** 授权不能从前端可见性推导。 */
    private void authorize(CurrentUser actor) {
        if (actor == null) {
            throw new BizException(BizCode.UNAUTHORIZED, "TOKEN_INVALID", "请登录");
        }
        if (!actor.hasRole("ADMIN") || !actor.permissions().contains("DASHBOARD_VIEW") || !mapper.mayView(actor.id())) {
            throw new BizException(BizCode.FORBIDDEN, "FORBIDDEN", "无权查看数据看板");
        }
    }

    /** 等价请求统一解析，错误参数不降级为全量查询。 */
    static Filter filter(Map<String, String> q, LocalDate today) {
        if (!Set.of("from", "to", "categoryId", "buildingCode", "workerId").containsAll(q.keySet())
                || q.containsKey("from") != q.containsKey("to")) {
            throw invalid("请检查筛选条件");
        }
        try {
            LocalDate from = LocalDate.parse(q.getOrDefault("from", today.minusDays(29).toString()));
            LocalDate to = LocalDate.parse(q.getOrDefault("to", today.toString()));
            if (from.isBefore(LocalDate.of(1000, 1, 2)) || to.isAfter(LocalDate.of(9999, 12, 30))
                    || to.isBefore(from) || ChronoUnit.DAYS.between(from, to) >= 366) {
                throw invalid("日期范围须为一至三百六十六天");
            }
            String building = q.get("buildingCode");
            if (building != null && (building.isBlank() || building.length() > 64 || building.chars().anyMatch(Character::isISOControl))) {
                throw invalid("楼栋编号无效");
            }
            return new Filter(from, to, id(q.get("categoryId")), building, id(q.get("workerId")));
        } catch (DateTimeException | NumberFormatException e) {
            throw invalid("日期或编号格式无效");
        }
    }

    /** 标识只接受十进制正整数。 */
    private static Long id(String id) {
        if (id == null) {
            return null;
        }
        if (!id.matches("[1-9][0-9]{0,18}")) {
            throw invalid("编号无效");
        }
        return Long.valueOf(id);
    }

    /** 转为统一输入错误。 */
    private static BizException invalid(String message) {
        return new BizException(BizCode.VALIDATION, "DASHBOARD_FILTER_INVALID", message);
    }

    /** 每次请求独享的聚合器。 */
    private static final class Totals {
        private final LocalDate today;
        private final Map<String, Long> categories = new HashMap<>();
        private final Map<String, Long> trend = new LinkedHashMap<>();
        private final Map<String, Long> ratings = new LinkedHashMap<>();
        private long total, pending, processing, confirming, completed, overdue, seconds, durations, scores, reviews;

        /** 预置所选区间最后30日和全部星级。 */
        Totals(LocalDate today, Filter f) {
            this.today = today;
            LocalDate start = f.to().minusDays(29).isAfter(f.from()) ? f.to().minusDays(29) : f.from();
            start.datesUntil(f.to().plusDays(1)).forEach(d -> trend.put(d.toString(), 0L));
            for (int n = 1; n <= 5; n++) {
                ratings.put(String.valueOf(n), 0L);
            }
        }

        /** 来自每张唯一工单的贡献。 */
        void add(Ticket r) {
            total++;
            switch (r.status()) {
                case "PENDING", "NEEDS_DISPATCH" -> pending++;
                case "ASSIGNED", "PROCESSING", "IN_PROGRESS" -> processing++;
                case "PENDING_CONFIRM" -> confirming++;
                case "COMPLETED" -> {
                    if (r.completed() != null && r.completed().atZone(CAMPUS).toLocalDate().equals(today)) {
                        completed++;
                    }
                }
                default -> { }
            }
            if (r.overdue()) {
                overdue++;
            }
            categories.merge(r.category(), 1L, Long::sum);
            trend.computeIfPresent(r.created().atZone(CAMPUS).toLocalDate().toString(), (key, count) -> count + 1);
            if (r.repaired() != null && !r.repaired().isBefore(r.created())) {
                durations++;
                seconds += Duration.between(r.created(), r.repaired()).getSeconds();
            }
            if (r.score() != null) {
                reviews++;
                scores += r.score();
                ratings.merge(r.score().toString(), 1L, Long::sum);
            }
        }

        /** 两位小数；无样本不假装为 0。 */
        private static Double average(double sum, long n) {
            return n == 0 ? null : Math.round(100.0 * sum / n) / 100.0;
        }

        /** 转为稳定、可展示的顺序。 */
        Overview result() {
            var byCategory = categories.entrySet().stream().map(e -> new Count(e.getKey(), e.getValue()))
                    .sorted(java.util.Comparator.comparingLong(Count::count).reversed().thenComparing(Count::label)).toList();
            return new Overview(total, pending, processing, confirming, completed, overdue, average(seconds / 3600.0, durations),
                    average(scores, reviews), byCategory, counts(trend), counts(ratings));
        }

        /** 有序映射到公开 DTO。 */
        private static List<Count> counts(Map<String, Long> source) {
            return source.entrySet().stream().map(e -> new Count(e.getKey(), e.getValue())).toList();
        }
    }
}
