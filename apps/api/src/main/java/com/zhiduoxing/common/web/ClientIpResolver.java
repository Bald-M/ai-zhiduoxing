package com.zhiduoxing.common.web;

import jakarta.servlet.http.HttpServletRequest;
import java.util.regex.Pattern;

/**
 * 解析客户端 IP（API 设计 2.10）：优先取 Nginx 传入的 X-Real-IP，没有时（如本地开发直连）取连接的远端地址。 生产环境后端只经 Nginx 对外暴露，该请求头由
 * Nginx 覆盖写入，客户端无法伪造。
 */
public final class ClientIpResolver {

    private static final String REAL_IP_HEADER = "X-Real-IP";

    /** 只接受形如 IPv4 / IPv6 字面量的值，避免异常内容写入 inet 字段。 */
    private static final Pattern IP_LITERAL = Pattern.compile("^[0-9A-Fa-f:.]{2,45}$");

    private ClientIpResolver() {}

    public static String resolve(HttpServletRequest request) {
        String realIp = request.getHeader(REAL_IP_HEADER);
        if (realIp != null && IP_LITERAL.matcher(realIp.strip()).matches()) {
            return realIp.strip();
        }
        return request.getRemoteAddr();
    }
}
