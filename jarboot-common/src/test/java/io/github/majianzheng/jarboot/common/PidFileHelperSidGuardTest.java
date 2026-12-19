package io.github.majianzheng.jarboot.common;

import org.junit.AfterClass;
import org.junit.Assert;
import org.junit.Before;
import org.junit.Test;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.List;

/**
 * PidFileHelper.getPidFile：合法 sid 的 pid 文件始终落在 ${JARBOOT_HOME}/.cache/pid 内，非法 sid 一律忽略。
 */
public class PidFileHelperSidGuardTest {
    private static final String HOME = createHome();
    private static String originHome;

    private static String createHome() {
        try {
            return Files.createTempDirectory("jarboot-pid-test").toString();
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    @Before
    public void setUp() {
        originHome = System.getProperty("JARBOOT_HOME");
        System.setProperty("JARBOOT_HOME", HOME);
    }

    @AfterClass
    public static void tearDown() {
        if (null == originHome) {
            System.clearProperty("JARBOOT_HOME");
        } else {
            System.setProperty("JARBOOT_HOME", originHome);
        }
    }

    @Test
    public void legalSidRoundTripsInsidePidDir() {
        String sid = "service-0a1b2c3d_9f-Z";
        PidFileHelper.writePidFile(sid);
        File pidDir = CacheDirHelper.getPidDir();
        File pidFile = new File(pidDir, sid + ".pid");
        Assert.assertTrue(pidFile.isFile());
        Assert.assertEquals(PidFileHelper.PID, PidFileHelper.getServerPidString(sid));
        Assert.assertTrue(PidFileHelper.getAllSid().contains(sid));
        PidFileHelper.deletePidFile(sid);
        Assert.assertFalse(pidFile.exists());
        Assert.assertEquals("", PidFileHelper.getServerPidString(sid));
        // 64 位是上限
        String max = repeat('a', 64);
        PidFileHelper.writePidFile(max);
        Assert.assertTrue(new File(pidDir, max + ".pid").isFile());
        PidFileHelper.deletePidFile(max);
    }

    @Test
    public void illegalSidsNeverTouchFileSystem() {
        File home = new File(HOME);
        File cache = new File(home, ".cache");
        String[] illegal = {"../evil", "..", "a/b", "a\\b", "C:\\evil", "./x", "a b", "a;b", "中文", repeat('a', 65), "", null};
        for (String sid : illegal) {
            PidFileHelper.writePidFile(sid);
            PidFileHelper.deletePidFile(sid);
            Assert.assertEquals("", PidFileHelper.getServerPidString(sid));
        }
        // 只会创建 .cache/pid 目录本身，不会在其上级或外部产生任何文件
        String[] cacheChildren = cache.list();
        if (null != cacheChildren) {
            // 若本用例最先运行，连 .cache 都不会被创建
            for (String name : cacheChildren) {
                Assert.assertEquals("pid", name);
            }
        }
        List<String> sids = PidFileHelper.getAllSid();
        Assert.assertTrue(sids.isEmpty());
        Assert.assertFalse(new File(home, "evil.pid").exists());
        Assert.assertFalse(new File(home.getParentFile(), "evil.pid").exists());
    }

    @Test
    public void pidFileThatIsADirectoryIsClearedAndIgnored() throws Exception {
        File dir = new File(CacheDirHelper.getPidDir(), "service-dir.pid");
        Assert.assertTrue(dir.mkdirs());
        Assert.assertEquals("", PidFileHelper.getServerPidString("service-dir"));
        Assert.assertFalse(dir.exists());
        // 非法内容（非数字）原样返回，由调用方判断
        File f = new File(CacheDirHelper.getPidDir(), "service-bad.pid");
        Files.write(f.toPath(), "not-a-number".getBytes(StandardCharsets.UTF_8));
        Assert.assertEquals("not-a-number", PidFileHelper.getServerPidString("service-bad"));
        Assert.assertTrue(f.delete());
    }

    private static String repeat(char c, int n) {
        char[] chars = new char[n];
        java.util.Arrays.fill(chars, c);
        return new String(chars);
    }
}
