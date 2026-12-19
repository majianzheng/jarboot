package io.github.majianzheng.jarboot.service.impl;

import io.github.majianzheng.jarboot.api.constant.CommonConst;
import io.github.majianzheng.jarboot.api.pojo.PluginDetail;
import io.github.majianzheng.jarboot.api.pojo.PluginInfo;
import io.github.majianzheng.jarboot.common.JarbootException;
import io.github.majianzheng.jarboot.common.pojo.ResultCodeConst;
import io.github.majianzheng.jarboot.common.utils.PathGuard;
import io.github.majianzheng.jarboot.dao.PluginMetaDao;
import io.github.majianzheng.jarboot.entity.PluginMeta;
import io.github.majianzheng.jarboot.service.PluginsService;
import io.github.majianzheng.jarboot.utils.PluginMetaReader;
import io.github.majianzheng.jarboot.utils.PluginPageInstaller;
import org.apache.commons.io.FileUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.util.CollectionUtils;
import org.springframework.web.multipart.MultipartFile;

import javax.annotation.PostConstruct;
import javax.annotation.Resource;
import java.io.File;
import java.io.IOException;
import java.lang.management.ManagementFactory;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.Date;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * @author majianzheng
 */
@Service
public class PluginsServiceImpl implements PluginsService {
    private static final Logger logger = LoggerFactory.getLogger(PluginsServiceImpl.class);
    private static final String AGENT_DIR = "agent";
    private static final String SERVER_DIR = "server";
    private static final String PLUGINS_DIR = "plugins";
    /** 旧地址迁移时的默认资源名：插件页面入口脚本（page/index.js） */
    private static final String PAGE_ENTRY = "index.js";
    private static final String AGENT_DIR_SUFFIX = "-agent";
    private static final String PAGE_ERROR_PREFIX = "插件页面安装失败：";
    private static final String LOADED = "LOADED";
    private static final String LOADED_TEXT = "已加载";
    private static final String PENDING_ENABLE_TEXT = "已启用，重启 Server 后生效";
    private static final String PENDING_RESTART = "PENDING_RESTART";
    private static final String PENDING_RESTART_TEXT = "待重启 Server 生效";
    private static final String DISABLED = "DISABLED";
    private static final String DISABLED_TEXT = "已禁用";
    private static final String DISABLED_PENDING_TEXT = "已禁用，重启 Server 后生效";
    private static final String AGENT_PENDING_ENABLE_TEXT = "已启用，需目标进程重启生效";
    private static final String AGENT_DISABLED_TEXT = "已禁用";
    private static final String AGENT_DISABLED_PENDING_TEXT = "已禁用，需目标进程重启生效";
    private static final String UNKNOWN = "UNKNOWN";
    private static final String UNKNOWN_TEXT = "需目标进程重启生效";
    /** 禁用标记文件后缀：plugins/{type}/{jar}.disabled，存在即禁用。启动时 Server 与 Agent 都按它跳过 */
    public static final String DISABLED_SUFFIX = ".disabled";
    private static final int MAX_SHOW_NAME_LENGTH = 32;
    private static final int MAX_NAME_LENGTH = 255;
    /** 页面资源路径允许的字符：URL 安全字符，不允许 % 、< > " 等可能注入 Location 响应头或页面的字符 */
    private static final Pattern SAFE_RESOURCE = Pattern.compile("^[A-Za-z0-9_./~@+-]+$");

    @Value("${JARBOOT_HOME:}")
    private String jarbootHome;

    @Resource
    private PluginMetaDao pluginMetaDao;

    @Resource
    private PluginPageInstaller pluginPageInstaller;

    private volatile long serverStartTime = System.currentTimeMillis();
    /** Server 启动时处于禁用状态的插件（type:fileName），用于区分"已禁用"与"禁用待生效" */
    private final Set<String> disabledAtStart = new HashSet<>();

    @PostConstruct
    public void init() {
        this.serverStartTime = ManagementFactory.getRuntimeMXBean().getStartTime();
        try {
            snapshotDisabledAtStart();
            syncPluginMeta(SERVER_DIR);
            syncPluginMeta(AGENT_DIR);
            syncAllPages();
        } catch (Exception e) {
            logger.warn("Sync plugin meta to database failed!", e);
        }
    }

