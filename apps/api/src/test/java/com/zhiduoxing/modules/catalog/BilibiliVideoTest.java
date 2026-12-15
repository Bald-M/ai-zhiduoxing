package com.zhiduoxing.modules.catalog;

import static org.assertj.core.api.Assertions.assertThat;

import com.zhiduoxing.modules.catalog.service.BilibiliVideo;
import com.zhiduoxing.modules.catalog.service.BilibiliVideo.Parsed;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

/** 课时视频输入解析（API 设计 ADM-28）：合法输入、非法输入与边界情况。 */
class BilibiliVideoTest {

    @ParameterizedTest
    @CsvSource(
            delimiter = '|',
            nullValues = "null",
            value = {
                "BV1Xh4y1R7mK|BV1Xh4y1R7mK|null",
                "'  BV1Xh4y1R7mK  '|BV1Xh4y1R7mK|null",
                "https://www.bilibili.com/video/BV1Xh4y1R7mK|BV1Xh4y1R7mK|null",
                "https://www.bilibili.com/video/BV1Xh4y1R7mK/|BV1Xh4y1R7mK|null",
                "http://www.bilibili.com/video/BV1Xh4y1R7mK|BV1Xh4y1R7mK|null",
                "www.bilibili.com/video/BV1Xh4y1R7mK|BV1Xh4y1R7mK|null",
                "bilibili.com/video/BV1Xh4y1R7mK|BV1Xh4y1R7mK|null",
                "https://m.bilibili.com/video/BV1Xh4y1R7mK|BV1Xh4y1R7mK|null",
                "HTTPS://WWW.BILIBILI.COM/video/BV1Xh4y1R7mK|BV1Xh4y1R7mK|null",
                "https://www.bilibili.com/video/BV1Xh4y1R7mK?p=7|BV1Xh4y1R7mK|7",
                "https://www.bilibili.com/video/BV1Xh4y1R7mK/?p=12&spm_id_from=333.788|BV1Xh4y1R7mK|12",
                "https://www.bilibili.com/video/BV1Xh4y1R7mK/?spm_id_from=333.337&vd_source=abc&p=3|BV1Xh4y1R7mK|3",
                "https://www.bilibili.com/video/BV1Xh4y1R7mK?t=30|BV1Xh4y1R7mK|null",
                "https://www.bilibili.com/video/BV1Xh4y1R7mK#reply123|BV1Xh4y1R7mK|null",
                "https://www.bilibili.com/video/BV1Xh4y1R7mK?p=2#comment|BV1Xh4y1R7mK|2",
                "https://www.bilibili.com/video/BV1Xh4y1R7mK?pp=0&p=999999999|BV1Xh4y1R7mK|999999999",
            })
    void recognizesBvidAndPageNo(String input, String bvid, Integer pageNo) {
        assertThat(BilibiliVideo.parse(input)).contains(new Parsed(bvid, pageNo));
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "BV1Xh4y1R7m",
                "BV1Xh4y1R7mKK",
                "bv1Xh4y1R7mK",
                "BV1Xh4y1R7m!",
                "1Xh4y1R7mK",
                "av170001",
                "https://b23.tv/AbCdEf",
                "https://www.bilibili.com/video/av170001",
                "https://www.bilibili.com/video/BV1Xh4y1R7m",
                "https://www.bilibili.com/video/BV1Xh4y1R7mKX",
                "https://www.bilibili.com/video/BV1Xh4y1R7mK/extra",
                "https://www.youtube.com/watch?v=BV1Xh4y1R7mK",
                "https://evil-bilibili.com/video/BV1Xh4y1R7mK",
                "https://www.bilibili.com.evil.com/video/BV1Xh4y1R7mK",
                "ftp://www.bilibili.com/video/BV1Xh4y1R7mK",
                "https://www.bilibili.com/video/BV1Xh4y1R7mK?p=0",
                "https://www.bilibili.com/video/BV1Xh4y1R7mK?p=-1",
                "https://www.bilibili.com/video/BV1Xh4y1R7mK?p=abc",
                "https://www.bilibili.com/video/BV1Xh4y1R7mK?p=",
                "https://www.bilibili.com/video/BV1Xh4y1R7mK?p",
                "https://www.bilibili.com/video/BV1Xh4y1R7mK?p=1234567890",
                "BV1Xh4y1R7mK BV1Xh4y1R7mK",
            })
    void rejectsUnrecognizedInput(String input) {
        assertThat(BilibiliVideo.parse(input)).isEmpty();
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"   "})
    void rejectsBlankInput(String input) {
        assertThat(BilibiliVideo.parse(input)).isEmpty();
    }

    @org.junit.jupiter.api.Test
    void enforcesInputLengthLimit() {
        String base = "https://www.bilibili.com/video/BV1Xh4y1R7mK?x=";
        String atLimit = base + "a".repeat(BilibiliVideo.INPUT_MAX_LENGTH - base.length());
        assertThat(BilibiliVideo.parse(atLimit)).isPresent();
        assertThat(BilibiliVideo.parse(atLimit + "a")).isEmpty();
    }
}
