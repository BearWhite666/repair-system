package edu.campus.repair.common.dto;

/**
 * 请求客户端上下文。
 *
 * @param ip 客户端 IP
 * @param userAgent User-Agent
 */
public record ClientContext(String ip, String userAgent) {
}