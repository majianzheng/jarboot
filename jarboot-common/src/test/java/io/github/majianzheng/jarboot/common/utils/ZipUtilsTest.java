package io.github.majianzheng.jarboot.common.utils;

import io.github.majianzheng.jarboot.common.JarbootException;
import org.junit.Assert;
import org.junit.Test;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

public class ZipUtilsTest {
    @Test
    public void zipSlipEntryIsSkipped() throws IOException {
        File dest = Files.createTempDirectory("jarboot-zip-slip").toFile();
        File zip = new File(dest, "t.zip");
        try (ZipOutputStream zos = new ZipOutputStream(new FileOutputStream(zip), StandardCharsets.UTF_8)) {
            zos.putNextEntry(new ZipEntry("ok/ok.txt"));
            zos.write("ok".getBytes(StandardCharsets.UTF_8));
            zos.closeEntry();
            zos.putNextEntry(new ZipEntry("__MACOSX/x.txt"));
            zos.closeEntry();
            zos.putNextEntry(new ZipEntry("../../evil.txt"));
            zos.write("evil".getBytes(StandardCharsets.UTF_8));
            zos.closeEntry();
            zos.putNextEntry(new ZipEntry("../evil2.txt"));
            zos.closeEntry();
        }
        File out = new File(dest, "out");
        ZipUtils.unZip(zip, out);
        Assert.assertTrue(new File(new File(out, "ok"), "ok.txt").isFile());
        Assert.assertFalse(new File(dest, "evil.txt").exists());
        Assert.assertFalse(new File(out, "evil2.txt").exists());
        Assert.assertFalse(new File(out, "__MACOSX").exists());
    }

    @Test
    public void toZipRequiresDirectory() throws IOException {
        File dest = Files.createTempDirectory("jarboot-zip-src").toFile();
        File f = new File(dest, "a.txt");
        Assert.assertTrue(f.createNewFile());
        try {
            ZipUtils.toZip(f, new FileOutputStream(new File(dest, "x.zip")), true);
            Assert.fail("expected JarbootException");
        } catch (JarbootException e) {
            Assert.assertTrue(e.getMessage().contains("src directory"));
        }
    }
}
