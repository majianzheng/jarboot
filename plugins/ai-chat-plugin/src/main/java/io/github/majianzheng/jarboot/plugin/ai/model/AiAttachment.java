package io.github.majianzheng.jarboot.plugin.ai.model;

/**
 * 附件元数据（用户上传的图片或文档）。
 *
 * @author majianzheng
 */
public class AiAttachment {
    /** 附件 id */
    private String id = "";
    /** 原始文件名 */
    private String name = "";
    /** MIME 类型 */
    private String mime = "";
    /** 大小（字节） */
    private long size;
    /** 类别：image / document / other */
    private String kind = "other";

    public String getId() {
        return id;
    }

    public void setId(String id) {
        this.id = id;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public String getMime() {
        return mime;
    }

    public void setMime(String mime) {
        this.mime = mime;
    }

    public long getSize() {
        return size;
    }

    public void setSize(long size) {
        this.size = size;
    }

    public String getKind() {
        return kind;
    }

    public void setKind(String kind) {
        this.kind = kind;
    }
}