    @Override
    public List<PluginInfo> getAgentPlugins() {
        List<PluginInfo> result = new ArrayList<>();
        collectPlugins(SERVER_DIR, result);
        collectPlugins(AGENT_DIR, result);
        return result;
    }

    @Override
    public PluginDetail getPluginDetail(String type, String filename) {
        String pluginType = validateType(type);
        File file = resolveExistingPluginFile(pluginType, validateFileName(filename));
        PluginMeta meta = upsertMeta(pluginType, file, false);
        if (null == meta) {
            throw new JarbootException(ResultCodeConst.NOT_EXIST, "插件不存在: " + filename);
        }
        if (null == meta.getFeDir() && Boolean.TRUE.equals(meta.getHasPage())) {
            syncPage(meta, resolveFeDir(pluginType, meta.getName()));
        }
        PluginDetail detail = new PluginDetail();
        detail.setType(meta.getType());
        detail.setName(meta.getName());
        detail.setShowName(displayName(meta));
        detail.setFileName(meta.getFileName());
        detail.setSize(file.length());
        detail.setLastModified(file.lastModified());
        detail.setVersion(meta.getVersion());
        detail.setAuthor(meta.getAuthor());
        detail.setDescription(meta.getDescription());
        detail.setHasPage(Boolean.TRUE.equals(meta.getHasPage()));
        detail.setHasMobilePage(Boolean.TRUE.equals(meta.getHasMobilePage()));
        detail.setPageEntry(meta.getPageEntry());
        detail.setFeDir(meta.getFeDir());
        detail.setPageFiles(meta.getPageFiles());
        detail.setMetaError(meta.getMetaError());
        detail.setMenu(meta.getMenu());
        fillLoadState(detail, pluginType, file);
        detail.setEnabled(isEnabled(file));
        return detail;
    }

    @Override
    public void setPluginEnabled(String type, String filename, boolean enabled) {
        String pluginType = validateType(type);
        File file = resolveExistingPluginFile(pluginType, validateFileName(filename));
        File marker = disabledMarker(file);
        if (enabled) {
            if (marker.exists() && !marker.delete()) {
                throw new JarbootException(ResultCodeConst.INVALID_OPTION, "启用插件失败：无法删除禁用标记 " + marker.getName());
            }
            return;
        }
        if (marker.exists()) {
            return;
        }
        try {
            // 只写一行说明，内容不参与判断；用 truncate 保证重复禁用时修改时间更新
            FileUtils.writeStringToFile(marker, "# disabled at " + new Date() + System.lineSeparator(),
                    StandardCharsets.UTF_8, false);
        } catch (IOException e) {
            throw new JarbootException(ResultCodeConst.INVALID_OPTION, "禁用插件失败: " + e.getMessage(), e);
        }
    }

    @Override
    public void renamePlugin(String type, String filename, String showName) {
        String pluginType = validateType(type);
        File file = resolveExistingPluginFile(pluginType, validateFileName(filename));
        String value = null == showName ? "" : showName.trim();
        if (value.isEmpty()) {
            throw new JarbootException(ResultCodeConst.EMPTY_PARAM, "插件名称不能为空");
        }
        if (value.codePointCount(0, value.length()) > MAX_SHOW_NAME_LENGTH) {
            throw new JarbootException(ResultCodeConst.INVALID_PARAM,
                    String.format("插件名称不能超过%d个字符", MAX_SHOW_NAME_LENGTH));
        }
        PluginMeta meta = upsertMeta(pluginType, file, false);
        if (null == meta) {
            throw new JarbootException(ResultCodeConst.NOT_EXIST, "插件不存在: " + filename);
        }
        meta.setShowName(value);
        pluginMetaDao.save(meta);
    }

