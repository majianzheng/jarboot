package io.github.majianzheng.jarboot.tools.client.command;

import com.fasterxml.jackson.databind.JsonNode;
import io.github.majianzheng.jarboot.api.cmd.annotation.*;
import io.github.majianzheng.jarboot.common.AnsiLog;
import io.github.majianzheng.jarboot.common.JarbootThreadFactory;
import io.github.majianzheng.jarboot.common.pojo.UploadFileParam;
import io.github.majianzheng.jarboot.common.utils.JsonUtils;
import io.github.majianzheng.jarboot.common.utils.StringUtils;
import io.github.majianzheng.jarboot.tools.client.InnerConsole;
import io.github.majianzheng.jarboot.tools.client.help.CliExamples;
import org.apache.commons.io.FileUtils;
import org.apache.tomcat.websocket.WsWebSocketContainer;

import javax.websocket.*;
import java.io.File;
import java.io.InputStream;
import java.net.URI;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Paths;
import java.util.Base64;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.locks.ReentrantLock;

/**
 * Deploy command.
 * @author majianzheng
 */
@Name("deploy")
@Summary("把本地文件或目录上传部署到指定服务的目录")
@Description("通过 WebSocket 上传到服务端工作空间下该服务的目录。部署不会自动重启服务；"
        + "需要上传后生效时加 -a，会在上传前停止服务、上传完成后重新启动。"
        + "注意：服务正在运行时上传的文件可能被占用，建议配合 -a 使用。")
@CliExamples({
        "deploy -s demo-service ./demo-service.jar",
        "deploy -s demo-service -a ./demo-service.jar",
        "deploy -s demo-service -d lib ./lib"
})
@ClientEndpoint
public class DeployCommand extends AbstractClientCommand {
    private static final int SEND_COUNT_ONCE = 2000;
    private String host;
    private String serviceName;
    private String path;
    private Session session;
    private File uploadFile;
    private long totalSize = 0;
    private volatile long uploadSize = 0;
    private volatile boolean cancel = false;
    private UploadProgressBar bar;
    private CountDownLatch latch;
    private boolean autoRestart;
    private String userDir;
    private String remoteDir;
    private final ReentrantLock lock = new ReentrantLock();
    private final ReentrantLock connLock = new ReentrantLock();

    @Option(shortName = "h", longName = "host")
    @Description("目标服务所在的主机，仅集群模式下需要，如 10.0.0.1:9899")
    public void setHost(String host) {
        this.host = host;
    }
    @Option(shortName = "s", longName = "service", required = true)
    @Description("目标服务名")
    public void setServiceNames(String serviceName) {
        this.serviceName = serviceName;
    }
    @Option(shortName = "a", longName = "auto", flag = true)
    @Description("上传前停止服务、上传完成后重新启动，使部署的文件生效")
    public void setAutoRestart(boolean autoRestart) {
        this.autoRestart = autoRestart;
    }
    @Option(shortName = "d", longName = "dir")
    @Description("上传到服务目录下的子目录；省略则上传到服务根目录")
    public void setRemoteDir(String remoteDir) {
        this.remoteDir = remoteDir;
    }

    @Argument(argName = "path", index = 0)
    @Description("本地的文件或目录路径。目录会递归上传其中的全部文件")
    public void setPath(String path) {
        this.path = path;
    }

    @Override
    public void run() {
        File file;
        if (Paths.get(path).isAbsolute()) {
            file = FileUtils.getFile(path);
        } else {
            file = FileUtils.getFile(InnerConsole.getInstance().getWordDir(), path);
        }
        if (!file.exists()) {
            // 目标文件/目录不存在：对调用方而言是失败，应以非零退出码结束，
            // 而不是只打印提示后返回成功（否则程序/AI 会误判部署成功）。
            throw failed(file.getAbsolutePath() + " is not exists.");
        }
        final String flag = "://";
        if (!loginHost.contains(flag)) {
            loginHost = "ws://" + loginHost;
        } else {
            loginHost = loginHost.replace("http://", "ws://").replace("https://", "wss://");
        }
        userDir = client.getUserDir();

        WsWebSocketContainer container = new WsWebSocketContainer();
        Thread.currentThread().setContextClassLoader(DeployCommand.class.getClassLoader());
        try {
            if (autoRestart) {
                ServiceCommand serviceCommand = createServiceCommand("stop");
                serviceCommand.run();
            }
            if (file.isFile()) {
                uploadFile = file;
                String name = StringUtils.isEmpty(remoteDir) ? file.getName() : String.format("%s/%s", remoteDir, file.getName());
                connectTo(container, name);
            } else {
                uploadDir(container, file, remoteDir);
            }
            if (autoRestart) {
                ServiceCommand serviceCommand = createServiceCommand("start");
                serviceCommand.run();
            }
        } catch (Exception e) {
            AnsiLog.error(e.getMessage(), e);
        } finally {
            container.destroy();
        }
    }

