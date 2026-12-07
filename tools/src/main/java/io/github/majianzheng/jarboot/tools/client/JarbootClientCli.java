package io.github.majianzheng.jarboot.tools.client;

import io.github.majianzheng.jarboot.api.cmd.annotation.Argument;
import io.github.majianzheng.jarboot.api.cmd.annotation.Description;
import io.github.majianzheng.jarboot.api.cmd.annotation.Option;
import io.github.majianzheng.jarboot.api.event.JarbootEvent;
import io.github.majianzheng.jarboot.api.event.Subscriber;
import io.github.majianzheng.jarboot.api.event.TaskLifecycleEvent;
import io.github.majianzheng.jarboot.api.pojo.ServerRuntimeInfo;
import io.github.majianzheng.jarboot.client.ClientProxy;
import io.github.majianzheng.jarboot.client.ClusterOperator;
import io.github.majianzheng.jarboot.common.AnsiLog;
import io.github.majianzheng.jarboot.common.utils.StringUtils;
import io.github.majianzheng.jarboot.tools.client.command.AbstractClientCommand;
import io.github.majianzheng.jarboot.tools.client.command.ClientHelpCommand;
import io.github.majianzheng.jarboot.tools.client.help.CommandMeta;
import io.github.majianzheng.jarboot.tools.client.help.HelpJson;
import io.github.majianzheng.jarboot.tools.client.help.HelpText;

import java.util.ArrayList;
import java.util.List;

/**
 * 客户端命令行工具。启动流程见 {@link CliMain}，本类负责解析命令、登录并执行。
 * <p>
 * 执行分为两阶段：{@link #prepare} 解析并校验全部命令（不连接服务端），
 * {@link #execute} 在登录后依次执行。这样未知命令、缺少参数等本地即可判定的错误
 * 会在登录之前以退出码 2 报出，而不是让调用方先看到"登录失败"。
 * <p>
 * 交互模式的输入由 {@link TerminalSession} 提供（纯 JDK 实现，无原生库）。
 * @author jianzhengma
 */
@SuppressWarnings({"java:S106", "java:S135"})
public class JarbootClientCli implements Subscriber<TaskLifecycleEvent> {
    /** 顶层连接/认证选项的定义，由本类上的注解解析而来，供帮助输出使用 */
    public static final List<CommandMeta.Param> GLOBAL_OPTIONS =
            CommandMeta.of("client-cli", JarbootClientCli.class).getOptions();
    /** 交互模式下的提示符 */
    private static final String PROMPT = "jarboot$> ";
    String host;
    String username;
    String password;
    String token;
    TerminalSession session;
    ClientProxy proxy;
    ClusterOperator client;
    ServerRuntimeInfo runtimeInfo;
    private String bash;
    /** 是否以 JSON 输出结果 */
    private boolean json;
    /** 是否交互模式：未给出命令。非交互调用（含 AI 通过管道调用）不会等待输入 */
    private boolean interactive;
    /** prepare 阶段解析完成、等待登录后执行的命令 */
    private final List<AbstractClientCommand> pending = new ArrayList<>(4);
    /** 是否已在 prepare 阶段完成（无需登录，如只有 help 命令） */
    private boolean finished;
    /** prepare 阶段完成时的退出码 */
    private int exitCode = CommandMeta.EXIT_SUCCESS;
    /** 执行过程中是否有命令失败 */
    private volatile boolean failed;

    @Option(shortName = "h", longName = "host")
    @Description("Jarboot 服务地址，如 127.0.0.1:9899。未指定时读取环境变量 JARBOOT_HOST，默认 127.0.0.1:9899")
    public void setHost(String host) {
        this.host = host;
    }

    @Option(shortName = "u", longName = "user")
    @Description("登录用户名。未指定时读取环境变量 JARBOOT_USER；交互模式下未提供会提示输入")
    public void setUsername(String username) {
        this.username = username;
    }

    @Option(shortName = "p", longName = "password")
    @Description("登录密码。未指定时读取环境变量 JARBOOT_PWD；交互模式下未提供会提示输入")
    public void setPassword(String password) {
        this.password = password;
    }

