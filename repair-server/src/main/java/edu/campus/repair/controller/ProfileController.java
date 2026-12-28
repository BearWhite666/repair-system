package edu.campus.repair.controller;

import com.fasterxml.jackson.databind.JsonNode;
import edu.campus.repair.common.dto.CurrentUser;
import edu.campus.repair.common.error.BizException;
import edu.campus.repair.common.response.ApiResponse;
import edu.campus.repair.common.response.BizCode;
import edu.campus.repair.service.SelfProfileService;
import edu.campus.repair.service.SelfProfileService.Profile;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartHttpServletRequest;

/** 当前账号个人资料接口；不接收目标用户编号。 */
@RestController
@RequestMapping("/api/profile/me")
@RequiredArgsConstructor
public class ProfileController {
    private final SelfProfileService profiles;

    /** 返回当前账号的真实身份与联系方式。 */
    @GetMapping
    public ResponseEntity<ApiResponse<Profile>> get(@AuthenticationPrincipal CurrentUser actor, HttpServletRequest request) {
        requireNoParameters(request);
        return privateProfile(profiles.read(actor));
    }

    /** 仅修改当前账号本人的手机号和邮箱。 */
    @PutMapping
    public ResponseEntity<ApiResponse<Profile>> update(@AuthenticationPrincipal CurrentUser actor, @RequestBody JsonNode body,
            HttpServletRequest request) {
        requireNoParameters(request);
        return privateProfile(profiles.update(actor, body));
    }

    /** 上传并替换当前账号头像，不接收其他附件编号或地址。 */
    @PutMapping(path = "/avatar", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<ApiResponse<Profile>> updateAvatar(@AuthenticationPrincipal CurrentUser actor,
            MultipartHttpServletRequest request) {
        requireNoParameters(request);
        var files = request.getMultiFileMap();
        if (files.size() != 1 || request.getFiles("file").size() != 1) {
            throw new BizException(BizCode.VALIDATION, "PROFILE_AVATAR_PARTS", "请上传且仅上传一张头像图片");
        }
        return privateProfile(profiles.updateAvatar(actor, request.getFile("file")));
    }

    /** 返回当前账号头像，禁用共享与浏览器缓存。 */
    @GetMapping("/avatar")
    public ResponseEntity<byte[]> avatar(@AuthenticationPrincipal CurrentUser actor, HttpServletRequest request) {
        requireNoParameters(request);
        var image = profiles.avatar(actor);
        return ResponseEntity.ok().contentType(MediaType.parseMediaType(image.mime()))
                .header("Cache-Control", "private, no-store").header("X-Content-Type-Options", "nosniff")
                .body(image.content());
    }

    /** 本人资料接口没有查询参数或附加表单字段。 */
    private void requireNoParameters(HttpServletRequest request) {
        if (!request.getParameterMap().isEmpty()) {
            throw new BizException(BizCode.VALIDATION, "PROFILE_PARAMETERS_INVALID", "个人资料接口不接受附加参数");
        }
    }

    /** 避免联系方式在共享设备或代理的缓存中留存。 */
    private ResponseEntity<ApiResponse<Profile>> privateProfile(Profile profile) {
        return ResponseEntity.ok().header("Cache-Control", "private, no-store").body(ApiResponse.ok(profile));
    }
}
