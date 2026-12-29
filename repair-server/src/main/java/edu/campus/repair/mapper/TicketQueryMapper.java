package edu.campus.repair.mapper;

import edu.campus.repair.common.dto.TicketQueryModels.EventData;
import edu.campus.repair.common.dto.ChatModels.Photograph;
import edu.campus.repair.common.dto.TicketQueryModels.Filter;
import edu.campus.repair.common.dto.TicketQueryModels.ManagementFilter;
import edu.campus.repair.common.dto.TicketQueryModels.ManagementRow;
import edu.campus.repair.common.dto.TicketQueryModels.Option;
import edu.campus.repair.common.dto.TicketQueryModels.ReviewCompletion;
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

    /** 管理目录在 SQL 分页前筛选。 */
    List<ManagementRow> managementRows(@Param("s") Scope scope, @Param("q") ManagementFilter filter,
            @Param("f") Filter paging);

    /** 与数据行共用同一个筛选条件。 */
    long managementCount(@Param("s") Scope scope, @Param("q") ManagementFilter filter,
            @Param("f") Filter paging);

    /** 精确读取指定工单的真实异常标记。 */
    ManagementRow managementRow(@Param("s") Scope scope, @Param("q") ManagementFilter filter, @Param("id") long id);

    /** 历史分类。 */
    List<Option> options(@Param("s") Scope scope, @Param("f") Filter filter);

    /** 可见详情。 */
    Row detail(@Param("s") Scope scope, @Param("id") long id);

    /** 读取评价入口和待评价视图共用的最终完工记录。 */
    ReviewCompletion reviewCompletion(@Param("id") long id);

    /** 只投影当前工单的真实报修人显示名。 */
    String reporterName(@Param("s") Scope scope, @Param("id") long id);

    /** 原报修已绑定附件，不混入聊天或临时上传。 */
    List<Photograph> photographs(@Param("s") Scope scope, @Param("id") long id);

    /** 区分不存在与无权。 */
    boolean exists(long id);

    /** 按发生顺序读取。 */
    List<EventData> timeline(@Param("s") Scope scope, @Param("id") long id);

    /** 仅当前工单当前完成轮日志正式绑定的图片元数据，不查询历史上传者所有的其他图片。 */
    List<Photograph> repairPhotographs(@Param("s") Scope scope, @Param("id") long id, @Param("log") long log);
}