    @Override
    public void uploadPlugin(MultipartFile file, String type) {
        String pluginType = validateType(type);
        String name = validateFileName(file.getOriginalFilename());
        File dir = getPluginsDir(pluginType);
        if (!dir.exists()) {
            try {
                FileUtils.forceMkdir(dir);
            } catch (IOException e) {
                throw new JarbootException("上传失败！" + e.getMessage(), e);
            }
        }
        File dstFile = safeResolve(dir, name);
        try {
            file.transferTo(dstFile);
        } catch (IOException e) {
            throw new JarbootException("上传失败！" + name, e);
        }
        try {
            upsertMeta(pluginType, dstFile, true);
        } catch (Exception e) {
            logger.warn("Read plugin meta after upload failed, jar: " + name, e);
        }
        // 上传后立即落盘，同时处理 server 与 agent 同名时的目录归属
        syncAllPages();
    }

    @Override
    public void removePlugin(String type, String filename) {
        String pluginType = validateType(type);
        String name = validateFileName(filename);
        File dir = getPluginsDir(pluginType);
        File file = safeResolve(dir, name);
        PluginMeta meta = pluginMetaDao.findByTypeAndFileName(pluginType, name);
        File marker = disabledMarker(file);
        if (marker.exists()) {
            FileUtils.deleteQuietly(marker);
        }
        if (file.exists()) {
            try {
                FileUtils.forceDelete(file);
            } catch (IOException e) {
                throw new JarbootException(ResultCodeConst.INVALID_OPTION, "移除插件失败: " + e.getMessage(), e);
            }
        }
        pluginMetaDao.deleteByTypeAndFileName(pluginType, name);
        String feDir = null == meta ? null : meta.getFeDir();
        if (null != feDir) {
            pluginPageInstaller.removeDirectory(feDir);
        }
        // 删除后重算目录归属，顺带清理没有对应插件的孤儿目录
        syncAllPages();
    }

    @Override
    public String getPluginPageLocation(String type, String plugin, String file) {
        String pluginType = validateType(type);
        String jarName = plugin.endsWith(CommonConst.JAR_EXT) ? plugin : plugin + CommonConst.JAR_EXT;
        PluginMeta meta = pluginMetaDao.findByTypeAndFileName(pluginType, validateFileName(jarName));
        if (null == meta || !Boolean.TRUE.equals(meta.getHasPage())) {
            return null;
        }
        String dir = meta.getFeDir();
        if (null == dir) {
            dir = resolveFeDir(pluginType, meta.getName());
        }
        // 返回值会原样拼进 Location 响应头，目录名与资源名都只允许 URL 安全字符，防止响应头/页面注入
        if (!isSafeResource(dir)) {
            return null;
        }
        String resource = null == file ? "" : file;
        while (resource.startsWith("/")) {
            resource = resource.substring(1);
        }
        if (resource.isEmpty()) {
            resource = PAGE_ENTRY;
        }
        if (!isSafeResource(resource)) {
            return null;
        }
        return "/" + dir + "/" + resource;
    }

    private void collectPlugins(String type, List<PluginInfo> result) {
        File dir = getPluginsDir(type);
        if (!dir.isDirectory()) {
            return;
        }
        List<String> exists = new ArrayList<>();
        for (File file : listJarFiles(dir)) {
            PluginMeta meta = upsertMeta(type, file, false);
            if (null == meta) {
                continue;
            }
            PluginInfo info = new PluginInfo();
            info.setId(result.size());
            info.setName(meta.getName());
            info.setShowName(displayName(meta));
            info.setFileName(meta.getFileName());
            info.setType(meta.getType());
            info.setLastModified(file.lastModified());
            info.setSize(file.length());
            info.setHasPage(Boolean.TRUE.equals(meta.getHasPage()));
            info.setHasMobilePage(Boolean.TRUE.equals(meta.getHasMobilePage()));
            info.setDescription(meta.getDescription());
            info.setFeDir(meta.getFeDir());
            info.setMenu(meta.getMenu());
            info.setEnabled(isEnabled(file));
            result.add(info);
            exists.add(file.getName());
        }
        removeStaleMeta(type, exists);
    }

