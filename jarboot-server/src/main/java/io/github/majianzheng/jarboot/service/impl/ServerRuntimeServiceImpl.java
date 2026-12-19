package io.github.majianzheng.jarboot.service.impl;

import io.github.majianzheng.jarboot.JarBootServerApplication;
import io.github.majianzheng.jarboot.api.constant.CommonConst;
import io.github.majianzheng.jarboot.api.exception.JarbootRunException;
import io.github.majianzheng.jarboot.api.pojo.ServerRuntimeInfo;
import io.github.majianzheng.jarboot.base.AgentManager;
import io.github.majianzheng.jarboot.cluster.ClusterClientManager;
import io.github.majianzheng.jarboot.common.CacheDirHelper;
import io.github.majianzheng.jarboot.common.JarbootException;
import io.github.majianzheng.jarboot.common.notify.FrontEndNotifyEventType;
import io.github.majianzheng.jarboot.common.pojo.ResultCodeConst;
import io.github.majianzheng.jarboot.common.utils.AesUtils;
import io.github.majianzheng.jarboot.common.utils.PathGuard;
import io.github.majianzheng.jarboot.common.utils.StringUtils;
import io.github.majianzheng.jarboot.common.utils.VersionUtils;
import io.github.majianzheng.jarboot.common.utils.ZipUtils;
import io.github.majianzheng.jarboot.entity.User;
import io.github.majianzheng.jarboot.service.ServerRuntimeService;
import io.github.majianzheng.jarboot.service.UserService;
import io.github.majianzheng.jarboot.utils.CommonUtils;
import io.github.majianzheng.jarboot.utils.MessageUtils;
import io.github.majianzheng.jarboot.utils.SettingUtils;
import io.github.majianzheng.jarboot.utils.TaskUtils;
import org.apache.commons.io.FileUtils;
import org.apache.commons.io.IOUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.ApplicationContext;
import org.springframework.stereotype.Service;

import javax.annotation.Resource;
import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Path;
import java.security.CodeSource;
import java.util.Arrays;
import java.util.Locale;

/**
 * @author mazheng
 */
@Service
public class ServerRuntimeServiceImpl implements ServerRuntimeService {
    private static final String HEAP_DUMP_EXT = ".hprof";

    @Value("${docker:false}")
    private boolean isInDocker;
    private UserService userService;
    @Resource
    private ApplicationContext context;

    @Autowired
    public void setUserService(UserService userService) {
        this.userService = userService;
    }

    @Override
    public ServerRuntimeInfo getServerRuntimeInfo() {
        ServerRuntimeInfo info = new ServerRuntimeInfo();
        info.setMachineCode(CommonUtils.getMachineCode());
        info.setUuid(SettingUtils.getUuid());
        info.setInDocker(isInDocker);
        info.setVersion(VersionUtils.version);
        info.setHost(ClusterClientManager.getInstance().getSelfHost());
        info.setWorkspace(AesUtils.encrypt(SettingUtils.getWorkspace()));
        final String profile = "dev";
        // 开发/调试模式：主类不是从发行包的 components/jarboot-server.jar 加载的（源码 / IDE 启动），
        // 或者以 dev profile 启动。升级功能据此禁用：安装包只替换发行目录，对源码启动的进程无意义
        info.setDev(!isRunningFromReleasePackage() || Arrays.asList(context.getEnvironment().getActiveProfiles()).contains(profile));
        String osName = System.getProperty("os.name");
        String arch = System.getProperty("os.arch");
        info.setOs(String.format("%s (%s)", osName, arch));
        String vmName = System.getProperty("java.vm.name");
        String vmVer = System.getProperty("java.vm.version");
        info.setJdk(String.format("%s (VERSION: %s)", vmName, vmVer));
        info.setPid(String.valueOf(ProcessHandle.current().pid()));
        return info;
    }

    @Override
    public String getUuid() {
        return SettingUtils.getUuid();
    }

    /**
     * 是否从解压后的发行包运行：主类位于 ${JARBOOT_HOME}/components/jarboot-server.jar（Spring Boot fat jar，
     * code source 形如 jar:file:/.../components/jarboot-server.jar!/BOOT-INF/classes!/）。
     * 源码 / IDE / -cp target/classes 启动时 code source 是目录，返回 false。
     * @return 是否发行包运行
     */
    static boolean isRunningFromReleasePackage() {
        return isRunningFromReleasePackage(JarBootServerApplication.class);
    }

    /**
     * 判断给定的类是否来自发行包的 components/jarboot-server.jar
     * @param anchor 用来定位 code source 的类（通常是启动类）
     * @return 是否发行包运行
     */
    static boolean isRunningFromReleasePackage(Class<?> anchor) {
        try {
            CodeSource codeSource = anchor.getProtectionDomain().getCodeSource();
            if (null == codeSource || null == codeSource.getLocation()) {
                return false;
            }
            String path = codeSource.getLocation().toString();
            int bang = path.indexOf('!');
            if (bang > 0) {
                path = path.substring(0, bang);
            }
            return path.endsWith("/" + CommonConst.COMPONENTS_NAME + "/jarboot-server" + CommonConst.JAR_EXT);
        } catch (Exception e) {
            return false;
        }
    }

    @Override
    public void exportService(String name, OutputStream os) {
        if (StringUtils.isEmpty(name)) {
            throw new JarbootException(ResultCodeConst.EMPTY_PARAM, "导出失败，服务名为空！");
        }
        // 服务名只能是一个单纯的目录名，防止 ../ 或绝对路径把工作空间之外的目录打包下载
        File dir = FileUtils.getFile(SettingUtils.getServicePath(checkServiceName(name)));
        if (!dir.exists()) {
            throw new JarbootException(ResultCodeConst.NOT_EXIST, "服务不存在！");
        }
        //创建缓冲输入流
        try {
            ZipUtils.toZip(dir, os, true);
        } catch (Exception e) {
            throw new JarbootException(e);
        }
    }

