package com.zhiduoxing.modules.catalog.dto;

/**
 * 课时视频（API 设计 2.2）。
 *
 * @param bvid B 站 BV 号
 * @param pageNo 分 P 序号，为空表示整个视频
 * @param videoUrl 派生：B 站视频地址，有分 P 时追加 ?p=
 */
public record VideoInfo(String bvid, Integer pageNo, String videoUrl) {

    public static VideoInfo of(String bvid, Integer pageNo) {
        String url = "https://www.bilibili.com/video/" + bvid;
        return new VideoInfo(bvid, pageNo, pageNo == null ? url : url + "?p=" + pageNo);
    }
}
