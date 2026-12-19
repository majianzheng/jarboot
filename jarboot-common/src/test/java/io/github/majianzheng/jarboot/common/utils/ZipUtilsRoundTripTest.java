package io.github.majianzheng.jarboot.common.utils;

import org.junit.Assert;
import org.junit.Assume;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.io.FilterOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipOutputStream;

/**
 * ZipUtils：toZip/unZip 往返（目录结构、空目录、中文与空格文件名、条目分隔符）、目录条目重复/滞后、
 * 压缩时跳过指向目录外的符号链接。
 */
public class ZipUtilsRoundTripTest {

    @Rule
    public TemporaryFolder tmp = new TemporaryFolder();

    private static List<String> entryNames(File zip) throws IOException {
        List<String> names = new ArrayList<>();
        try (ZipFile zf = new ZipFile(zip, StandardCharsets.UTF_8)) {
            zf.entries().asIterator().forEachRemaining(e -> names.add(e.getName()));
        }
        return names;
    }

    @Test
    public void toZipThenUnZipKeepsStructureAndUsesSlashSeparators() throws Exception {
        File src = tmp.newFolder("svc");
        write(new File(src, "a.txt"), "a");
        write(new File(new File(src, "sub"), "b.txt"), "b");
        write(new File(new File(src, "中文 目录"), "配置 文件.yaml"), "yaml");
        Assert.assertTrue(new File(src, "empty").mkdirs());
        File zip = new File(tmp.getRoot(), "svc.zip");
        ZipUtils.toZip(src, Files.newOutputStream(zip.toPath()), true);

        List<String> names = entryNames(zip);
        // zip 规范要求条目名用 /，与操作系统无关
        for (String name : names) {
            Assert.assertFalse("entry uses OS separator: " + name, name.contains("\\"));
        }
        Assert.assertEquals(4, names.size());
        Assert.assertTrue(names.contains("svc/a.txt"));
        Assert.assertTrue(names.contains("svc/sub/b.txt"));
        Assert.assertTrue(names.contains("svc/中文 目录/配置 文件.yaml"));
        Assert.assertTrue(names.contains("svc/empty/"));

        File out = tmp.newFolder("out");
        ZipUtils.unZip(zip, out);
        Assert.assertEquals("a", read(new File(out, "svc/a.txt")));
        Assert.assertEquals("b", read(new File(new File(out, "svc"), "sub/b.txt")));
        Assert.assertEquals("yaml", read(new File(new File(out, "svc"), "中文 目录/配置 文件.yaml")));
        Assert.assertTrue(new File(new File(out, "svc"), "empty").isDirectory());
        Assert.assertEquals(1, out.listFiles().length);
    }

    @Test
    public void toZipWithoutDirStructureFlattensAndClosesOutput() throws Exception {
        File src = tmp.newFolder("flat");
        write(new File(src, "a.txt"), "a");
        write(new File(new File(src, "sub"), "b.txt"), "b");
        boolean[] closed = {false};
        OutputStream tracking = new FilterOutputStream(Files.newOutputStream(tmp.getRoot().toPath().resolve("flat.zip"))) {
            @Override
            public void write(int b) throws IOException {
                out.write(b);
            }

            @Override
            public void close() throws IOException {
                closed[0] = true;
                super.close();
            }
        };
        ZipUtils.toZip(src, tracking, false);
        Assert.assertTrue("toZip must close the output stream", closed[0]);
        List<String> names = entryNames(new File(tmp.getRoot(), "flat.zip"));
        Assert.assertEquals(2, names.size());
        Assert.assertTrue(names.contains("a.txt"));
        Assert.assertTrue(names.contains("b.txt"));
    }

