package edu.campus.repair.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import edu.campus.repair.common.dto.CurrentUser;
import edu.campus.repair.common.dto.KnowledgeModels.AdminDetail;
import edu.campus.repair.common.dto.KnowledgeModels.AdminVersion;
import edu.campus.repair.common.dto.KnowledgeModels.DraftRequest;
import edu.campus.repair.common.dto.KnowledgeModels.ImportIssue;
import edu.campus.repair.common.dto.KnowledgeModels.ImportResult;
import edu.campus.repair.common.dto.KnowledgeModels.Kind;
import edu.campus.repair.common.error.BizException;
import edu.campus.repair.common.response.BizCode;
import edu.campus.repair.util.UserCsv;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/** 只导入草稿；每条记录独立使用管理事务，失败不改线上内容。 */
@Service
@RequiredArgsConstructor
public class KnowledgeImportService {
    private static final List<String> LEGACY_HEADER = List.of("id", "expectedRevision", "title", "primaryCategoryId", "categoryIds",
            "sortOrder", "keywords", "actions", "sourceReference", "verificationNote", "actionTemplate", "actionRisk", "tools", "userDoable");
    private static final List<String> HEADER = List.of("id", "expectedRevision", "title", "answer", "primaryCategoryId",
            "sortOrder", "keywords", "sourceReference", "verificationNote");
    private static final int MAX_ROWS = 1000;
    private final KnowledgeAdminService admin;
    private final ObjectMapper json;

    /** 支持统一 CSV 表头或单条具名字段 Markdown。 */
    public ImportResult importDrafts(CurrentUser actor, Kind kind, byte[] bytes, boolean markdown) {
        admin.requireAdmin(actor);
        if (kind != Kind.FAQ) {
            throw invalid("旧自查动作仅可读取历史，不再支持导入");
        }
        List<ImportRow> rows = markdown ? markdown(bytes) : csv(bytes);
        int saved = 0;
        List<ImportIssue> issues = new ArrayList<>();
        for (ImportRow row : rows) {
            try {
                if (row.error() != null) {
                    throw invalid(row.error());
                }
                Map<String, String> f = row.values();
                if (!value(f, "actions").isBlank() || !value(f, "actionTemplate").isBlank()
                        || !value(f, "actionRisk").isBlank() || !value(f, "tools").isBlank()
                        || bool(value(f, "userDoable"))) {
                    throw invalid("旧自查步骤已停用，请使用新版模板填写解决说明");
                }
                DraftRequest draft = new DraftRequest(number(value(f, "expectedRevision")), value(f, "title"),
                        value(f, "primaryCategoryId"), parts(value(f, "categoryIds")), number(value(f, "sortOrder")),
                        parts(value(f, "keywords")), null, value(f, "sourceReference"), value(f, "verificationNote"),
                        null, null, List.of(), false, false, null, value(f, "answer"));
                String id = value(f, "id");
                if (id.isBlank()) {
                    admin.create(actor, kind, draft);
                } else {
                    admin.saveDraft(actor, kind, Long.parseLong(id), draft);
                }
                saved++;
            } catch (BizException ex) {
                issues.add(new ImportIssue(row.line(), "record", ex.getMessage()));
            } catch (IllegalArgumentException ex) {
                issues.add(new ImportIssue(row.line(), "record", "字段格式无效"));
            }
        }
        return new ImportResult(rows.size(), saved, issues);
    }

    /** 只导出管理员可读内容，不带原始反馈或身份信息；防止 CSV 公式执行。 */
    public byte[] export(CurrentUser user, Kind kind, Instant from, Instant to) {
        admin.requireAdmin(user);
        StringBuilder result = new StringBuilder();
        if (kind == null) {
            row(result, List.of("eventType", "categoryId", "topicCode", "count"));
            for (var group : admin.stats(user, from, to).groups()) {
                row(result, Arrays.asList(group.eventType(), group.categoryId(), group.topicCode(), group.count()));
            }
        } else {
            row(result, kind == Kind.FAQ ? HEADER : LEGACY_HEADER);
            int page = 1;
            int exported = 0;
            while (exported < MAX_ROWS) {
                var batch = admin.page(user, kind, "", "", null, page++, 100);
                if (batch.total() > MAX_ROWS) {
                    throw invalid("该类条目超过1000条的单次导出上限");
                }
                var rows = batch.items();
                if (rows.isEmpty()) {
                    break;
                }
                for (var item : rows) {
                    AdminDetail detail = admin.detail(user, kind, Long.parseLong(item.id()));
                    AdminVersion v = detail.draft() != null ? detail.draft() : detail.published();
                    if (v == null) {
                        v = admin.versions(user, kind, Long.parseLong(item.id())).stream().findFirst().orElse(null);
                    }
                    if (v != null) {
                        if (kind == Kind.FAQ) {
                            row(result, Arrays.asList(item.id(), item.revision(), v.title(), v.answer(), v.primaryCategoryId(),
                                    v.sortOrder(), String.join("|", v.keywords()), v.sourceReference(), v.verificationNote()), true);
                        } else {
                            row(result, Arrays.asList(item.id(), item.revision(), v.title(), v.primaryCategoryId(),
                                    String.join("|", v.categoryIds()), v.sortOrder(), String.join("|", v.keywords()),
                                    "", v.sourceReference(), v.verificationNote(), v.actionTemplate(), v.actionRisk(),
                                    String.join("|", v.tools()), v.userDoable()));
                        }
                    }
                    exported++;
                }
            }
        }
        return result.toString().getBytes(StandardCharsets.UTF_8);
    }

