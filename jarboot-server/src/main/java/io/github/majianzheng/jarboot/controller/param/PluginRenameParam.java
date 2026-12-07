package io.github.majianzheng.jarboot.controller.param;

/**
 * 修改插件显示名称的请求参数
 * @author majianzheng
 */
public class PluginRenameParam {
    private String type;
    private String filename;
    private String showName;

    public String getType() {
        return type;
    }

    public void setType(String type) {
        this.type = type;
    }

    public String getFilename() {
        return filename;
    }

    public void setFilename(String filename) {
        this.filename = filename;
    }

    public String getShowName() {
        return showName;
    }

    public void setShowName(String showName) {
        this.showName = showName;
    }

    @Override
    public String toString() {
        return "PluginRenameParam{" +
                "type='" + type + '\'' +
                ", filename='" + filename + '\'' +
                ", showName='" + showName + '\'' +
                '}';
    }
}