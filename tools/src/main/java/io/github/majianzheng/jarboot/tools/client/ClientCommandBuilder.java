package io.github.majianzheng.jarboot.tools.client;

import io.github.majianzheng.jarboot.api.cmd.annotation.Summary;
import io.github.majianzheng.jarboot.common.utils.CommandCliParser;
import io.github.majianzheng.jarboot.common.utils.StringUtils;
import io.github.majianzheng.jarboot.tools.client.command.AbstractClientCommand;
import io.github.majianzheng.jarboot.tools.client.help.CommandMeta;
import io.github.majianzheng.jarboot.tools.client.help.HelpJson;
import io.github.majianzheng.jarboot.tools.client.help.HelpText;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 命令构建器：把一行输入拆成命令名与参数，解析并校验参数，构建命令实例。
 * <p>
 * 命令清单来自 {@link ClientCommandRegistry}。
 * 构建分为两步：{@link #build} 只解析与校验参数，不依赖服务端连接，可在登录前完成，
 * 使本地即可判定的用法错误不必先经过登录；{@link #wire} 在登录后注入运行时依赖。
 * 用法错误以 {@link UsageException} 抛出，由调用方统一转换为帮助提示与退出码，不打印堆栈。
 * @author majianzheng
 */
public final class ClientCommandBuilder {
    private ClientCommandBuilder() {
    }

    /**
     * 用法错误：未知命令、未知选项、缺少必填参数、取值不合法等。请求不会发往服务端。
     */
    public static final class UsageException extends RuntimeException {
        private final String command;

        public UsageException(String message, String command) {
            super(message);
            this.command = command;
        }

        /** 出错的命令名；无法确定时为 null */
        public String getCommand() {
            return command;
        }
    }

    /**
     * 解析并校验一条命令行，构建命令实例（尚未注入运行时依赖，不可直接执行）。
     * @param commandLine 命令行，如 "service start demo"
     * @param cli         CLI 上下文（提供输出格式与交互模式）
     * @return 命令实例；命令级 {@code --help} 已输出帮助、或交互模式下该行不是已注册命令时返回 null
     * @throws UsageException 用法错误
     */
    public static AbstractClientCommand build(String commandLine, JarbootClientCli cli) {
        final int p = commandLine.indexOf(' ');
        final String name = (-1 == p ? commandLine : commandLine.substring(0, p)).trim().toLowerCase();
        final String args = -1 == p ? StringUtils.EMPTY : commandLine.substring(p + 1);

        if (!ClientCommandRegistry.isCommand(name)) {
            // 未注册命令：交互模式下交给内嵌 shell 执行；非交互模式是用法错误
            if (!cli.isInteractive()) {
                throw new UsageException("未知的命令：" + name, name);
            }
            return null;
        }
        // 命令级 --help / --json 不是命令的业务参数，必须在参数解析之前识别（解析器遇到未知选项会直接抛错）
        if (hasFlag(args, CommandMeta.HELP_SHORT)) {
            final CommandMeta meta = ClientCommandRegistry.find(name);
            System.out.println(cli.isJson() ? HelpJson.renderCommand(meta) : HelpText.renderCommand(meta));
            return null;
        }
        final boolean json = cli.isJson() || hasFlag(args, CommandMeta.JSON_SHORT);
        final String businessArgs = json ? removeFlag(args, CommandMeta.JSON_SHORT) : args;

        final Class<? extends AbstractClientCommand> cls = ClientCommandRegistry.commandClass(name);
        try {
            final AbstractClientCommand command = cls.getDeclaredConstructor().newInstance();
            command.setName(name);
            command.setJson(json);
            new CommandCliParser(businessArgs, command).postConstruct();
            return command;
        } catch (UsageException e) {
            // 用法错误原样抛出，避免丢失出错的命令名或重复包装
            throw e;
        } catch (Exception e) {
            // 反射构建失败、参数解析失败（未知选项、缺少必填参数）、取值校验失败等，统一作为用法错误
            throw new UsageException(rootMessage(e), name);
        }
    }

    /**
     * 为已解析的命令注入运行时依赖（服务端连接、代理、终端）。
     * @param command 命令实例
     * @param cli     CLI 上下文
     */
    public static void wire(AbstractClientCommand command, JarbootClientCli cli) {
        command.setClient(cli.client);
        command.setSession(cli.session);
        command.setClientProxy(cli.proxy);
        command.setLoginHost(cli.host);
        command.setClusterMode(null != cli.runtimeInfo && StringUtils.isNotEmpty(cli.runtimeInfo.getHost()));
        command.setRuntimeInfo(cli.runtimeInfo);
    }

    /**
     * 命令名到摘要的映射（按名称排序）。
     * @return 有序映射
     */
    public static Map<String, String> getAllCommandDescription() {
        final Map<String, String> sorted = new LinkedHashMap<>(16);
        for (CommandMeta meta : ClientCommandRegistry.all()) {
            final Summary summary = ClientCommandRegistry.commandClass(meta.getName()).getAnnotation(Summary.class);
            sorted.put(meta.getName(), null == summary ? StringUtils.EMPTY : summary.value());
        }
        return sorted;
    }

    /**
     * 命令行中是否出现指定开关。
     * @param args 命令行（不含命令名）
     * @param flag 开关名，不带连字符
     * @return 是否出现
     */
    static boolean hasFlag(String args, String flag) {
        for (String arg : CommandCliParser.splitArgs(args)) {
            if (arg.trim().startsWith("-") && flag.equalsIgnoreCase(StringUtils.trimLeadingCharacter(arg.trim(), '-'))) {
                return true;
            }
        }
        return false;
    }

    /**
     * 从命令行中去掉指定开关，其余内容原样保留。
     * @param args 命令行（不含命令名）
     * @param flag 开关名，不带连字符
     * @return 去掉该开关后的命令行
     */
    static String removeFlag(String args, String flag) {
        final StringBuilder sb = new StringBuilder(args.length());
        for (String arg : CommandCliParser.splitArgs(args)) {
            if (arg.trim().startsWith("-") && flag.equalsIgnoreCase(StringUtils.trimLeadingCharacter(arg.trim(), '-'))) {
                continue;
            }
            if (sb.length() > 0) {
                sb.append(' ');
            }
            // 含空白的参数用双引号包回去，保证再次解析时仍是一个整体
            final boolean quoted = arg.contains(" ");
            final String escaped = arg.replace("\\", "\\\\").replace("\"", "\\\"");
            sb.append(quoted ? "\"" + escaped + "\"" : arg);
        }
        return sb.toString();
    }

    private static String rootMessage(Throwable e) {
        Throwable cur = e;
        while (null != cur.getCause() && cur.getCause() != cur) {
            cur = cur.getCause();
        }
        final String msg = cur.getMessage();
        return StringUtils.isEmpty(msg) ? cur.toString() : msg;
    }
}
