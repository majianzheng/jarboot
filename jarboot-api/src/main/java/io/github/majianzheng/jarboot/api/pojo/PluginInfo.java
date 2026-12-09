package io.github.majianzheng.jarboot.api.pojo;

/**
 * @author majianzheng
 */
public class PluginInfo {
    private Integer id;
    private String name;
    private String showName;
    private String fileName;
    private String type;
    private Long lastModified;
    private Long size;
    private Boolean hasPage;
    private String description;
    /** 前端资源落盘目录名，插件页面地址为 /{feDir}/index.html */
    private String feDir;
    /** 菜单注册声明 JSON：{"parent":"TOOLS"} 为子菜单；{"new":"X","icon","order","title"} 为新主菜单；null 不进菜单 */
    private String menu;

    public String getMenu() {
        return menu;
    }

    public void setMenu(String menu) {
        this.menu = menu;
    }

    public Integer getId() {
        return id;
    }

    public void setId(Integer id) {
        this.id = id;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public String getFileName() {
        return fileName;
    }

    public void setFileName(String fileName) {
        this.fileName = fileName;
    }

    public String getType() {
        return type;
    }

    public void setType(String type) {
        this.type = type;
    }

    public Long getLastModified() {
        return lastModified;
    }

    public void setLastModified(Long lastModified) {
        this.lastModified = lastModified;
    }

    public String getShowName() {
        return showName;
    }

    public void setShowName(String showName) {
        this.showName = showName;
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

    public String getDescription() {
        return description;
    }

    public void setDescription(String description) {
        this.description = description;
    }

    public String getFeDir() {
        return feDir;
    }

    public void setFeDir(String feDir) {
        this.feDir = feDir;
    }

    @Override
    public String toString() {
        return "PluginInfo{" +
                "id=" + id +
                ", name='" + name + '\'' +
                ", showName='" + showName + '\'' +
                ", fileName='" + fileName + '\'' +
                ", type='" + type + '\'' +
                ", lastModified=" + lastModified +
                ", size=" + size +
                ", hasPage=" + hasPage +
                ", description='" + description + '\'' +
                '}';
    }
}
