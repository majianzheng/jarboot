package io.github.majianzheng.jarboot.service.impl;

import io.github.majianzheng.jarboot.api.pojo.FileNode;
import io.github.majianzheng.jarboot.common.JarbootException;
import io.github.majianzheng.jarboot.common.utils.PathGuard;
import io.github.majianzheng.jarboot.dao.FileUploadProgressDao;
import io.github.majianzheng.jarboot.service.FileService;
import io.github.majianzheng.jarboot.utils.SettingUtils;
import org.apache.commons.io.FileUtils;
import org.apache.commons.io.IOUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import javax.annotation.PostConstruct;
import javax.annotation.Resource;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.nio.file.Path;
import java.util.*;

/**
 * @author mazheng
 */
@Service
public class FileServiceImpl implements FileService {
    private static final Logger logger = LoggerFactory.getLogger(FileServiceImpl.class);
    @Resource
    private FileUploadProgressDao fileUploadProgressDao;

    @Override
    public List<FileNode> getWorkspaceFiles(String baseDir, boolean withRoot) {
        // baseDir 为空表示工作空间根目录
        File base = (null == baseDir || baseDir.trim().isEmpty())
                ? FileUtils.getFile(SettingUtils.getWorkspace())
                : resolve(baseDir);
        FileNode fileNode = getFileNode(base);
        fileNode.setParent(null);
        if (withRoot) {
            return Collections.singletonList(fileNode);
        }
        return fileNode.getChildren();
    }

