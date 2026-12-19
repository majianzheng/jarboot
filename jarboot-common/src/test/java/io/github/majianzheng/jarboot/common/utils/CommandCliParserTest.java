package io.github.majianzheng.jarboot.common.utils;

import io.github.majianzheng.jarboot.api.cmd.annotation.Argument;
import org.junit.Assert;
import org.junit.Test;

import java.util.List;

/**
 * @author majianzheng
 */
public class CommandCliParserTest {

    /** 模拟顶层命令（如 client-cli）：只有一个 command 位置参数，接收整条命令字符串 */
    static class SingleArgumentCmd {
        String command;
        @Argument(argName = "command", index = 0, required = false)
        public void setCommand(String command) {
            this.command = command;
        }
    }

    @Test
    public void testSplitArgs() {
        List<String> list = CommandCliParser.splitArgs("abc def \"1 \\\"234 5\\\" \" xyz");
        Assert.assertEquals(4, list.size());
        Assert.assertEquals("abc", list.get(0));
        Assert.assertEquals("def", list.get(1));
        Assert.assertEquals("1 \\\"234 5\\\" ", list.get(2));
        Assert.assertEquals("xyz", list.get(3));

        list = CommandCliParser.splitArgs("abc def   xyz");
        Assert.assertEquals("abc", list.get(0));
        Assert.assertEquals("def", list.get(1));
        Assert.assertEquals("xyz", list.get(2));

        list = CommandCliParser.splitArgs("abc \"def   x yz\"");
        Assert.assertEquals("abc", list.get(0));
        Assert.assertEquals("def   x yz", list.get(1));

        list = CommandCliParser.splitArgs("abc \"def   x yz\" jarboot");
        Assert.assertEquals("abc", list.get(0));
        Assert.assertEquals("def   x yz", list.get(1));
        Assert.assertEquals("jarboot", list.get(2));


        list = CommandCliParser.splitArgs("   abc \"def   x yz\" jarboot    ");
        Assert.assertEquals("abc", list.get(0));
        Assert.assertEquals("def   x yz", list.get(1));
        Assert.assertEquals("jarboot", list.get(2));
    }

    @Test
    public void testExtraPositionalArgsAppendedToLastArgument() {
        // client-cli <cmd> <args>（不带引号）会把整条命令拆成多个位置参数，
        // 只有一个 command 参数时应把它们拼接回原始命令字符串，而非报"无法识别的参数"。
        // 注：--json 这类输出开关由 CliMain 在解析前剔除，不会出现在这里。
        SingleArgumentCmd cmd = new SingleArgumentCmd();
        new CommandCliParser(new String[]{"service", "start", "demo"}, cmd).postConstruct();
        Assert.assertEquals("service start demo", cmd.command);

        // 仅一个参数，无多余
        SingleArgumentCmd cmd2 = new SingleArgumentCmd();
        new CommandCliParser(new String[]{"list"}, cmd2).postConstruct();
        Assert.assertEquals("list", cmd2.command);
    }
}
