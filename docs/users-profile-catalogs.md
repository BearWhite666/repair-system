# 用户档案目录部署

V3 增加目录结构，不会装载演示数据，也不会把旧文本映射成虚假目录。实际部署前核对学校提供的目录：

1. 为有效四位组织码配置 `user_numbering_org.person_type`：学生院系用 `STUDENT`，非学生部门用 `STAFF`。核对发号的原学院映射，不因分类调整原代码。
2. 将楼栋目录导入 `user_building_option`。每个真实楼栋使用稳定且唯一的 `building_code`，配置 `campus_name`、可空的 `zone_name`、`building_name` 和 `active`。同名楼栋须有不同代码；目录停用而非删除仍被引用的项。
3. 用管理员检查两个目录接口，然后分别打开一个学生和一个教职工档案。未配置目录时不能手工选择新值，已有显示值保持；CSV 格式不变。生产目录数据不随迁移写入，由校方维护并按现有部署流程导入。

## SQL 文件分工

表结构迁移统一保存在 `repair-server/src/main/resources/db/migration/`。隔离 E2E 环境的模拟数据统一放在 `repair-server/src/test/resources/db/seed/`；CI 只向 `repair_e2e` 导入，不用于本机业务或生产数据。学校目录属于数据配置，不能把模拟种子当作正式目录。