    private ServiceCommand createServiceCommand(String action) {
        ServiceCommand cmd = new ServiceCommand();
        cmd.proxy = proxy;
        cmd.client = client;
        cmd.runtimeInfo = runtimeInfo;
        cmd.clusterMode = clusterMode;
        cmd.name = "service";
        cmd.setAction(action);
        if (clusterMode && StringUtils.isNotEmpty(host)) {
            cmd.setServiceNames(String.format("%s@%s", serviceName, host));
        } else {
            cmd.setServiceNames(serviceName);
        }
        cmd.loginHost = loginHost;
        return cmd;
    }

    private void uploadDir(WsWebSocketContainer container, File dir, String relPath) {
        File[] files = dir.listFiles();
        if (null == files || cancel) {
            return;
        }
        for (File file : files) {
            String fullPath = StringUtils.isEmpty(relPath) ? file.getName() : String.format("%s/%s", relPath, file.getName());
            if (file.isDirectory()) {
                uploadDir(container, file, fullPath);
            } else {
                uploadFile = file;
                connectTo(container, fullPath);
            }
        }
    }

    private void connectTo(WsWebSocketContainer container, String relPath) {
        if (cancel) {
            return;
        }
        try {
            connLock.lock();
            UploadFileParam param = new UploadFileParam();
            param.setFilename(uploadFile.getName());
            param.setDstPath(String.format("%s/%s/%s", userDir, serviceName, relPath));
            param.setRelativePath(relPath);
            param.setUploadMode("workspace");
            param.setTotalSize(uploadFile.length());
            param.setSendCountOnce(SEND_COUNT_ONCE);
            if (clusterMode) {
                param.setClusterHost(host);
            }
            String paramStr = Base64.getUrlEncoder().encodeToString(JsonUtils.toJsonBytes(param));
            String url = loginHost + "/jarboot/upload/ws?params=" + paramStr;
            url += "&accessToken=" + proxy.getToken();
            if (clusterMode) {
                url += "&Access-Cluster-Host=" + URLEncoder.encode(runtimeInfo.getHost(), StandardCharsets.UTF_8.name());
            }
            latch = new CountDownLatch(1);
            session = container.connectToServer(this, URI.create(url));
            latch.await();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (Exception e) {
            AnsiLog.error(e);
        } finally {
            latch = null;
            connLock.unlock();
        }
    }

    private synchronized void sendFile() {
        lock.lock();
        try (InputStream os = FileUtils.openInputStream(uploadFile)) {
            byte[] data = new byte[4000];
            int sendCount = 0;
            if (uploadSize > 0) {
                os.skip(uploadSize);
            }

            while (true) {
                int len = os.read(data);
                if (len <= 0 || cancel) {
                    break;
                }
                if (sendCount % SEND_COUNT_ONCE == 0) {
                    this.wait(5000);
                }
                session.getBasicRemote().sendBinary(java.nio.ByteBuffer.wrap(data, 0, len));
                if (sendCount % 10 == 0) {
                    Thread.yield();
                }
                sendCount++;
                uploadSize += len;
                updateLocal();
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            finishOne();
        } catch (Exception e) {
            AnsiLog.error(e);
            finishOne();
        } finally {
            lock.unlock();
        }
    }


    @Override
    public void cancel() {
        cancel = true;
        finishOne();
    }

    @OnOpen
    public void onOpen() {
        // ignored
    }

    @OnMessage
    public void onMessage(String message) {
        JsonNode json = JsonUtils.readAsJsonNode(message);
        if (null == json) {
            return;
        }
        uploadSize = json.get("uploadSize").asLong(0);
        if (null == bar) {
            startUpload();
        } else {
            updateProgress();
        }
    }

    private synchronized void startUpload() {
        totalSize = uploadFile.length();
        AnsiLog.println("Uploading {}...", uploadFile.getName());
        bar = new UploadProgressBar(uploadFile.getName(), totalSize, System.out);
        bar.start();
        JarbootThreadFactory.createThreadFactory("deploy-").newThread(this::sendFile).start();
    }

    @OnClose
    public void onClosed(Session session) {
        updateProgress();
        // 连接可能提前关闭（上传未完成），此时也要收尾进度条：停止刷新线程并换行
        closeBar();
        finishOne();
    }

    @OnError
    public void onFailure(Throwable t) {
        updateProgress();
        closeBar();
        AnsiLog.error(t);
        finishOne();
    }

    private synchronized void updateProgress() {
        this.notifyAll();
        try {
            UploadProgressBar temp = bar;
            if (null != temp) {
                temp.stepTo(uploadSize);
                if (uploadSize >= totalSize) {
                    closeBar();
                    finishOne();
                }
            }
        } catch (Exception e) {
            // ignore
        }
    }

    /** 收尾进度条（幂等）：停止刷新线程并换行，保证后续输出不被覆盖 */
    private synchronized void closeBar() {
        final UploadProgressBar temp = bar;
        bar = null;
        if (null != temp) {
            temp.close();
        }
    }

    private void updateLocal() {
        try {
            UploadProgressBar temp = bar;
            if (null != temp) {
                temp.stepTo(uploadSize);
            }
        } catch (Exception e) {
            // ignore
        }
    }

    private void finishOne() {
        CountDownLatch temp = latch;
        if (null != temp) {
            temp.countDown();
            latch = null;
        }
    }
}
