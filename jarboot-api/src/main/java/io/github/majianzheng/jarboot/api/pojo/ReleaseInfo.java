package io.github.majianzheng.jarboot.api.pojo;

import java.util.ArrayList;
import java.util.List;

/**
 * 检查更新的结果：当前版本、各下载源（Gitee / GitHub）的最新发布与安装包信息
 * @author majianzheng
 */
public class ReleaseInfo {
    /** 当前运行的 Jarboot 版本 */
    private String currentVersion;
    /** 首选可用来源的最新版本（优先 Gitee，不可用时回落 GitHub）；全部来源不可用时为 null */
    private String latestVersion;
    /** 最新版本是否比当前版本新 */
    private Boolean hasNewVersion;
    /** 首选来源：gitee / github */
    private String source;
    /** 各来源的检查结果，用于界面展示哪个源可用、哪个超时 */
    private List<SourceRelease> sources = new ArrayList<>();
    /** 结果生成时间（毫秒时间戳） */
    private Long checkedAt;

    /** 单个下载源上的最新发布 */
    public static class SourceRelease {
        /** gitee / github */
        private String source;
        /** 是否检查成功 */
        private Boolean ok;
        /** 失败原因 */
        private String error;
        /** 发布的 tag，如 3.3.0 / v3.3.0 */
        private String tagName;
        /** 规范化后的版本号，如 3.3.0 */
        private String version;
        /** 发布标题 */
        private String releaseName;
        /** 发布时间 */
        private String publishedAt;
        /** 发布说明页地址 */
        private String releaseNotesUrl;
        /** 发布说明正文（可能很长，界面按需截断） */
        private String releaseNotes;
        /** 该发布里的安装包文件名，如 jarboot-bin-v3.3.0.zip；没有匹配的附件时为 null */
        private String assetName;
        /** 安装包大小（字节），来源未提供时为 null */
        private Long assetSize;
        /** 安装包下载地址 */
        private String downloadUrl;

        public String getSource() {
            return source;
        }

        public void setSource(String source) {
            this.source = source;
        }

        public Boolean getOk() {
            return ok;
        }

        public void setOk(Boolean ok) {
            this.ok = ok;
        }

        public String getError() {
            return error;
        }

        public void setError(String error) {
            this.error = error;
        }

        public String getTagName() {
            return tagName;
        }

        public void setTagName(String tagName) {
            this.tagName = tagName;
        }

        public String getVersion() {
            return version;
        }

        public void setVersion(String version) {
            this.version = version;
        }

        public String getReleaseName() {
            return releaseName;
        }

        public void setReleaseName(String releaseName) {
            this.releaseName = releaseName;
        }

        public String getPublishedAt() {
            return publishedAt;
        }

        public void setPublishedAt(String publishedAt) {
            this.publishedAt = publishedAt;
        }

        public String getReleaseNotesUrl() {
            return releaseNotesUrl;
        }

        public void setReleaseNotesUrl(String releaseNotesUrl) {
            this.releaseNotesUrl = releaseNotesUrl;
        }

        public String getReleaseNotes() {
            return releaseNotes;
        }

        public void setReleaseNotes(String releaseNotes) {
            this.releaseNotes = releaseNotes;
        }

        public String getAssetName() {
            return assetName;
        }

        public void setAssetName(String assetName) {
            this.assetName = assetName;
        }

        public Long getAssetSize() {
            return assetSize;
        }

        public void setAssetSize(Long assetSize) {
            this.assetSize = assetSize;
        }

        public String getDownloadUrl() {
            return downloadUrl;
        }

        public void setDownloadUrl(String downloadUrl) {
            this.downloadUrl = downloadUrl;
        }
    }

    public String getCurrentVersion() {
        return currentVersion;
    }

    public void setCurrentVersion(String currentVersion) {
        this.currentVersion = currentVersion;
    }

    public String getLatestVersion() {
        return latestVersion;
    }

    public void setLatestVersion(String latestVersion) {
        this.latestVersion = latestVersion;
    }

    public Boolean getHasNewVersion() {
        return hasNewVersion;
    }

    public void setHasNewVersion(Boolean hasNewVersion) {
        this.hasNewVersion = hasNewVersion;
    }

    public String getSource() {
        return source;
    }

    public void setSource(String source) {
        this.source = source;
    }

    public List<SourceRelease> getSources() {
        return sources;
    }

    public void setSources(List<SourceRelease> sources) {
        this.sources = sources;
    }

    public Long getCheckedAt() {
        return checkedAt;
    }

    public void setCheckedAt(Long checkedAt) {
        this.checkedAt = checkedAt;
    }
}
