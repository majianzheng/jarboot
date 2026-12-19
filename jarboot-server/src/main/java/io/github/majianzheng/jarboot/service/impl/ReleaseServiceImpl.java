package io.github.majianzheng.jarboot.service.impl;

import com.fasterxml.jackson.databind.JsonNode;
import io.github.majianzheng.jarboot.api.pojo.ReleaseInfo;
import io.github.majianzheng.jarboot.common.JarbootException;
import io.github.majianzheng.jarboot.common.utils.JsonUtils;
import io.github.majianzheng.jarboot.common.utils.VersionUtils;
import io.github.majianzheng.jarboot.service.ReleaseService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpTimeoutException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.regex.Pattern;

/**
 * 版本发布检查实现。
 *
 * <p>Gitee 的 Release 接口：/api/v5/repos/{owner}/{repo}/releases/latest、/releases/tags/{tag}；
 * GitHub 的 Release 接口：/repos/{owner}/{repo}/releases/latest、/releases/tags/{tag}。
 * 两者返回结构基本一致（tag_name / name / assets[].name / assets[].browser_download_url）。
 * 国内 GitHub 经常不可访问，所以 auto 模式下 Gitee 优先。</p>
 *
 * @author majianzheng
 */
@Slf4j
@Service
public class ReleaseServiceImpl implements ReleaseService {
    static final String GITEE = SOURCE_GITEE;
    static final String GITHUB = SOURCE_GITHUB;
    /** 两个仓库的 Release API 前缀 */
    static final String GITEE_API = "https://gitee.com/api/v5/repos/majz0908/jarboot";
    static final String GITHUB_API = "https://api.github.com/repos/majianzheng/jarboot";
    /** Gitee 的 Release 对象没有 html_url，发布页按约定拼接 */
    static final String GITEE_RELEASE_PAGE = "https://gitee.com/majz0908/jarboot/releases/tag/";
    /** 安装包命名：jarboot-bin.zip（旧）或 jarboot-bin-v3.5.1.zip（新），排除源码包 3.3.0.zip */
    static final Pattern ASSET_PATTERN = Pattern.compile("^jarboot-bin.*\\.zip$", Pattern.CASE_INSENSITIVE);
    private static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(5);
    private static final Duration REQUEST_TIMEOUT = Duration.ofSeconds(8);
    private static final long CACHE_MILLIS = 5L * 60 * 1000L;
    private static final int MAX_NOTES_LENGTH = 4000;

    private final HttpClient httpClient = HttpClient.newBuilder()
            .connectTimeout(CONNECT_TIMEOUT)
            .followRedirects(HttpClient.Redirect.NORMAL)
            .build();
    private volatile ReleaseInfo cached;
    private volatile long cachedAt;

    @Override
    public ReleaseInfo checkLatest(boolean force) {
        long now = System.currentTimeMillis();
        ReleaseInfo info = this.cached;
        if (!force && null != info && now - cachedAt < CACHE_MILLIS) {
            return info;
        }
        ReleaseInfo result = new ReleaseInfo();
        result.setCurrentVersion(VersionUtils.version);
        result.setCheckedAt(now);
        ReleaseInfo.SourceRelease preferred = null;
        // Gitee 优先：国内访问稳定；GitHub 作为备选
        for (String source : List.of(GITEE, GITHUB)) {
            ReleaseInfo.SourceRelease release = safeFetchLatest(source);
            result.getSources().add(release);
            if (Boolean.TRUE.equals(release.getOk()) && null == preferred) {
                preferred = release;
            }
        }
        if (null != preferred) {
            result.setSource(preferred.getSource());
            result.setLatestVersion(preferred.getVersion());
            boolean hasNew = VersionUtils.compareSemantic(preferred.getVersion(), VersionUtils.version) > 0;
            result.setHasNewVersion(hasNew);
        } else {
            result.setHasNewVersion(false);
        }
        this.cached = result;
        this.cachedAt = now;
        return result;
    }

    @Override
    public ReleaseInfo.SourceRelease resolveDownload(String source, String version) {
        String value = null == source ? "" : source.trim().toLowerCase();
        List<String> order;
        if (value.isEmpty() || SOURCE_AUTO.equals(value)) {
            order = List.of(GITEE, GITHUB);
        } else if (GITEE.equals(value) || GITHUB.equals(value)) {
            order = List.of(value);
        } else {
            throw new JarbootException("非法的下载源: " + source);
        }
        JarbootException lastError = null;
        for (String src : order) {
            try {
                ReleaseInfo.SourceRelease release = fetchRelease(src, null == version ? null : version.trim());
                if (null == release.getDownloadUrl()) {
                    throw new JarbootException("发布 " + release.getTagName() + " 中没有 jarboot-bin*.zip 安装包");
                }
                return release;
            } catch (Exception e) {
                lastError = e instanceof JarbootException ? (JarbootException) e : new JarbootException(e);
                log.warn("Resolve download url from {} failed, version: {}", src, version);
            }
        }
        throw new JarbootException("无法获取安装包下载地址：" + (null == lastError ? "" : lastError.getMessage()));
    }

