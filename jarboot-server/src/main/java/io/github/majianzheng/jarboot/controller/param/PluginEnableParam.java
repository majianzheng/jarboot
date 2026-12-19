package io.github.majianzheng.jarboot.controller.param;

/**
 * 启用/禁用插件的请求参数
 * @author majianzheng
 */
public class PluginEnableParam {
    private String type;
    private String filename;
    private Boolean enabled;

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

    public Boolean getEnabled() {
        return enabled;
    }

    public void setEnabled(Boolean enabled) {
        this.enabled = enabled;
    }

    @Override
    public String toString() {
        return "PluginEnableParam{" +
                "type='" + type + '\'' +
                ", filename='" + filename + '\'' +
                ", enabled=" + enabled +
                '}';
    }
}
