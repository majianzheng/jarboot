package io.github.majianzheng.jarboot.api.pojo;

/**
 * 插件详情，插件管理页面详情抽屉使用
 * @author majianzheng
 */
public class PluginDetail {
    private String type;
    private String name;
    private String showName;
    private String fileName;
    private Long size;
    private Long lastModified;
    private String version;
    private String author;
    private String description;
    private Boolean hasPage;
    private String pageEntry;
    /** 前端资源落盘目录名，插件页面地址为 /{feDir}/index.html */
    private String feDir;
    private Integer pageFiles;
    private String loadState;
    private String loadStateText;
    private String metaError;
    /** 菜单注册声明 JSON，见 {@link PluginInfo#getMenu()} */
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

    public String getFileName() {
        return fileName;
    }

    public void setFileName(String fileName) {
        this.fileName = fileName;
    }

    public Long getSize() {
        return size;
    }

    public void setSize(Long size) {
        this.size = size;
    }

    public Long getLastModified() {
        return lastModified;
    }

    public void setLastModified(Long lastModified) {
        this.lastModified = lastModified;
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

    public Boolean getHasPage() {
        return hasPage;
    }

    public void setHasPage(Boolean hasPage) {
        this.hasPage = hasPage;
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

    public String getLoadState() {
        return loadState;
    }

    public void setLoadState(String loadState) {
        this.loadState = loadState;
    }

    public String getLoadStateText() {
        return loadStateText;
    }

    public void setLoadStateText(String loadStateText) {
        this.loadStateText = loadStateText;
    }

    public String getMetaError() {
        return metaError;
    }

    public void setMetaError(String metaError) {
        this.metaError = metaError;
    }
}