    private ReleaseInfo.SourceRelease safeFetchLatest(String source) {
        try {
            return fetchRelease(source, null);
        } catch (Exception e) {
            ReleaseInfo.SourceRelease failed = new ReleaseInfo.SourceRelease();
            failed.setSource(source);
            failed.setOk(false);
            failed.setError(describeError(e));
            log.warn("Check latest release from {} failed: {}", source, e.toString());
            return failed;
        }
    }

    /**
     * 查询某个来源的发布
     * @param source gitee / github
     * @param version 目标版本，null 取最新
     * @return 发布信息
     */
    private ReleaseInfo.SourceRelease fetchRelease(String source, String version) throws Exception {
        boolean gitee = GITEE.equals(source);
        if (null == version || version.isEmpty()) {
            return fetchReleaseJson(source, gitee ? GITEE_API + "/releases/latest" : GITHUB_API + "/releases/latest");
        }
        // 仓库里的 tag 不带 v（3.3.0），用户可能输入 v3.3.0，两种写法各试一次
        String normalized = VersionUtils.normalizeVersion(version);
        JarbootException first;
        try {
            return fetchReleaseJson(source, tagUrl(gitee, normalized));
        } catch (JarbootException e) {
            first = e;
        }
        try {
            return fetchReleaseJson(source, tagUrl(gitee, "v" + normalized));
        } catch (JarbootException e) {
            throw first;
        }
    }

    private String tagUrl(boolean gitee, String tag) {
        String base = (gitee ? GITEE_API : GITHUB_API) + "/releases/tags/";
        return base + URLEncoder.encode(tag, StandardCharsets.UTF_8);
    }

    private ReleaseInfo.SourceRelease fetchReleaseJson(String source, String url) throws Exception {
        boolean gitee = GITEE.equals(source);
        HttpRequest request = HttpRequest.newBuilder(URI.create(url))
                .timeout(REQUEST_TIMEOUT)
                .header("Accept", "application/json")
                .header("User-Agent", "jarboot/" + VersionUtils.version)
                .GET()
                .build();
        HttpResponse<String> response;
        try {
            response = httpClient.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        } catch (HttpTimeoutException e) {
            throw new JarbootException("请求超时", e);
        } catch (java.net.ConnectException e) {
            throw new JarbootException("无法连接", e);
        }
        if (response.statusCode() / 100 != 2) {
            throw new JarbootException("HTTP " + response.statusCode());
        }
        JsonNode node = JsonUtils.readAsJsonNode(response.body());
        if (null == node) {
            throw new JarbootException("响应不是合法的 JSON");
        }
        ReleaseInfo.SourceRelease release = new ReleaseInfo.SourceRelease();
        release.setSource(source);
        release.setOk(true);
        release.setTagName(text(node, "tag_name"));
        release.setVersion(VersionUtils.normalizeVersion(release.getTagName()));
        release.setReleaseName(text(node, "name"));
        release.setPublishedAt(text(node, gitee ? "created_at" : "published_at"));
        String notes = text(node, "body");
        if (null != notes && notes.length() > MAX_NOTES_LENGTH) {
            notes = notes.substring(0, MAX_NOTES_LENGTH) + "…";
        }
        release.setReleaseNotes(notes);
        String page = text(node, "html_url");
        if ((null == page || page.isEmpty()) && null != release.getTagName()) {
            page = GITEE_RELEASE_PAGE + URLEncoder.encode(release.getTagName(), StandardCharsets.UTF_8);
        }
        release.setReleaseNotesUrl(page);
        JsonNode assets = node.get("assets");
        if (null != assets && assets.isArray()) {
            for (JsonNode asset : assets) {
                String name = text(asset, "name");
                if (null != name && ASSET_PATTERN.matcher(name).matches()) {
                    release.setAssetName(name);
                    release.setDownloadUrl(text(asset, "browser_download_url"));
                    JsonNode size = asset.get("size");
                    if (null != size && size.isNumber()) {
                        release.setAssetSize(size.asLong());
                    }
                    break;
                }
            }
        }
        return release;
    }

    private static String text(JsonNode node, String field) {
        JsonNode value = null == node ? null : node.get(field);
        return null == value || value.isNull() ? null : value.asText();
    }

    private String describeError(Exception e) {
        String message = e.getMessage() == null ? e.toString() : e.getMessage();
        if (e instanceof HttpTimeoutException || e.getCause() instanceof HttpTimeoutException
                || message.contains("timed out") || message.contains("超时")) {
            return "连接超时";
        }
        if (e instanceof java.net.ConnectException || e.getCause() instanceof java.net.ConnectException
                || message.contains("无法连接")) {
            return "无法连接";
        }
        return message;
    }
}
