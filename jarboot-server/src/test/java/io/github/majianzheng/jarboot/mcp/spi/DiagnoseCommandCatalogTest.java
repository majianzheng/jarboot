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
        Assert.assertEquals(11, list.size());
        Assert.assertTrue(list.stream().anyMatch(t -> "list_commands".equals(t.getName())));
        Assert.assertTrue(list.stream().anyMatch(t -> "command_help".equals(t.getName())));
        // execute_command 的 schema 保持 service_id/command 必填
        final McpTool exec = list.stream().filter(t -> "execute_command".equals(t.getName())).findFirst().orElseThrow(AssertionError::new);
        final JsonNode required = exec.getInputSchema().get("required");
        Assert.assertEquals(2, required.size());
    }
}
