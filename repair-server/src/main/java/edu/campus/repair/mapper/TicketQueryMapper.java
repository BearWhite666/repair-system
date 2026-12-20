package edu.campus.repair.mapper;

import edu.campus.repair.common.dto.TicketQueryModels.Event;
import edu.campus.repair.common.dto.TicketQueryModels.Filter;
import edu.campus.repair.common.dto.TicketQueryModels.Option;
import edu.campus.repair.common.dto.TicketQueryModels.Row;
import edu.campus.repair.common.dto.TicketQueryModels.Scope;
import java.util.List;
import org.apache.ibatis.annotations.Param;

/** 工单只读查询。 */
public interface TicketQueryMapper {
    /** 总数。 */
    long count(@Param("s") Scope scope, @Param("f") Filter filter);

    /** 分页摘要。 */
    List<Row> rows(@Param("s") Scope scope, @Param("f") Filter filter);

    /** 历史分类。 */
    List<Option> options(@Param("s") Scope scope);

    /** 可见详情。 */
    Row detail(@Param("s") Scope scope, @Param("id") long id);

    /** 区分不存在与无权。 */
    boolean exists(long id);

    /** 按发生顺序读取。 */
    List<Event> timeline(@Param("s") Scope scope, @Param("id") long id);
}
