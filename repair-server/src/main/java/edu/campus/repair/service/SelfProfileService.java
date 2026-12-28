package edu.campus.repair.service;

import com.fasterxml.jackson.databind.JsonNode;
import edu.campus.repair.common.dto.CurrentUser;
import edu.campus.repair.common.error.BizException;
import edu.campus.repair.common.response.BizCode;
import java.sql.Types;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

/** 个人资料只绑定已认证账号，账号身份相关字段与联系方式分开维护。 */
@Service
@RequiredArgsConstructor
public class SelfProfileService {
    private static final Set<String> EDITABLE = Set.of("phone", "email");
    private static final Pattern PHONE = Pattern.compile("\\+?[0-9][0-9 ()-]{3,30}[0-9]");
    private static final Pattern EMAIL = Pattern.compile(
            "[A-Z0-9!#$%&'*+/=?^_`{|}~-]+(?:\\.[A-Z0-9!#$%&'*+/=?^_`{|}~-]+)*"
                    + "@[A-Z0-9](?:[A-Z0-9-]{0,61}[A-Z0-9])?(?:\\.[A-Z0-9](?:[A-Z0-9-]{0,61}[A-Z0-9])?)+",
            Pattern.CASE_INSENSITIVE);
    private final JdbcClient db;
    private final ProfileAvatarImage images;

    /** 本机资料投影，不包含口令、登录令牌或目录维护字段。 */
    public record Profile(String displayName, List<String> roles, String employeeNo, String personType,
            String department, String phone, String email, boolean hasAvatar) { }

    /** 本人头像的规范媒体类型和重编码后的内容。 */
    public record Avatar(String mime, byte[] content) { }

    /** 查询真实的当前账号资料，不为历史缺项生成默认值。 */
    @Transactional(readOnly = true)
    public Profile read(CurrentUser actor) {
        return db.sql("""
                SELECT p.display_name,p.employee_no,p.person_type,
                  COALESCE(NULLIF(TRIM(o.department_name),''),NULLIF(TRIM(p.department),''),NULLIF(TRIM(o.college_name),'')),
                  p.phone,p.email,v.user_id
                FROM user_profile p JOIN user_account a ON a.id=p.user_id
                LEFT JOIN user_numbering_org o ON o.org_code=p.current_org_code
                LEFT JOIN profile_avatar v ON v.user_id=p.user_id
                WHERE p.user_id=:id AND a.status='ACTIVE'
                """).param("id", actor.id()).query((row, index) -> new Profile(row.getString(1), actor.roles(),
                        row.getString(2), row.getString(3), row.getString(4), row.getString(5),
                        row.getString(6), row.getObject(7) != null)).optional().orElseThrow(SelfProfileService::unavailable);
    }

    /** 严格白名单修改。省略项保持原值，明确空串或 null 可清除。 */
    @Transactional
    public Profile update(CurrentUser actor, JsonNode body) {
        if (body == null || !body.isObject() || body.isEmpty()) {
            throw invalid("PROFILE_INVALID", "请提交要修改的联系方式");
        }
        var keys = body.fieldNames();
        while (keys.hasNext()) {
            if (!EDITABLE.contains(keys.next())) {
                throw invalid("PROFILE_FIELD_READ_ONLY", "只能修改手机号和邮箱");
            }
        }
        var phone = value(body.get("phone"), 32, "PROFILE_PHONE_INVALID", "手机号格式不正确");
        var email = value(body.get("email"), 254, "PROFILE_EMAIL_INVALID", "邮箱格式不正确");
        if (phone != null && (!PHONE.matcher(phone).matches() || phone.chars().filter(Character::isDigit).count() < 5
                || phone.chars().filter(Character::isDigit).count() > 15)) {
            throw invalid("PROFILE_PHONE_INVALID", "手机号格式不正确");
        }
        if (email != null && (email.indexOf('@') > 64 || !EMAIL.matcher(email).matches())) {
            throw invalid("PROFILE_EMAIL_INVALID", "邮箱格式不正确");
        }
        lock(actor.id());
        db.sql("""
                UPDATE user_profile
                SET phone=CASE WHEN :setPhone THEN :phone ELSE phone END,
                    email=CASE WHEN :setEmail THEN :email ELSE email END
                WHERE user_id=:id
                """).param("setPhone", body.has("phone")).param("phone", phone, Types.VARCHAR)
                .param("setEmail", body.has("email")).param("email", email, Types.VARCHAR).param("id", actor.id()).update();
        return read(actor);
    }

    /** 原位替换头像；用户行锁防止并发首次写入留下多份资料。 */
    @Transactional
    public Profile updateAvatar(CurrentUser actor, MultipartFile file) {
        var avatar = images.normalize(file);
        lock(actor.id());
        if (read(actor).hasAvatar()) {
            db.sql("UPDATE profile_avatar SET mime=:mime,content=:image WHERE user_id=:id")
                    .param("id", actor.id()).param("mime", avatar.mime()).param("image", avatar.content(), Types.VARBINARY).update();
        } else {
            db.sql("INSERT INTO profile_avatar(user_id,mime,content) VALUES(:id,:mime,:image)")
                    .param("id", actor.id()).param("mime", avatar.mime()).param("image", avatar.content(), Types.VARBINARY).update();
        }
        return read(actor);
    }

    /** 仅当前启用账号可读取自己的头像；无图统一 404。 */
    @Transactional(readOnly = true)
    public Avatar avatar(CurrentUser actor) {
        return db.sql("""
                SELECT v.mime,v.content FROM profile_avatar v JOIN user_account a ON a.id=v.user_id
                WHERE v.user_id=:id AND a.status='ACTIVE'
                """).param("id", actor.id()).query((row, index) -> new Avatar(row.getString(1), row.getBytes(2)))
                .optional().orElseThrow(() -> new BizException(BizCode.NOT_FOUND, "PROFILE_AVATAR_MISSING", "尚未设置头像"));
    }

    /** 与管理端账号状态写入保持一致的锁顺序。 */
    private void lock(long id) {
        if (!db.sql("SELECT status FROM user_account WHERE id=:id FOR UPDATE")
                .param("id", id).query(String.class).optional().filter("ACTIVE"::equals).isPresent()) {
            throw unavailable();
        }
    }

    /** 原始联系方式不回显到错误内容。 */
    private String value(JsonNode node, int max, String reason, String message) {
        if (node == null || node.isNull()) {
            return null;
        }
        if (!node.isTextual() || node.textValue().length() > max || node.textValue().chars().anyMatch(Character::isISOControl)) {
            throw invalid(reason, message);
        }
        String value = node.textValue().strip();
        return value.isEmpty() ? null : value;
    }

    /** 返回不包含私密信息的输入校验错误。 */
    private static BizException invalid(String reason, String message) {
        return new BizException(BizCode.VALIDATION, reason, message);
    }

    /** 不存在或停用账号采用相同的拒绝结果。 */
    private static BizException unavailable() {
        return new BizException(BizCode.NOT_FOUND, "PROFILE_UNAVAILABLE", "个人资料不可用");
    }
}
