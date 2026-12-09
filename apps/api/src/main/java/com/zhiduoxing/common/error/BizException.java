package com.zhiduoxing.common.error;

/** 业务异常：Service 抛出，由全局异常处理器按错误码映射为 HTTP 状态和统一响应。 */
public class BizException extends RuntimeException {

    private final transient ErrorCode errorCode;

    /** 个别错误需要携带辅助数据（如进行中面试的 ID），见 API 设计第 6 章。 */
    private final transient Object data;

    public BizException(ErrorCode errorCode) {
        this(errorCode, errorCode.defaultMessage(), null);
    }

    public BizException(ErrorCode errorCode, String message) {
        this(errorCode, message, null);
    }

    public BizException(ErrorCode errorCode, String message, Object data) {
        super(message);
        this.errorCode = errorCode;
        this.data = data;
    }

    public ErrorCode getErrorCode() {
        return errorCode;
    }

    public Object getData() {
        return data;
    }
}
