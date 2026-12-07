package io.github.majianzheng.jarboot.tools.client;

import io.github.majianzheng.jarboot.tools.client.command.AbstractClientCommand;
import io.github.majianzheng.jarboot.tools.client.command.DeployCommand;
import io.github.majianzheng.jarboot.tools.client.command.ListCommand;
import io.github.majianzheng.jarboot.tools.client.command.ServiceCommand;
import org.junit.Assert;
import org.junit.Test;

import java.lang.reflect.Field;

/**
 * 命令构建器：命令解析、选项/参数校验、运行时依赖注入。
 * @author majianzheng
 */
public class ClientCommandBuilderTest {

    /** 构造一个最小可用的 CLI 上下文（无需登录） */
    private JarbootClientCli cli(boolean interactive) {
        final JarbootClientCli cli = new JarbootClientCli();
        cli.setHost("127.0.0.1:9899");
        cli.setJson(false);
        if (!interactive) {
            cli.setAction("list"); // 有 command 参数 → 非交互
        }
        cli.resolveMode();
        return cli;
    }

    /** 读取命令上的字段（protected，且命令与本测试不同包） */
    private Object field(AbstractClientCommand cmd, String name) {
        try {
            final Field f = AbstractClientCommand.class.getDeclaredField(name);
            f.setAccessible(true);
            return f.get(cmd);
        } catch (Exception e) {
            throw new AssertionError(e);
        }
    }

    @Test
    public void testBuildKnownCommand() {
        final AbstractClientCommand cmd = ClientCommandBuilder.build("list", cli(true));
        Assert.assertTrue(cmd instanceof ListCommand);
        Assert.assertEquals("list", cmd.getName());
        Assert.assertEquals(Boolean.FALSE, field(cmd, "json"));
    }

    @Test
    public void testBuildWithJsonFlagStripsItFromArgs() {
        final JarbootClientCli cli = cli(true);
        cli.setJson(true);
        // deploy 的 -s 为必填；--json 必须在解析前剔除，否则会被当作未知选项
        final AbstractClientCommand cmd = ClientCommandBuilder.build("deploy -s demo ./demo.jar --json", cli);
        Assert.assertTrue(cmd instanceof DeployCommand);
        Assert.assertEquals(Boolean.TRUE, field(cmd, "json"));
    }

    @Test
    public void testBuildCommandLevelJsonFlag() {
        final AbstractClientCommand cmd = ClientCommandBuilder.build("deploy -s demo ./demo.jar --json", cli(true));
        Assert.assertEquals(Boolean.TRUE, field(cmd, "json"));
    }

    @Test
    public void testBuildUnknownCommandNonInteractiveThrows() {
        try {
            ClientCommandBuilder.build("no-such-command", cli(false));
            Assert.fail("expected UsageException");
        } catch (ClientCommandBuilder.UsageException e) {
            Assert.assertEquals("no-such-command", e.getCommand());
            Assert.assertTrue(e.getMessage().contains("no-such-command"));
        }
    }

    @Test
    public void testBuildUnknownCommandInteractiveReturnsNull() {
        // 交互模式下未注册命令交给内嵌 shell
        Assert.assertNull(ClientCommandBuilder.build("ls -la", cli(true)));
    }

    @Test
    public void testBuildMissingRequiredOptionThrows() {
        try {
            ClientCommandBuilder.build("deploy ./demo.jar", cli(false));
            Assert.fail("expected UsageException for missing -s");
        } catch (ClientCommandBuilder.UsageException e) {
            Assert.assertEquals("deploy", e.getCommand());
        }
    }

    @Test
    public void testInvalidActionChoiceThrows() {
        try {
            ClientCommandBuilder.build("service frobnicate demo", cli(false));
            Assert.fail("expected UsageException for invalid action");
        } catch (ClientCommandBuilder.UsageException e) {
            Assert.assertEquals("service", e.getCommand());
            Assert.assertTrue(e.getMessage().contains("start"));
            Assert.assertTrue(e.getMessage().contains("frobnicate"));
        }
    }

    @Test
    public void testValidServiceActionsParse() {
        for (String action : new String[]{"start", "stop", "restart", "status"}) {
            final AbstractClientCommand cmd = ClientCommandBuilder.build("service " + action + " demo", cli(false));
            Assert.assertTrue(cmd instanceof ServiceCommand);
        }
    }

    @Test
    public void testCommandLevelHelpReturnsNull() {
        // --help 命令已在 build 内输出文本，返回 null 表示无需执行业务
        Assert.assertNull(ClientCommandBuilder.build("service --help", cli(true)));
    }

    @Test
    public void testWireInjectsRuntimeDependencies() {
        final JarbootClientCli cli = cli(false);
        final AbstractClientCommand cmd = ClientCommandBuilder.build("list", cli);
        ClientCommandBuilder.wire(cmd, cli);
        Assert.assertSame(cli.session, field(cmd, "session"));
        Assert.assertEquals("127.0.0.1:9899", field(cmd, "loginHost"));
        Assert.assertEquals(Boolean.FALSE, field(cmd, "clusterMode"));
    }

    @Test
    public void testHasFlagAndRemoveFlagOnCommandArgs() {
        Assert.assertTrue(ClientCommandBuilder.hasFlag("-s demo --json", "json"));
        Assert.assertFalse(ClientCommandBuilder.hasFlag("-s demo", "json"));
        final String left = ClientCommandBuilder.removeFlag("-s demo --json ./demo.jar", "json");
        Assert.assertEquals("-s demo ./demo.jar", left);
    }

    @Test
    public void testGetAllCommandDescriptionIsSorted() {
        final java.util.Map<String, String> all = ClientCommandBuilder.getAllCommandDescription();
        Assert.assertFalse(all.isEmpty());
        Assert.assertTrue(all.containsKey("service"));
        Assert.assertTrue(all.containsKey("deploy"));
        final java.util.List<String> names = new java.util.ArrayList<>(all.keySet());
        final java.util.List<String> sorted = new java.util.ArrayList<>(names);
        java.util.Collections.sort(sorted);
        Assert.assertEquals(sorted, names);
    }
}