    @Option(shortName = "token", longName = "token")
    @Description("Open API 访问令牌，优先于用户名密码。未指定时读取环境变量 JARBOOT_TOKEN")
    public void setToken(String token) {
        this.token = token;
    }

    @Argument(argName = "command", index = 0, required = false)
    @Description("要执行的命令。省略则进入交互模式；多条命令以分号分隔并整体放在引号内")
    public void setAction(String bash) {
        this.bash = bash;
    }

    public static void main(String[] args) {
        System.exit(CliMain.run(args));
    }

    /**
     * 设置输出格式。
     * @param json 为 true 时以 JSON 输出
     */
    public void setJson(boolean json) {
        this.json = json;
    }

    /**
     * 是否以 JSON 输出结果。
     * @return 是否 JSON
     */
    public boolean isJson() {
        return json;
    }

    /**
     * 是否交互模式（未给出命令参数）。
     * @return 是否交互模式
     */
    public boolean isInteractive() {
        return interactive;
    }

    /**
     * 判定运行模式：未给出命令即交互模式（读取标准输入；标准输入被重定向时自然变为逐行处理）。
     * 须在顶层参数解析完成后调用，后续步骤都依赖这一判定。
     */
    public void resolveMode() {
        this.interactive = StringUtils.isEmpty(bash);
        this.session = TerminalSession.open();
    }

    /**
     * 第一阶段：解析并校验要执行的命令，不连接服务端。
     * <ul>
     *   <li>非交互模式下每条命令都会被解析校验，任何一条有用法错误即返回 {@link CommandMeta#EXIT_USAGE}；</li>
     *   <li>{@code help} 命令是纯本地操作，在此直接输出并标记完成；</li>
     *   <li>交互模式没有待解析的命令，只做模式判定。</li>
     * </ul>
     * @param jsonOutput 是否以 JSON 输出
     * @return 退出码；可以继续（登录后执行）时为 {@link CommandMeta#EXIT_SUCCESS}
     */
    int prepare(boolean jsonOutput) {
        this.json = jsonOutput;
        if (interactive) {
            return CommandMeta.EXIT_SUCCESS;
        }
        if (StringUtils.isEmpty(bash)) {
            CliMain.printUsageError("未提供要执行的命令", null, json);
            return CommandMeta.EXIT_USAGE;
        }
        boolean onlyHelp = true;
        for (String line : StringUtils.toLines(bash)) {
            for (String commandLine : StringUtils.tokenizeToStringArray(line, ";")) {
                if (StringUtils.isEmpty(commandLine)) {
                    continue;
                }
                final AbstractClientCommand command;
                try {
                    command = ClientCommandBuilder.build(commandLine, this);
                } catch (ClientCommandBuilder.UsageException e) {
                    CliMain.printUsageError(e.getMessage(), e.getCommand(), json);
                    return CommandMeta.EXIT_USAGE;
                }
                if (null == command) {
                    // 命令级 --help 已输出
                    finished = true;
                    continue;
                }
                if (command instanceof ClientHelpCommand) {
                    // help 不需要服务端：立即执行并视为已完成
                    try {
                        command.run();
                    } catch (ClientCommandBuilder.UsageException e) {
                        CliMain.printUsageError(e.getMessage(), e.getCommand(), json);
                        return CommandMeta.EXIT_USAGE;
                    }
                    finished = true;
                    continue;
                }
                onlyHelp = false;
                pending.add(command);
            }
        }
        if (finished && onlyHelp) {
            // 全部是帮助类命令，已在本地完成
            exitCode = CommandMeta.EXIT_SUCCESS;
        } else if (finished) {
            // 帮助与业务命令混用：帮助已输出，业务命令需登录后继续
            finished = false;
        }
        return CommandMeta.EXIT_SUCCESS;
    }

    /**
     * 是否已在 prepare 阶段完成，无需登录。
     * @return 是否已完成
     */
    boolean isFinished() {
        return finished;
    }

    /**
     * prepare 阶段完成时的退出码，仅当 {@link #isFinished()} 为 true 时有意义。
     * @return 退出码
     */
    int exitCode() {
        return exitCode;
    }

