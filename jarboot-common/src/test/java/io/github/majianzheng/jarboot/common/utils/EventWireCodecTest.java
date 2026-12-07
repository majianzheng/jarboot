package io.github.majianzheng.jarboot.common.utils;

import com.fasterxml.jackson.annotation.JsonIgnore;
import io.github.majianzheng.jarboot.api.event.ClusterEvent;
import io.github.majianzheng.jarboot.api.event.JarbootEvent;
import io.github.majianzheng.jarboot.api.event.TaskLifecycleEvent;
import io.github.majianzheng.jarboot.api.pojo.ServiceSetting;
import org.junit.Assert;
import org.junit.Test;

import java.nio.charset.StandardCharsets;

/**
 * 事件 JSON 线格式编解码：跨进程事件传输协议回归。
 * 取代 Java 原生序列化后，必须保证：字段往返一致、未知字段容忍（跨版本兼容）、
 * ClusterEvent.flag（防集群循环广播标志）不丢失。
 * @author majianzheng
 */
public class EventWireCodecTest {

    private static TaskLifecycleEvent sampleEvent() {
        final ServiceSetting setting = new ServiceSetting("demo");
        setting.setGroup("g1");
        setting.setUserDir("default");
        return new TaskLifecycleEvent(setting, io.github.majianzheng.jarboot.api.constant.TaskLifecycle.AFTER_STARTED);
    }

    @Test
    public void encodeDecodeRoundTrip() {
        final String topic = TaskLifecycleEvent.class.getName() + "/demo/AFTER_STARTED";
        final TaskLifecycleEvent event = sampleEvent();
        final byte[] wire = EventWireCodec.encode(topic, event);

        final EventWireCodec.Decoded decoded = EventWireCodec.decode(wire);
        Assert.assertNotNull(decoded);
        Assert.assertEquals(topic, decoded.getTopic());
        Assert.assertTrue(decoded.getEvent() instanceof TaskLifecycleEvent);
        final TaskLifecycleEvent back = (TaskLifecycleEvent) decoded.getEvent();
        Assert.assertEquals("demo", back.getSetting().getName());
        Assert.assertEquals("g1", back.getSetting().getGroup());
        Assert.assertEquals(event.getStatus(), back.getStatus());
        Assert.assertEquals(event.getLifecycle(), back.getLifecycle());
    }

    @Test
    public void decodeIgnoresUnknownFieldsAcrossVersions() {
        final String topic = "t";
        // 模拟新版本服务端多发了 extra 字段，旧客户端必须能容忍并继续解析
        final String json = "{\"type\":\"" + TaskLifecycleEvent.class.getName()
                + "\",\"extraFutureField\":42,\"event\":{\"status\":\"RUNNING\",\"futureField\":\"x\"}}";
        final byte[] wire = (topic + "\r" + json).getBytes(StandardCharsets.UTF_8);
        final EventWireCodec.Decoded decoded = EventWireCodec.decode(wire);
        Assert.assertNotNull("未知字段必须被忽略而不是解析失败", decoded);
        Assert.assertEquals("RUNNING", ((TaskLifecycleEvent) decoded.getEvent()).getStatus());
    }

    @Test
    public void clusterEventFlagSurvivesRoundTrip() {
        final ClusterEvent event = sampleEvent();
        // 集群转发前标记：flag=false 防止集群间循环广播
        event.marked();
        Assert.assertFalse(event.canNotify());
        final byte[] wire = EventWireCodec.encode("topic", event);
        final EventWireCodec.Decoded decoded = EventWireCodec.decode(wire);
        Assert.assertNotNull(decoded);
        final ClusterEvent back = (ClusterEvent) decoded.getEvent();
        Assert.assertFalse("flag 丢失会导致集群循环广播", back.canNotify());

        // 未标记时保持 true
        final EventWireCodec.Decoded fresh = EventWireCodec.decode(EventWireCodec.encode("topic", sampleEvent()));
        Assert.assertTrue(((ClusterEvent) fresh.getEvent()).canNotify());
    }

    @Test
    public void decodeRejectsMalformedFrames() {
        Assert.assertNull(EventWireCodec.decode(null));
        Assert.assertNull(EventWireCodec.decode(new byte[0]));
        Assert.assertNull(EventWireCodec.decode("abc".getBytes(StandardCharsets.UTF_8)));
        Assert.assertNull(EventWireCodec.decode("\r{\"type\":\"x\"}".getBytes(StandardCharsets.UTF_8)));
        // 非法 JSON
        Assert.assertNull(EventWireCodec.decode("topic\r{not-json".getBytes(StandardCharsets.UTF_8)));
        // 缺 type
        Assert.assertNull(EventWireCodec.decode("topic\r{\"event\":{}}".getBytes(StandardCharsets.UTF_8)));
        // 未知类型：Jackson 无法实例化为 JarbootEvent
        Assert.assertNull(EventWireCodec.decode(
                "topic\r{\"type\":\"com.not.exists.Missing\",\"event\":{}}".getBytes(StandardCharsets.UTF_8)));
    }

    @Test
    public void wireFormatIsTextAndCompact() {
        // 线格式必须是 topic + \r + JSON 文本，可被非 Java 端（如网关、抓包工具）直接阅读
        final byte[] wire = EventWireCodec.encode("tp", sampleEvent());
        final String text = new String(wire, StandardCharsets.UTF_8);
        Assert.assertTrue(text.startsWith("tp\r"));
        Assert.assertTrue(text.contains("\"type\""));
        Assert.assertTrue(text.contains("\"event\""));
        Assert.assertTrue("JSON 负载不应包含 Java 序列化的魔数",
                -1 == text.indexOf("java.io"));
    }

    /** ClusterEvent 子类，验证多态事件可正常往返 */
    public static final class MyEvent extends ClusterEvent implements JarbootEvent {
        private String tag;

        public String getTag() {
            return tag;
        }

        public void setTag(String tag) {
            this.tag = tag;
        }
    }

    @Test
    public void polymorphicEventRoundTrip() {
        final MyEvent event = new MyEvent();
        event.setTag("hello");
        final EventWireCodec.Decoded decoded =
                EventWireCodec.decode(EventWireCodec.encode("poly", event));
        Assert.assertNotNull(decoded);
        Assert.assertEquals(MyEvent.class, decoded.getEvent().getClass());
        Assert.assertEquals("hello", ((MyEvent) decoded.getEvent()).getTag());
    }
}
