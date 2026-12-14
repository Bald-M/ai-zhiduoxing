package com.zhiduoxing.common.web;

import jakarta.servlet.http.HttpServletRequest;
import java.net.InetAddress;
import java.net.UnknownHostException;
import java.util.regex.Pattern;

/**
 * 解析客户端 IP（API 设计 2.10）：优先取 Nginx 传入的 X-Real-IP，没有时（如本地开发直连）取连接的远端地址。 生产环境后端只经 Nginx 对外暴露，该请求头由
 * Nginx 覆盖写入，客户端无法伪造。
 */
public final class ClientIpResolver {

    private static final String REAL_IP_HEADER = "X-Real-IP";

    private static final Pattern IPV4 =
            Pattern.compile(
                    "^((25[0-5]|2[0-4]\\d|1\\d\\d|[1-9]?\\d)\\.){3}(25[0-5]|2[0-4]\\d|1\\d\\d|[1-9]?\\d)$");
    private static final Pattern IPV6_CHARS = Pattern.compile("^[0-9A-Fa-f:.]{2,45}$");

    private ClientIpResolver() {}

    /** 请求头不是合法 IP 字面量时回退到远端地址，避免写入 inet 字段失败而丢失操作日志。 */
    public static String resolve(HttpServletRequest request) {
        String realIp = request.getHeader(REAL_IP_HEADER);
        if (realIp != null && isIpLiteral(realIp.strip())) {
            return realIp.strip();
        }
        return request.getRemoteAddr();
    }

    private static boolean isIpLiteral(String value) {
        if (IPV4.matcher(value).matches()) {
            return true;
        }
        // 含冒号的字符串只按 IPv6 字面量解析，不会触发 DNS 查询
        if (!value.contains(":") || !IPV6_CHARS.matcher(value).matches()) {
            return false;
        }
        try {
            InetAddress.getByName(value);
            return true;
        } catch (UnknownHostException ex) {
            return false;
        }
    }
}
