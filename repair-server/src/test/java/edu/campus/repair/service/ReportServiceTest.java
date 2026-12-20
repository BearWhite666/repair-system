package edu.campus.repair.service;

import edu.campus.repair.common.dto.ReportModels.Form;
import edu.campus.repair.common.error.BizException;
import java.util.List;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** 报修入参边界。 */
class ReportServiceTest {
    /** 构造一组只变更描述与附件的表单。 */
    private Form form(String description, List<Long> ids) {
        return new Form(1L, null, "图书馆", "301", "NORMAL", description, null, ids, null, false);
    }

    /** 空值、长度与附件组合。 */
    @Test
    void boundaries() {
        assertThat(ReportService.validate(form("  图书馆   3楼  灯管不亮  ", null)).title()).isEqualTo("图书馆 3楼 灯管不亮");
        assertThat(ReportService.validate(form("灯".repeat(31), null)).title()).hasSize(30);
        assertThat(ReportService.validate(form("灯", null)).source()).isEqualTo("NONE");
        assertThat(ReportService.validate(form("灯".repeat(1000), List.of(1L, 2L, 3L))).fileIds()).hasSize(3);
        for (Form bad : List.of(form("  ", null), form("灯".repeat(1001), null), form("灯", List.of(1L, 1L)),
                form("灯", List.of(1L, 2L, 3L, 4L)))) {
            assertThatThrownBy(() -> ReportService.validate(bad)).isInstanceOf(BizException.class);
        }
    }

    /** 文件头必须与声明类型匹配。 */
    @Test
    void signature() {
        assertThat(FileStorageService.matches("image/jpeg", new byte[] {'M', 'Z'})).isFalse();
        assertThat(FileStorageService.matches("image/jpeg", new byte[] {-1, -40, -1})).isTrue();
    }
}