    private void syncPluginMeta(String type) {
        File dir = getPluginsDir(type);
        List<String> exists = new ArrayList<>();
        if (dir.isDirectory()) {
            for (File file : listJarFiles(dir)) {
                if (null != upsertMeta(type, file, false)) {
                    exists.add(file.getName());
                }
            }
        }
        // 手工删除 jar 或整个目录时，库里的记录要同步清掉，否则 fe 下的页面目录会被当成仍在用
        removeStaleMeta(type, exists);
    }

    /**
     * 重新计算全部插件的前端目录并落盘：server 先占名字，agent 同名时加 -agent 后缀
     */
    private void syncAllPages() {
        Set<String> expected = new HashSet<>();
        List<PluginMeta> servers = new ArrayList<>(pluginMetaDao.findByType(SERVER_DIR));
        servers.sort(Comparator.comparing(PluginMeta::getName, Comparator.nullsLast(String::compareToIgnoreCase)));
        for (PluginMeta meta : servers) {
            String dir = null == meta.getName() ? null : meta.getName();
            if (null == dir) {
                continue;
            }
            expected.add(dir);
            syncPage(meta, dir);
        }
        List<PluginMeta> agents = new ArrayList<>(pluginMetaDao.findByType(AGENT_DIR));
        agents.sort(Comparator.comparing(PluginMeta::getName, Comparator.nullsLast(String::compareToIgnoreCase)));
        for (PluginMeta meta : agents) {
            String name = null == meta.getName() ? null : meta.getName();
            if (null == name) {
                continue;
            }
            String dir = expected.contains(name) ? name + AGENT_DIR_SUFFIX : name;
            expected.add(dir);
            syncPage(meta, dir);
        }
        pluginPageInstaller.cleanup(expected);
    }

    /**
     * 把单个插件的 page/ 资源同步到 fe/{dir}
     * @param meta 元数据
     * @param dir 目录名
     */
    private void syncPage(PluginMeta meta, String dir) {
        if (!Boolean.TRUE.equals(meta.getHasPage())) {
            meta.setFeDir(dir);
            meta.setPageEntry(null);
            saveQuietly(meta);
            return;
        }
        File jar = new File(getPluginsDir(meta.getType()), meta.getFileName());
        if (!jar.isFile()) {
            return;
        }
        PluginPageInstaller.Result result =
                pluginPageInstaller.sync(meta.getType(), meta.getFileName(), dir, jar, meta.getPageHash());
        meta.setFeDir(dir);
        // 插件界面是控制台原生页面，jar 内 page/ 只剩图标与多语言，不再有页面入口地址
        meta.setPageEntry(null);
        if (result.isOk()) {
            meta.setPageHash(result.getPageHash());
            if (!result.isSkipped()) {
                meta.setSyncedAt(System.currentTimeMillis());
                meta.setPageFiles(result.getFileCount());
            }
            if (null != meta.getMetaError() && meta.getMetaError().startsWith(PAGE_ERROR_PREFIX)) {
                meta.setMetaError(null);
            }
        } else {
            logger.warn("Install plugin page failed, jar: {}, reason: {}", meta.getFileName(), result.getError());
            meta.setMetaError(PAGE_ERROR_PREFIX + result.getError());
        }
        saveQuietly(meta);
    }

    private String resolveFeDir(String type, String name) {
        String value = null == name ? "" : name;
        if (SERVER_DIR.equals(type)) {
            return value;
        }
        PluginMeta server = pluginMetaDao.findByTypeAndFileName(SERVER_DIR, value + CommonConst.JAR_EXT);
        return null == server ? value : value + AGENT_DIR_SUFFIX;
    }

    private void saveQuietly(PluginMeta meta) {
        try {
            pluginMetaDao.save(meta);
        } catch (Exception e) {
            logger.warn("Save plugin meta failed, jar: " + meta.getFileName(), e);
        }
    }