    /**
     * 登录并建立与服务端的连接。
     * @param jsonOutput 是否以 JSON 输出
     * @return 退出码，成功为 {@link CommandMeta#EXIT_SUCCESS}
     */
    int login(boolean jsonOutput) {
        this.json = jsonOutput;
        final boolean promptable = interactive && null != session && session.isRealConsole();
        if (StringUtils.isEmpty(token) && StringUtils.isEmpty(username) && StringUtils.isEmpty(password)) {
            if (!promptable) {
                // 非交互调用绝不等待输入：认证信息不全直接报错
                return authFailure("未提供认证信息。请通过 -token 或 -u 与 -p 指定，"
                        + "或设置环境变量 JARBOOT_TOKEN / JARBOOT_USER 与 JARBOOT_PWD");
            }
            username = prompt("username:", false, false);
        }
        if (StringUtils.isEmpty(token) && StringUtils.isEmpty(password)) {
            if (!promptable) {
                return authFailure("未提供密码。请通过 -p 指定，或设置环境变量 JARBOOT_PWD（也可改用 -token）");
            }
            password = prompt("password:", true, false);
        }
        try {
            if (StringUtils.isNotEmpty(token)) {
                proxy = ClientProxy.Factory.createClientProxy(host, token);
            } else {
                proxy = ClientProxy.Factory.createClientProxy(host, username, password);
            }
            runtimeInfo = proxy.getRuntimeInfo();
        } catch (Exception e) {
            return authFailure("登录失败：" + rootMessage(e));
        }
        if (!json) {
            AnsiLog.println("Login success, jarboot server version: {}, cluster: {}",
                    runtimeInfo.getVersion(), StringUtils.isNotEmpty(runtimeInfo.getHost()));
        }
        return CommandMeta.EXIT_SUCCESS;
    }

    /**
     * 第二阶段：执行 prepare 阶段解析出的命令（非交互），或进入交互循环。
     * @param jsonOutput 是否以 JSON 输出
     * @return 退出码，见 {@link CommandMeta}
     */
    int execute(boolean jsonOutput) {
        this.json = jsonOutput;
        client = new ClusterOperator(this.host, null, null);
        client.registerSubscriber(this);
        try {
            if (interactive) {
                interactiveLoop();
            } else {
                for (AbstractClientCommand command : pending) {
                    runCommand(command);
                }
            }
        } finally {
            try {
                client.deregisterSubscriber(this);
            } catch (Exception e) {
                // 进程即将退出，忽略
            }
        }
        return failed ? CommandMeta.EXIT_FAILURE : CommandMeta.EXIT_SUCCESS;
    }

    private void interactiveLoop() {
        InnerConsole.getInstance().init();
        AnsiLog.println("Diagnose command, try running `help`; `history` shows past commands.");
        final String prefix = StringUtils.isEmpty(runtimeInfo.getHost()) ? PROMPT : "cluster$> ";
        for (;;) {
            final String inputLine = session.readLine(prefix);
            if (null == inputLine) {
                // 输入结束（EOF / Ctrl+C 关闭 / 管道结束）
                break;
            }
            if (inputLine.isEmpty()) {
                continue;
            }
            if ("q".equals(inputLine) || "quit".equals(inputLine) || "exit".equals(inputLine) || "bye".equals(inputLine)) {
                break;
            }
            if (handleSessionCommand(inputLine)) {
                continue;
            }
            final String expanded = expandHistory(inputLine);
            if (null == expanded) {
                continue;
            }
            execute(expanded);
        }
    }

    /**
     * 处理会话级命令（历史相关），这些命令不进入命令分发。
     * @param line 用户输入
     * @return 是否为会话级命令（已处理）
     */
    private boolean handleSessionCommand(String line) {
        if ("history".equals(line) || "history -c".equals(line)) {
            // 会话命令本身不进入历史
            session.removeLastHistory();
        }
        if ("history".equals(line)) {
            final List<String> list = session.historyList();
            if (list.isEmpty()) {
                AnsiLog.println("（会话中还没有执行过命令）");
                return true;
            }
            for (int i = 0; i < list.size(); i++) {
                AnsiLog.println(String.format("%4d  %s", i + 1, list.get(i)));
            }
            return true;
        }
        if ("history -c".equals(line)) {
            session.clearHistory();
            AnsiLog.println("（历史已清空）");
            return true;
        }
        return false;
    }