    @Override
    public void importService(String filename, InputStream file) {
        // 上传的文件名来自客户端，只允许是一个单纯的文件名
        final String name = checkServiceName(StringUtils.stripEnd(filename, ".zip"));
        //临时目录，用于操作ZIP文件
        final File tempDir = CacheDirHelper.getTempDir(name);
        if (tempDir.exists()) {
            //文件正在处理中
            throw new JarbootException("文件" + filename + "正在处理中...");
        }
        final File zipFie = FileUtils.getFile(tempDir, filename);
        try (OutputStream os = FileUtils.openOutputStream(zipFie)){
            FileUtils.forceMkdir(tempDir);
            //保持本地临时文件
            IOUtils.copy(file, os);
            String userDir = SettingUtils.getCurrentUserDir();
            TaskUtils.getTaskExecutor().execute(() -> doPushServer(userDir, tempDir, zipFie));
        } catch (Exception e) {
            throw new JarbootRunException(e.getMessage(), e);
        }
    }

    @Override
    public void recoverService(String username, File serviceZip) {
        String name = StringUtils.stripEnd(serviceZip.getName(), ".zip");
        final File tempDir = CacheDirHelper.getTempDir(name);
        User user = userService.findUserByUsername(username);
        String userDir = user.getUserDir();
        TaskUtils.getTaskExecutor().execute(() -> doPushServer(userDir, tempDir, serviceZip));
    }

    @Override
    public void downloadAnyFile(String encodedFilePath, OutputStream os) {
        //待下载文件名：当前仅支持下载 heap dump 文件（位于 ${JARBOOT_HOME}/logs 目录下，由 agent 加密后返回给前端），
        //解密后必须落在日志目录内，防止解密后的任意路径读取服务器上的其它文件
        final String fileName = AesUtils.decrypt(encodedFilePath);
        final File target;
        try {
            Path path = PathGuard.resolveInside(SettingUtils.getLogDir(), fileName);
            if (!path.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(HEAP_DUMP_EXT)) {
                throw new IllegalArgumentException("only heap dump file can be downloaded");
            }
            target = path.toFile();
        } catch (IllegalArgumentException e) {
            throw new JarbootException(ResultCodeConst.VALIDATE_FAILED, "非法的文件路径！");
        }
        if (!target.exists() || !target.isFile()) {
            throw new JarbootException(404, "文件不存在！" + fileName);
        }
        //创建缓冲输入流
        try (FileInputStream fis = new FileInputStream(target);){
            IOUtils.copy(fis, os);
        } catch (Exception e) {
            throw new JarbootException(e);
        }
    }

    /**
     * 校验服务名/文件名：只能是一个单纯的目录或文件名，不允许路径分隔符、.. 等
     */
    private static String checkServiceName(String name) {
        try {
            return PathGuard.checkFileName(name);
        } catch (IllegalArgumentException e) {
            throw new JarbootException(ResultCodeConst.VALIDATE_FAILED, "非法的名称：" + name);
        }
    }

    private void doPushServer(String userDir, File tempDir, File zipFie) {
        final String id = tempDir.getName();
        //开始正式导入
        try {
            final File out = FileUtils.getFile(tempDir, "out");
            if (!out.exists()) {
                FileUtils.forceMkdir(out);
            }
            MessageUtils.globalLoading(id, "上传成功，开始解压缩...");
            //解压ZIP压缩文件
            ZipUtils.unZip(zipFie, out);
            File[] dirs = out.listFiles();
            //必须保证解压后仅有一个文件夹
            if (null == dirs || 1 != dirs.length || !dirs[0].isDirectory()) {
                MessageUtils.info("压缩文件中应当仅有一个文件夹！");
                return;
            }
            //解压后的文件夹
            File dir = dirs[0];
            //文件夹的名字
            final String name = dir.getName();
            // 压缩包内的顶层目录名不能是 .. 等特殊名字，否则会移动/删除到工作空间的上级目录
            checkServiceName(name);
            //将要移动到的工作空间目录
            File dest = FileUtils.getFile(SettingUtils.getWorkspace(), userDir, name);
            boolean isExist = dest.exists();
            if (isExist) {
                String sid = SettingUtils.createSid(dest.getAbsolutePath());
                if (AgentManager.getInstance().isOnline(sid)) {
                    MessageUtils.info(name + " 正在运行，请先停止再导入！");
                    return;
                }
                MessageUtils.globalLoading(id, name + " 已存在，正在清除原目录...");
                //先删除
                FileUtils.deleteDirectory(dest);
            }
            //移动到工作空间目录
            MessageUtils.globalLoading(id, name + " 解压完成，开始拷贝...");
            FileUtils.copyDirectory(dir, dest);
            MessageUtils.globalLoading(id, name + " 推送完成！");
            //通知前端刷新列表
            if (isExist) {
                MessageUtils.info(name + " 更新成功！");
            } else {
                MessageUtils.globalEvent(FrontEndNotifyEventType.WORKSPACE_CHANGE);
                MessageUtils.info("推送成功，新增服务 " + name);
            }
        } catch (Exception e) {
            MessageUtils.error("推送失败！" + e.getMessage());
        } finally {
            //最终清理临时目录
            try {
                FileUtils.forceDelete(tempDir);
            } catch (Exception e) {
                //ignore
            }
            MessageUtils.globalLoading(id, StringUtils.EMPTY);
        }
    }
}
