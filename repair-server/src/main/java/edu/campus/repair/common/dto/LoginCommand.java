package edu.campus.repair.common.dto;

/**
 * 登录命令。
 *
 * @param employeeNo 登录名
 * @param password 明文密码
 */
public record LoginCommand(String employeeNo, String password) {
}