package io.github.majianzheng.jarboot.utils;

import io.github.majianzheng.jarboot.GuardTestEnv;
import io.github.majianzheng.jarboot.common.JarbootException;
import io.github.majianzheng.jarboot.common.utils.AesUtils;
import org.apache.commons.io.FileUtils;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 服务加密环境变量文件（.boot.env）的读取守卫：服务目录必须在安装目录内，解密失败的行被跳过。
 */
class SecurityEnvUtilsTest {
    private GuardTestEnv env;

    @BeforeEach
    void setUp() {
        env = GuardTestEnv.create();
    }

    @AfterEach
    void tearDown() {
        env.close();
    }

    @Test
    void getEnvRejectsServiceDirectoriesOutsideInstallDir() {
        for (String bad : new String[]{"..", "../x", "a/../..", "a/b/../../..", "   ",
                new File(env.home, "..").getAbsolutePath() + "/elsewhere"}) {
            JarbootException e = assertThrows(JarbootException.class, () -> SecurityEnvUtils.getEnv(bad), bad);
            assertTrue(e.getMessage().startsWith("非法的服务目录"), e.getMessage());
        }
    }

    @Test
    void getEnvReturnsEmptyWhenNothingConfigured() throws Exception {
        assertTrue(SecurityEnvUtils.getEnv(null).isEmpty());
        File svc = env.service("admin", "demo");
        assertTrue(SecurityEnvUtils.getEnv("admin").isEmpty());
        assertTrue(SecurityEnvUtils.getEnv("admin/demo").isEmpty());
        assertTrue(SecurityEnvUtils.getEnv(svc.getAbsolutePath()).isEmpty()); // 绝对路径（服务目录本身）也允许
        assertTrue(SecurityEnvUtils.getEnv(svc.getAbsolutePath() + File.separator).isEmpty());
    }

    @Test
    void getEnvReturnsOnlyDecryptableKeyValueLines() throws Exception {
        File svc = env.service("admin", "demo");
        String a = AesUtils.encrypt("JAVA_OPTS=-Xmx1g");
        String b = AesUtils.encrypt("TOKEN=中文 值");
        String noEq = AesUtils.encrypt("JUST_A_VALUE");
        List<String> lines = Arrays.asList("  " + a + "  ", "", "   ", noEq, "not-encrypted-at-all", b);
        Files.write(new File(svc, ".boot.env").toPath(), lines, StandardCharsets.UTF_8);
        // 第 6 行无法解密：整个读取在异常处终止，返回异常前已收集的部分结果
        List<String> envs = SecurityEnvUtils.getEnv("admin/demo");
        assertEquals(Arrays.asList(a.trim()), envs);
        // 去掉坏行后全部解析
        Files.write(new File(svc, ".boot.env").toPath(), Arrays.asList(a, noEq, b), StandardCharsets.UTF_8);
        envs = SecurityEnvUtils.getEnv("admin/demo");
        assertEquals(2, envs.size());
        assertEquals(AesUtils.decrypt(envs.get(0)), "JAVA_OPTS=-Xmx1g");
        assertEquals(AesUtils.decrypt(envs.get(1)), "TOKEN=中文 值");
        assertTrue(FileUtils.readFileToString(new File(svc, ".boot.env"), StandardCharsets.UTF_8).contains(a), "file untouched");
    }
}
