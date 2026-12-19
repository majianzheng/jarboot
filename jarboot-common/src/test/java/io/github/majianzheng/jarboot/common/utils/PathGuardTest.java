package io.github.majianzheng.jarboot.common.utils;

import org.junit.Assert;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

public class PathGuardTest {

    @Rule
    public TemporaryFolder tmp = new TemporaryFolder();

    @Test
    public void resolveInsideAcceptsRelativeAndNestedPaths() throws Exception {
        Path root = tmp.getRoot().toPath();
        Path a = PathGuard.resolveInside(root, "a/b.txt");
        Assert.assertEquals(root.toAbsolutePath().normalize().resolve("a").resolve("b.txt"), a);
        Assert.assertTrue(PathGuard.isInside(root, a));
        // 已经在目录内的绝对路径也允许
        Path abs = root.resolve("x.txt").toAbsolutePath();
        Assert.assertEquals(abs.normalize(), PathGuard.resolveInside(root, abs.toString()).normalize());
    }

    @Test
    public void resolveInsideRejectsEscape() {
        Path root = tmp.getRoot().toPath();
        for (String bad : new String[]{"../etc/passwd", "a/../../b", "/etc/passwd", "", null}) {
            try {
                PathGuard.resolveInside(root, bad);
                Assert.fail("should reject: " + bad);
            } catch (IllegalArgumentException expected) {
                // ok
            }
        }
    }

    @Test
    public void resolveInsideRejectsSymlinkEscape() throws Exception {
        Path root = tmp.getRoot().toPath();
        Path outside = tmp.newFolder("outside").toPath();
        Path inside = tmp.newFolder("inside").toPath();
        try {
            Files.createSymbolicLink(inside.resolve("link"), outside);
        } catch (IOException | UnsupportedOperationException e) {
            // Windows 下创建符号链接需要特权，没有权限就跳过
            org.junit.Assume.assumeNoException(e);
        }
        try {
            PathGuard.resolveInside(inside, "link/secret.txt");
            Assert.fail("should reject symlink escape");
        } catch (IllegalArgumentException expected) {
            // ok
        }
    }

    @Test
    public void checkFileNameRules() {
        Assert.assertEquals("ok.txt", PathGuard.checkFileName(" ok.txt "));
        for (String bad : new String[]{"a/b", "a\\b", "..", ".", "", null, "a\u0000b"}) {
            try {
                PathGuard.checkFileName(bad);
                Assert.fail("should reject: " + bad);
            } catch (IllegalArgumentException expected) {
                // ok
            }
        }
    }

    @Test
    public void checkRelativePathRules() {
        Assert.assertEquals("a/b/c", PathGuard.checkRelativePath("a/b/c"));
        Assert.assertEquals("a\\b", PathGuard.checkRelativePath("a\\b"));
        for (String bad : new String[]{"/a", "C:\\a", "a/../b", "", null}) {
            try {
                PathGuard.checkRelativePath(bad);
                Assert.fail("should reject: " + bad);
            } catch (IllegalArgumentException expected) {
                // ok
            }
        }
    }
}
