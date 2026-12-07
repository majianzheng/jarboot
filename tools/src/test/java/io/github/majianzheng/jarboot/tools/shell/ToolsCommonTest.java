package io.github.majianzheng.jarboot.tools.shell;

import io.github.majianzheng.jarboot.api.constant.CommonConst;
import io.github.majianzheng.jarboot.tools.common.Utils;
import io.github.majianzheng.jarboot.tools.daemon.ServerDaemon;
import org.junit.After;
import org.junit.Assert;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.io.FileWriter;
import java.lang.reflect.Method;
import java.util.List;

/**
 * shell/daemon 辅助逻辑：URL 解析、端口提取、启动命令构造。
 * 私有工具方法通过反射验证，避免为测试改动生产代码可见性。
 * @author majianzheng
 */
public class ToolsCommonTest {
    @Rule
    public final TemporaryFolder temp = new TemporaryFolder();

    private final String oldHome = System.getProperty(CommonConst.JARBOOT_HOME);

    @After
    public void restoreHome() {
        if (null == oldHome) {
            System.clearProperty(CommonConst.JARBOOT_HOME);
        } else {
            System.setProperty(CommonConst.JARBOOT_HOME, oldHome);
        }
    }

    /** 在临时 home 的 .cache 目录写入 server 信息文件 */
    private void writeServerInfo(String content) throws Exception {
        final File cache = temp.newFolder(".cache");
        try (FileWriter w = new FileWriter(new File(cache, "jarboot_server.inf"), false)) {
            w.write(content);
        }
        System.setProperty(CommonConst.JARBOOT_HOME, temp.getRoot().getAbsolutePath());
    }

    @SuppressWarnings("unchecked")
    private static <T> T call(Class<?> cls, String method, Class<?> paramType, Object arg) throws Exception {
        final Method m = cls.getDeclaredMethod(method, paramType);
        m.setAccessible(true);
        return (T) m.invoke(null, arg);
    }

    @Test
    public void testCheckStatusExtractHost() throws Exception {
        Assert.assertEquals("127.0.0.1:9899", call(CheckStatus.class, "extractHost", String.class, "http://127.0.0.1:9899"));
        Assert.assertEquals("server:9899", call(CheckStatus.class, "extractHost", String.class, "https://server:9899"));
        Assert.assertEquals("server:9899", call(CheckStatus.class, "extractHost", String.class, "server:9899"));
    }

    @Test
    public void testServerDaemonExtractPort() throws Exception {
        Assert.assertEquals(9899, (int) call(ServerDaemon.class, "extractPort", String.class, "http://127.0.0.1:9899"));
        Assert.assertEquals(8080, (int) call(ServerDaemon.class, "extractPort", String.class, "https://server:8080"));
        // 无端口时回退默认
        Assert.assertEquals(CommonConst.DEFAULT_PORT,
                (int) call(ServerDaemon.class, "extractPort", String.class, "http://server"));
        Assert.assertEquals(CommonConst.DEFAULT_PORT,
                (int) call(ServerDaemon.class, "extractPort", String.class, ""));
    }

    @Test
    public void testServerDaemonExtractPortIPv6() throws Exception {
        // IPv6 回环地址：端口在最后一个 ]: 之后
        final int port = call(ServerDaemon.class, "extractPort", String.class, "http://[::1]:9899");
        Assert.assertEquals("IPv6 address must resolve to the port after ]", 9899, port);
    }

    @Test
    public void testBuildServerCommand() throws Exception {
        final List<String> cmd = call(ServerDaemon.class, "buildServerCommand", String.class, "D:\\jarboot");
        Assert.assertFalse(cmd.isEmpty());
        Assert.assertTrue(cmd.contains("-jar"));
        Assert.assertTrue(cmd.contains("jarboot.jarboot"));
        Assert.assertTrue(cmd.contains("-Djdk.attach.allowAttachSelf=true"));
        Assert.assertTrue(cmd.stream().anyMatch(s -> s.contains("jarboot-server.jar")));
        Assert.assertTrue(cmd.stream().anyMatch(s -> s.startsWith("-Dloader.path=")));
        Assert.assertTrue(cmd.contains("-Dfile.encoding=UTF-8"));
    }

    @Test
    public void testResolveServerHostFallsBackToLocalDefault() {
        System.setProperty(CommonConst.JARBOOT_HOME, temp.getRoot().getAbsolutePath());
        Assert.assertNull(Utils.getServerInfoHost());
        Assert.assertEquals("http://127.0.0.1:9899", Utils.resolveServerHost());
    }

    @Test
    public void testResolveServerHostReadsAndNormalizesHost() throws Exception {
        writeServerInfo("host=10.0.0.1:8080\n");
        Assert.assertEquals("10.0.0.1:8080", Utils.getServerInfoHost());
        Assert.assertEquals("http://10.0.0.1:8080", Utils.resolveServerHost());
    }

    @Test
    public void testResolveServerHostKeepsExplicitScheme() throws Exception {
        writeServerInfo("host=https://server:8443\n");
        Assert.assertEquals("https://server:8443", Utils.resolveServerHost());
    }

    @Test
    public void testResolveServerHostIgnoresEmptyHost() throws Exception {
        writeServerInfo("host=\n");
        Assert.assertNull(Utils.getServerInfoHost());
        Assert.assertEquals("http://127.0.0.1:9899", Utils.resolveServerHost());
    }
}
