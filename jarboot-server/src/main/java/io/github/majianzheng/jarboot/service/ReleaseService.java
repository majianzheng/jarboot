package io.github.majianzheng.jarboot.service;

import io.github.majianzheng.jarboot.api.pojo.ReleaseInfo;

/**
 * 版本发布检查：从 Gitee / GitHub 查询最新发布与安装包下载地址
 * @author majianzheng
 */
public interface ReleaseService {
    /** 自动选择来源：Gitee 优先，不可用时回落 GitHub */
    String SOURCE_AUTO = "auto";
    String SOURCE_GITEE = "gitee";
    String SOURCE_GITHUB = "github";

    /**
     * 检查最新版本（两个来源都查一遍，结果缓存 5 分钟）
     * @param force 忽略缓存强制刷新
     * @return 检查结果
     */
    ReleaseInfo checkLatest(boolean force);

    /**
     * 解析安装包下载地址
     * @param source auto / gitee / github
     * @param version 目标版本，为空取该来源的最新发布
     * @return 带下载地址的发布信息
     */
    ReleaseInfo.SourceRelease resolveDownload(String source, String version);
}
