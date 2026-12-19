package io.github.majianzheng.jarboot.controller;

import io.github.majianzheng.jarboot.GuardTestEnv;
import io.github.majianzheng.jarboot.common.JarbootException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.File;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 偏好设置图片只能是安装目录 data/preferences 下的一个文件名。
 */
class PreferencesControllerFileNameTest {
    private GuardTestEnv env;
    private PreferencesController controller;

    @BeforeEach
    void setUp() {
        env = GuardTestEnv.create();
        controller = new PreferencesController();
    }

    @AfterEach
    void tearDown() {
        env.close();
    }

    private File imageFile(String file) throws Exception {
        Method m = PreferencesController.class.getDeclaredMethod("getImageFile", String.class);
        m.setAccessible(true);
        try {
            return (File) m.invoke(controller, file);
        } catch (InvocationTargetException e) {
            throw (Exception) e.getCause();
        }
    }

    @Test
    void imageFileResolvesToDataPreferencesDirectory() throws Exception {
        File dir = new File(env.home, "data/preferences");
        assertEquals(new File(dir, "logo.png").getAbsolutePath(), imageFile("logo.png").getAbsolutePath());
        assertEquals(new File(dir, "logo.png").getAbsolutePath(), imageFile("  logo.png  ").getAbsolutePath());
        assertEquals(new File(dir, "我的 图片 1.png").getAbsolutePath(), imageFile("我的 图片 1.png").getAbsolutePath());
        assertEquals(new File(dir, "..png").getAbsolutePath(), imageFile("..png").getAbsolutePath());
        assertEquals(new File(dir, "a.b.c").getAbsolutePath(), imageFile("a.b.c").getAbsolutePath());
    }

    @Test
    void imageFileRejectsAnythingButAPlainFileName() {
        for (String bad : new String[]{"../logo.png", "..", "a/logo.png", "a\\logo.png", "/etc/passwd", "C:\\evil.png",
                "\\\\server\\share\\x.png", "", "  ", null, "a\u0000.png"}) {
            JarbootException e = assertThrows(JarbootException.class, () -> imageFile(bad), String.valueOf(bad));
            assertTrue(e.getMessage().startsWith("非法的文件名"), e.getMessage());
        }
    }
}
