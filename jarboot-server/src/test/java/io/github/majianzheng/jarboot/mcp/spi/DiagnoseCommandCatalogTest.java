package io.github.majianzheng.jarboot.mcp.spi;

import com.fasterxml.jackson.databind.JsonNode;
import io.github.majianzheng.jarboot.api.mcp.McpJson;
import io.github.majianzheng.jarboot.api.mcp.McpTool;
import org.junit.Assert;
import org.junit.Test;

import java.util.List;

/**
 * 诊断命令目录（list_commands / command_help 数据源）单元测试。
 * 直接扫描真实 jarboot-core.jar（由 mvn 构建产出），若不存在则验证降级行为。
 * @author majianzheng
 */
public class DiagnoseCommandCatalogTest {

    /** 从 target 找已构建的 core jar（mvn -pl jarboot-server -am 会先构建 core） */
    private static String findCoreJar() {
        // 测试运行目录为 jarboot-server，core jar 在 ../jarboot-core/target
        java.io.File f = new java.io.File("../jarboot-core/target/jarboot-core.jar");
        return f.exists() ? f.getParentFile().getParentFile().getPath() : null;
    }

    @Test
    public void catalogContainsCoreCommandsWhenJarExists() throws Exception {
        final String home = findCoreJar();
        if (null == home) {
            // 未构建 core jar 时跳过（-DskipTests 场景或 CI 顺序问题）
            return;
        }
        // 临时设置 JARBOOT_HOME 指向仓库根（其下有 components/jarboot-core.jar 的替身目录结构）
        final String old = System.getProperty("JARBOOT_HOME");
        final java.io.File fakeHome = java.nio.file.Files.createTempDirectory("mcp-catalog").toFile();
        final java.io.File comps = new java.io.File(fakeHome, "components");
        comps.mkdirs();
        java.nio.file.Files.copy(
                new java.io.File("../jarboot-core/target/jarboot-core.jar").toPath(),
                new java.io.File(comps, "jarboot-core.jar").toPath());
        System.setProperty("JARBOOT_HOME", fakeHome.getAbsolutePath());
        try {
            final DiagnoseCommandCatalog catalog = new DiagnoseCommandCatalog();
            final JsonNode root = McpJson.parse(catalog.catalogJson());
            Assert.assertNotNull(root);
            final JsonNode commands = root.get("commands");
            Assert.assertTrue("目录不应为空", commands.size() >= 10);

            final List<String> names = new java.util.ArrayList<>();
            commands.forEach(n -> names.add(n.get("name").asText()));
            // 与 CommandBuilder 中注册的对外命令核对
            for (String expected : new String[]{"bytes", "classloader", "dashboard", "dump",
                    "heapdump", "jad", "jvm", "ognl", "sc", "sm", "stack", "stdout",
                    "sysenv", "sysprop", "thread", "trace", "tt", "watch"}) {
                Assert.assertTrue("缺少命令: " + expected, names.contains(expected));
            }
            // 内部命令不应出现
            Assert.assertFalse(names.contains("heartbeat"));
            Assert.assertFalse(names.contains("window"));

            // 每个命令都有 summary 与 usage
            for (JsonNode cmd : commands) {
                Assert.assertFalse(cmd.get("name").asText() + " 缺 summary",
                        cmd.get("summary").asText().isEmpty());
                Assert.assertTrue(cmd.get("name").asText() + " 缺 usage",
                        cmd.get("usage").asText().startsWith(cmd.get("name").asText()));
            }

            // 单命令详情：thread 的选项应含 -n
            final JsonNode thread = McpJson.parse(catalog.commandJson("thread"));
            Assert.assertNotNull(thread);
            boolean hasTopN = false;
            for (JsonNode opt : thread.get("options")) {
                if ("-n".equals(opt.path("short").asText())) {
                    hasTopN = true;
                    Assert.assertFalse(opt.path("description").asText().isEmpty());
                }
            }
            Assert.assertTrue("thread 应有 -n 选项", hasTopN);

            // 未知名返回提示
            Assert.assertTrue(catalog.commandJson("no-such-cmd") == null);
            Assert.assertTrue(catalog.describe("no-such-cmd").contains("list_commands"));
        } finally {
            if (null == old) {
                System.clearProperty("JARBOOT_HOME");
            } else {
                System.setProperty("JARBOOT_HOME", old);
            }
            java.nio.file.Files.walk(fakeHome.toPath())
                    .sorted(java.util.Comparator.reverseOrder())
                    .forEach(p -> { try { java.nio.file.Files.delete(p); } catch (Exception ignored) { } });
        }
    }

