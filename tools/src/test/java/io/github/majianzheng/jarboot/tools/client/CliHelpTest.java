package io.github.majianzheng.jarboot.tools.client;

import io.github.majianzheng.jarboot.tools.client.help.CommandMeta;
import io.github.majianzheng.jarboot.tools.client.help.HelpJson;
import io.github.majianzheng.jarboot.tools.client.help.HelpText;
import org.junit.Assert;
import org.junit.Test;

import java.util.List;

/**
 * 面向 AI 的帮助系统与参数预处理：开关识别、帮助主题识别、元数据生成、JSON 有效性。
 * @author majianzheng
 */
public class CliHelpTest {

    // ---------- 开关识别与剔除 ----------

    @Test
    public void testHasFlagAnyPositionAndCaseInsensitive() {
        Assert.assertTrue(CliMain.hasFlag(new String[]{"--json"}, "json"));
        Assert.assertTrue(CliMain.hasFlag(new String[]{"-json"}, "json"));
        Assert.assertTrue(CliMain.hasFlag(new String[]{"--JSON", "list"}, "json"));
        Assert.assertTrue(CliMain.hasFlag(new String[]{"list", "--json"}, "json"));
        // 不是开关的不能误判：普通参数、值、带该前缀的其它选项
        Assert.assertFalse(CliMain.hasFlag(new String[]{"list"}, "json"));
        Assert.assertFalse(CliMain.hasFlag(new String[]{"-h", "json"}, "json"));
        Assert.assertFalse(CliMain.hasFlag(new String[]{"--json-pretty"}, "json"));
        Assert.assertFalse(CliMain.hasFlag(new String[0], "json"));
        Assert.assertFalse(CliMain.hasFlag(null, "json"));
    }

    @Test
    public void testJsonFlagInsideCommandString() {
        // 命令整体作为一个参数传入时，内部 --json 应被识别（hasFlag 只按参数前缀，无法命中）
        Assert.assertTrue(CliMain.jsonFlagInsideCommand(new String[]{"service status --json"}));
        Assert.assertTrue(CliMain.jsonFlagInsideCommand(new String[]{"list --json"}));
        // --json 作为独立参数时由 hasFlag 命中，jsonFlagInsideCommand 不应误认命令字符串
        Assert.assertFalse(CliMain.jsonFlagInsideCommand(new String[]{"service", "--json"}));
        Assert.assertFalse(CliMain.jsonFlagInsideCommand(new String[]{"service"}));
        Assert.assertFalse(CliMain.jsonFlagInsideCommand(null));
    }

    @Test
    public void testRemoveFlagKeepsEverythingElseInOrder() {
        final String[] kept = CliMain.removeFlag(new String[]{"--json", "-h", "10.0.0.1:9899", "list"}, "json");
        Assert.assertArrayEquals(new String[]{"-h", "10.0.0.1:9899", "list"}, kept);
        // 未出现时返回原数组本身
        final String[] original = {"list"};
        Assert.assertSame(original, CliMain.removeFlag(original, "json"));
        // 多处出现全部剔除；大小写不敏感
        Assert.assertArrayEquals(new String[]{"list"},
                CliMain.removeFlag(new String[]{"--json", "list", "-JSON"}, "json"));
        // 不误伤形似选项
        Assert.assertArrayEquals(new String[]{"--json-pretty"},
                CliMain.removeFlag(new String[]{"--json-pretty"}, "json"));
    }

    // ---------- 帮助主题识别 ----------

    @Test
    public void testHelpTopicAfterOrBeforeHelpFlag() {
        Assert.assertEquals("service", CliMain.helpTopic(new String[]{"--help", "service"}));
        Assert.assertEquals("service", CliMain.helpTopic(new String[]{"service", "--help"}));
        Assert.assertEquals("list", CliMain.helpTopic(new String[]{"-help", "list"}));
    }

    @Test
    public void testHelpTopicNoneForBareHelp() {
        Assert.assertNull(CliMain.helpTopic(new String[]{"--help"}));
        Assert.assertNull(CliMain.helpTopic(new String[]{"-help"}));
        Assert.assertNull(CliMain.helpTopic(null));
        Assert.assertNull(CliMain.helpTopic(new String[0]));
    }

    @Test
    public void testHelpTopicIgnoresOptionValuesAndUnknownNames() {
        // -h 的值不是命令名，不能被当成主题
        Assert.assertNull(CliMain.helpTopic(new String[]{"--help", "-h", "10.0.0.1:9899"}));
        Assert.assertNull(CliMain.helpTopic(new String[]{"-h", "10.0.0.1:9899", "--help"}));
        // 未注册的名字不作为主题（显示总览，而不是报"未知的命令"）
        Assert.assertNull(CliMain.helpTopic(new String[]{"--help", "not-a-command"}));
    }

    // ---------- 命令元数据 ----------

    @Test
    public void testRegistryCoversAllCommandsSorted() {
        final List<CommandMeta> all = ClientCommandRegistry.all();
        final List<String> names = all.stream().map(CommandMeta::getName).sorted().toList();
        Assert.assertEquals(List.of("deploy", "help", "info", "list", "service"), names);
        for (CommandMeta meta : all) {
            Assert.assertFalse("summary 为空：" + meta.getName(), meta.getSummary().isEmpty());
        }
        Assert.assertNull(ClientCommandRegistry.find("no-such-command"));
        Assert.assertNull(ClientCommandRegistry.find(null));
        // 大小写不敏感
        Assert.assertNotNull(ClientCommandRegistry.find("SERVICE"));
    }

