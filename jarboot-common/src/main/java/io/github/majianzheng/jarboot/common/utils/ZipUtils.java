package io.github.majianzheng.jarboot.common.utils;

import io.github.majianzheng.jarboot.common.JarbootException;
import io.github.majianzheng.jarboot.common.JarbootThreadFactory;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.Enumeration;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.Semaphore;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import java.util.zip.*;

/**
 * @author majianzheng
 */
public class ZipUtils {
    /** 2M */
    private static final int  BUFFER_SIZE = 1024 * 1024 * 2;
    private static final String ZIP_ENTRY_SEPARATOR = "/";

    /**
     * 压缩ZIP
     * @param src 目标目录
     * @param out 输出流
     * @param keepDirStructure 是否保持目录结构
     */
    public static void toZip(File src, OutputStream out, boolean keepDirStructure) {
        if (null == src || !src.isDirectory()) {
            throw new JarbootException("Zip error from ZipUtils, src directory is not exists: " + src);
        }
        try (ZipOutputStream zos = new ZipOutputStream(out)){
            compress(src, zos, src.getName(), keepDirStructure);
        } catch (Exception e) {
            throw new JarbootException("Zip error from ZipUtils", e);
        }
    }

    /**
     * 解压缩ZIP
     * @param zip zip文件
     * @param dest 目标目录
     */
    public static void unZip(File zip, File dest) {
        ThreadPoolExecutor executor = getUnzipThreadPoolExecutor();
        try (ZipFile zipFile = new ZipFile(zip, StandardCharsets.UTF_8)) {
            doUnZip(dest, executor, zipFile);
        } catch (IOException e) {
            throw new JarbootException(e.getMessage(), e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } finally {
            executor.shutdown();
        }
    }

    private static void doUnZip(File dest, ThreadPoolExecutor executor, ZipFile zipFile)
            throws IOException, InterruptedException {
        Enumeration<? extends ZipEntry> entries = zipFile.entries();
        Semaphore semaphore = new Semaphore(0);
        int permits = 0;
        final AtomicReference<Throwable> exceptionRef = new AtomicReference<>(null);
        final Path destDir = dest.toPath();
        while (entries.hasMoreElements() && null == exceptionRef.get()) {
            ZipEntry zipEle = entries.nextElement();
            //macOS中的跳过__MACOSX
            if (zipEle.getName().contains("__MACOSX")) {
                continue;
            }
            //防 zip slip：条目名来自压缩包（可能被篡改），必须解析到目标目录之内，越界的条目直接跳过
            File file;
            try {
                file = PathGuard.resolveInside(destDir, zipEle.getName()).toFile();
            } catch (IllegalArgumentException e) {
                continue;
            }
            if (zipEle.isDirectory()) {
                // 目录条目可能排在其子文件之后（或重复出现），此时目录已存在，不算失败
                if (!file.isDirectory() && !file.mkdirs()) {
                    throw new JarbootException("解压缩文件，创建目录失败！");
                }
            } else {
                createFile(file);
                ++permits;
                executor.execute(() -> writeUnZipFile(zipFile, semaphore, exceptionRef, zipEle, file));
            }
        }
        if (null != exceptionRef.get()) {
            throw new JarbootException("write file failed.", exceptionRef.get());
        }
        semaphore.acquire(permits);
    }

    private static void writeUnZipFile(ZipFile zipFile,
                                       Semaphore semaphore,
                                       AtomicReference<Throwable> exceptionRef,
                                       ZipEntry element,
                                       File file) {
        try {
            if (null == exceptionRef.get()) {
                doWriteUnZipFile(zipFile, element, file);
            }
        } catch (Exception e) {
            exceptionRef.compareAndSet(null, e);
        } finally {
            semaphore.release();
        }
    }

    private static ThreadPoolExecutor getUnzipThreadPoolExecutor() {
        int processors = Runtime.getRuntime().availableProcessors();
        return new ThreadPoolExecutor(processors,
                processors * 2,
                16,
                TimeUnit.SECONDS,
                new ArrayBlockingQueue<>(1024 * 8),
                JarbootThreadFactory.createThreadFactory("jarboot-unzip-pool"));
    }

    private static void createFile(File file) throws IOException {
        File patentDir = file.getParentFile();
        if (!patentDir.exists() && !patentDir.mkdirs()) {
            throw new JarbootException("解压缩文件，创建文件夹失败！");
        }
        if (!file.createNewFile()) {
            throw new JarbootException("解压缩文件，创建文件失败！");
        }
    }

    private static void doWriteUnZipFile(ZipFile zipFile, ZipEntry element, File file) throws IOException {
        try (FileOutputStream fos = new FileOutputStream(file);
             InputStream in = zipFile.getInputStream(element)) {
            int index = 0;
            byte[] buffer = new byte[BUFFER_SIZE];
            while (-1 != (index = in.read(buffer))) {
                fos.write(buffer, 0, index);
            }
        }
    }

    private static void compress(File src, ZipOutputStream zos, String name,
                                 boolean keepDirStructure) throws Exception {
        byte[] buf = new byte[BUFFER_SIZE];
        if(src.isFile()){
            try (FileInputStream in = new FileInputStream(src)) {
                zos.putNextEntry(new ZipEntry(name));
                int len;
                while (-1 != (len = in.read(buf))) {
                    zos.write(buf, 0, len);
                }
                zos.closeEntry();
            }
        } else {
            compressDir(src, zos, name, keepDirStructure);
        }
    }

    private static void compressDir(File src, ZipOutputStream zos, String name, boolean keepDirStructure) throws Exception {
        File[] listFiles = src.listFiles();
        if(null == listFiles || 0 == listFiles.length){
            if(keepDirStructure) {
                //zip 规范要求条目名使用 /，否则 Windows 上导出的压缩包在 Linux 上解压会得到带 \ 的文件名
                zos.putNextEntry(new ZipEntry(name + ZIP_ENTRY_SEPARATOR));
                zos.closeEntry();
            }
        } else {
            for (File file : listFiles) {
                //跳过符号链接等指向压缩目录之外的文件，避免把目录外的文件打进压缩包
                if (!isRealInside(src, file)) {
                    continue;
                }
                if (keepDirStructure) {
                    compress(file, zos, name + ZIP_ENTRY_SEPARATOR + file.getName(), true);
                } else {
                    compress(file, zos, file.getName(), false);
                }
            }
        }
    }

    /**
     * 按真实路径（解析符号链接后）判断 child 是否仍位于 parent 目录之内
     */
    private static boolean isRealInside(File parent, File child) {
        try {
            return PathGuard.isInside(parent.toPath().toRealPath(), child.toPath().toRealPath());
        } catch (IOException e) {
            return false;
        }
    }

    private ZipUtils() {}
}
