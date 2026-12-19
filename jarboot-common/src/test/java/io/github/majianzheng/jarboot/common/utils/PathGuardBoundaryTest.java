package io.github.majianzheng.jarboot.common.utils;

import org.junit.Assert;
import org.junit.Assume;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * PathGuard 边界用例：规范化、unicode/空格、Windows 盘符/UNC、符号链接与 junction 逃逸、字面在目录内时的真实路径复核。
 */
public class PathGuardBoundaryTest {

    @Rule
    public TemporaryFolder tmp = new TemporaryFolder();

    private static void assertRejected(Callable c, String input) {
        try {
            c.run();
            Assert.fail("should reject: " + input);
        } catch (IllegalArgumentException expected) {
            // ok
        }
    }

    private interface Callable {
        void run();
    }

    @Test
    public void resolveInsideNormalizesDotSegmentsAndTrailingSlash() {
        Path root = tmp.getRoot().toPath();
        Path expected = root.toAbsolutePath().normalize().resolve("a").resolve("b");
        // \ 在所有平台都按分隔符处理（前端可能来自 Windows 浏览器，服务端跑在 Linux）
        for (String form : new String[]{"a/b", "a/./b", "./a/b", "a/b/", "a//b", "a\\b", " a/b "}) {
            Assert.assertEquals(form, expected, PathGuard.resolveInside(root, form));
        }
        // 目录内的绝对路径（含 . 段）也允许，结果规范化
        Path abs = expected.getParent().resolve("..").resolve("a").resolve("b").toAbsolutePath();
        Assert.assertEquals(expected, PathGuard.resolveInside(root, abs.toString()));
        // String 重载与 Path 重载一致
        Assert.assertEquals(expected, PathGuard.resolveInside(root.toString(), "a/b"));
        // 根目录本身也算“目录内”
        Assert.assertEquals(root.toAbsolutePath().normalize(), PathGuard.resolveInside(root, "."));
    }

    @Test
    public void resolveInsideAcceptsUnicodeAndSpaces() throws Exception {
        Path root = tmp.getRoot().toPath();
        Path dir = PathGuard.resolveInside(root, "服务 目录/配置 文件.yaml");
        Assert.assertTrue(Files.createDirectories(dir.getParent()) != null);
        Files.write(dir, "中文".getBytes(StandardCharsets.UTF_8));
        Path again = PathGuard.resolveInside(root.toString(), "服务 目录/配置 文件.yaml");
        Assert.assertEquals(dir, again);
        Assert.assertTrue(PathGuard.isInside(root, again));
        Assert.assertEquals("中文 文件.jar", PathGuard.checkFileName(" 中文 文件.jar "));
        Assert.assertEquals("a.b.c", PathGuard.checkFileName(" a.b.c "));
    }

    @Test
    public void resolveInsideRejectsSiblingSharingPrefixAndInvalidChars() throws Exception {
        Path root = tmp.newFolder("inside").toPath();
        Path sibling = tmp.newFolder("inside-evil").toPath();
        Files.write(sibling.resolve("secret.txt"), "s".getBytes(StandardCharsets.UTF_8));
        // startsWith 必须按路径段比较，而不是字符串前缀
        assertRejected(() -> PathGuard.resolveInside(root, "../inside-evil/secret.txt"), "../inside-evil/secret.txt");
        assertRejected(() -> PathGuard.resolveInside(root, sibling.resolve("secret.txt").toAbsolutePath().toString()), "sibling abs");
        assertRejected(() -> PathGuard.resolveInside(root, "a/b/../../../x"), "a/b/../../../x");
        // NUL 等非法路径字符
        assertRejected(() -> PathGuard.resolveInside(root, "a\u0000b"), "a\u0000b");
        assertRejected(() -> PathGuard.resolveInside(root, "   "), "blank");
    }

    @Test
    public void resolveInsideRejectsDriveAndUncOnWindows() {
        Assume.assumeTrue(OSUtils.isWindows());
        Path root = tmp.getRoot().toPath();
        String drive = root.toString().substring(0, 2);
        for (String bad : new String[]{"C:\\Windows\\win.ini", "C:/Windows/win.ini", "\\\\server\\share\\f.txt", "//server/share/f.txt", drive}) {
            assertRejected(() -> PathGuard.resolveInside(root, bad), bad);
        }
    }

    @Test
    public void resolveInsideRejectsBackslashEscapeOnEveryPlatform() {
        // 若把 \ 当普通字符，Linux 上 "..\x" 会被当成目录内的一个文件名而绕过越界检查
        Path root = tmp.getRoot().toPath();
        for (String bad : new String[]{"sub\\..\\..\\x", "..\\x", "a\\..\\..\\b", "\\..\\x"}) {
            assertRejected(() -> PathGuard.resolveInside(root, bad), bad);
        }
    }