    @Test
    public void unZipToleratesDirectoryEntriesAfterTheirFiles() throws Exception {
        File zip = new File(tmp.getRoot(), "t.zip");
        try (ZipOutputStream zos = new ZipOutputStream(Files.newOutputStream(zip.toPath()), StandardCharsets.UTF_8)) {
            zos.putNextEntry(new ZipEntry("a/b.txt"));
            zos.write("b".getBytes(StandardCharsets.UTF_8));
            zos.closeEntry();
            zos.putNextEntry(new ZipEntry("a/"));
            zos.closeEntry();
            zos.putNextEntry(new ZipEntry("c/"));
            zos.closeEntry();
            zos.putNextEntry(new ZipEntry("c/d/e.txt"));
            zos.write("e".getBytes(StandardCharsets.UTF_8));
            zos.closeEntry();
            zos.putNextEntry(new ZipEntry("root.txt"));
            zos.write("r".getBytes(StandardCharsets.UTF_8));
            zos.closeEntry();
        }
        File out = tmp.newFolder("out");
        ZipUtils.unZip(zip, out);
        Assert.assertEquals("b", read(new File(out, "a/b.txt")));
        Assert.assertEquals("e", read(new File(new File(out, "c"), "d/e.txt")));
        Assert.assertEquals("r", read(new File(out, "root.txt")));
    }

    @Test
    public void unZipSkipsAbsoluteBackslashAndEncodedTraversalEntries() throws Exception {
        Assume.assumeTrue(OSUtils.isWindows());
        File zip = new File(tmp.getRoot(), "t.zip");
        try (ZipOutputStream zos = new ZipOutputStream(Files.newOutputStream(zip.toPath()), StandardCharsets.UTF_8)) {
            for (String name : new String[]{"C:\\Windows\\evil.txt", "\\\\localhost\\c$\\evil.txt", "..\\evil.txt", "sub\\..\\..\\evil.txt",
                    "/abs.txt", "ok.txt"}) {
                zos.putNextEntry(new ZipEntry(name));
                zos.write("x".getBytes(StandardCharsets.UTF_8));
                zos.closeEntry();
            }
        }
        File out = tmp.newFolder("out");
        ZipUtils.unZip(zip, out);
        Assert.assertTrue(new File(out, "ok.txt").isFile());
        Assert.assertFalse(new File(tmp.getRoot(), "evil.txt").exists());
        Assert.assertFalse(new File(out, "evil.txt").exists());
        Assert.assertFalse(new File(out, "abs.txt").exists());
        Assert.assertEquals(1, out.listFiles().length);
    }

    @Test
    public void toZipSkipsSymbolicLinkPointingOutsideSource() throws Exception {
        Assume.assumeFalse(OSUtils.isWindows());
        File src = tmp.newFolder("src");
        write(new File(src, "in.txt"), "in");
        File outside = tmp.newFolder("outside");
        write(new File(outside, "secret.txt"), "secret");
        try {
            Files.createSymbolicLink(src.toPath().resolve("link"), outside.toPath());
        } catch (IOException | UnsupportedOperationException e) {
            Assume.assumeNoException(e);
            return;
        }
        File zip = new File(tmp.getRoot(), "src.zip");
        ZipUtils.toZip(src, Files.newOutputStream(zip.toPath()), true);
        List<String> names = entryNames(zip);
        Assert.assertEquals(1, names.size());
        Assert.assertTrue(names.contains("src/in.txt"));
    }

    @Test
    public void toZipRejectsMissingOrFileSource() throws Exception {
        try {
            ZipUtils.toZip(null, OutputStream.nullOutputStream(), true);
            Assert.fail("null src");
        } catch (io.github.majianzheng.jarboot.common.JarbootException expected) {
            // ok
        }
        try {
            ZipUtils.toZip(new File(tmp.getRoot(), "missing"), OutputStream.nullOutputStream(), true);
            Assert.fail("missing src");
        } catch (io.github.majianzheng.jarboot.common.JarbootException expected) {
            // ok
        }
        try {
            ZipUtils.unZip(new File(tmp.getRoot(), "missing.zip"), tmp.newFolder("x"));
            Assert.fail("missing zip");
        } catch (io.github.majianzheng.jarboot.common.JarbootException expected) {
            // ok
        }
    }

    private static void write(File file, String content) throws IOException {
        Assert.assertTrue(file.getParentFile().isDirectory() || file.getParentFile().mkdirs());
        Files.write(file.toPath(), content.getBytes(StandardCharsets.UTF_8));
    }

    private static String read(File file) throws IOException {
        return new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8);
    }
}
