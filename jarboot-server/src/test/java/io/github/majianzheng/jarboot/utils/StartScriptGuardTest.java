package io.github.majianzheng.jarboot.utils;

import io.github.majianzheng.jarboot.common.JarbootException;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class StartScriptGuardTest {
    @Test
    void multiLineCommandLineIsJoinedToOneLine() {
        assertEquals("-Xmx1g -Djava.awt.headless=true",
                StartScriptGuard.checkCommandLine("-Xmx1g\n-Djava.awt.headless=true\r\n", "启动命令"));
        assertEquals("", StartScriptGuard.checkCommandLine(null, "启动命令"));
    }

    @Test
    void controlCharactersAreRejected() {
        assertThrows(JarbootException.class, () -> StartScriptGuard.checkScriptValue("a\0b", "环境变量"));
        assertThrows(JarbootException.class, () -> StartScriptGuard.checkScriptValue("export A=1\nrm -rf /", "环境变量"));
        assertThrows(JarbootException.class, () -> StartScriptGuard.checkCommandLine("java -jar a.jar\u001b[31m", "启动命令"));
        assertEquals("A=1\tB=2", StartScriptGuard.checkScriptValue("A=1\tB=2", "环境变量"));
    }
}