    @Test
    public void resolveInsideRejectsLinkEscapeEvenWhenLexicallyInside() throws Exception {
        Path root = tmp.newFolder("root").toPath();
        Path outside = tmp.newFolder("outside").toPath();
        Files.write(outside.resolve("secret.txt"), "s".getBytes(StandardCharsets.UTF_8));
        Path link = root.resolve("link");
        createDirectoryLink(link, outside);
        // 字面上 root/link/secret.txt 位于 root 内，真实路径却指向 outside
        Assert.assertTrue("precondition: lexical path startsWith root", root.resolve("link").resolve("secret.txt").startsWith(root));
        assertRejected(() -> PathGuard.resolveInside(root, "link/secret.txt"), "link/secret.txt");
        assertRejected(() -> PathGuard.resolveInside(root, "link"), "link");
        Assert.assertFalse(PathGuard.isInside(root, root.resolve("link").resolve("secret.txt")));
        // 链接目标在 root 内则放行
        Path innerTarget = root.resolve("realTarget");
        Files.createDirectories(root.resolve("real"));
        Files.createDirectories(innerTarget.resolve("sub"));
        createDirectoryLink(root.resolve("real").resolve("innerLink"), innerTarget);
        Assert.assertEquals(root.resolve("real").resolve("innerLink").resolve("sub"),
                PathGuard.resolveInside(root, "real/innerLink/sub"));
    }

    @Test
    public void isInsideFallsBackToLexicalWhenRealPathUnavailable() {
        Path missing = tmp.getRoot().toPath().resolve("not-created-yet");
        // 基础目录尚不存在（如服务目录未创建）时，字面在目录内即放行；字面在外则拒绝
        Assert.assertTrue(PathGuard.isInside(missing, missing.resolve("a/b.txt")));
        Assert.assertFalse(PathGuard.isInside(missing, missing.getParent().resolve("other")));
        Assert.assertEquals(missing.resolve("a").toAbsolutePath().normalize(), PathGuard.resolveInside(missing, "a"));
    }

    @Test
    public void checkFileNameRejectsWindowsReservedCharsOnlyOnWindows() {
        for (String bad : new String[]{"a:b", "a?b", "a*b", "a<b", "a|b", "a\"b", "a>b"}) {
            if (OSUtils.isWindows()) {
                assertRejected(() -> PathGuard.checkFileName(bad), bad);
            } else {
                Assert.assertEquals(bad, PathGuard.checkFileName(bad));
            }
        }
    }

    @Test
    public void checkFileNameAcceptsDotsAndHiddenNamesRejectsWhitespaceOnly() {
        for (String ok : new String[]{".hidden", "..a", "a..b", "...", "a.b", "服务.jar", "with space.txt"}) {
            Assert.assertEquals(ok, PathGuard.checkFileName(ok));
        }
        for (String bad : new String[]{"   ", "\t\n", "..", "."}) {
            assertRejected(() -> PathGuard.checkFileName(bad), "file name [" + bad + "]");
        }
        try {
            PathGuard.checkFileName(null);
            Assert.fail("null name should be rejected");
        } catch (IllegalArgumentException expected) {
            Assert.assertEquals("file name must not be null", expected.getMessage());
        }
    }

    @Test
    public void checkRelativePathAllowsDotSegmentsAndBackslashes() {
        Assert.assertEquals("./a/./b", PathGuard.checkRelativePath("./a/./b"));
        Assert.assertEquals("a\\b\\c", PathGuard.checkRelativePath("a\\b\\c"));
        Assert.assertEquals("..a/a..b/..c", PathGuard.checkRelativePath(" ..a/a..b/..c "));
        Assert.assertEquals("a//b", PathGuard.checkRelativePath("a//b"));
    }

    @Test
    public void checkRelativePathRejectsEveryEscapeForm() {
        for (String bad : new String[]{"..", "a/..", "a/../b", "a\\..\\b", "../a", "..\\a", "/a", "\\a", "//a", "c:/a", "C:a",
                "C:\\a", "\\\\server\\share\\a", "a/../../b", "a:b", "\t", "", null}) {
            assertRejected(() -> PathGuard.checkRelativePath(bad), "relative [" + bad + "]");
        }
    }

    /**
     * Windows 下创建目录符号链接需要特权，改用不需要特权的 junction（mklink /J），toRealPath 同样会解析它；
     * 其它平台直接创建符号链接，没有权限时跳过。
     */
    private static void createDirectoryLink(Path link, Path target) throws IOException {
        if (OSUtils.isWindows()) {
            Process p;
            try {
                p = new ProcessBuilder("cmd", "/c", "mklink", "/J", link.toString(), target.toString())
                        .redirectErrorStream(true).start();
            } catch (IOException e) {
                Assume.assumeNoException(e);
                return;
            }
            String out;
            try {
                out = new String(p.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
                int code = p.waitFor();
                if (code != 0 || !Files.isDirectory(link)) {
                    Assume.assumeNoException(new IOException("mklink /J failed: " + out));
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                Assume.assumeNoException(e);
                return;
            }
            return;
        }
        try {
            Files.createSymbolicLink(link, target);
        } catch (IOException | UnsupportedOperationException | SecurityException e) {
            Assume.assumeNoException(e);
        }
    }
}
