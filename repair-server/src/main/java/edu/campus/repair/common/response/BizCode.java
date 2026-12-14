package edu.campus.repair.common.response;

import org.springframework.http.HttpStatus;

/**
 * 全局业务状态码：统一响应的 code 与 HTTP 状态映射，成功与失败共用一张码表。
 */
public enum BizCode {
    /** 成功。 */
    SUCCESS(0, HttpStatus.OK),
    /** 参数或业务校验失败。 */
    VALIDATION(40001, HttpStatus.BAD_REQUEST),
    /** 未登录、凭证无效或账号不可用。 */
    UNAUTHORIZED(40101, HttpStatus.UNAUTHORIZED),
    /** 无权限或越权。 */
    FORBIDDEN(40301, HttpStatus.FORBIDDEN),
    /** 首登未改密。 */
    PASSWORD_CHANGE_REQUIRED(40302, HttpStatus.FORBIDDEN),
    /** 资源不存在。 */
    NOT_FOUND(40401, HttpStatus.NOT_FOUND),
    /** 状态或并发冲突。 */
    CONFLICT(40901, HttpStatus.CONFLICT),
    /** 重复评价。 */
    DUPLICATE_REVIEW(40902, HttpStatus.CONFLICT),
    /** 请求过频或预算耗尽。 */
    TOO_MANY_REQUESTS(42901, HttpStatus.TOO_MANY_REQUESTS),
    /** 系统错误。 */
    INTERNAL(50001, HttpStatus.INTERNAL_SERVER_ERROR);

    private final int code;
    private final HttpStatus status;

    BizCode(int code, HttpStatus status) {
        this.code = code;
        this.status = status;
    }

    /**
     * 返回业务码。
     *
     * @return 业务码
     */
    public int code() {
        return code;
    }

    /**
     * 返回对应的 HTTP 状态。
     *
     * @return HTTP 状态
     */
    public HttpStatus status() {
        return status;
    }
}