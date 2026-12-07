package io.github.majianzheng.jarboot.common.utils;

import com.fasterxml.jackson.databind.JsonNode;
import io.github.majianzheng.jarboot.api.event.JarbootEvent;

import java.nio.charset.StandardCharsets;

/**
 * 事件跨进程传输的线格式编解码（JSON 通用协议）。
 * <p>
 * 取代 Java 原生序列化：Java 序列化要求双端类完全一致（serialVersionUID、字段布局），
 * 不同版本间不互通。JSON 由 Jackson 编解码，且 {@link JsonUtils} 配置了
 * {@code FAIL_ON_UNKNOWN_PROPERTIES=false}——新增字段时旧版本自动忽略，实现前后兼容。
 * <p>
 * 线格式：{@code <topic>\r{"type":"<事件类全名>","event":{...}}}
 * <ul>
 *   <li>{@code type} 显式携带事件类型，双端类名或包名调整后仍可按简单名匹配；</li>
 *   <li>双端（server 的 JarbootEventServer 与 client 的 ClientProxy）共用本类，避免格式漂移。</li>
 * </ul>
 * @author majianzheng
 */
public final class EventWireCodec {
    /** topic 与 JSON 负载的分隔符（与 WebSocket 侧既有二进制协议保持一致） */
    public static final byte[] SPLIT = new byte[]{'\r'};

private EventWireCodec() {
    }

    /** 事件负载节点：type + event */
    public static final class Payload {
        private String type;
        private JarbootEvent event;

        public String getType() {
            return type;
        }

        public void setType(String type) {
            this.type = type;
        }

        public JarbootEvent getEvent() {
            return event;
        }

        public void setEvent(JarbootEvent event) {
            this.event = event;
        }
    }

    /**
     * 编码为线格式字节。
     * @param topic 主题
     * @param event 事件
     * @return 线格式字节（topic + \r + JSON）
     */
    public static byte[] encode(String topic, JarbootEvent event) {
        final Payload payload = new Payload();
        payload.setType(event.getClass().getName());
        payload.setEvent(event);
        final byte[] topicBytes = topic.getBytes(StandardCharsets.UTF_8);
        final byte[] jsonBytes = JsonUtils.toJsonBytes(payload);
        final byte[] buf = new byte[topicBytes.length + 1 + jsonBytes.length];
        System.arraycopy(topicBytes, 0, buf, 0, topicBytes.length);
        buf[topicBytes.length] = SPLIT[0];
        System.arraycopy(jsonBytes, 0, buf, topicBytes.length + 1, jsonBytes.length);
        return buf;
    }

    /**
     * 解码线格式字节。
     * <p>Jackson 无法把 JSON 对象直接反序列化为 {@link JarbootEvent} 接口，
     * 因此先取 {@code type} 指定的事件类，再把 {@code event} 节点转成该类型。
     * @param bytes 线格式字节
     * @return 解码结果；格式非法或类型未知时返回 null
     */
    public static Decoded decode(byte[] bytes) {
        if (null == bytes || bytes.length < 2) {
            return null;
        }
        int split = -1;
        for (int i = 0; i < bytes.length; ++i) {
            if (bytes[i] == SPLIT[0]) {
                split = i;
                break;
            }
        }
        if (split <= 0) {
            return null;
        }
        final String topic = new String(bytes, 0, split, StandardCharsets.UTF_8);
        final JsonNode payload = JsonUtils.readAsJsonNode(bytes, split + 1, bytes.length - split - 1);
        if (null == payload) {
            return null;
        }
        final JsonNode typeNode = payload.get("type");
        final JsonNode eventNode = payload.get("event");
        if (null == typeNode || !typeNode.isTextual() || null == eventNode) {
            return null;
        }
        final String typeName = typeNode.asText();
        final Class<?> cls;
        try {
            cls = Class.forName(typeName, false, EventWireCodec.class.getClassLoader());
        } catch (Exception e) {
            return null;
        }
        final Object event = JsonUtils.treeToValue(eventNode, cls);
        if (!(event instanceof JarbootEvent)) {
            // 类型必须实现 JarbootEvent，防止任意类被实例化后注入事件流
            return null;
        }
        return new Decoded(topic, (JarbootEvent) event);
    }

    /** 解码结果 */
    public static final class Decoded {
        private final String topic;
        private final JarbootEvent event;

        Decoded(String topic, JarbootEvent event) {
            this.topic = topic;
            this.event = event;
        }

        public String getTopic() {
            return topic;
        }

        public JarbootEvent getEvent() {
            return event;
        }
    }
}
