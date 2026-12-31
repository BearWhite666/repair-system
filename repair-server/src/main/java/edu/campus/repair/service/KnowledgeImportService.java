package edu.campus.repair.service;

import edu.campus.repair.common.dto.CurrentUser;
import edu.campus.repair.common.dto.KnowledgeModels.ActionRef;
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
    private static final List<String> HEADER = List.of("id", "expectedRevision", "title", "primaryCategoryId", "categoryIds",
            "sortOrder", "keywords", "actions", "sourceReference", "verificationNote", "actionTemplate", "actionRisk", "tools", "userDoable");
    private static final int MAX_ROWS = 1000;
    private final KnowledgeAdminService admin;

    /** 支持统一 CSV 表头或单条具名字段 Markdown。 */
    public ImportResult importDrafts(CurrentUser actor, Kind kind, byte[] bytes, boolean markdown) {
        admin.requireAdmin(actor);
        List<UserCsv.Record> rows = markdown ? markdown(bytes) : UserCsv.parse(bytes, HEADER, MAX_ROWS);
        int saved = 0;
        List<ImportIssue> issues = new ArrayList<>();
        for (UserCsv.Record row : rows) {
            try {
                if (row.fields().size() != HEADER.size()) {
                    throw invalid("列数不匹配");
                }
                List<String> f = row.fields();
                Integer revision = number(f.get(1));
                DraftRequest draft = new DraftRequest(revision, f.get(2), f.get(3), parts(f.get(4)), number(f.get(5)),
                        parts(f.get(6)), refs(f.get(7)), f.get(8), f.get(9), f.get(10), f.get(11),
                        parts(f.get(12)), bool(f.get(13)), false);
                if (f.get(0).isBlank()) {
                    admin.create(actor, kind, draft);
                } else {
                    admin.saveDraft(actor, kind, Long.parseLong(f.get(0)), draft);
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
            row(result, HEADER);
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
                        row(result, Arrays.asList(item.id(), item.revision(), v.title(), v.primaryCategoryId(),
                                String.join("|", v.categoryIds()), v.sortOrder(), String.join("|", v.keywords()),
                                String.join("|", v.actions().stream().map(a -> a.actionId() + ":" + a.version()).toList()),
                                v.sourceReference(), v.verificationNote(), v.actionTemplate(), v.actionRisk(),
                                String.join("|", v.tools()), v.userDoable()));
                    }
                    exported++;
                }
            }
        }
        return result.toString().getBytes(StandardCharsets.UTF_8);
    }

    /** Markdown 模板为具名键值，不解释 HTML、指令、代码块或外部引用。 */
    private List<UserCsv.Record> markdown(byte[] bytes) {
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
                if (!HEADER.contains(key) || values.putIfAbsent(key, line.substring(separator + 1).strip()) != null) {
                    throw invalid("Markdown 字段不符合模板");
                }
            }
            return List.of(new UserCsv.Record(1, HEADER.stream().map(k -> values.getOrDefault(k, "")).toList()));
        } catch (CharacterCodingException ex) {
            throw invalid("文件须为 UTF-8");
        }
    }

    /** 按写入顺序拆分数组。 */
    private List<String> parts(String field) {
        return field.isBlank() ? List.of() : Arrays.asList(field.split("\\|", -1));
    }

    /** 解析动作版本配对。 */
    private List<ActionRef> refs(String field) {
        return parts(field).stream().map(value -> {
            String[] pair = value.split(":", -1);
            if (pair.length != 2) {
                throw invalid("动作格式应为 ID:版本");
            }
            return new ActionRef(pair[0], Integer.parseInt(pair[1]));
        }).toList();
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
        List<String> quoted = values.stream().map(value -> {
            String cell = value == null ? "" : value.toString();
            String stripped = cell.stripLeading();
            if (!stripped.isEmpty() && "=+-@".indexOf(stripped.charAt(0)) >= 0
                    || !cell.isEmpty() && Character.isISOControl(cell.charAt(0))) {
                cell = "'" + cell;
            }
            return "\"" + cell.replace("\"", "\"\"") + "\"";
        }).toList();
        out.append(String.join(",", quoted)).append("\r\n");
    }

    /** 固定导入错误不回显文件内容。 */
    private BizException invalid(String message) {
        return new BizException(BizCode.VALIDATION, "KB_INVALID", message);
    }
}
