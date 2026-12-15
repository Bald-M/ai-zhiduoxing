package com.zhiduoxing.common.error;

import com.zhiduoxing.common.response.ErrorItem;
import java.util.List;

/** 业务异常：Service 抛出，由全局异常处理器按错误码映射为 HTTP 状态和统一响应。 */
public class BizException extends RuntimeException {

    private final transient ErrorCode errorCode;

    /** 个别错误需要携带辅助数据（如进行中面试的 ID），见 API 设计第 6 章。 */
    private final transient Object data;

    /** 需要查库才能判断的字段错误（如参数取值范围），与请求体校验一样按字段返回。 */
    private final transient List<ErrorItem> errors;

    public BizException(ErrorCode errorCode) {
        this(errorCode, errorCode.defaultMessage(), null);
    }

    public BizException(ErrorCode errorCode, String message) {
        this(errorCode, message, null);
    }

    public BizException(ErrorCode errorCode, String message, Object data) {
        this(errorCode, message, data, null);
    }

    private BizException(ErrorCode errorCode, String message, Object data, List<ErrorItem> errors) {
        super(message);
        this.errorCode = errorCode;
        this.data = data;
        this.errors = errors;
    }

    /** 400 VALIDATION_FAILED，带字段错误明细。 */
    public static BizException validationFailed(List<ErrorItem> errors) {
        return new BizException(
                CommonErrorCode.VALIDATION_FAILED,
                CommonErrorCode.VALIDATION_FAILED.defaultMessage(),
                null,
                List.copyOf(errors));
    }

    /** 带明细的失败，如导入失败行（errors[].row）。 */
    public static BizException withErrors(
            ErrorCode errorCode, String message, List<ErrorItem> errors) {
        return new BizException(errorCode, message, null, List.copyOf(errors));
    }

    public ErrorCode getErrorCode() {
        return errorCode;
    }

    public Object getData() {
        return data;
    }

    public List<ErrorItem> getErrors() {
        return errors;
    }
}