    @Test
    public void emptyCatalogWhenJarMissing() {
        final String old = System.getProperty("JARBOOT_HOME");
        System.setProperty("JARBOOT_HOME", java.util.UUID.randomUUID().toString());
        try {
            final DiagnoseCommandCatalog catalog = new DiagnoseCommandCatalog();
            final JsonNode root = McpJson.parse(catalog.catalogJson());
            Assert.assertNotNull(root);
            Assert.assertEquals(0, root.get("count").asInt());
        } finally {
            if (null == old) {
                System.clearProperty("JARBOOT_HOME");
            } else {
                System.setProperty("JARBOOT_HOME", old);
            }
        }
    }

    @Test
    public void toolsIncludeCommandCatalog() {
        final McpToolProviderImpl tools = new McpToolProviderImpl();
        final List<McpTool> list = tools.buildTools();
        // 11 个服务/进程/诊断工具 + 2 个服务器监控工具
        Assert.assertEquals(13, list.size());
        Assert.assertTrue(list.stream().anyMatch(t -> "list_commands".equals(t.getName())));
        Assert.assertTrue(list.stream().anyMatch(t -> "command_help".equals(t.getName())));
        // execute_command 的 schema 保持 service_id/command 必填
        final McpTool exec = list.stream().filter(t -> "execute_command".equals(t.getName())).findFirst().orElseThrow(AssertionError::new);
        final JsonNode required = exec.getInputSchema().get("required");
        Assert.assertEquals(2, required.size());
        // 工具名不能重复，否则 AI 客户端按名调用时会有歧义
        Assert.assertEquals(list.size(), list.stream().map(McpTool::getName).distinct().count());
    }

    @Test
    public void serviceArrayParamsDeclareItemTypes() {
        // start/stop/restart 的 services 是数组：必须声明元素类型，严格的模型接口会校验
        for (String name : new String[]{"start_service", "stop_service", "restart_service"}) {
            final McpTool tool = new McpToolProviderImpl().buildTools().stream()
                    .filter(t -> name.equals(t.getName())).findFirst().orElseThrow(AssertionError::new);
            final JsonNode services = tool.getInputSchema().get("properties").get("services");
            Assert.assertEquals(name + " 的 services 应为数组", "array", services.get("type").asText());
            Assert.assertEquals(name + " 的 services 应声明字符串元素", "string", services.get("items").get("type").asText());
        }
    }

    @Test
    public void monitorToolsHaveOptionalParamsOnly() {
        final List<McpTool> list = new McpToolProviderImpl().buildTools();
        final McpTool status = list.stream().filter(t -> "get_server_status".equals(t.getName())).findFirst().orElseThrow(AssertionError::new);
        Assert.assertTrue("get_server_status 无必填参数", status.getInputSchema().get("required").isEmpty());
        final McpTool history = list.stream().filter(t -> "get_monitor_history".equals(t.getName())).findFirst().orElseThrow(AssertionError::new);
        final JsonNode props = history.getInputSchema().get("properties");
        Assert.assertTrue("get_monitor_history 应声明 start/end/limit", props.has("start") && props.has("end") && props.has("limit"));
        Assert.assertTrue("get_monitor_history 无必填参数", history.getInputSchema().get("required").isEmpty());
    }

    @Test
    public void startSingleServiceToolDeclaresUserDirAndGroup() throws Exception {
        final McpToolProviderImpl tools = new McpToolProviderImpl();
        final List<McpTool> list = tools.buildTools();
        final McpTool start = list.stream().filter(t -> "start_single_service".equals(t.getName())).findFirst().orElseThrow(AssertionError::new);
        // 修复：MCP 工具独立构造 ServiceSetting 会缺少 userDir/sid 导致 NPE，
        // 故在工具 schema 中补充 userDir/group 声明，入参可显式指定用户目录
        final JsonNode props = start.getInputSchema().get("properties");
        Assert.assertTrue("start_single_service 应声明 userDir", props.has("userDir"));
        Assert.assertTrue("start_single_service 应声明 group", props.has("group"));
        // name 仍为必填
        Assert.assertEquals(1, start.getInputSchema().get("required").size());
        Assert.assertEquals("name", start.getInputSchema().get("required").get(0).asText());
    }

    @Test
    public void commandHelpRequiresName() throws Exception {
        // command_help 声明 name 为必填；缺省时不应返回整个目录，而应报参数错误。
        final McpToolProviderImpl tools = new McpToolProviderImpl();
        final McpTool help = tools.buildTools().stream()
                .filter(t -> "command_help".equals(t.getName())).findFirst().orElseThrow(AssertionError::new);
        Assert.assertEquals("name", help.getInputSchema().get("required").get(0).asText());
        try {
            help.invoke(McpJson.emptyObject());
            Assert.fail("缺少 name 时 command_help 应抛出 IllegalArgumentException");
        } catch (IllegalArgumentException e) {
            Assert.assertTrue(e.getMessage().contains("name is required"));
        }
    }
}
