package com.zhiduoxing.modules.auditlog.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.zhiduoxing.modules.auditlog.mapper.OperationLogMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

@Service
class OperationLogServiceImpl implements OperationLogService {

    private static final Logger log = LoggerFactory.getLogger(OperationLogServiceImpl.class);

    /** target_desc、result_message 的列长度。 */
    private static final int TEXT_MAX_LENGTH = 500;

    private final OperationLogMapper operationLogMapper;
    private final ObjectMapper objectMapper;

    OperationLogServiceImpl(OperationLogMapper operationLogMapper, ObjectMapper objectMapper) {
        this.operationLogMapper = operationLogMapper;
        this.objectMapper = objectMapper;
    }

    /** 单条插入，不开事务：调用方须在业务事务之外调用，失败日志才不会随业务回滚。 */
    @Override
    public void record(OperationLogRecord record) {
        try {
            OperationLogRecord truncated =
                    new OperationLogRecord(
                            record.operatorId(),
                            record.operatorName(),
                            record.module(),
                            record.operationType(),
                            record.targetType(),
                            record.targetId(),
                            truncate(record.targetDesc()),
                            record.success(),
                            truncate(record.resultMessage()),
                            record.detail(),
                            record.clientIp());
            operationLogMapper.insert(
                    truncated, record.success() ? "SUCCESS" : "FAILURE", toJson(record.detail()));
        } catch (RuntimeException | JsonProcessingException ex) {
            log.error(
                    "操作日志写入失败：module={}, operationType={}, operatorId={}",
                    record.module(),
                    record.operationType(),
                    record.operatorId(),
                    ex);
        }
    }

    private String toJson(Object detail) throws JsonProcessingException {
        return detail == null ? null : objectMapper.writeValueAsString(detail);
    }

    private static String truncate(String text) {
        return text == null || text.length() <= TEXT_MAX_LENGTH
                ? text
                : text.substring(0, TEXT_MAX_LENGTH);
    }
}
