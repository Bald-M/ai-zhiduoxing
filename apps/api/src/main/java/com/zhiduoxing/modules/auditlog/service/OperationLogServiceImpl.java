package com.zhiduoxing.modules.auditlog.service;

import com.zhiduoxing.modules.auditlog.mapper.OperationLogMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

@Service
class OperationLogServiceImpl implements OperationLogService {

    private static final Logger log = LoggerFactory.getLogger(OperationLogServiceImpl.class);

    private final OperationLogMapper operationLogMapper;

    OperationLogServiceImpl(OperationLogMapper operationLogMapper) {
        this.operationLogMapper = operationLogMapper;
    }

    /** 单条插入，不开事务：调用方须在业务事务之外调用，失败日志才不会随业务回滚。 */
    @Override
    public void record(OperationLogRecord record) {
        try {
            operationLogMapper.insert(record, record.success() ? "SUCCESS" : "FAILURE");
        } catch (RuntimeException ex) {
            log.error(
                    "操作日志写入失败：module={}, operationType={}, operatorId={}",
                    record.module(),
                    record.operationType(),
                    record.operatorId(),
                    ex);
        }
    }
}
