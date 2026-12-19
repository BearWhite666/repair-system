package edu.campus.repair.service;

import edu.campus.repair.common.dto.CategoryCreateRequest;
import edu.campus.repair.common.dto.CategoryUpdateRequest;
import edu.campus.repair.common.dto.CurrentUser;
import edu.campus.repair.entity.Category;
import edu.campus.repair.mapper.CategoryMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;
import java.sql.SQLException;
import java.util.List;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** 分类分支单元测试，覆盖版本耗尽、写零行及异常准确翻译。 */
@ExtendWith(MockitoExtension.class)
class CategoryServiceTest {
    @Mock
    private CategoryMapper mapper;
    @Mock
    private AuditLogService audit;
    private CategoryService service;
    private Category row;

    /** 初始化原版本。 */
    @BeforeEach
    void setup() {
        service = new CategoryService(mapper, audit);
        row = new Category();
        row.setId(10L);
        row.setName("照明");
        row.setStatus("ENABLED");
        row.setSortOrder(10);
        row.setVersion(0L);
    }

    /** ADMIN 即使未登记权限也拥有所有权限，普通角色仍按权限码判断。 */
    @Test
    void adminIsSuperuser() {
        var admin = new CurrentUser(1, "admin", "管理员", List.of("ADMIN"), List.of(), false);
        var worker = new CurrentUser(2, "worker", "维修工", List.of("WORKER"), List.of("TASK_VIEW_SELF"), false);
        assertThat(admin.hasPermission("CATEGORY_MANAGE")).isTrue();
        assertThat(admin.hasPermission("FUTURE_PERMISSION")).isTrue();
        assertThat(worker.hasPermission("CATEGORY_MANAGE")).isFalse();
        assertThat(worker.hasPermission("TASK_VIEW_SELF")).isTrue();
    }

    /** 写入零行不能返回成功或写成功审计。 */
    @Test
    void zeroRowsIsConflict() {
        when(mapper.lock(10)).thenReturn(row);
        when(mapper.edit(any())).thenReturn(0);
        assertThatThrownBy(() -> service.update(10, new CategoryUpdateRequest("灯", null, null, 10, 0L), 1))
                .hasMessageContaining("记录已被修改");
        verify(audit, never()).record(any(), any(), any(), any());
    }

    /** 版本耗尽只阻止需要递增的写，仍允许删除。 */
    @Test
    void versionLimit() {
        row.setVersion(4294967295L);
        when(mapper.lock(10)).thenReturn(row);
        assertThatThrownBy(() -> service.changeStatus(10, "DISABLED", 4294967295L, 1))
                .hasMessageContaining("版本已耗尽");
        when(mapper.deleteVersioned(10, 4294967295L)).thenReturn(1);
        service.delete(10, 4294967295L, 1);
    }

    /** 非引用完整性故障不能误报成已引用。 */
    @Test
    void unrelatedDatabaseErrorPropagates() {
        when(mapper.lock(10)).thenReturn(row);
        var error = new DataIntegrityViolationException("other", new SQLException("other", "23000", 1048));
        when(mapper.deleteVersioned(10, 0)).thenThrow(error);
        assertThatThrownBy(() -> service.delete(10, 0L, 1)).isSameAs(error);
    }

    /** 非法参数在任何写入前拒绝。 */
    @Test
    void validation() {
        assertThatThrownBy(() -> service.create(new CategoryCreateRequest(" ", null, null, 0, null), 1))
                .hasMessageContaining("1–64");
        assertThatThrownBy(() -> service.update(10, new CategoryUpdateRequest("灯", null, null, null, 0L), 1))
                .hasMessageContaining("排序");
        assertThatThrownBy(() -> service.delete(10, -1L, 1)).hasMessageContaining("版本");
        assertThat(service.namesByIds(List.of())).isEmpty();
    }
}
