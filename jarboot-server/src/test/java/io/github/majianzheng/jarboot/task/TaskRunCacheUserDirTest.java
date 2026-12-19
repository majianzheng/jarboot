package io.github.majianzheng.jarboot.task;

import io.github.majianzheng.jarboot.GuardTestEnv;
import io.github.majianzheng.jarboot.common.JarbootException;
import io.github.majianzheng.jarboot.common.pojo.ResultCodeConst;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.File;
import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 用户目录（userDir）只能是一个普通目录名，不能越出工作空间。
 */
class TaskRunCacheUserDirTest {
    private GuardTestEnv env;
    private TaskRunCache cache;

    @BeforeEach
    void setUp() {
        env = GuardTestEnv.create();
        cache = new TaskRunCache();
    }

    @AfterEach
    void tearDown() {
        env.close();
    }

    @Test
    void getServiceDirsCreatesAndListsSortedServiceDirectories() throws Exception {
        File[] dirs = cache.getServiceDirs("demo"); // 不存在的用户目录会被创建，空目录返回空
        assertTrue(dirs == null || dirs.length == 0);
        assertTrue(new File(env.workspace, "demo").isDirectory());
        assertTrue(new File(env.workspace, "demo/zeta").mkdirs());
        assertTrue(new File(env.workspace, "demo/alpha").mkdirs());
        assertTrue(new File(env.workspace, "demo/.hidden").mkdirs());
        assertTrue(new File(env.workspace, "demo/plain.txt").createNewFile());
        assertArrayEquals(new String[]{"alpha", "zeta"}, Arrays.stream(cache.getServiceDirs("demo")).map(File::getName).toArray(String[]::new));
        assertEquals(Arrays.asList("alpha", "zeta"), cache.getServiceNameList(" demo "));
        assertTrue(cache.getServiceNameList("中文用户").isEmpty());
    }

    @Test
    void getServiceDirsRejectsEscapingUserDir() {
        for (String bad : new String[]{"..", "../x", "a/b", "a\\b", ".", "", "  ", null, "C:\\evil", "/etc"}) {
            JarbootException e = assertThrows(JarbootException.class, () -> cache.getServiceDirs(bad), String.valueOf(bad));
            assertEquals(ResultCodeConst.INVALID_PARAM, e.getErrorCode(), String.valueOf(bad));
            assertTrue(e.getMessage().startsWith("非法的用户目录"), e.getMessage());
        }
        assertThrows(JarbootException.class, () -> cache.getServiceNameList("../jarboot"));
    }
}
