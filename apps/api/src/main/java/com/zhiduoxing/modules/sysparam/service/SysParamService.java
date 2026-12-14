package com.zhiduoxing.modules.sysparam.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.zhiduoxing.common.error.BizException;
import com.zhiduoxing.common.response.ErrorItem;
import com.zhiduoxing.modules.auditlog.aop.AuditContext;
import com.zhiduoxing.modules.auditlog.dto.RecentOperationItem;
import com.zhiduoxing.modules.auditlog.service.OperationLogQueryService;
import com.zhiduoxing.modules.sysparam.dto.SysParamItem;
import com.zhiduoxing.modules.sysparam.dto.SysParamUpdateRequest;
import com.zhiduoxing.modules.sysparam.entity.SysParam;
import com.zhiduoxing.modules.sysparam.mapper.SysParamMapper;
import java.math.BigDecimal;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * 系统参数（API 设计 5.11，ADM-83–85）：只保存参数值，业务含义和生效逻辑在使用方（M8、M9）。
 *
 * <p>业务读取走 Redis 缓存（架构 M12）：5 个参数整体缓存在一个键里；保存的事务提交后删除该键，下次读取从数据库重新加载。 删除失败时最迟随 TTL 过期更新。
 * 已知窗口：读取方在提交前查到旧值、在删除之后才写回缓存时，旧值最多保留一个 TTL；Redis 不可用时读取直接报错，不回退数据库。
 */
@Service
public class SysParamService {

    public static final String LOG_MODULE = "sys_param";

    static final String CACHE_KEY = "sys_param:all";

    private static final Duration CACHE_TTL = Duration.ofMinutes(30);
    private static final String LOG_TARGET_TYPE = "SYS_PARAM";
    private static final TypeReference<Map<String, Integer>> CACHE_TYPE = new TypeReference<>() {};

    /** 参数键前缀 → 原型 A16 的分组名。 */
    private static final Map<String, String> GROUP_NAMES =
            Map.of("interview", "AI 模拟面试", "practice", "刷题");

    private static final Logger log = LoggerFactory.getLogger(SysParamService.class);

    private final SysParamMapper sysParamMapper;
    private final OperationLogQueryService operationLogQueryService;
    private final StringRedisTemplate redis;
    private final ObjectMapper objectMapper;

    public SysParamService(
            SysParamMapper sysParamMapper,
            OperationLogQueryService operationLogQueryService,
            StringRedisTemplate redis,
            ObjectMapper objectMapper) {
        this.sysParamMapper = sysParamMapper;
        this.operationLogQueryService = operationLogQueryService;
        this.redis = redis;
        this.objectMapper = objectMapper;
    }

    /** 后台列表直接读数据库，不走缓存。 */
    public List<SysParamItem> list() {
        return sysParamMapper.selectAllOrdered().stream().map(SysParamService::toItem).toList();
    }

