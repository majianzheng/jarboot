package io.github.majianzheng.jarboot.terminal;

import io.github.majianzheng.jarboot.GuardTestEnv;
import io.github.majianzheng.jarboot.common.JarbootException;
import io.github.majianzheng.jarboot.common.pojo.ResultCodeConst;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import javax.websocket.Session;
import java.io.File;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 终端工作目录只能来自请求参数 userDir，且必须是工作空间内的一个普通目录名。
 */
class TerminalProcessWorkDirTest {
    private GuardTestEnv env;
    private TerminalProcess process;

    @BeforeEach
    void setUp() {
        env = GuardTestEnv.create();
        process = new TerminalProcess();
    }

    @AfterEach
    void tearDown() {
        env.close();
    }

    private String workDirectory(String userDir) throws Exception {
        Session session = Mockito.mock(Session.class);
        Map<String, Object> params = new HashMap<>();
        if (userDir != null) {
            Mockito.when(session.getRequestParameterMap())
                    .thenReturn(Collections.singletonMap("userDir", Collections.singletonList(userDir)));
        } else {
            Mockito.when(session.getRequestParameterMap()).thenReturn(new HashMap<>());
        }
        Method m = TerminalProcess.class.getDeclaredMethod("getWorkDirectory", Session.class);
        m.setAccessible(true);
        try {
            return (String) m.invoke(process, session);
        } catch (InvocationTargetException e) {
            throw (Exception) e.getCause();
        }
    }

    @Test
    void workDirectoryDefaultsToWorkspaceAndFollowsValidUserDir() throws Exception {
        String ws = env.workspace.getAbsolutePath();
        assertEquals(ws, workDirectory(null));
        assertEquals(ws, workDirectory(""));
        assertTrue(new File(env.workspace, "ops").mkdirs());
        assertEquals(new File(env.workspace, "ops").getAbsolutePath(), workDirectory("ops"));
        assertEquals(new File(env.workspace, "ops").getAbsolutePath(), workDirectory(" ops "));
        assertEquals(ws, workDirectory("missing")); // 目录不存在 → 回退到工作空间
        assertEquals(ws, workDirectory("not-a-dir")); // 也不会创建目录
        assertTrue(!new File(env.workspace, "not-a-dir").exists());
    }

    @Test
    void workDirectoryRejectsEscapingUserDir() throws Exception {
        for (String bad : new String[]{"..", "../x", "a/b", "a\\b", ".", "   ", "C:\\evil", "/etc", "a\u0000b"}) {
            JarbootException e = assertThrows(JarbootException.class, () -> workDirectory(bad), bad);
            assertEquals(ResultCodeConst.INVALID_PARAM, e.getErrorCode(), bad);
            assertTrue(e.getMessage().startsWith("非法的工作目录"), e.getMessage());
        }
    }
}
