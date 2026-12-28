package edu.campus.repair.controller;

import edu.campus.repair.common.dto.CurrentUser;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.List;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.transaction.annotation.Transactional;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** H2 独立用例验证三端当前账号资料、白名单及头像私有存储。 */
@SpringBootTest(properties = {
    "spring.datasource.url=jdbc:h2:mem:self_profile;MODE=MySQL;DATABASE_TO_LOWER=TRUE;NON_KEYWORDS=ROLE",
    "app.dev-seed.enabled=false", "ticket.acceptance.scheduler-enabled=false", "notification.delivery.mode=DIRECT"
})
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class ProfileControllerTest {
    private static final String PROFILE = "/api/profile/me";
    private static final String AVATAR = PROFILE + "/avatar";
    @Autowired private JdbcTemplate db;
    @Autowired private MockMvc mvc;

    /** 账号/真实姓名/部门使用离线合成配置，不接触当前运行库。 */
    @BeforeEach
    void seed() {
        db.update("INSERT INTO user_account(id,username,password_hash,status) VALUES "
                + "(901,'login-1','hash-1','ACTIVE'),(902,'login-2','hash-2','ACTIVE'),"
                + "(903,'login-3','hash-3','ACTIVE'),(904,'login-4','hash-4','DISABLED')");
        db.update("INSERT INTO user_numbering_org(org_code,college_id,college_name,department_name) "
                + "VALUES('9970','fixture-a','测试学院','测试计算机系')");
        db.update("""
                INSERT INTO user_profile(user_id,display_name,employee_no,person_type,department,current_org_code,phone)
                VALUES (901,'测试报修人','TEST901','STUDENT','原目录名称','9970','13700000001'),
                       (902,'测试维修工','TEST902','STAFF','测试维修部门',NULL,'13700000002'),
                       (903,'测试管理员','TEST903','STAFF',NULL,NULL,NULL),
                       (904,'测试停用人员','TEST904','STAFF',NULL,NULL,NULL)
                """);
    }

    /** 只返回本人真实身份；原 /auth/me 不纳入新敏感字段。 */
    @Test
    void privateIdentityForThreeRoles() throws Exception {
        mvc.perform(get(PROFILE)).andExpect(status().isUnauthorized());
        mvc.perform(get(PROFILE).with(actor(901, "REPORTER"))).andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "private, no-store"))
                .andExpect(jsonPath("$.data.displayName").value("测试报修人"))
                .andExpect(jsonPath("$.data.roles[0]").value("REPORTER"))
                .andExpect(jsonPath("$.data.employeeNo").value("TEST901"))
                .andExpect(jsonPath("$.data.personType").value("STUDENT"))
                .andExpect(jsonPath("$.data.department").value("测试计算机系"))
                .andExpect(jsonPath("$.data.hasAvatar").value(false))
                .andExpect(jsonPath("$.data.passwordHash").doesNotExist());
        mvc.perform(get(PROFILE).with(actor(902, "WORKER"))).andExpect(jsonPath("$.data.department").value("测试维修部门"));
        mvc.perform(get(PROFILE).with(actor(903, "ADMIN"))).andExpect(jsonPath("$.data.roles[0]").value("ADMIN"))
                .andExpect(jsonPath("$.data.employeeNo").value("TEST903")).andExpect(jsonPath("$.data.department").doesNotExist());
        mvc.perform(get(PROFILE).with(actor(904, "WORKER"))).andExpect(status().isNotFound());
        mvc.perform(get(PROFILE).param("userId", "901").with(actor(903, "ADMIN"))).andExpect(status().isBadRequest());
        mvc.perform(get("/api/auth/me").with(actor(901, "REPORTER"))).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.phone").doesNotExist()).andExpect(jsonPath("$.data.email").doesNotExist());
    }

    /** 校验输入并保存实际值、按需清除；身份等字段写入整次拒绝。 */
    @Test
    void contactChangesOnlyAllowListedFields() throws Exception {
        save(901, "REPORTER", """
                {"phone":" +86 138-0000-0001 ","email":" Home.User+campus@example.edu.cn "}
                """).andExpect(status().isOk()).andExpect(jsonPath("$.data.phone").value("+86 138-0000-0001"))
                .andExpect(jsonPath("$.data.email").value("Home.User+campus@example.edu.cn"));
        save(901, "REPORTER", "{\"email\":\"other@example.com\"}")
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.phone").value("+86 138-0000-0001"));
        for (String body : List.of("""
                {"phone":"13900000009","employeeNo":"bad","roles":["ADMIN"],"userId":902}
                """, "{\"displayName\":\"bad\"}", "{\"department\":\"bad\"}", "{\"phone\":true}",
                "{\"phone\":\"12a3\"}", "{\"email\":\"unqualified\"}", "{\"email\":\"x...y@example.com\"}", "{}", "[]")) {
            save(901, "REPORTER", body).andExpect(status().isBadRequest());
        }
        assertThat(db.queryForObject("SELECT phone FROM user_profile WHERE user_id=901", String.class)).isEqualTo("+86 138-0000-0001");
        assertThat(db.queryForObject("SELECT phone FROM user_profile WHERE user_id=902", String.class)).isEqualTo("13700000002");
        assertThat(db.queryForObject("SELECT employee_no FROM user_profile WHERE user_id=901", String.class)).isEqualTo("TEST901");
        save(901, "REPORTER", "{\"phone\": \" \", \"email\": null}").andExpect(status().isOk())
                .andExpect(jsonPath("$.data.phone").doesNotExist()).andExpect(jsonPath("$.data.email").doesNotExist());
        save(903, "ADMIN", "{\"email\":\"admin@example.org\"}").andExpect(status().isOk())
                .andExpect(jsonPath("$.data.employeeNo").value("TEST903"));
        save(904, "WORKER", "{\"email\":\"not-saved@example.org\"}").andExpect(status().isNotFound());
    }

    /** 正确解码并压缩真实照片，旧图被替换且不能经其他账号或工单附件入口取得。 */
    @Test
    void avatarIsNormalizedReplacedAndPrivate() throws Exception {
        byte[] original = image("PNG", 900, 450);
        byte[] trailing = "PRIVATE-DATA-FIXTURE".getBytes(StandardCharsets.UTF_8);
        byte[] augmented = Arrays.copyOf(original, original.length + trailing.length);
        System.arraycopy(trailing,0,augmented,original.length,trailing.length);
        upload(901, "REPORTER", "image/png", augmented).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.hasAvatar").value(true));
        byte[] saved = mvc.perform(get(AVATAR).with(actor(901, "REPORTER"))).andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "private, no-store"))
                .andExpect(header().string("X-Content-Type-Options", "nosniff"))
                .andExpect(content().contentType("image/png")).andReturn().getResponse().getContentAsByteArray();
        assertThat(new String(saved, StandardCharsets.ISO_8859_1)).doesNotContain("PRIVATE-DATA-FIXTURE");
        var decoded = ImageIO.read(new ByteArrayInputStream(saved));
        assertThat(decoded.getWidth()).isEqualTo(512);
        assertThat(decoded.getHeight()).isEqualTo(256);
        mvc.perform(get(AVATAR).with(actor(902, "WORKER"))).andExpect(status().isNotFound());
        mvc.perform(get(AVATAR).with(actor(903, "ADMIN"))).andExpect(status().isNotFound());
        mvc.perform(get(AVATAR)).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/files/901").with(actor(901, "REPORTER"))).andExpect(status().isNotFound());
        upload(901, "REPORTER", "image/jpeg", image("JPEG", 60, 40)).andExpect(status().isOk());
        mvc.perform(get(AVATAR).with(actor(901, "REPORTER"))).andExpect(content().contentType("image/jpeg"));
        assertThat(db.queryForObject("SELECT COUNT(*) FROM profile_avatar WHERE user_id=901", Integer.class)).isEqualTo(1);
        assertThat(db.queryForObject("SELECT COUNT(*) FROM file_attachment", Integer.class)).isZero();
    }

    /** 类型伪装、损坏图、超大字节和像素拒绝且不覆盖此前头像。 */
    @Test
    void invalidImageDoesNotReplaceAvatar() throws Exception {
        byte[] original = image("PNG", 6, 4);
        upload(902, "WORKER", "image/png", original).andExpect(status().isOk());
        byte[] before = db.queryForObject("SELECT content FROM profile_avatar WHERE user_id=902", byte[].class);
        upload(902, "WORKER", "image/jpeg", original).andExpect(status().isBadRequest());
        upload(902, "WORKER", "image/svg+xml", new byte[] {1, 2, 3}).andExpect(status().isBadRequest());
        upload(902, "WORKER", "image/png", Arrays.copyOf(original, 14)).andExpect(status().isBadRequest());
        upload(902, "WORKER", "image/png", Arrays.copyOf(original, 2 * 1024 * 1024 + 1)).andExpect(status().isBadRequest());
        upload(902, "WORKER", "image/png", image("PNG", 4097, 1)).andExpect(status().isBadRequest());
        var file = new MockMultipartFile("file", "fixture", "image/png", original);
        mvc.perform(multipart(HttpMethod.PUT, AVATAR).file(file).param("userId", "901").with(actor(902, "WORKER")))
                .andExpect(status().isBadRequest());
        mvc.perform(multipart(HttpMethod.PUT, AVATAR).file(file).file(file).with(actor(902, "WORKER")))
                .andExpect(status().isBadRequest());
        mvc.perform(multipart(HttpMethod.PUT, AVATAR).file(file)
                .file(new MockMultipartFile("other", "fixture", "image/png", original)).with(actor(902, "WORKER")))
                .andExpect(status().isBadRequest());
        mvc.perform(get(AVATAR).param("userId","902").with(actor(903, "ADMIN"))).andExpect(status().isBadRequest());
        assertThat(db.queryForObject("SELECT content FROM profile_avatar WHERE user_id=902", byte[].class)).isEqualTo(before);
    }

    /** 模拟经过 Spring Security 认证的请求主体。 */
    private RequestPostProcessor actor(long id, String role) {
        var user = new CurrentUser(id, "test", "不可用于资料读取的快照", List.of(role), List.of(), false);
        return authentication(new UsernamePasswordAuthenticationToken(user, null, List.of(new SimpleGrantedAuthority("ROLE_" + role))));
    }

    /** 提交联系方式。 */
    private ResultActions save(long id, String role, String body) throws Exception {
        return mvc.perform(put(PROFILE).with(actor(id, role)).contentType(MediaType.APPLICATION_JSON).content(body));
    }

    /** 使用同一生产路由做图片上传。 */
    private ResultActions upload(long id, String role, String mime, byte[] bytes) throws Exception {
        return mvc.perform(multipart(HttpMethod.PUT, AVATAR).file(new MockMultipartFile("file", "fixture", mime, bytes))
                .with(actor(id, role)));
    }

    /** 实际生成可解码的 JPEG / PNG 图片。 */
    private byte[] image(String format, int width, int height) throws Exception {
        var image = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        try (var output = new ByteArrayOutputStream()) {
            ImageIO.write(image, format, output);
            return output.toByteArray();
        }
    }
}
