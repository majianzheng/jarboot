package io.github.majianzheng.jarboot.tools.client.command;

import io.github.majianzheng.jarboot.api.cmd.annotation.Argument;
import io.github.majianzheng.jarboot.api.cmd.annotation.Description;
import io.github.majianzheng.jarboot.api.cmd.annotation.Name;
import io.github.majianzheng.jarboot.api.cmd.annotation.Summary;
import io.github.majianzheng.jarboot.common.utils.OSUtils;
import io.github.majianzheng.jarboot.common.utils.StringUtils;
import io.github.majianzheng.jarboot.tools.client.ClientCommandBuilder;
import io.github.majianzheng.jarboot.tools.client.ClientCommandRegistry;
import io.github.majianzheng.jarboot.tools.client.InnerConsole;
import io.github.majianzheng.jarboot.tools.client.help.CliExamples;
import io.github.majianzheng.jarboot.tools.client.help.CommandMeta;
import io.github.majianzheng.jarboot.tools.client.help.HelpJson;
import io.github.majianzheng.jarboot.tools.client.help.HelpText;

/**
 * help 命令：显示全部命令或指定命令的帮助。内容由命令定义自动生成。
 * @author majianzheng
 */
@Name("help")
@Summary("显示命令帮助。列出全部命令，或查看指定命令的用法、参数、选项与示例")
@Description("帮助内容根据命令定义自动生成，与实际行为保持一致。加 --json 输出机器可读的命令定义。")
@CliExamples({"help", "help service", "help --json", "help deploy --json"})
public class ClientHelpCommand extends AbstractClientCommand {
    private String cmd;

    @Argument(index = 0, argName = "command", required = false)
    @Description("要查看的命令名；省略则列出全部命令")
    public void setCmd(String cmd) {
        this.cmd = cmd;
    }

    @Override
    public void run() {
        if (StringUtils.isEmpty(cmd)) {
            println(json ? HelpJson.renderOverview(ClientCommandRegistry.all())
                    : HelpText.renderOverview(ClientCommandRegistry.all()));
            return;
        }
        final CommandMeta meta = ClientCommandRegistry.find(cmd);
        if (null != meta) {
            println(json ? HelpJson.renderCommand(meta) : HelpText.renderCommand(meta));
            return;
        }
        // 交互模式下未注册的名字可能是系统命令，交给系统的 help/man
        if (null != session && session.isRealConsole()) {
            InnerConsole.getInstance().exec((OSUtils.isWindows() ? "help " : "man ") + cmd);
            return;
        }
        throw new ClientCommandBuilder.UsageException("未知的命令：" + cmd, cmd);
    }
    @Override
    public void cancel() {
        // 帮助命令是即时完成的，无需取消
    }
}
