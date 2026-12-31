package edu.campus.repair.service;

import edu.campus.repair.common.dto.AuditEvent;
import edu.campus.repair.common.dto.CategoryCreateRequest;
import edu.campus.repair.common.dto.CategoryUpdateRequest;
import edu.campus.repair.common.dto.CategoryOption;
import edu.campus.repair.common.dto.CategoryView;
import edu.campus.repair.common.error.BizException;
import edu.campus.repair.common.response.BizCode;
import edu.campus.repair.common.response.PageResult;
import edu.campus.repair.entity.Category;
import edu.campus.repair.mapper.CategoryMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import java.sql.SQLException;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/** 分类查询及事务写入，由版本和外键保护并发。 */
@Service
@RequiredArgsConstructor
public class CategoryService {
    private static final long MAX_VERSION = 4294967295L;
    private final CategoryMapper mapper;
    private final CriticalAuditWriter audit;

    /** @param page 页码 @param size 页大小 @param q 名称 @param status 状态 @return 分页视图 */
    @Transactional(readOnly = true)
    public PageResult<CategoryView> page(int page, int size, String q, String status) {
        String keyword = q.strip();
        if (keyword.codePointCount(0, keyword.length()) > 64
                || !(status.isEmpty() || "ENABLED".equals(status) || "DISABLED".equals(status))) {
            throw invalid("无效的分类筛选条件");
        }
        if (page < 1 || size < 1 || size > 100) {
            throw invalid("分页参数不合法");
        }
        return new PageResult<>(mapper.page(((long) page - 1) * size, size, keyword, status)
                .stream().map(this::view).toList(),
                mapper.countAll(keyword, status), page, size);
    }

    /** @return 实时启用选项 */
    @Transactional(readOnly = true)
    public List<CategoryOption> listEnabled() {
        return mapper.enabled().stream().map(row ->
                new CategoryOption(row.getId().toString(), row.getName(), row.getDescription(),
                row.getIcon(), row.getSortOrder())).toList();
    }

    /** @param ids 分类 ID @return 包含停用项的历史名称 */
    @Transactional(readOnly = true)
    public Map<Long, String> namesByIds(Collection<Long> ids) {
        if (ids.isEmpty()) {
            return Map.of();
        }
        return mapper.selectByIds(ids).stream().collect(Collectors.toMap(Category::getId, Category::getName));
    }

    /** @param id 分类 ID @return 在消费方写事务内锁住的启用项 */
    @Transactional(propagation = Propagation.MANDATORY)
    public Category requireEnabled(long id) {
        Category row = existing(id);
        if (!"ENABLED".equals(row.getStatus())) {
            throw new BizException(BizCode.VALIDATION, "CATEGORY_DISABLED", "分类已停用");
        }
        return row;
    }

    /** @param request 输入 @param actor 操作人 @return 新分类 */
    @Transactional
    public CategoryView create(CategoryCreateRequest request, long actor) {
        Category row = new Category();
        row.setName(text(request.name(), 64, true));
        row.setDescription(text(request.description(), 255, false));
        row.setIcon(icon(request.icon(), "wrench"));
        row.setSortOrder(request.sortOrder() == null ? 0 : request.sortOrder());
        row.setStatus(state(request.status() == null ? "ENABLED" : request.status()));
        row.setVersion(0L);
        try {
            mapper.insert(row);
        } catch (DuplicateKeyException ex) {
            throw duplicate();
        }
        record("CREATE", actor, row, null);
        return view(mapper.selectById(row.getId()));
    }

    /** @param id ID @param request 输入 @param actor 操作人 @return 更新视图 */
    @Transactional
    public CategoryView update(long id, CategoryUpdateRequest request, long actor) {
        String name = text(request.name(), 64, true);
        String description = text(request.description(), 255, false);
        if (request.sortOrder() == null) {
            throw invalid("请输入排序值");
        }
        Category row = versioned(id, request.version());
        Map<String, Object> before = summary(row);
        incrementable(row);
        row.setName(name);
        row.setDescription(description);
        row.setIcon(icon(request.icon(), row.getIcon()));
        row.setSortOrder(request.sortOrder());
        try {
            affected(mapper.edit(row));
        } catch (DuplicateKeyException ex) {
            throw duplicate();
        }
        Category saved = mapper.selectById(id);
        record("UPDATE", actor, saved, before);
        return view(saved);
    }

    /** @param id ID @param status 目标状态 @param version 原版本 @param actor 操作人 */
    @Transactional
    public void changeStatus(long id, String status, Long version, long actor) {
        state(status);
        Category row = versioned(id, version);
        if (status.equals(row.getStatus())) {
            return;
        }
        incrementable(row);
        Map<String, Object> before = summary(row);
        affected(mapper.changeStatus(id, status, version));
        record("ENABLED".equals(status) ? "ENABLE" : "DISABLE", actor, mapper.selectById(id), before);
    }

