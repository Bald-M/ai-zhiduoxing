package com.zhiduoxing.infra.health;

import com.zhiduoxing.common.error.CommonErrorCode;
import com.zhiduoxing.common.response.ApiResponse;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.Callable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.rabbit.connection.Connection;
import org.springframework.amqp.rabbit.connection.ConnectionFactory;
import org.springframework.data.redis.connection.RedisConnection;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 健康检查（免认证）：检查 PostgreSQL、Redis、RabbitMQ 是否连通。全部正常返回 200 OK；任一异常返回 503 SERVICE_UNAVAILABLE，data
 * 中给出各组件状态。
 */
@RestController
public class HealthController {

    private static final Logger log = LoggerFactory.getLogger(HealthController.class);
    private static final String UP = "UP";
    private static final String DOWN = "DOWN";

    private final JdbcTemplate jdbcTemplate;
    private final RedisConnectionFactory redisConnectionFactory;
    private final ConnectionFactory rabbitConnectionFactory;

    public HealthController(
            JdbcTemplate jdbcTemplate,
            RedisConnectionFactory redisConnectionFactory,
            ConnectionFactory rabbitConnectionFactory) {
        this.jdbcTemplate = jdbcTemplate;
        this.redisConnectionFactory = redisConnectionFactory;
        this.rabbitConnectionFactory = rabbitConnectionFactory;
    }

    @GetMapping("/api/health")
    public ResponseEntity<ApiResponse<HealthStatus>> health() {
        Map<String, String> components = new LinkedHashMap<>();
        components.put("database", check("database", this::pingDatabase));
        components.put("redis", check("redis", this::pingRedis));
        components.put("rabbitmq", check("rabbitmq", this::pingRabbit));

        boolean allUp = components.values().stream().allMatch(UP::equals);
        HealthStatus status = new HealthStatus(allUp ? UP : DOWN, components);
        if (allUp) {
            return ResponseEntity.ok(ApiResponse.ok(status));
        }
        CommonErrorCode errorCode = CommonErrorCode.SERVICE_UNAVAILABLE;
        return ResponseEntity.status(errorCode.httpStatus())
                .body(ApiResponse.fail(errorCode, errorCode.defaultMessage(), status, null));
    }

    private boolean pingDatabase() {
        return Integer.valueOf(1).equals(jdbcTemplate.queryForObject("SELECT 1", Integer.class));
    }

    private boolean pingRedis() {
        try (RedisConnection connection = redisConnectionFactory.getConnection()) {
            return "PONG".equals(connection.ping());
        }
    }

    private boolean pingRabbit() {
        try (Connection connection = rabbitConnectionFactory.createConnection()) {
            return connection.isOpen();
        }
    }

    private static String check(String component, Callable<Boolean> probe) {
        try {
            return Boolean.TRUE.equals(probe.call()) ? UP : DOWN;
        } catch (Exception ex) {
            log.warn("健康检查失败：{}，原因：{}", component, ex.getMessage());
            return DOWN;
        }
    }

    /**
     * 健康状态。
     *
     * @param status 整体状态 UP / DOWN
     * @param components 各组件状态
     */
    public record HealthStatus(String status, Map<String, String> components) {}
}
