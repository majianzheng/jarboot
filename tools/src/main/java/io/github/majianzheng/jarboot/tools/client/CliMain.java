package io.github.majianzheng.jarboot.tools.client;

import io.github.majianzheng.jarboot.api.constant.CommonConst;
import io.github.majianzheng.jarboot.common.utils.BannerUtils;
import io.github.majianzheng.jarboot.common.utils.CommandCliParser;
import io.github.majianzheng.jarboot.common.utils.StringUtils;
import io.github.majianzheng.jarboot.tools.client.help.CommandMeta;
import io.github.majianzheng.jarboot.tools.client.help.HelpJson;
import io.github.majianzheng.jarboot.tools.client.help.HelpText;
import io.github.majianzheng.jarboot.tools.common.Utils;

import java.util.ArrayList;
import java.util.List;

/**
 * CLI 启动流程：帮助输出、顶层参数解析、命令校验、登录、执行。
 * <p>
 * 与 AI 对接的约定：
 * <ul>
 *   <li>{@code --help} 在解析命令参数之前处理，不需要登录、不创建终端、不打印 banner；</li>
 *   <li>未知命令、缺少必填参数等本地即可判定的用法错误，在登录之前报出，退出码 {@link CommandMeta#EXIT_USAGE}；</li>
 *   <li>非交互调用（标准输入不是终端）且认证信息不全时直接报错，不会等待输入；</li>
 *   <li>退出码见 {@link CommandMeta}。</li>
 * </ul>
 * @author majianzheng
 */
public final class CliMain {

    private static final String TOKEN_ENV = "JARBOOT_TOKEN";
    private static final String USER_ENV = "JARBOOT_USER";
    private static final String PWD_ENV = "JARBOOT_PWD";

    private CliMain() {
    }

    /**
     * 执行 CLI 并返回进程退出码。
     * @param args 原始命令行参数
     * @return 退出码，见 {@link CommandMeta}
     */
    public static int run(String[] args) {
        // 调用方可能传入 null（如经反射调用），统一规范化，后续逻辑不再判空
        final String[] safeArgs = null == args ? new String[0] : args;

        // 1. 帮助请求：只看参数本身，不解析命令、不登录、不建终端、不打印 banner，输出干净且可重定向
        if (hasFlag(safeArgs, CommandMeta.HELP_SHORT)) {
            return printHelp(safeArgs);
        }

        // 2. 解析顶层连接/认证选项
        final JarbootClientCli cli = new JarbootClientCli();
        final boolean json = hasFlag(safeArgs, CommandMeta.JSON_SHORT) || jsonFlagInsideCommand(safeArgs);
        cli.setJson(json);
        // --json 只用于切换输出格式，顶层未把它声明为选项，交给参数解析器前必须剔除
        final String[] businessArgs = json ? removeFlag(safeArgs, CommandMeta.JSON_SHORT) : safeArgs;
        try {
            new CommandCliParser(businessArgs, cli).postConstruct();
        } catch (RuntimeException e) {
            printUsageError(e.getMessage(), null, json);
            return CommandMeta.EXIT_USAGE;
        }
        applyEnvironment(cli);
        cli.resolveMode();

        Utils.getJarbootHome();

        // 4. 解析并校验要执行的命令（不执行）。未知命令、缺少必填参数、取值不合法等
        //    本地即可判定的错误在此报出，不该让调用方先拿到一个"登录失败"。
        //    help 命令是纯本地操作，也不需要登录。
        final int localCode = cli.prepare(json);
        if (CommandMeta.EXIT_SUCCESS != localCode) {
            return localCode;
        }
        if (cli.isFinished()) {
            // 全部是帮助类命令，已在本地输出完毕
            return cli.exitCode();
        }

        if (!json) {
            BannerUtils.print();
        }
        // 5. 登录；非交互调用不提示输入
        final int loginCode = cli.login(json);
        if (CommandMeta.EXIT_SUCCESS != loginCode) {
            return loginCode;
        }
        // 6. 执行
        return cli.execute(json);
    }

    /**
     * 输出帮助并返回退出码。
     * @param args 原始参数
     * @return 退出码
     */
    private static int printHelp(String[] args) {
        final boolean json = hasFlag(args, CommandMeta.JSON_SHORT) || jsonFlagInsideCommand(args);
        final String topic = helpTopic(args);
        if (StringUtils.isNotEmpty(topic)) {
            final CommandMeta meta = ClientCommandRegistry.find(topic);
            System.out.println(json ? HelpJson.renderCommand(meta) : HelpText.renderCommand(meta));
            return CommandMeta.EXIT_SUCCESS;
        }
        final List<CommandMeta> all = ClientCommandRegistry.all();
        System.out.println(json ? HelpJson.renderOverview(all) : HelpText.renderOverview(all));
        return CommandMeta.EXIT_SUCCESS;
    }

