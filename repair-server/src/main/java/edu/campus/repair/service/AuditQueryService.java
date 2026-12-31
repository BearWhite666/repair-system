package edu.campus.repair.service;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import edu.campus.repair.common.dto.AuditEvent;
import edu.campus.repair.common.dto.AuditFailure;
import edu.campus.repair.common.dto.AuditModels.Detail;
import edu.campus.repair.common.dto.AuditModels.Filter;
import edu.campus.repair.common.dto.AuditModels.Page;
import edu.campus.repair.common.dto.AuditModels.Summary;
import edu.campus.repair.common.dto.CurrentUser;
import edu.campus.repair.common.error.BizException;
import edu.campus.repair.common.response.BizCode;
import edu.campus.repair.mapper.AuditLogMapper;
import edu.campus.repair.mapper.AuditLogMapper.Row;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Pattern;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 提供授权的脱敏审计查询和有界导出，不将历史快照原样复显。 */
@Service
@RequiredArgsConstructor
public class AuditQueryService {
    private static final Pattern LABEL = Pattern.compile("[A-Z][A-Z0-9_]{0,63}");
    private static final Set<String> ROLES = Set.of("ADMIN", "REPORTER", "WORKER");
    private static final Set<String> RESULTS = Set.of("SUCCESS", "DENIED", "FAILURE");
    private static final Set<String> FILTER_KEYS = Set.of("from", "to", "actorId", "actorName", "action", "resourceType",
            "resourceId", "result", "traceId", "page", "size");
    private static final int EXPORT_MAX = 10000;
    private static final Duration RETENTION = Duration.ofDays(180);
    private final AuditLogMapper mapper;
    private final CriticalAuditWriter writer;
    private final SecurityAuditReporter failureAudit;
    private final ObjectMapper json;
    private final Clock clock;

    /** 只读、签名角色授权，按相同条件统计和分页。 */
    @Transactional(readOnly = true)
    public Page list(CurrentUser actor, Map<String, String> query) {
        authorize(actor);
        Filter filter = filter(query, false);
        int page = positive(query.get("page"), 1, 10000);
        int size = positive(query.get("size"), 20, 100);
        return new Page(summaries(mapper.list(filter, ((long) page - 1) * size, size)),
                mapper.count(filter), page, size);
    }

    /** 返回主键对应的保留期内安全摘要。 */
    @Transactional(readOnly = true)
    public Detail detail(CurrentUser actor, String id) {
        authorize(actor);
        Row row = mapper.byId(requireId(id), clock.instant().minus(RETENTION))
                .orElseThrow(() -> new BizException(BizCode.NOT_FOUND, "AUDIT_NOT_FOUND", "未找到审计记录"));
        Summary s = summaries(List.of(row)).get(0);
        return new Detail(s.id(), s.occurredAt(), s.actorKind(), s.actorId(), s.action(), s.resourceType(),
                s.resourceId(), s.result(), s.traceId(), s.actorDisplayName(), roles(row.roles()), reason(row),
                project(row, row.before()), project(row, row.after()));
    }

    /** 限制范围和条数，完成成功审计前不向客户端交付导出数据。 */
    @Transactional
    public byte[] export(CurrentUser actor, Map<String, String> query) {
        authorize(actor);
        Filter filter = filter(query, true);
        List<Row> rows = mapper.list(filter, 0, EXPORT_MAX + 1);
        if (rows.size() > EXPORT_MAX) {
            throw invalid("结果超过 10000 条，请缩短导出范围");
        }
        StringBuilder csv = new StringBuilder("\uFEFF编号,时间,操作人类型,操作人编号,动作,资源类型,资源编号,结果,追踪编号\r\n");
        for (Row row : rows) {
            Summary s = view(row, Map.of());
            csv.append(String.join(",", quote(s.id()), quote(s.occurredAt().toString()), quote(s.actorKind()),
                    quote(s.actorId()), quote(s.action()), quote(s.resourceType()), quote(s.resourceId()), quote(s.result()),
                    quote(s.traceId()))).append("\r\n");
        }
        long days = Math.max(1, (Duration.between(filter.from(), filter.to()).toSeconds() + 86399) / 86400);
        writer.appendInTransaction(new AuditEvent("AUDIT_EXPORT", "AUDIT_LOG", null, java.util.UUID.randomUUID().toString(),
                Map.of(), Map.of("rowCount", rows.size(), "rangeDays", days)));
        return csv.toString().getBytes(StandardCharsets.UTF_8);
    }

    /** 轻量确认真实审计表可以访问。 */
    boolean available() {
        try {
            mapper.probe();
            return true;
        } catch (RuntimeException ex) {
            return false;
        }
    }

