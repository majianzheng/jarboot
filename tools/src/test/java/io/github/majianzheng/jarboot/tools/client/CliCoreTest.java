package io.github.majianzheng.jarboot.tools.client;

import io.github.majianzheng.jarboot.common.JarbootException;
import org.junit.Assert;
import org.junit.Test;

/**
 * CLI 核心行为：环境变量解析、异常信息提取。
 * <p>入口 {@link CliMain#run} 的端到端行为由 bin/client-cli 的场景矩阵覆盖，
 * 这里只测不依赖服务端与终端的可判定逻辑。
 * @author majianzheng
 */
public class CliCoreTest {

    @Test
    public void testApplyEnvironmentFillsMissingFields() {
        final JarbootClientCli cli = new JarbootClientCli();
        CliMain.applyEnvironment(cli);
        Assert.assertNotNull(cli.host);
        Assert.assertFalse(cli.host.isEmpty());
        // 显式给出的值不被环境变量覆盖
        cli.host = "10.0.0.9:1234";
        cli.username = "explicit-user";
        cli.token = "explicit-token";
        CliMain.applyEnvironment(cli);
        Assert.assertEquals("10.0.0.9:1234", cli.host);
        Assert.assertEquals("explicit-user", cli.username);
        Assert.assertEquals("explicit-token", cli.token);
    }

    @Test
    public void testRootMessageUnwrapsCauseChain() {
        final RuntimeException root = new IllegalArgumentException("root cause");
        final JarbootException middle = new JarbootException("middle", root);
        final RuntimeException outer = new RuntimeException("outer", middle);
        Assert.assertEquals("root cause", JarbootClientCli.rootMessage(outer));
    }

    @Test
    public void testRootMessageHandlesNullMessage() {
        Assert.assertNotNull(JarbootClientCli.rootMessage(new RuntimeException()));
        Assert.assertNotNull(JarbootClientCli.rootMessage(new RuntimeException((String) null)));
        // 中间层没有 message 时，不应抛空指针
        final RuntimeException chain = new RuntimeException("top", new RuntimeException((String) null));
        Assert.assertNotNull(JarbootClientCli.rootMessage(chain));
    }

    @Test
    public void testRootMessageWithSingleException() {
        final RuntimeException e = new RuntimeException("only message");
        Assert.assertEquals("only message", JarbootClientCli.rootMessage(e));
    }

    @Test
    public void testJsonModeFlagAfterCommand() {
        // 覆盖开关在不同位置的识别（与端到端矩阵互补，纯函数快速回归）
        Assert.assertTrue(CliMain.hasFlag(new String[]{"service", "--json"}, "json"));
        Assert.assertFalse(CliMain.hasFlag(new String[]{"service"}, "json"));
    }
}