    /**
     * 一个事务内全部生效。先校验全部提交项，有错一次返回所有字段错误；值没变的项不更新、不记日志。
     *
     * @param items 已通过请求体校验：1–5 项，值为整数
     */
    @Transactional
    public void update(List<SysParamUpdateRequest.Item> items) {
        Map<String, SysParam> current =
                sysParamMapper.selectAllForUpdate().stream()
                        .collect(Collectors.toMap(SysParam::getParamKey, Function.identity()));
        List<ErrorItem> errors = new ArrayList<>();
        Set<String> seenKeys = new HashSet<>();
        for (int i = 0; i < items.size(); i++) {
            SysParamUpdateRequest.Item item = items.get(i);
            SysParam param = current.get(item.paramKey());
            if (param == null) {
                errors.add(ErrorItem.ofField(field(i, "paramKey"), "参数不存在"));
            } else if (!seenKeys.add(item.paramKey())) {
                errors.add(ErrorItem.ofField(field(i, "paramKey"), "参数重复提交"));
            } else if (!inRange(item, param)) {
                errors.add(
                        ErrorItem.ofField(
                                field(i, "paramValue"),
                                "取值范围为 %d–%d".formatted(param.getMinValue(), param.getMaxValue())));
            }
        }
        if (!errors.isEmpty()) {
            throw BizException.validationFailed(errors);
        }

        List<AuditContext.Target> changes = new ArrayList<>();
        for (SysParamUpdateRequest.Item item : items) {
            SysParam param = current.get(item.paramKey());
            int before = param.getParamValue();
            int after = item.paramValue().intValueExact();
            if (before == after) {
                continue;
            }
            SysParam update = new SysParam();
            update.setId(param.getId());
            update.setParamValue(after);
            sysParamMapper.updateById(update);
            changes.add(
                    new AuditContext.Target(
                            LOG_TARGET_TYPE,
                            param.getId(),
                            "%s：%d → %d".formatted(param.getParamName(), before, after),
                            new ParamChange(
                                    param.getParamKey(), param.getParamName(), before, after)));
        }
        AuditContext.setTargets(changes);
        if (!changes.isEmpty()) {
            evictCacheAfterCommit();
        }
    }

    public List<RecentOperationItem> recentChanges(int limit) {
        return operationLogQueryService.recentSuccess(LOG_MODULE, limit);
    }

    /**
     * 业务读取参数的当前值（走缓存）。进行中的面试使用发起时的快照，不应反复调用本方法（数据库 3.3）。
     *
     * @param paramKey 参数键，如 interview.daily_limit
     * @throws IllegalArgumentException 参数键不存在（属于代码错误）
     */
    public int getValue(String paramKey) {
        Integer value = loadValues().get(paramKey);
        if (value == null) {
            throw new IllegalArgumentException("未知的系统参数：" + paramKey);
        }
        return value;
    }

    private Map<String, Integer> loadValues() {
        String cached = redis.opsForValue().get(CACHE_KEY);
        try {
            if (cached != null) {
                return objectMapper.readValue(cached, CACHE_TYPE);
            }
            Map<String, Integer> values = new LinkedHashMap<>();
            sysParamMapper
                    .selectAllOrdered()
                    .forEach(param -> values.put(param.getParamKey(), param.getParamValue()));
            redis.opsForValue().set(CACHE_KEY, objectMapper.writeValueAsString(values), CACHE_TTL);
            return values;
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("系统参数缓存序列化失败", ex);
        }
    }

    /** 提交后再删缓存：提交前删除，并发读取可能把旧值重新写回缓存。 */
    private void evictCacheAfterCommit() {
        TransactionSynchronizationManager.registerSynchronization(
                new TransactionSynchronization() {
                    @Override
                    public void afterCommit() {
                        try {
                            redis.delete(CACHE_KEY);
                        } catch (RuntimeException ex) {
                            // 数据库已提交，不能让接口报错；缓存最迟随 TTL 过期更新
                            log.error("系统参数缓存删除失败", ex);
                        }
                    }
                });
    }

    private static boolean inRange(SysParamUpdateRequest.Item item, SysParam param) {
        return item.paramValue().compareTo(BigDecimal.valueOf(param.getMinValue())) >= 0
                && item.paramValue().compareTo(BigDecimal.valueOf(param.getMaxValue())) <= 0;
    }

    private static String field(int index, String name) {
        return "items[%d].%s".formatted(index, name);
    }

    private static SysParamItem toItem(SysParam param) {
        String prefix = param.getParamKey().substring(0, param.getParamKey().indexOf('.'));
        return new SysParamItem(
                param.getParamKey(),
                param.getParamName(),
                param.getParamValue(),
                param.getUnit(),
                param.getMinValue(),
                param.getMaxValue(),
                param.getDescription(),
                GROUP_NAMES.get(prefix));
    }

    /** 操作日志 detail：参数修改前后值。 */
    record ParamChange(String paramKey, String paramName, int before, int after) {}
}
