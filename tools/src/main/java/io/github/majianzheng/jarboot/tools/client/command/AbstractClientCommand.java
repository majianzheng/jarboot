package io.github.majianzheng.jarboot.tools.client.command;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.majianzheng.jarboot.api.cmd.annotation.Description;
import io.github.majianzheng.jarboot.api.cmd.annotation.Name;
import io.github.majianzheng.jarboot.api.cmd.annotation.Summary;
import io.github.majianzheng.jarboot.api.pojo.ServerRuntimeInfo;
import io.github.majianzheng.jarboot.client.ClientProxy;
import io.github.majianzheng.jarboot.client.ClusterOperator;
import io.github.majianzheng.jarboot.common.AnsiLog;
import io.github.majianzheng.jarboot.common.JarbootException;
import io.github.majianzheng.jarboot.common.utils.StringUtils;
import io.github.majianzheng.jarboot.tools.client.ClientCommandRegistry;
import io.github.majianzheng.jarboot.tools.client.TerminalSession;
import io.github.majianzheng.jarboot.tools.client.help.CommandMeta;
import io.github.majianzheng.jarboot.tools.client.help.HelpText;

/**
 * 客户端命令
 * @author majianzheng
 */
public abstract class AbstractClientCommand {
    /** 非交互输出时的表格宽度（字符） */
    private static final int DEFAULT_TABLE_WIDTH = 120;
    private static final ObjectMapper JSON_MAPPER = new ObjectMapper();

    protected String loginHost;
    protected String name;
    protected ClusterOperator client;
    protected TerminalSession session;
    protected ClientProxy proxy;
    protected boolean clusterMode;
    protected ServerRuntimeInfo runtimeInfo;
    /** 是否以 JSON 输出结果（供程序/AI 解析），否则输出面向人的表格或文本 */
    protected boolean json;

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    /**
     * 设置输出格式。
     * @param json 为 true 时以 JSON 输出
     */
    public void setJson(boolean json) {
        this.json = json;
    }

    public void setClient(ClusterOperator client) {
        this.client = client;
    }

    public void setClientProxy(ClientProxy proxy) {
        this.proxy = proxy;
    }

    public void setLoginHost(String loginHost) {
        this.loginHost = loginHost;
    }

    /**
     * 注入终端会话（交互输入、历史、宽度）。
     * @param session 会话
     */
    public void setSession(TerminalSession session) {
        this.session = session;
    }

    public void setClusterMode(boolean clusterMode) {
        this.clusterMode = clusterMode;
    }
    public void setRuntimeInfo(ServerRuntimeInfo runtimeInfo) {
        this.runtimeInfo = runtimeInfo;
    }

    /**
     * 执行命令
     */
    public abstract void run();

    /**
     * 取消命令
     */
    public abstract void cancel();

    public void printHelp() {
        this.printHelp(this.getClass());
    }

    protected String withDefault(String str) {
        return StringUtils.isEmpty(str) ? "-" : str;
    }

    protected String withDefault(String str, String defaultStr) {
        if (null == defaultStr) {
            defaultStr = "-";
        }
        return StringUtils.isEmpty(str) ? defaultStr : str;
    }

    protected void println(String str) {
        AnsiLog.println(str);
    }

    /**
     * 以 JSON 输出一行结构化数据（{@code --json} 模式下使用）。
     * @param data 数据对象，由 Jackson 序列化
     */
    protected void printlnJson(Object data) {
        try {
            System.out.println(JSON_MAPPER.writeValueAsString(data));
        } catch (JsonProcessingException e) {
            throw new JarbootException("序列化结果失败", e);
        }
    }

    /**
     * 表格渲染宽度。终端宽度需要向终端控制序列查询，会与用户输入争夺标准输入，
     * 故手搓实现固定使用默认宽度；仅影响表格排版。
     * @return 宽度（字符数）
     */
    protected int tableWidth() {
        return DEFAULT_TABLE_WIDTH;
    }

    /**
     * 输出本命令（或指定命令类）的完整帮助：用法、参数、选项、示例、退出码。
     * 帮助内容由命令定义自动生成。
     * @param cls 命令类
     */
    protected void printHelp(Class<?> cls) {
        final Name cmd = cls.getAnnotation(Name.class);
        final CommandMeta meta = ClientCommandRegistry.find(null == cmd ? name : cmd.value());
        println(null == meta ? HelpText.renderCommand(CommandMeta.of(name, cls)) : HelpText.renderCommand(meta));
    }

    /**
     * 标记本次调用失败，使进程以非零退出码结束。
     * 命令在业务上未达成目标时调用（如等待超时、目标不存在），而不是只打印提示后正常返回；
     * 否则调用方（尤其是程序与 AI）会因退出码为 0 而误判为成功。
     * @param message 失败原因
     * @return 不会被返回，写法上允许 {@code throw failed(...);} 以便调用处直接结束流程
     */
    protected JarbootException failed(String message) {
        return new JarbootException(message);
    }
}