    /** Markdown 模板为具名键值，不解释 HTML、指令、代码块或外部引用。 */
    private List<ImportRow> markdown(byte[] bytes) {
        if (bytes.length == 0 || bytes.length > UserCsv.MAX_BYTES) {
            throw invalid("文件大小无效");
        }
        try {
            String content = StandardCharsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(bytes)).toString()
                    .replaceFirst("^\\uFEFF", "");
            Map<String, String> values = new HashMap<>();
            for (String line : content.lines().toList()) {
                if (line.isBlank() || line.strip().equals("# Knowledge")) {
                    continue;
                }
                int separator = line.indexOf(':');
                String key = separator < 0 ? "" : line.substring(0, separator).strip();
                if ((!HEADER.contains(key) && !LEGACY_HEADER.contains(key)) || values.containsKey(key)) {
                    throw invalid("Markdown 字段不符合模板");
                }
                String field = line.substring(separator + 1).strip();
                if ("answer".equals(key) && field.startsWith("\"")) {
                    field = json.readerFor(String.class).with(DeserializationFeature.FAIL_ON_TRAILING_TOKENS).readValue(field);
                }
                values.put(key, field);
            }
            return List.of(new ImportRow(1, values, null));
        } catch (CharacterCodingException ex) {
            throw invalid("文件须为 UTF-8");
        } catch (JsonProcessingException ex) {
            throw invalid("Markdown 多行正文须为有效 JSON 字符串");
        }
    }

    /** 新版 CSV 兼容旧14列表头，不静默丢弃旧步骤。 */
    private List<ImportRow> csv(byte[] bytes) {
        List<String> columns = HEADER;
        List<UserCsv.Record> rows;
        try {
            rows = UserCsv.parse(bytes, HEADER, MAX_ROWS);
        } catch (BizException ex) {
            if (!"INVALID_HEADER".equals(ex.reason())) {
                throw ex;
            }
            columns = LEGACY_HEADER;
            rows = UserCsv.parse(bytes, LEGACY_HEADER, MAX_ROWS);
        }
        List<ImportRow> result = new ArrayList<>();
        for (UserCsv.Record row : rows) {
            if (row.fields().size() != columns.size()) {
                result.add(new ImportRow(row.line(), Map.of(), "列数不匹配"));
                continue;
            }
            Map<String, String> values = new HashMap<>();
            for (int i = 0; i < columns.size(); i++) {
                String cell = row.fields().get(i);
                values.put(columns.get(i), columns == HEADER ? decodeCell(cell) : cell);
            }
            result.add(new ImportRow(row.line(), values, null));
        }
        return List.copyOf(result);
    }

    /** 兼容空字段；不将旧动作内容转换成正文。 */
    private String value(Map<String, String> values, String key) {
        return values.getOrDefault(key, "");
    }

    /** 新版导出保留公式防护，同时可逆保留正文中的真实引号或公式样字符。 */
    private String decodeCell(String value) {
        if (value.startsWith("'") && (value.substring(1).startsWith("'") || needsEscape(value.substring(1)))) {
            return value.substring(1);
        }
        return value;
    }

    /** 导入数据行及原始行号。 */
    private record ImportRow(int line, Map<String, String> values, String error) { }

    /** 按写入顺序拆分数组。 */
    private List<String> parts(String field) {
        return field.isBlank() ? List.of() : Arrays.asList(field.split("\\|", -1));
    }

    /** 可空整数。 */
    private Integer number(String field) {
        return field.isBlank() ? null : Integer.valueOf(field);
    }

    /** 只接受标准布尔值。 */
    private Boolean bool(String field) {
        if (field.isBlank()) {
            return false;
        }
        if (!"true".equalsIgnoreCase(field) && !"false".equalsIgnoreCase(field)) {
            throw invalid("自助字段应为 true 或 false");
        }
        return Boolean.valueOf(field);
    }

    /** 标准 CSV 转义，防公式、控制前缀和计算值。 */
    private void row(StringBuilder out, List<?> values) {
        row(out, values, false);
    }

    /** 新版 FAQ 文件可逆且继续防止电子表格解释公式。 */
    private void row(StringBuilder out, List<?> values, boolean reversible) {
        List<String> quoted = values.stream().map(value -> {
            String cell = value == null ? "" : value.toString();
            if (needsEscape(cell) || (reversible && cell.startsWith("'"))) {
                cell = "'" + cell;
            }
            return "\"" + cell.replace("\"", "\"\"") + "\"";
        }).toList();
        out.append(String.join(",", quoted)).append("\r\n");
    }

    /** 即使公式前存在空白也需要安全前缀。 */
    private boolean needsEscape(String cell) {
        String stripped = cell.stripLeading();
        return (!stripped.isEmpty() && "=+-@".indexOf(stripped.charAt(0)) >= 0)
                || (!cell.isEmpty() && Character.isISOControl(cell.charAt(0)));
    }

    /** 固定导入错误不回显文件内容。 */
    private BizException invalid(String message) {
        return new BizException(BizCode.VALIDATION, "KB_INVALID", message);
    }
}