    /** 在导出事务失败后记录固定失败原因，权限拒绝由授权点处理。 */
    public void recordExportFailure(BizCode code) {
        if (code != BizCode.FORBIDDEN && code != BizCode.UNAUTHORIZED) {
            failureAudit.recordFailure(new AuditFailure("AUDIT_EXPORT", "AUDIT_LOG", null,
                    java.util.UUID.randomUUID().toString(), code == BizCode.VALIDATION ? "DENIED" : "FAILURE",
                    code == BizCode.VALIDATION ? "INVALID_FILTER" : "WRITE_FAILED"));
        }
    }

    /** 精确查询可能跨日的同一追踪编号，不使用普通列表的近七日默认值。 */
    @Transactional(readOnly = true)
    public List<Summary> byTrace(CurrentUser actor, String traceId) {
        authorize(actor);
        Instant now = clock.instant();
        return summaries(mapper.list(
                new Filter(now.minus(RETENTION), now, null, null, null, null, null, null, normalTrace(traceId)), 0, 50));
    }

    /** 每次也从实际角色权限关联校验，不接受过期权限或通用管理员声明。 */
    void authorize(CurrentUser actor) {
        if (actor == null) {
            recordDenied();
            throw new BizException(BizCode.UNAUTHORIZED, "TOKEN_INVALID", "请登录");
        }
        if (!actor.hasRole("ADMIN") || !actor.permissions().contains("AUDIT_VIEW") || !mapper.mayView(actor.id())) {
            recordDenied();
            throw new BizException(BizCode.FORBIDDEN, "FORBIDDEN", "无权查看审计记录");
        }
    }

    /** 只在业务授权点实际拒绝时记录一次固定摘要。 */
    private void recordDenied() {
        failureAudit.recordFailure(new AuditFailure("AUDIT_ACCESS", "AUDIT_LOG", null,
                java.util.UUID.randomUUID().toString(), "DENIED", "ACCESS_DENIED"));
    }

    /** 严格验证用于精确查询的追踪编号。 */
    String normalTrace(String raw) {
        if (raw == null || !raw.matches("[0-9a-fA-F]{32}") || "0".repeat(32).equals(raw)) {
            throw invalid("追踪编号格式无效");
        }
        return raw.toLowerCase(java.util.Locale.ROOT);
    }

    /** 规范化过滤器；导出必须明确给出时间边界。 */
    private Filter filter(Map<String, String> params, boolean export) {
        if (!FILTER_KEYS.containsAll(params.keySet())
                || export && (!params.containsKey("from") || !params.containsKey("to")
                        || params.containsKey("page") || params.containsKey("size"))) {
            throw invalid("筛选条件不正确");
        }
        Instant now = clock.instant();
        Instant to = parseDate(params.get("to"), now);
        Instant from = parseDate(params.get("from"), to.minus(Duration.ofDays(7)));
        if (from.isBefore(now.minus(RETENTION)) || to.isBefore(from) || to.isAfter(now.plusSeconds(60))
                || Duration.between(from, to).compareTo(Duration.ofDays(31)) > 0) {
            throw invalid("请选择保留期内不超过 31 天的范围");
        }
        String result = params.get("result");
        if (result != null && !RESULTS.contains(result)) {
            throw invalid("结果筛选不正确");
        }
        String trace = params.get("traceId");
        String actorName = params.get("actorName");
        if (actorName != null && (params.containsKey("actorId") || safeDisplayName(actorName) == null)) {
            throw invalid("请输入完整的操作者显示名或用户编号");
        }
        return new Filter(from, to, optionalId(params.get("actorId")), safeDisplayName(actorName),
                requireLabel(params.get("action"), 64),
                requireLabel(params.get("resourceType"), 32), optionalId(params.get("resourceId")),
                result, trace == null ? null : normalTrace(trace));
    }

    /** 解码 ISO 时间，不回显非法输入。 */
    private Instant parseDate(String raw, Instant fallback) {
        if (raw == null) {
            return fallback;
        }
        try {
            if (raw.length() > 35) {
                throw invalid("请输入有效时间");
            }
            return Instant.parse(raw);
        } catch (DateTimeParseException ex) {
            throw invalid("请输入有效时间");
        }
    }

    /** 解析正整数分页参数。 */
    private int positive(String raw, int fallback, int max) {
        if (raw == null) {
            return fallback;
        }
        long parsed = requireId(raw);
        if (parsed > max) {
            throw invalid("分页参数超出范围");
        }
        return (int) parsed;
    }

    /** 解析可选长整数编号。 */
    private Long optionalId(String raw) {
        return raw == null ? null : requireId(raw);
    }