    /** @param id ID @param version 原版本 @param actor 操作人 */
    @Transactional
    public void delete(long id, Long version, long actor) {
        Category row = versioned(id, version);
        try {
            affected(mapper.deleteVersioned(id, version));
        } catch (DataIntegrityViolationException ex) {
            Throwable cause = ex;
            while (cause != null) {
                if (cause instanceof SQLException sql && (sql.getErrorCode() == 1451 || "23503".equals(sql.getSQLState()))) {
                    throw new BizException(BizCode.VALIDATION, "CATEGORY_REFERENCED", "该分类已被工单或 FAQ 引用，请改为停用");
                }
                cause = cause.getCause();
            }
            throw ex;
        }
        record("DELETE", actor, row, summary(row));
    }

    /** @param row 分类 @return 响应 */
    private CategoryView view(Category row) {
        return new CategoryView(row.getId().toString(), row.getName(), row.getDescription(),
                row.getIcon(), row.getSortOrder(),
                row.getStatus(), row.getVersion(), row.getCreatedAt(), row.getUpdatedAt());
    }

    /** @param id ID @return 锁定的分类 */
    private Category existing(long id) {
        if (id < 1) {
            throw invalid("分类 ID 不合法");
        }
        Category row = mapper.lock(id);
        if (row == null) {
            throw new BizException(BizCode.NOT_FOUND, "CATEGORY_NOT_FOUND", "分类已不存在，请刷新");
        }
        return row;
    }

    /** @param id ID @param version 请求版本 @return 原行 */
    private Category versioned(long id, Long version) {
        if (version == null || version < 0 || version > MAX_VERSION) {
            throw invalid("分类版本不合法");
        }
        Category row = existing(id);
        if (!version.equals(row.getVersion())) {
            throw conflict();
        }
        return row;
    }

    /** @param row 分类 */
    private void incrementable(Category row) {
        if (row.getVersion() >= MAX_VERSION) {
            throw new BizException(BizCode.CONFLICT, "CATEGORY_VERSION_EXHAUSTED", "分类版本已耗尽，请联系管理员");
        }
    }

    /** @param count 影响行数 */
    private void affected(int count) {
        if (count != 1) {
            throw conflict();
        }
    }

    /** @return 并发冲突 */
    private BizException conflict() {
        return new BizException(BizCode.CONFLICT, "CATEGORY_VERSION_CONFLICT", "记录已被修改，请重新加载后操作");
    }

    /** @return 重名错误 */
    private BizException duplicate() {
        return new BizException(BizCode.VALIDATION, "CATEGORY_NAME_DUPLICATE", "分类名称已存在");
    }

    /** @param message 提示 @return 参数错误 */
    private BizException invalid(String message) {
        return new BizException(BizCode.VALIDATION, "VALIDATION", message);
    }

    /** @param value 状态 @return 合法状态 */
    private String state(String value) {
        if (!"ENABLED".equals(value) && !"DISABLED".equals(value)) {
            throw invalid("分类状态不合法");
        }
        return value;
    }

    /** @param value 文本 @param max 最大码点 @param required 必填 @return 去空白的值 */
    private String text(String value, int max, boolean required) {
        String trimmed = value == null ? "" : value.strip();
        int length = trimmed.codePointCount(0, trimmed.length());
        if ((required && length == 0) || length > max) {
            throw invalid(required ? "名称需为 1–64 字" : "说明最多 255 字");
        }
        return trimmed.isEmpty() ? null : trimmed;
    }

    /** @param row 分类 @return 不含原文的审计摘要 */
    private Map<String, Object> summary(Category row) {
        return Map.of("status", row.getStatus(), "sortOrder", row.getSortOrder(), "version", row.getVersion());
    }

    /** @param action 动作 @param actor 操作人 @param row 当前数据 @param before 前值 */
    private void record(String action, long actor, Category row, Map<String, Object> before) {
        audit.appendInTransaction(new AuditEvent("CATEGORY_" + action, "CATEGORY", row.getId(),
                row.getId() + ":" + row.getVersion(), before,
                "DELETE".equals(action) ? Map.of() : summary(row)));
    }

    /** 限制为本地预设，兼容旧客户端未传图标的情况。 */
    private String icon(String value, String fallback) {
        if (value == null) {
            return fallback;
        }
        return switch (value) {
            case "wrench", "drop", "lightning", "lightbulb", "plug", "door", "armchair", "buildings",
                    "snowflake", "desktop", "projector-screen", "wifi-high", "gear", "hammer", "squares-four" -> value;
            default -> throw invalid("请选择预设分类图标");
        };
    }
}