    /**
     * 磁盘文件变化时刷新元数据快照，未变化直接返回库中记录
     * @param type 类型
     * @param file jar文件
     * @param force 强制重新读取
     * @return 元数据
     */
    private PluginMeta upsertMeta(String type, File file, boolean force) {
        String fileName = file.getName();
        PluginMeta meta = pluginMetaDao.findByTypeAndFileName(type, fileName);
        boolean needRead = force || null == meta
                || !Objects.equals(meta.getJarModified(), file.lastModified())
                || !Objects.equals(meta.getSize(), file.length())
                // 旧版本落库的元数据没有移动端页面标记，补读一次 jar
                || (null != meta && null == meta.getHasMobilePage());
        if (!needRead) {
            return meta;
        }
        PluginMetaReader.PluginMetaData data = PluginMetaReader.read(file);
        if (null == meta) {
            meta = new PluginMeta();
            meta.setType(type);
            meta.setFileName(fileName);
            String name = PluginMetaReader.nameOf(fileName);
            meta.setName(name.length() > MAX_NAME_LENGTH ? name.substring(0, MAX_NAME_LENGTH) : name);
            // 默认显示名与插件名一致，只在创建时设置，后续任何刷新都不能覆盖用户改过的名字
            meta.setShowName(meta.getName());
        }
        meta.setVersion(data.getVersion());
        meta.setAuthor(data.getAuthor());
        meta.setDescription(data.getDescription());
        meta.setHasPage(data.isHasPage());
        meta.setHasMobilePage(data.isHasMobilePage());
        meta.setPageFiles(data.getPageFiles());
        meta.setMenu(data.getMenu());
        meta.setSize(file.length());
        meta.setJarModified(file.lastModified());
        // 页面地址在 front-end 目录落盘后由 syncPage 写入，这里先清空旧值
        meta.setPageEntry(null);
        meta.setMetaError(data.getMetaError());
        try {
            return pluginMetaDao.save(meta);
        } catch (Exception e) {
            logger.warn("Save plugin meta failed, jar: " + fileName, e);
            return meta;
        }
    }

    private void removeStaleMeta(String type, List<String> existsFiles) {
        try {
            if (CollectionUtils.isEmpty(existsFiles)) {
                List<PluginMeta> stale = pluginMetaDao.findByType(type);
                if (!CollectionUtils.isEmpty(stale)) {
                    pluginMetaDao.deleteAll(stale);
                }
                return;
            }
            pluginMetaDao.deleteStale(type, existsFiles);
        } catch (Exception e) {
            logger.warn("Remove stale plugin meta failed, type: " + type, e);
        }
    }

    private void fillLoadState(PluginDetail detail, String type, File file) {
        boolean enabled = isEnabled(file);
        boolean disabledWhenStarted = disabledAtStart.contains(type + ":" + file.getName());
        if (SERVER_DIR.equals(type)) {
            if (!enabled) {
                detail.setLoadState(DISABLED);
                detail.setLoadStateText(disabledWhenStarted ? DISABLED_TEXT : DISABLED_PENDING_TEXT);
                return;
            }
            if (disabledWhenStarted) {
                // 启动时被跳过的插件，启用后需要重启才会被 Spring 扫描
                detail.setLoadState(PENDING_RESTART);
                detail.setLoadStateText(PENDING_ENABLE_TEXT);
                return;
            }
            if (file.lastModified() <= this.serverStartTime) {
                detail.setLoadState(LOADED);
                detail.setLoadStateText(LOADED_TEXT);
            } else {
                detail.setLoadState(PENDING_RESTART);
                detail.setLoadStateText(PENDING_RESTART_TEXT);
            }
            return;
        }
        if (!enabled) {
            detail.setLoadState(DISABLED);
            detail.setLoadStateText(disabledWhenStarted ? AGENT_DISABLED_TEXT : AGENT_DISABLED_PENDING_TEXT);
            return;
        }
        if (disabledWhenStarted) {
            detail.setLoadState(PENDING_RESTART);
            detail.setLoadStateText(AGENT_PENDING_ENABLE_TEXT);
            return;
        }
        detail.setLoadState(UNKNOWN);
        detail.setLoadStateText(UNKNOWN_TEXT);
    }

    /** 禁用标记：plugins/{type}/{jar}.disabled，与 jar 同目录；文件系统即状态，启动期无需读库即可判断 */
    private static File disabledMarker(File jar) {
        return new File(jar.getAbsolutePath() + DISABLED_SUFFIX);
    }