    /** 检查十进制长整数，拒绝负数、前导加号和溢出。 */
    private long requireId(String raw) {
        try {
            if (raw == null || !raw.matches("[1-9][0-9]{0,18}")) {
                throw invalid("编号格式不正确");
            }
            return Long.parseLong(raw);
        } catch (NumberFormatException ex) {
            throw invalid("编号格式不正确");
        }
    }

    /** 动作和资源使用固定代码语法，不接收任意文本。 */
    private String requireLabel(String raw, int max) {
        if (raw != null && (raw.length() > max || !LABEL.matcher(raw).matches())) {
            throw invalid("动作或资源代码不正确");
        }
        return raw;
    }

    /** 批量补充当前显示名；不回写历史快照、不推断系统或匿名记录的用户。 */
    private List<Summary> summaries(List<Row> rows) {
        List<Long> actorIds = rows.stream().map(this::trustedActorId).filter(Objects::nonNull).distinct().toList();
        Map<Long, String> names = mapper.actorDisplayNames(actorIds);
        return rows.stream().map(row -> view(row, names)).toList();
    }

    /** 老版本只在可信业务写入口中为人员写正 ID；未知类型、系统和匿名不按 ID 联表。 */
    private Long trustedActorId(Row row) {
        Long id = row.actorId();
        return (row.actorKind() == null || "USER".equals(row.actorKind()))
                && id != null && id > 0 ? id : null;
    }

    /** 显示名仅作当前身份提示；忽略空白、隐形控制字符和明显的联系地址或纯数字账号。 */
    private String safeDisplayName(String value) {
        if (value == null) {
            return null;
        }
        String name = value.strip();
        boolean unsafe = name.isBlank() || name.length() > 64 || name.contains("@")
                || name.codePoints().noneMatch(Character::isLetter)
                || name.codePoints().anyMatch(cp -> Character.isISOControl(cp) || Character.getType(cp) == Character.FORMAT);
        return unsafe ? null : name;
    }

    /** 仅呈现受信身份；旧行 actor=0 保留历史身份未知，不猜测真实身份。 */
    private Summary view(Row row, Map<Long, String> names) {
        Long actorId = trustedActorId(row);
        String kind = actorId != null ? "USER"
                : "SYSTEM".equals(row.actorKind()) || "ANONYMOUS".equals(row.actorKind())
                ? row.actorKind() : "UNKNOWN";
        String trace = row.traceId() != null && row.traceId().matches("[0-9a-f]{32}") ? row.traceId() : null;
        String name = actorId == null ? null : safeDisplayName(names.get(actorId));
        return new Summary(Long.toString(row.id()), row.occurredAt(), kind, decimal(actorId), safe(row.action()),
                safe(row.resourceType()), decimal(row.resourceId()), safe(row.result()), trace, name);
    }

    /** 只在已登记的新审计行上二次投影，不向 UI 透传任何旧 raw JSON。 */
    private Map<String, Object> project(Row row, String raw) {
        if (row.operationKey() == null || raw == null || raw.length() > 1024) {
            return null;
        }
        try {
            Map<String, Object> fields = json.readValue(raw, new TypeReference<Map<String, Object>>() { });
            return AuditPolicy.projection(row.action(), fields);
        } catch (java.io.IOException | IllegalArgumentException ex) {
            return null;
        }
    }

    /** 只呈现登记的原因代码。 */
    private String reason(Row row) {
        if (row.reason() == null || row.operationKey() == null || row.action() == null) {
            return null;
        }
        try {
            AuditPolicy.validateFailure(row.action(), row.result(), row.reason());
            return row.reason();
        } catch (IllegalArgumentException ex) {
            return null;
        }
    }

    /** 过滤角色代码快照。 */
    private List<String> roles(String value) {
        return value == null ? List.of() : Arrays.stream(value.split(",")).filter(ROLES::contains).distinct().toList();
    }

    /** 浏览器可无损读取的长整型编号文本。 */
    private String decimal(Long id) {
        return id == null || id < 1 ? null : id.toString();
    }

    /** 不向前端显示未登记格式的历史标签。 */
    private String safe(String label) {
        return label != null && LABEL.matcher(label).matches() ? label : "UNKNOWN";
    }

    /** 转义 CSV 字段，并对电子表格公式前缀做惰性化。 */
    private String quote(String value) {
        String clean = value == null ? "" : value;
        if (!clean.isEmpty() && "=+-@\t\r\n".indexOf(clean.charAt(0)) >= 0) {
            clean = "'" + clean;
        }
        return "\"" + clean.replace("\"", "\"\"") + "\"";
    }

    /** 生成无输入回显的校验错误。 */
    private BizException invalid(String message) {
        return new BizException(BizCode.VALIDATION, "AUDIT_FILTER_INVALID", message);
    }
}
