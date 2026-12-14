package edu.campus.repair.common.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * 修改密码请求。
 *
 * @param oldPassword 当前密码
 * @param newPassword 新密码
 */
public record ChangePasswordRequest(
        @NotBlank @Size(min = 8, max = 64) String oldPassword,
        @NotBlank @Size(min = 8, max = 64) String newPassword
) {
}