    /**
     * 帮助请求的主题：{@code --help list} 或 {@code list --help} 中的命令名，两种写法都支持。
     * <p>只有是已注册命令名的参数才视为主题。选项的值（如 {@code -h 10.0.0.1:9899} 中的地址）
     * 同样不以连字符开头，不能仅凭"非选项"就认定为主题，否则会把地址误报为未知命令。
     * @param args 参数
     * @return 命令名；没有则为 null，表示显示总览
     */
    static String helpTopic(String[] args) {
        if (null == args) {
            return null;
        }
        final List<String> candidates = new ArrayList<>(2);
        for (int i = 0; i < args.length; i++) {
            if (CommandMeta.HELP_SHORT.equalsIgnoreCase(plainFlag(args[i]))) {
                for (int j = i + 1; j < args.length; j++) {
                    final String after = plainArg(args[j]);
                    if (null != after && ClientCommandRegistry.isCommand(after)) {
                        candidates.add(after);
                    }
                }
                break;
            }
        }
        for (String arg : args) {
            final String before = plainArg(arg);
            if (null != before && ClientCommandRegistry.isCommand(before)) {
                candidates.add(before);
            }
        }
        // 优先取 --help 之后的命令名，其次取之前的
        return candidates.isEmpty() ? null : candidates.get(0);
    }

    /**
     * 参数中是否出现指定开关（{@code -name} 或 {@code --name}，大小写不敏感）。
     * @param args 参数
     * @param name 开关名，不带连字符
     * @return 是否出现
     */
    static boolean hasFlag(String[] args, String name) {
        if (null == args || null == name) {
            return false;
        }
        for (String arg : args) {
            if (name.equalsIgnoreCase(plainFlag(arg))) {
                return true;
            }
        }
        return false;
    }

    /**
     * 命令字符串（以一个参数传入的整条命令，如 {@code "service status --json"}）内部是否含 {@code --json} 开关。
     * <p>当用户把命令用引号整体传入时（如 {@code client-cli "service status --json"}），顶层是以单个参数呈现，
     * {@link #hasFlag} 只按参数前缀判断，无法识别命令内部的 {@code --json}。这里用命令解析器的分词规则
     * 检查命令字符串内的开关，保证 {@code --json} 能穿透到输出格式。
     * @param args 参数
     * @return 是否含 --json
     */
    static boolean jsonFlagInsideCommand(String[] args) {
        if (null == args) {
            return false;
        }
        for (String arg : args) {
            if (null == arg || arg.trim().startsWith("-")) {
                continue;
            }
            for (String token : CommandCliParser.splitArgs(arg)) {
                if (CommandMeta.JSON_SHORT.equalsIgnoreCase(plainFlag(token))) {
                    return true;
                }
            }
        }
        return false;
    }

    /** 以连字符开头时返回去掉连字符后的名字，否则返回 null */
    private static String plainFlag(String arg) {
        if (null == arg || !arg.trim().startsWith("-")) {
            return null;
        }
        return StringUtils.trimLeadingCharacter(arg.trim(), '-');
    }

    /** 既非空、也不以连字符开头的参数 */
    private static String plainArg(String arg) {
        if (null == arg || arg.trim().isEmpty() || arg.trim().startsWith("-")) {
            return null;
        }
        return arg.trim();
    }

    /**
     * 从参数数组中剔除指定开关，其余参数原样保留、顺序不变。
     * <p>用于 {@code --json} 这类只影响输出格式、不属于任何命令业务参数的开关。
     * 它可能出现在任意位置（{@code --json list}、{@code list --json} 均合法）。
     * @param args 参数数组
     * @param flag 开关名，不带连字符
     * @return 剔除后的新数组；未出现时原样返回
     */
    static String[] removeFlag(String[] args, String flag) {
        if (null == args || null == flag) {
            return args;
        }
        boolean found = false;
        for (String arg : args) {
            if (flag.equalsIgnoreCase(plainFlag(arg))) {
                found = true;
                break;
            }
        }
        if (!found) {
            return args;
        }
        final List<String> kept = new ArrayList<>(args.length);
        for (String arg : args) {
            if (!flag.equalsIgnoreCase(plainFlag(arg))) {
                kept.add(arg);
            }
        }
        return kept.toArray(new String[0]);
    }

    /**
     * 命令行未显式给出的连接/认证信息，从环境变量补齐。
     * @param cli CLI 实例
     */
    static void applyEnvironment(JarbootClientCli cli) {
        if (StringUtils.isEmpty(cli.host)) {
            cli.host = System.getenv(CommonConst.JARBOOT_HOST_ENV);
            if (StringUtils.isEmpty(cli.host)) {
                cli.host = "127.0.0.1:9899";
            }
        }
        if (StringUtils.isEmpty(cli.token)) {
            cli.token = System.getenv(TOKEN_ENV);
        }
        if (StringUtils.isEmpty(cli.username)) {
            cli.username = System.getenv(USER_ENV);
        }
        if (StringUtils.isEmpty(cli.password)) {
            cli.password = System.getenv(PWD_ENV);
        }
    }

    /**
     * 输出用法错误。
     * @param message 原因
     * @param command 相关命令名，可为 null
     * @param json   是否输出 JSON
     */
    static void printUsageError(String message, String command, boolean json) {
        System.err.println(json ? HelpJson.usageError(message, command) : HelpText.usageError(message, command));
    }
}
