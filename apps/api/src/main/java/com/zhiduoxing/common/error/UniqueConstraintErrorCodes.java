package com.zhiduoxing.common.error;

import java.util.Map;

/**
 * 数据库唯一约束名到业务错误码的映射（API 设计 2.9），如 uk_course_name → COURSE_NAME_DUPLICATED。 各业务模块声明一个实现此接口的
 * Bean，全局异常处理器在并发下应用层检查漏过、触发唯一约束时据此返回 409。
 */
public interface UniqueConstraintErrorCodes {

    Map<String, ErrorCode> mappings();
}
