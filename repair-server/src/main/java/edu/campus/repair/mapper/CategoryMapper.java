package edu.campus.repair.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import edu.campus.repair.entity.Category;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;
import java.util.List;

/** 分类数据库访问，所有写操作显式限定版本。 */
public interface CategoryMapper extends BaseMapper<Category> {
    String FILTER = " WHERE (#{q} = '' OR LOCATE(#{q}, name) > 0) AND (#{status} = '' OR status = #{status})";

    /** @param q 名称 @param status 状态 @return 匹配分类总数 */
    @Select("SELECT COUNT(*) FROM category" + FILTER)
    long countAll(@Param("q") String q, @Param("status") String status);

    /**
     * 分页读取全部分类。
     * @param q 名称
     * @param status 状态
     * @param offset 偏移
     * @param size 页大小
     * @return 有序分类
     */
    @Select("SELECT * FROM category" + FILTER + " ORDER BY created_at, id LIMIT #{size} OFFSET #{offset}")
    List<Category> page(@Param("offset") long offset, @Param("size") int size,
                        @Param("q") String q, @Param("status") String status);

    /** @return 全部启用分类 */
    @Select("SELECT * FROM category WHERE status = 'ENABLED' ORDER BY created_at, id")
    List<Category> enabled();

    /**
     * 锁住分类行供同事务校验及写入。
     * @param id 分类 ID
     * @return 分类或 null
     */
    @Select("SELECT * FROM category WHERE id = #{id} FOR UPDATE")
    Category lock(@Param("id") long id);

    /**
     * 修改名称、说明和排序，显式清空 NULL。
     * @param row 新字段与旧版本
     * @return 影响行数
     */
    @Update("UPDATE category SET name=#{name}, description=#{description}, icon=#{icon}, sort_order=#{sortOrder}, "
            + "version=version+1, updated_at=CURRENT_TIMESTAMP(3) WHERE id=#{id} AND version=#{version}")
    int edit(Category row);

    /**
     * 修改分类状态。
     * @param id 分类 ID
     * @param status 新状态
     * @param version 原版本
     * @return 影响行数
     */
    @Update("UPDATE category SET status=#{status}, version=version+1, updated_at=CURRENT_TIMESTAMP(3) "
            + "WHERE id=#{id} AND version=#{version}")
    int changeStatus(@Param("id") long id, @Param("status") String status, @Param("version") long version);

    /**
     * 尝试删除分类，引用由外键保护。
     * @param id 分类 ID
     * @param version 原版本
     * @return 影响行数
     */
    @Delete("DELETE FROM category WHERE id=#{id} AND version=#{version}")
    int deleteVersioned(@Param("id") long id, @Param("version") long version);
}
