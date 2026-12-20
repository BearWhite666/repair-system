package edu.campus.repair.service;

import edu.campus.repair.common.dto.CurrentUser;
import edu.campus.repair.common.dto.TicketQueryModels.Filter;
import edu.campus.repair.common.dto.TicketQueryModels.Scope;
import edu.campus.repair.common.error.BizException;
import edu.campus.repair.common.response.BizCode;
import edu.campus.repair.common.response.PageResult;
import edu.campus.repair.mapper.TicketQueryMapper;
import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.Map;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 工单进度读取与数据范围检查。 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class TicketQueryService {
    private final TicketQueryMapper mapper;
    private static final Set<String> STATES = Set.of("PENDING", "ASSIGNED", "PROCESSING", "IN_PROGRESS",
            "PENDING_CONFIRM", "COMPLETED", "CANCELLED", "REJECTED", "NEEDS_DISPATCH", "PENDING_APPROVAL");

    /** 参数错误。 */
    private BizException invalid() {
        return new BizException(BizCode.VALIDATION, "INVALID_QUERY", "请检查查询条件");
    }

    /** 授权失败。 */
    private BizException denied() {
        return new BizException(BizCode.FORBIDDEN, "TICKET_DENIED", "无权查看此工单");
    }

    /** 用户端只允许本人范围。 */
    public Scope scope(CurrentUser user, String scope) {
        if (scope != null && !"mine".equals(scope)) {
            throw invalid();
        }
        var roles = user.roles();
        if (scope != null && !roles.contains("REPORTER")) {
            throw denied();
        }
        return new Scope(user.id(), scope == null && roles.contains("ADMIN"), roles.contains("REPORTER"),
                scope == null && roles.contains("WORKER"));
    }

    /** 校验正整数主键。 */
    private long positive(String raw) {
        try {
            long value = Long.parseLong(raw);
            if (value > 0) {
                return value;
            }
        } catch (NumberFormatException ex) {
            throw invalid();
        }
        throw invalid();
    }

    /** 校验筛选条件并读取同一快照。 */
    public Map<String, Object> list(Scope s, Map<String, String> query) {
        try {
            int page = Integer.parseInt(query.getOrDefault("page", "1"));
            int size = Integer.parseInt(query.getOrDefault("size", "10"));
            String status = query.get("status");
            Long category = query.containsKey("categoryId") ? positive(query.get("categoryId")) : null;
            Instant from = query.containsKey("from") ? Instant.parse(query.get("from")) : null;
            Instant to = query.containsKey("to") ? Instant.parse(query.get("to")) : null;
            if (page < 1 || size < 1 || size > 50 || (status != null && !STATES.contains(status))
                    || (from != null && to != null && !from.isBefore(to))) {
                throw invalid();
            }
            var f = new Filter(page, size, (page - 1L) * size, status, category, from, to);
            return Map.of("result", new PageResult<>(mapper.rows(s, f), mapper.count(s, f), page, size),
                    "categories", mapper.options(s));
        } catch (NumberFormatException | DateTimeParseException ex) {
            throw invalid();
        }
    }

    /** 每个入口都重新校验归属。 */
    public Object read(Scope s, String raw, boolean timeline) {
        long id = positive(raw);
        var row = mapper.detail(s, id);
        if (row == null) {
            if (mapper.exists(id)) {
                throw denied();
            }
            throw new BizException(BizCode.NOT_FOUND, "TICKET_MISSING", "工单不存在");
        }
        return timeline ? mapper.timeline(s, id) : row;
    }
}
