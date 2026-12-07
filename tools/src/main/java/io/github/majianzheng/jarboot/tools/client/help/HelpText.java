package io.github.majianzheng.jarboot.tools.client.help;

import io.github.majianzheng.jarboot.common.utils.StringUtils;

import java.util.List;

/**
 * 面向人的帮助文本渲染。输出不依赖终端宽度，重定向到文件或管道时同样可读。
 * @author majianzheng
 */
public final class HelpText {

    private static final String INDENT = "  ";
    private static final int OPTION_COLUMN = 26;

    private HelpText() {
    }

    /**
     * 渲染命令清单。
     * @param commands 全部命令的元数据（已按名称排序）
     * @return 帮助文本
     */
    public static String renderOverview(List<CommandMeta> commands) {
        final StringBuilder sb = new StringBuilder(2048);
        sb.append("Jarboot 命令行客户端。管理服务生命周期，并对 Java 进程执行在线诊断。\n\n");
        sb.append("用法：client-cli [连接与认证选项] <命令> [命令选项] [参数]\n");
        sb.append("      client-cli \"<命令> [选项] ; <命令> [选项]\"    一次执行多条命令，以分号分隔\n\n");
        sb.append("命令：\n");
        int width = 0;
        for (CommandMeta meta : commands) {
            width = Math.max(width, meta.getName().length());
        }
        for (CommandMeta meta : commands) {
            sb.append(INDENT).append(pad(meta.getName(), width)).append("   ")
                    .append(firstLine(meta.getSummary())).append('\n');
        }
        sb.append('\n');
        sb.append("通用选项（所有命令均可使用）：\n");
        for (CommandMeta.Param option : CommandMeta.COMMON_OPTIONS) {
            sb.append(formatOption("-" + option.getShortName(), " --" + option.getName(), false, option.getDescription()));
        }
        sb.append('\n');
        sb.append("示例：\n");
        sb.append(INDENT).append("client-cli help                         查看本帮助\n");
        sb.append(INDENT).append("client-cli help service                 查看 service 命令的详细帮助\n");
        sb.append(INDENT).append("client-cli help --json                  以 JSON 输出全部命令定义（供程序解析）\n");
        sb.append(INDENT).append("client-cli service --json               以 JSON 输出 service 命令的定义\n");
        sb.append(INDENT).append("client-cli -h 10.0.0.1:9899 -u jarboot -p *** list\n");
        sb.append(INDENT).append("client-cli \"list ; service status demo\"\n");
        sb.append('\n');
        sb.append("退出码：\n");
        appendExitCodes(sb);
        return sb.toString();
    }

    /**
     * 渲染单个命令的详细帮助。
     * @param meta 命令元数据
     * @return 帮助文本
     */
    public static String renderCommand(CommandMeta meta) {
        final StringBuilder sb = new StringBuilder(2048);
        sb.append(meta.getName()).append(" — ").append(firstLine(meta.getSummary())).append("\n\n");
        sb.append("用法：").append(meta.usage()).append("\n\n");
        if (!meta.getArguments().isEmpty()) {
            sb.append("参数：\n");
            int width = 0;
            for (CommandMeta.Param argument : meta.getArguments()) {
                width = Math.max(width, argument.getName().length());
            }
            for (CommandMeta.Param argument : meta.getArguments()) {
                sb.append(INDENT).append(pad(argument.getName(), width)).append("   ")
                        .append(firstLine(argument.getDescription()));
                if (!argument.isRequired()) {
                    sb.append("（可选");
                    if (null != argument.getDefaultValue()) {
                        sb.append("，默认 ").append(argument.getDefaultValue());
                    }
                    sb.append("）");
                }
                if (!argument.getChoices().isEmpty()) {
                    sb.append("  取值：").append(String.join(" | ", argument.getChoices()));
                }
                sb.append('\n');
            }
            sb.append('\n');
        }
        if (!meta.getOptions().isEmpty()) {
            sb.append("选项：\n");
            for (CommandMeta.Param option : meta.getOptions()) {
                final String left = null == option.getShortName()
                        ? "    --" + option.getName()
                        : "-" + option.getShortName() + ", --" + option.getName();
                sb.append(formatOption(left, null, option.isRequired(), describe(option)));
            }
            sb.append('\n');
        }
        sb.append("通用选项：\n");
        for (CommandMeta.Param option : CommandMeta.COMMON_OPTIONS) {
            sb.append(formatOption("-" + option.getShortName(), " --" + option.getName(), false, option.getDescription()));
        }
        sb.append('\n');
        if (!meta.getExamples().isEmpty()) {
            sb.append("示例：\n");
            for (String example : meta.getExamples()) {
                sb.append(INDENT).append(example).append('\n');
            }
            sb.append('\n');
        }
        sb.append("退出码：\n");
        appendExitCodes(sb);
        return sb.toString();
    }

