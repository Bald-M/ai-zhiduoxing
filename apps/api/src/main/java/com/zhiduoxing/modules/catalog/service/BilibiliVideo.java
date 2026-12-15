package com.zhiduoxing.modules.catalog.service;

import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 课时视频输入解析（API 设计 ADM-28）：BV 号或 B 站视频地址，地址中解析出 BV 号，并读取 {@code ?p=N} 作为分 P。只做本地解析，不请求 B 站，因此不支持
 * b23.tv 短链。
 */
public final class BilibiliVideo {

    /** 输入（去掉首尾空白后）的最大长度。 */
    public static final int INPUT_MAX_LENGTH = 500;

    private static final Pattern BVID = Pattern.compile("^BV[0-9A-Za-z]{10}$");

    /** 协议、域名不区分大小写；BV 号区分大小写；路径末尾的 / 可有可无，之后只能是查询串或片段。 */
    private static final Pattern VIDEO_URL =
            Pattern.compile(
                    "^(?i:(?:https?://)?(?:www\\.|m\\.)?bilibili\\.com)/video/(BV[0-9A-Za-z]{10})/?"
                            + "(?:\\?([^#]*))?(?:#.*)?$");

    private static final Pattern PAGE_NO = Pattern.compile("^[1-9][0-9]{0,8}$");

    private BilibiliVideo() {}

    /**
     * @param bvid BV 号
     * @param pageNo 地址中 {@code p} 参数给出的分 P，没有时为空
     */
    public record Parsed(String bvid, Integer pageNo) {}

    /** 无法识别时返回空：格式不对、不是 B 站视频地址，或 {@code p} 不是正整数。 */
    public static Optional<Parsed> parse(String input) {
        if (input == null) {
            return Optional.empty();
        }
        String value = input.strip();
        if (value.isEmpty() || value.length() > INPUT_MAX_LENGTH) {
            return Optional.empty();
        }
        if (BVID.matcher(value).matches()) {
            return Optional.of(new Parsed(value, null));
        }
        Matcher url = VIDEO_URL.matcher(value);
        if (!url.matches()) {
            return Optional.empty();
        }
        String query = url.group(2);
        Integer pageNo = null;
        if (query != null) {
            for (String pair : query.split("&")) {
                int equals = pair.indexOf('=');
                String key = equals < 0 ? pair : pair.substring(0, equals);
                if (!"p".equals(key)) {
                    continue;
                }
                String raw = equals < 0 ? "" : pair.substring(equals + 1);
                if (!PAGE_NO.matcher(raw).matches()) {
                    return Optional.empty();
                }
                pageNo = Integer.valueOf(raw);
                break;
            }
        }
        return Optional.of(new Parsed(url.group(1), pageNo));
    }
}