    @Override
    public String getContent(String file) {
        try {
            return FileUtils.readFileToString(resolve(file), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new JarbootException(e.getMessage(), e);
        }
    }

    @Override
    public void deleteFile(String file) {
        logger.info("删除文件：{}", file);
        try {
            File target = resolve(file);
            // "."、"sub/.." 等解析后就是工作空间根目录本身，禁止删除
            Path workspacePath = Paths.get(SettingUtils.getWorkspace()).toAbsolutePath().normalize();
            if (target.toPath().equals(workspacePath)) {
                throw new JarbootException("非法路径：不允许删除工作空间根目录");
            }
            FileUtils.forceDelete(target);
        } catch (IOException e) {
            throw new JarbootException(e.getMessage(), e);
        }
    }

    @Override
    public String renameFile(String file, String newName) {
        File source = resolve(file);
        final String name = null == newName ? "" : newName.trim();
        if (name.isEmpty() || ".".equals(name) || "..".equals(name) || name.endsWith(".")) {
            throw new JarbootException("文件名不合法");
        }
        for (int i = 0; i < name.length(); i++) {
            char c = name.charAt(i);
            if (c < 32 || "<>:\"/\\|?*".indexOf(c) >= 0) {
                throw new JarbootException("文件名不能包含 < > : \" / \\ | ? * 等字符");
            }
        }
        try {
            Path workspacePath = Paths.get(SettingUtils.getWorkspace()).toAbsolutePath().normalize();
            if (source.toPath().equals(workspacePath)) {
                throw new JarbootException("非法文件路径");
            }
            if (!source.exists()) {
                throw new JarbootException("文件不存在：" + file);
            }
            if (name.equals(source.getName())) {
                return genNodeKey(source);
            }
            File target = new File(source.getParentFile(), name);
            // Windows 文件系统不区分大小写：仅改大小写时 canonical 路径相同，允许继续
            if (target.exists() && !target.getCanonicalFile().equals(source.getCanonicalFile())) {
                throw new JarbootException(name + "已存在！");
            }
            // 文件名/路径已由 PathGuard 拒绝控制字符，这里再把换行替换掉，避免日志被换行伪造条目
            logger.info("重命名：{} -> {}", file.replaceAll("[\\r\\n]", "_"), name.replaceAll("[\\r\\n]", "_"));
            Files.move(source.toPath(), target.toPath());
            return genNodeKey(target);
        } catch (IOException e) {
            throw new JarbootException("重命名失败：" + e.getMessage(), e);
        }
    }

    @Override
    public void uploadFile(String file, InputStream is) {
        logger.info("上传文件：{}", file);
        try (OutputStream os = FileUtils.openOutputStream(resolve(file))) {
            IOUtils.copy(is, os);
        } catch (Exception e) {
            throw new JarbootException(e.getMessage(), e);
        }
    }

    @Override
    public void download(String file, OutputStream os) {
        logger.info("下载文件：{}", file);
        try (InputStream is = FileUtils.openInputStream(resolve(file))) {
            IOUtils.copy(is, os);
        } catch (Exception e) {
            throw new JarbootException(e.getMessage(), e);
        }
    }

    @Override
    public String writeFile(String file, String content) {
        logger.info("写入文件：{}", file);
        File file1 = resolve(file);
        try {
            FileUtils.writeStringToFile(file1, content, StandardCharsets.UTF_8);
        } catch (Exception e) {
            throw new JarbootException(e.getMessage(), e);
        }
        return genNodeKey(file1);
    }

    @Override
    public String newFile(String file, String content) {
        File file1 = resolve(file);
        if (file1.exists()) {
            throw new JarbootException(file + "已存在！");
        }
        logger.info("新建文件：{}", file);
        this.writeFile(file, content);
        return genNodeKey(file1);
    }

    @Override
    public String addDirectory(String file) {
        File file1 = resolve(file);
        if (file1.exists()) {
            throw new JarbootException(file + "已存在！");
        }
        logger.info("新建目录：{}", file);
        try {
            FileUtils.forceMkdir(file1);
        } catch (Exception e) {
            throw new JarbootException(e.getMessage(), e);
        }
        return genNodeKey(file1);
    }

    private static FileNode getFileNode(File file) {
        FileNode fileNode = convertFileToNode(file);
        if (file.isDirectory()) {
            File[] files = file.listFiles();
            if (null == files || files.length == 0) {
                fileNode.setLeaf(true);
                fileNode.setChildren(new ArrayList<>());
                return fileNode;
            }
            fileNode.setLeaf(false);
            fileNode.setChildren(new ArrayList<>(files.length));
            for (File child : files) {
                if (child.getName().startsWith(".")) {
                    continue;
                }
                fileNode.getChildren().add(convertFileToNode(child));
            }
            // listFiles() 的顺序取决于文件系统（NTFS 按名称有序、ext4 为哈希序），前端不再排序，
            // 这里统一按名称排序（不区分大小写，目录与文件混排），与 Windows 上的习惯一致
            fileNode.getChildren().sort(CHILD_ORDER);
        }
        return fileNode;
    }

    private static final Comparator<FileNode> CHILD_ORDER = Comparator
            .comparing(FileNode::getName, String.CASE_INSENSITIVE_ORDER)
            .thenComparing(FileNode::getName);

    private static FileNode convertFileToNode(File file) {
        FileNode fileNode = new FileNode();
        fileNode.setName(file.getName());
        fileNode.setKey(genNodeKey(file));
        fileNode.setParent(file.getParentFile().getName());
        fileNode.setModifyTime(file.lastModified());
        if (file.isDirectory()) {
            fileNode.setDirectory(true);
            String[] files = file.list();
            fileNode.setLeaf(null == files || files.length == 0);
        } else {
            fileNode.setDirectory(false);
            fileNode.setSize(file.length());
            fileNode.setLeaf(true);
        }
        return fileNode;
    }

    private static String genNodeKey(File file) {
        return String.valueOf(file.getAbsolutePath().hashCode());
    }

    /**
     * 把前端传来的路径（相对工作空间，可能含子目录，分隔符为 /）解析到工作空间目录之内，
     * 越界（..、外部绝对路径、符号链接）直接拒绝
     */
    private static File resolve(String path) {
        if (null == path) {
            throw new JarbootException("目录为null");
        }
        try {
            return PathGuard.resolveInside(SettingUtils.getWorkspace(), path).toFile();
        } catch (IllegalArgumentException e) {
            throw new JarbootException("非法路径：" + path);
        }
    }

    @PostConstruct
    public void init() {
        fileUploadProgressDao.deleteFinished();
    }
}