    /**
     * 用法错误的提示：先给出错因，再提示如何获取帮助，不输出堆栈。
     * @param message 错误原因
     * @param command 出错的命令名，可为 null
     * @return 提示文本
     */
    public static String usageError(String message, String command) {
        final StringBuilder sb = new StringBuilder(256);
        sb.append("用法错误：").append(message).append('\n');
        if (StringUtils.isEmpty(command)) {
            sb.append("运行 client-cli help 查看可用命令，或 client-cli help --json 查看机器可读的命令定义。\n");
        } else {
            sb.append("运行 client-cli help ").append(command).append(" 查看该命令的用法。\n");
        }
        return sb.toString();
    }

    private static void appendExitCodes(StringBuilder sb) {
        sb.append(INDENT).append(CommandMeta.EXIT_SUCCESS).append("  成功\n");
        sb.append(INDENT).append(CommandMeta.EXIT_FAILURE).append("  执行失败（服务端返回失败、超时或运行出错）\n");
        sb.append(INDENT).append(CommandMeta.EXIT_USAGE).append("  用法错误（未知命令或选项、缺少必填参数），请求未发往服务端\n");
        sb.append(INDENT).append(CommandMeta.EXIT_AUTH).append("  登录失败（未提供认证信息、认证错误或服务端不可达）\n");
    }

    private static String describe(CommandMeta.Param option) {
        final StringBuilder sb = new StringBuilder(firstLine(option.getDescription()));
        if (option.isRequired()) {
            sb.append("（必填）");
        }
        if (null != option.getDefaultValue()) {
            sb.append("（默认 ").append(option.getDefaultValue()).append("）");
        }
        if (!option.getChoices().isEmpty()) {
            sb.append("  取值：").append(String.join(" | ", option.getChoices()));
        }
        return sb.toString();
    }

    private static String formatOption(String left, String second, boolean required, String description) {
        final StringBuilder sb = new StringBuilder(128);
        sb.append(INDENT).append(left);
        if (null != second) {
            sb.append(second);
        }
        if (required) {
            sb.append(" <value>");
        }
        final String desc = (required ? "（必填）" : "") + description;
        final int used = 2 + left.length() + (null == second ? 0 : second.length()) + (required ? 8 : 0);
        if (used + 2 > OPTION_COLUMN) {
            sb.append('\n').append(StringUtils.repeat(' ', OPTION_COLUMN));
        } else {
            sb.append(StringUtils.repeat(' ', OPTION_COLUMN - used));
        }
        sb.append(desc).append('\n');
        return sb.toString();
    }

    private static String firstLine(String text) {
        if (StringUtils.isEmpty(text)) {
            return StringUtils.EMPTY;
        }
        for (String line : text.split("\\r?\\n")) {
            if (!line.trim().isEmpty()) {
                return line.trim();
            }
        }
        return StringUtils.EMPTY;
    }

    /** 右侧补空格到指定宽度（按字符计） */
    private static String pad(String text, int width) {
        if (text.length() >= width) {
            return text;
        }
        return text + StringUtils.repeat(' ', width - text.length());
    }
}
