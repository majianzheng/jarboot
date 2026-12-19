package io.github.majianzheng.jarboot.entity;

import javax.persistence.Column;
import javax.persistence.Entity;
import javax.persistence.Table;
import javax.persistence.UniqueConstraint;

/**
 * 插件元数据表，文件系统决定插件在不在，这里只存展示属性和元数据快照
 * @author majianzheng
 */
@Table(name = PluginMeta.TABLE_NAME, uniqueConstraints = {@UniqueConstraint(columnNames = {"type", "fileName"})})
@Entity
public class PluginMeta extends AbstractBaseEntity {
    public static final String TABLE_NAME = "jarboot_plugin_meta";

    @Column(length = 16, nullable = false)
    private String type;

    @Column(length = 255, nullable = false)
    private String fileName;

    @Column(length = 255)
    private String name;

    @Column(length = 64)
    private String showName;

    @Column(length = 64)
    private String version;

    @Column(length = 128)
    private String author;

    @Column(length = 1024)
    private String description;

    private Long size;

    private Boolean hasPage;

    /** jar 内是否带 page/mobile/index.js（移动端控制台插件页面入口） */
    private Boolean hasMobilePage;

    @Column(length = 512)
    private String pageEntry;

    /** 前端资源落盘目录名，位于 ${JARBOOT_HOME}/fe 下 */
    @Column(length = 128)
    private String feDir;

    /** page 资源内容指纹，未变化时不重新解包 */
    @Column(length = 64)
    private String pageHash;

    /** 上次解包完成时间 */
    private Long syncedAt;

    private Integer pageFiles;

    private Long jarModified;

    @Column(length = 512)
    private String metaError;

    /**
     * 菜单注册声明（来自插件 jar 的 META-INF/jarboot-plugin.properties），JSON：
     * {"parent":"TOOLS"} 注册为某主菜单的子菜单；
     * {"new":"MY_MENU","icon":"icon-x","order":10} 新建主菜单；
     * 为空表示不进菜单，仅在插件管理页可见。
     */
    @Column(length = 512)
    private String menu;

    public String getMenu() {
        return menu;
    }

    public void setMenu(String menu) {
        this.menu = menu;
    }

    public String getType() {
        return type;
    }

    public void setType(String type) {
        this.type = type;
    }

    public String getFileName() {
        return fileName;
    }

    public void setFileName(String fileName) {
        this.fileName = fileName;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public String getShowName() {
        return showName;
    }

    public void setShowName(String showName) {
        this.showName = showName;
    }

    public String getVersion() {
        return version;
    }

    public void setVersion(String version) {
        this.version = version;
    }

    public String getAuthor() {
        return author;
    }

    public void setAuthor(String author) {
        this.author = author;
    }

    public String getDescription() {
        return description;
    }

    public void setDescription(String description) {
        this.description = description;
    }

    public Long getSize() {
        return size;
    }

    public void setSize(Long size) {
        this.size = size;
    }

    public Boolean getHasPage() {
        return hasPage;
    }

    public void setHasPage(Boolean hasPage) {
        this.hasPage = hasPage;
    }

    public Boolean getHasMobilePage() {
        return hasMobilePage;
    }

    public void setHasMobilePage(Boolean hasMobilePage) {
        this.hasMobilePage = hasMobilePage;
    }

    public String getPageEntry() {
        return pageEntry;
    }

    public void setPageEntry(String pageEntry) {
        this.pageEntry = pageEntry;
    }

    public Integer getPageFiles() {
        return pageFiles;
    }

    public void setPageFiles(Integer pageFiles) {
        this.pageFiles = pageFiles;
    }

    public String getFeDir() {
        return feDir;
    }

    public void setFeDir(String feDir) {
        this.feDir = feDir;
    }

    public String getPageHash() {
        return pageHash;
    }

    public void setPageHash(String pageHash) {
        this.pageHash = pageHash;
    }

    public Long getSyncedAt() {
        return syncedAt;
    }

    public void setSyncedAt(Long syncedAt) {
        this.syncedAt = syncedAt;
    }

    public Long getJarModified() {
        return jarModified;
    }

    public void setJarModified(Long jarModified) {
        this.jarModified = jarModified;
    }

    public String getMetaError() {
        return metaError;
    }

    public void setMetaError(String metaError) {
        this.metaError = metaError;
    }
}