    /**
     * 展开 {@code !n} / {@code !!} 形式的历史引用。
     * @param line 用户输入
     * @return 展开后的命令；无法展开时返回 null（已输出原因）
     */
    private String expandHistory(String line) {
        if (!line.startsWith("!")) {
            return line;
        }
        // 引用本身不留在历史中：readLine 已把它记入，这里移除，使 history 只保留真实命令
        session.removeLastHistory();
        if ("!!".equals(line)) {
            final String last = session.historyAt(-1);
            if (null == last) {
                AnsiLog.error("没有可重复执行的上一条命令");
                return null;
            }
            AnsiLog.println(last);
            return last;
        }
        if (line.matches("^!\\d+$")) {
            final int n = Integer.parseInt(line.substring(1));
            final String cmd = session.historyAt(n);
            if (null == cmd) {
                AnsiLog.error("历史中不存在第 " + n + " 条命令");
                return null;
            }
            AnsiLog.println(cmd);
            return cmd;
        }
        AnsiLog.error("无法识别的历史引用：" + line + "。支持 !!（上一条）、!n（第 n 条）、history（列出历史）");
        return null;
    }

    /**
     * 解析并执行交互输入的一条命令。
     * @param commandLine 命令行
     */
    private void execute(String commandLine) {
        final AbstractClientCommand command;
        try {
            command = ClientCommandBuilder.build(commandLine, this);
        } catch (ClientCommandBuilder.UsageException e) {
            AnsiLog.error(HelpText.usageError(e.getMessage(), e.getCommand()).trim());
            return;
        }
        if (null == command) {
            // 交互模式下不是已注册命令：已交给内嵌 shell
            return;
        }
        runCommand(command);
    }

    /**
     * 执行一条已解析的命令：注入运行时依赖后运行，并把失败反映到退出码。
     * @param command 命令实例
     */
    private void runCommand(AbstractClientCommand command) {
        ClientCommandBuilder.wire(command, this);
        try {
            command.run();
        } catch (Exception e) {
            failed = true;
            final String message = rootMessage(e);
            if (json) {
                System.err.println(HelpJson.commandFailure(command.getName(), message));
            } else {
                AnsiLog.error("{} 执行失败：{}", command.getName(), message);
            }
        }
    }

    /**
     * 交互提示输入。
     * @param promptText     提示文本
     * @param maskInput      是否掩码输入（密码）
     * @param recordHistory  是否记入历史（用户名、密码、历史引用不应记录）
     * @return 输入内容，输入流中断时为 null
     */
    private String prompt(String promptText, boolean maskInput, boolean recordHistory) {
        return session.readLine(promptText, maskInput, recordHistory);
    }

    /**
     * 输出登录失败信息。
     * @param message 原因
     * @return 退出码 {@link CommandMeta#EXIT_AUTH}
     */
    private int authFailure(String message) {
        if (json) {
            System.err.println(HelpJson.authFailure(message));
        } else {
            AnsiLog.error(message);
        }
        return CommandMeta.EXIT_AUTH;
    }

    /**
     * 取异常链最末端的可读信息，避免只得到一层包装异常的类名。
     * @param e 异常
     * @return 可读信息
     */
    static String rootMessage(Throwable e) {
        Throwable cur = e;
        while (null != cur.getCause() && cur.getCause() != cur) {
            cur = cur.getCause();
        }
        final String msg = cur.getMessage();
        return StringUtils.isEmpty(msg) ? cur.toString() : msg;
    }

    @Override
    public void onEvent(TaskLifecycleEvent event) {
        String name = StringUtils.isEmpty(event.getSetting().getHost())
                ? event.getSetting().getName() : (event.getSetting().getName() + "@" + event.getSetting().getHost());
        AnsiLog.println("{}: {}\n", name, event.getStatus());
    }

    @Override
    public Class<? extends JarbootEvent> subscribeType() {
        return TaskLifecycleEvent.class;
    }
}