    private boolean isEnabled(File jar) {
        return !disabledMarker(jar).isFile();
    }

    /** 记录启动时就处于禁用状态的插件，详情里据此区分"已禁用"与"禁用/启用待重启生效" */
    private void snapshotDisabledAtStart() {
        disabledAtStart.clear();
        for (String type : new String[]{SERVER_DIR, AGENT_DIR}) {
            File dir = getPluginsDir(type);
            if (!dir.isDirectory()) {
                continue;
            }
            File[] markers = dir.listFiles((d, name) -> name.endsWith(DISABLED_SUFFIX));
            if (null == markers) {
                continue;
            }
            for (File marker : markers) {
                disabledAtStart.add(type + ":" + marker.getName().substring(0, marker.getName().length() - DISABLED_SUFFIX.length()));
            }
        }
    }

    private String displayName(PluginMeta meta) {
        if (null != meta.getShowName() && !meta.getShowName().trim().isEmpty()) {
            return meta.getShowName();
        }
        return null != meta.getName() ? meta.getName() : PluginMetaReader.nameOf(meta.getFileName());
    }

    private String validateType(String type) {
        String value = null == type ? "" : type.trim();
        if (!SERVER_DIR.equals(value) && !AGENT_DIR.equals(value)) {
            throw new JarbootException(ResultCodeConst.INVALID_PARAM, "非法的插件类型: " + type);
        }
        return value;
    }

    private String validateFileName(String fileName) {
        String value = null == fileName ? "" : fileName.trim();
        if (value.isEmpty()) {
            throw new JarbootException(ResultCodeConst.EMPTY_PARAM, "插件文件名不能为空");
        }
        if (!value.endsWith(CommonConst.JAR_EXT)) {
            throw new JarbootException(ResultCodeConst.INVALID_PARAM, "只支持 .jar 插件包");
        }
        try {
            PathGuard.checkFileName(value);
        } catch (IllegalArgumentException e) {
            throw new JarbootException(ResultCodeConst.INVALID_PARAM, "非法的插件文件名: " + fileName);
        }
        return value;
    }

    /**
     * 解析成plugins/{type}下的真实文件，防止路径穿越
     * @param dir 插件目录
     * @param fileName 文件名
     * @return 文件
     */
    private File safeResolve(File dir, String fileName) {
        try {
            return PathGuard.resolveInside(dir.toPath(), fileName).toFile();
        } catch (IllegalArgumentException e) {
            throw new JarbootException(ResultCodeConst.INVALID_PARAM, "非法的插件路径: " + fileName);
        }
    }

    private File resolveExistingPluginFile(String type, String fileName) {
        File file = safeResolve(getPluginsDir(type), fileName);
        if (!file.isFile()) {
            throw new JarbootException(ResultCodeConst.NOT_EXIST, "插件不存在: " + fileName);
        }
        return file;
    }

    /**
     * 页面资源路径只允许 URL 安全的相对路径：不允许 ..、反斜杠、以 / 开头、盘符、% 及任何可能注入响应头的字符
     */
    private boolean isSafeResource(String filename) {
        if (null == filename || filename.trim().isEmpty()) {
            return false;
        }
        if (!SAFE_RESOURCE.matcher(filename).matches()) {
            return false;
        }
        try {
            PathGuard.checkRelativePath(filename);
            return true;
        } catch (IllegalArgumentException e) {
            return false;
        }
    }

    private List<File> listJarFiles(File dir) {
        Collection<File> files = FileUtils.listFiles(dir, new String[]{CommonConst.JAR_FILE_EXT}, false);
        if (CollectionUtils.isEmpty(files)) {
            return new ArrayList<>();
        }
        List<File> result = new ArrayList<>(files);
        result.sort((o1, o2) -> o1.getName().compareToIgnoreCase(o2.getName()));
        return result;
    }

    private File getPluginsDir(String type) {
        return FileUtils.getFile(this.jarbootHome + File.separator + PLUGINS_DIR, type);
    }
}