    @Test
    public void testServiceActionExposesChoices() {
        final CommandMeta meta = ClientCommandRegistry.find("service");
        final CommandMeta.Param action = meta.getArguments().get(0);
        Assert.assertEquals("action", action.getName());
        Assert.assertEquals(List.of("start", "stop", "restart", "status"), action.getChoices());
        Assert.assertTrue(action.isRequired());
        // name 参数可选，排在其后
        final CommandMeta.Param name = meta.getArguments().get(1);
        Assert.assertEquals("name", name.getName());
        Assert.assertFalse(name.isRequired());
        Assert.assertEquals("service [options] <action> [name]", meta.usage());
    }

    @Test
    public void testDeployServiceIsRequiredAndExamplesPresent() {
        final CommandMeta meta = ClientCommandRegistry.find("deploy");
        final CommandMeta.Param service = meta.getOptions().stream()
                .filter(p -> "service".equals(p.getName())).findFirst().orElseThrow(AssertionError::new);
        Assert.assertTrue(service.isRequired());
        Assert.assertFalse(meta.getExamples().isEmpty());
    }

    @Test
    public void testEveryCommandHasExamples() {
        for (CommandMeta meta : ClientCommandRegistry.all()) {
            Assert.assertFalse("缺少 @CliExamples：" + meta.getName(), meta.getExamples().isEmpty());
        }
    }

    // ---------- 输出 ----------

    @Test
    public void testJsonHelpIsValidAndSelfDescribing() throws Exception {
        final com.fasterxml.jackson.databind.JsonNode root =
                new com.fasterxml.jackson.databind.ObjectMapper().readTree(HelpJson.renderOverview(ClientCommandRegistry.all()));
        Assert.assertEquals(HelpJson.SCHEMA_VERSION, root.get("schemaVersion").asText());
        Assert.assertEquals("jarboot-client-cli", root.get("tool").asText());
        Assert.assertEquals(5, root.get("commands").size());
        // 全局连接/认证选项齐全
        final List<String> globalShorts = new java.util.ArrayList<>();
        root.get("invocation").get("globalOptions").forEach(n -> globalShorts.add(n.get("short").asText()));
        Assert.assertEquals(List.of("-h", "-p", "-token", "-u"), globalShorts.stream().sorted().toList());
        // 退出码四类齐全
        Assert.assertEquals(4, root.get("exitCodes").size());
        for (String code : new String[]{"0", "1", "2", "3"}) {
            Assert.assertTrue(root.get("exitCodes").has(code));
        }
        // 环境变量说明存在
        Assert.assertTrue(root.get("invocation").get("environmentVariables").size() >= 4);
    }

    @Test
    public void testJsonSingleCommandIsValid() throws Exception {
        final com.fasterxml.jackson.databind.JsonNode root = new com.fasterxml.jackson.databind.ObjectMapper()
                .readTree(HelpJson.renderCommand(ClientCommandRegistry.find("service")));
        Assert.assertEquals("service", root.get("command").get("name").asText());
        Assert.assertEquals("string", root.get("command").get("arguments").get(0).get("type").asText());
        Assert.assertEquals(4, root.get("command").get("arguments").get(0).get("enum").size());
        Assert.assertTrue(root.get("commonOptions").size() >= 2);
    }

    @Test
    public void testJsonFailuresAreValidAndCarryExitCode() throws Exception {
        final com.fasterxml.jackson.databind.ObjectMapper mapper = new com.fasterxml.jackson.databind.ObjectMapper();
        final com.fasterxml.jackson.databind.JsonNode usage = mapper.readTree(HelpJson.usageError("未知的命令：foo", "foo"));
        Assert.assertFalse(usage.get("ok").asBoolean());
        Assert.assertEquals("usage", usage.get("kind").asText());
        Assert.assertEquals(CommandMeta.EXIT_USAGE, usage.get("exitCode").asInt());
        Assert.assertEquals("foo", usage.get("command").asText());

        final com.fasterxml.jackson.databind.JsonNode auth = mapper.readTree(HelpJson.authFailure("登录失败"));
        Assert.assertEquals("auth", auth.get("kind").asText());
        Assert.assertEquals(CommandMeta.EXIT_AUTH, auth.get("exitCode").asInt());

        final com.fasterxml.jackson.databind.JsonNode exec =
                mapper.readTree(HelpJson.commandFailure("service", "超时"));
        Assert.assertEquals("execution", exec.get("kind").asText());
        Assert.assertEquals(CommandMeta.EXIT_FAILURE, exec.get("exitCode").asInt());
    }

    @Test
    public void testTextHelpContainsEveryCommandAndExitCodes() {
        final String overview = HelpText.renderOverview(ClientCommandRegistry.all());
        for (CommandMeta meta : ClientCommandRegistry.all()) {
            Assert.assertTrue(overview.contains(meta.getName()));
        }
        for (String code : new String[]{"0", "1", "2", "3"}) {
            Assert.assertTrue(overview.contains(code));
        }
        Assert.assertTrue(overview.contains("--json"));
        // 单命令帮助包含用法行与示例
        final String one = HelpText.renderCommand(ClientCommandRegistry.find("service"));
        Assert.assertTrue(one.contains("service [options] <action> [name]"));
        Assert.assertFalse(one.contains("null"));
    }

    @Test
    public void testTextHelpHasNoPlaceholderOrNullLeak() {
        for (CommandMeta meta : ClientCommandRegistry.all()) {
            final String text = HelpText.renderCommand(meta);
            Assert.assertFalse(meta.getName() + " 泄漏了 null：" + text, text.contains("null"));
        }
    }
}
