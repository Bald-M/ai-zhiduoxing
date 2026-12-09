package com.zhiduoxing.common.error;

import org.springframework.http.HttpStatus;

/** 业务错误码：各模块用自己的枚举实现，命名为 {@code <领域>_<原因>}，一经发布不改名（API 设计第 6 章）。 */
public interface ErrorCode {

    /** 响应中的 code 字段。 */
    String code();

    /** 与该错误码对应的 HTTP 状态。 */
    HttpStatus httpStatus();

    /** 默认的中文提示，可在抛出时覆盖。 */
    String defaultMessage();
}
