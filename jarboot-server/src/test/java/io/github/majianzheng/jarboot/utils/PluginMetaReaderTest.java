package io.github.majianzheng.jarboot.utils;

import io.github.majianzheng.jarboot.common.utils.JsonUtils;
import org.junit.Assert;
import org.junit.Test;

import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.jar.JarEntry;
import java.util.jar.JarOutputStream;

/**
 * 插件菜单注册声明的解析与校验。
 * @author majianzheng
 */
public class PluginMetaReaderTest {

    /** 生成一个只含 META-INF/jarboot-plugin.properties 的临时插件 jar */
    private static File pluginJar(String properties) throws Exception {
        final File jar = File.createTempFile("plugin-menu-", ".jar");
        jar.deleteOnExit();
        // 直接写字节：不要用 try-with-resources 包 Writer，否则会提前关闭 JarOutputStream
        try (JarOutputStream out = new JarOutputStream(new FileOutputStream(jar))) {
            out.putNextEntry(new JarEntry("META-INF/jarboot-plugin.properties"));
            out.write(properties.getBytes(StandardCharsets.UTF_8));
            out.closeEntry();
        }
        return jar;
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> menuOf(String properties) throws Exception {
        final File jar = pluginJar(properties);
        final String menu = PluginMetaReader.read(jar).getMenu();
        Assert.assertNotNull("menu 不应为 null", menu);
        return JsonUtils.readValue(menu, LinkedHashMap.class);
    }

    @Test
    public void parentRegistersAsSubMenu() throws Exception {
        final Map<String, Object> menu = menuOf("name=x\nmenu.parent=TOOLS\nmenu.icon=icon-plugin\n");
        Assert.assertEquals("TOOLS", menu.get("parent"));
        Assert.assertEquals("icon-plugin", menu.get("icon"));
        Assert.assertNull(menu.get("new"));
    }

    @Test
    public void newCreatesTopLevelMenu() throws Exception {
        final Map<String, Object> menu = menuOf("menu.new=MY_PLUGIN\nmenu.title=我的插件\nmenu.order=10\n");
        Assert.assertEquals("MY_PLUGIN", menu.get("new"));
        Assert.assertEquals("我的插件", menu.get("title"));
        Assert.assertEquals(10, menu.get("order"));
        Assert.assertNull(menu.get("parent"));
    }

    @Test
    public void parentWinsOverNewWhenBothDeclared() throws Exception {
        final Map<String, Object> menu = menuOf("menu.parent=TOOLS\nmenu.new=MY_PLUGIN\n");
        Assert.assertEquals("TOOLS", menu.get("parent"));
        Assert.assertNull("两者互斥，同时声明时 parent 优先", menu.get("new"));
    }

    @Test
    public void noDeclarationMeansNotInMenu() throws Exception {
        final File jar = pluginJar("name=x\ndescription=only visible in plugin manager\n");
        Assert.assertNull(PluginMetaReader.read(jar).getMenu());
    }

    @Test
    public void invalidKeysAreRejected() throws Exception {
        // 非法标识符不能进入菜单系统
        Assert.assertNull(PluginMetaReader.read(pluginJar("menu.parent=tools\n")).getMenu());
        Assert.assertNull(PluginMetaReader.read(pluginJar("menu.parent=TO OLS\n")).getMenu());
        Assert.assertNull(PluginMetaReader.read(pluginJar("menu.parent=<script>\n")).getMenu());
        Assert.assertNull(PluginMetaReader.read(pluginJar("menu.new=\n")).getMenu());
        Assert.assertNull(PluginMetaReader.read(pluginJar("menu.new=" + "A".repeat(40) + "\n")).getMenu());
    }

    @Test
    public void badIconAndOrderAreIgnored() throws Exception {
        final Map<String, Object> menu = menuOf("menu.parent=TOOLS\nmenu.icon=bad icon!\nmenu.order=abc\n");
        Assert.assertEquals("TOOLS", menu.get("parent"));
        Assert.assertNull("非法图标名被忽略", menu.get("icon"));
        Assert.assertNull("非法排序值被忽略", menu.get("order"));
    }

    @Test
    public void elementPlusIconNameIsAccepted() throws Exception {
        final Map<String, Object> menu = menuOf("menu.parent=TOOLS\nmenu.icon=HomeFilled\n");
        Assert.assertEquals("HomeFilled", menu.get("icon"));
    }

    @Test
    public void realDevelopHelpPluginDeclaresToolsSubMenu() throws Exception {
        // 仓库内 demo 插件的 jar（由 mvn 构建）；未构建时跳过
        final File jar = new File("../plugins/develop-help-plugin/target/develop-help-plugin.jar");
        if (!jar.exists()) {
            return;
        }
        final String menu = PluginMetaReader.read(jar).getMenu();
        Assert.assertNotNull("develop-help 插件应声明菜单", menu);
        Assert.assertTrue(menu, menu.contains("\"parent\":\"TOOLS\""));
    }

    @Test
    public void tempJarIsReadableAndEmptyPage() throws Exception {
        final File jar = pluginJar("name=x\n");
        final PluginMetaReader.PluginMetaData data = PluginMetaReader.read(jar);
        Assert.assertFalse("jar 内没有 page/ 资源时 hasPage=false", data.isHasPage());
        Assert.assertEquals(0, data.getPageFiles());
        Assert.assertNull(data.getMetaError());
        Files.deleteIfExists(jar.toPath());
    }

    @Test
    public void pageEntryScriptDecidesHasPage() throws Exception {
        // 插件界面随插件 jar 发布：入口是 page/index.js（控制台运行期加载），只有图标/多语言不算有界面
        final File jar = File.createTempFile("plugin-page-", ".jar");
        jar.deleteOnExit();
        try (JarOutputStream out = new JarOutputStream(new FileOutputStream(jar))) {
            out.putNextEntry(new JarEntry("META-INF/jarboot-plugin.properties"));
            out.write("name=x\nmenu.parent=TOOLS\nmenu.keepAlive=true\n".getBytes(StandardCharsets.UTF_8));
            out.closeEntry();
            for (final String entry : new String[] {"page/", "page/icon.svg", "page/i18n/", "page/i18n/zh-CN.json"}) {
                out.putNextEntry(new JarEntry(entry));
                out.write("{}".getBytes(StandardCharsets.UTF_8));
                out.closeEntry();
            }
        }
        final PluginMetaReader.PluginMetaData data = PluginMetaReader.read(jar);
        Assert.assertFalse("没有 page/index.js 时 hasPage=false", data.isHasPage());
        Assert.assertEquals("目录条目不计入文件数", 2, data.getPageFiles());
        Assert.assertTrue(data.getMenu(), data.getMenu().contains("\"keepAlive\":true"));
        Files.deleteIfExists(jar.toPath());

        final File withPage = File.createTempFile("plugin-page-", ".jar");
        withPage.deleteOnExit();
        try (JarOutputStream out = new JarOutputStream(new FileOutputStream(withPage))) {
            out.putNextEntry(new JarEntry("page/index.js"));
            out.write("Jarboot.registerPlugin('x', {})".getBytes(StandardCharsets.UTF_8));
            out.closeEntry();
        }
        Assert.assertTrue("存在 page/index.js 时 hasPage=true", PluginMetaReader.read(withPage).isHasPage());
        Files.deleteIfExists(withPage.toPath());
    }
}
