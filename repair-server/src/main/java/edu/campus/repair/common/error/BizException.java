package edu.campus.repair.common.error;

import edu.campus.repair.common.response.BizCode;

/**
 * 业务异常，携带业务状态码与 reason。
 */
public class BizException extends RuntimeException {
    private final BizCode code;
    private final String reason;

    /**
     * 构造业务异常。
     *
     * @param code 业务状态码
     * @param reason 机器可读原因
     * @param message 用户可读信息
     */
    public BizException(BizCode code, String reason, String message) {
        super(message);
        this.code = code;
        this.reason = reason;
    }

    /**
     * 返回业务状态码。
     *
     * @return 业务状态码
     */
    public BizCode code() {
        return code;
    }

    /**
     * 返回机器可读原因。
     *
     * @return reason
     */
    public String reason() {
        return reason;
    }
}