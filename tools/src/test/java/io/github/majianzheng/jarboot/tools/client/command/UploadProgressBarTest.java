package io.github.majianzheng.jarboot.tools.client.command;

import org.junit.Assert;
import org.junit.Test;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;

/**
 * 手搓上传进度条：不启动刷新线程，直接测渲染输出与进度边界。
 * @author majianzheng
 */
public class UploadProgressBarTest {

    private static String text(ByteArrayOutputStream sink) {
        return new String(sink.toByteArray(), StandardCharsets.UTF_8);
    }

    @Test
    public void testRenderContainsNamePercentageAndSizes() {
        final ByteArrayOutputStream sink = new ByteArrayOutputStream();
        final UploadProgressBar bar = new UploadProgressBar("demo.jar", 200, new PrintStream(sink, true, StandardCharsets.UTF_8));
        bar.stepTo(100);
        // render() 是私有方法，通过 close() 触发一次；close 不启动线程
        bar.close();
        final String out = text(sink);
        Assert.assertTrue(out, out.contains("demo.jar"));
        Assert.assertTrue(out, out.contains("50%"));
        Assert.assertTrue(out, out.contains("100B/200B"));
        Assert.assertTrue(out, out.endsWith("\n"));
        Assert.assertTrue(out, out.contains("["));
        Assert.assertTrue(out, out.contains("]"));
    }

    @Test
    public void testStepToClampsToRange() {
        final ByteArrayOutputStream sink = new ByteArrayOutputStream();
        final UploadProgressBar bar = new UploadProgressBar("x", 100, new PrintStream(sink, true, StandardCharsets.UTF_8));
        bar.stepTo(-5);       // 负数 → 0
        bar.close();
        final String first = text(sink);
        Assert.assertTrue(first, first.contains("  0%"));
        Assert.assertTrue(first, first.contains("0B/100B"));

        final ByteArrayOutputStream sink2 = new ByteArrayOutputStream();
        final UploadProgressBar bar2 = new UploadProgressBar("x", 100, new PrintStream(sink2, true, StandardCharsets.UTF_8));
        bar2.stepTo(1000);    // 超总量 → 100%
        bar2.close();
        Assert.assertTrue(text(sink2), text(sink2).contains("100%"));
    }

    @Test
    public void testZeroTotalRendersComplete() {
        final ByteArrayOutputStream sink = new ByteArrayOutputStream();
        final UploadProgressBar bar = new UploadProgressBar("empty", 0, new PrintStream(sink, true, StandardCharsets.UTF_8));
        bar.close();
        Assert.assertTrue(text(sink), text(sink).contains("100%"));
        Assert.assertTrue(text(sink), text(sink).contains("0B/0B"));
    }

    @Test
    public void testCloseIsIdempotent() {
        final ByteArrayOutputStream sink = new ByteArrayOutputStream();
        final UploadProgressBar bar = new UploadProgressBar("x", 10, new PrintStream(sink, true, StandardCharsets.UTF_8));
        bar.close();
        final int afterFirst = sink.size();
        bar.close();
        Assert.assertEquals("close must not render twice", afterFirst, sink.size());
    }

    @Test
    public void testLongNameIsTrimmed() {
        final ByteArrayOutputStream sink = new ByteArrayOutputStream();
        final String longName = "a-very-long-file-name-that-should-be-truncated.jar";
        final UploadProgressBar bar = new UploadProgressBar(longName, 1, new PrintStream(sink, true, StandardCharsets.UTF_8));
        bar.close();
        final String out = text(sink);
        Assert.assertFalse(out, out.contains(longName));
        Assert.assertTrue(out, out.contains("…"));
        // 输出以 \r 开头 + 19 字符 + 省略号，'[' 出现在 21~22 附近
        final int bracket = out.indexOf('[');
        Assert.assertTrue("bracket at " + bracket, bracket >= 19 && bracket <= 23);
    }
}
