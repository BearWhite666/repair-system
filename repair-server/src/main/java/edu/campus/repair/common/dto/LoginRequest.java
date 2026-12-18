package edu.campus.repair.common.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * 登录请求。
 *
 * @param employeeNo 登录名
 * @param password 密码
 */
public record LoginRequest(
        @NotBlank @Size(max = 64) String employeeNo,
        @NotBlank @Size(max = 64) String password
) {
}