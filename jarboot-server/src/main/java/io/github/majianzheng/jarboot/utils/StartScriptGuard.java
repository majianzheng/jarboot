package io.github.majianzheng.jarboot.utils;

import io.github.majianzheng.jarboot.common.JarbootException;
import io.github.majianzheng.jarboot.common.pojo.ResultCodeConst;
import io.github.majianzheng.jarboot.common.utils.StringUtils;

/**
 * 服务启动脚本内容校验。
 * <p>
 * JarBoot 的启动命令、VM 参数、环境变量由管理员在服务配置里定义，并写入服务目录下的临时脚本
 * （shell_xxx.sh / shell_xxx.cmd）由 bash / cmd 执行，这是产品本身的能力。
 * 这里不限制命令内容本身，但写入脚本的每一个值都不允许包含换行、NUL 等控制字符，
 * 否则可以在生成的脚本中注入额外的命令行。
 *
 * @author majianzheng
 */
public final class StartScriptGuard {
    private StartScriptGuard() {
    }

    /**
     * 写入脚本的单个值（服务名、用户目录、环境变量行等）不能含任何控制字符
     *
     * @param value 值
     * @param label 名称，用于错误提示
     * @return 原值（null 视为空串）
     * @throws JarbootException 含控制字符
     */
    public static String checkScriptValue(String value, String label) {
        if (null == value) {
            return StringUtils.EMPTY;
        }
        for (int i = 0; i < value.length(); i++) {
            final char c = value.charAt(i);
            if (c == '\t') {
                continue;
            }
            if (c < 0x20 || c == 0x7f) {
                throw new JarbootException(ResultCodeConst.INVALID_PARAM,
                        String.format("%s不能包含换行、NUL等控制字符！", label));
            }
        }
        return value;
    }

    /**
     * 校验写入脚本的命令行（启动命令、VM 参数、程序参数）。
     * 多行配置（如多行 VM 参数）按空格拼接为一行，其余控制字符一律拒绝。
     *
     * @param command 命令行
     * @param label 名称，用于错误提示
     * @return 单行命令
     * @throws JarbootException 含控制字符
     */
    public static String checkCommandLine(String command, String label) {
        final String singleLine = null == command ? StringUtils.EMPTY
                : command.replaceAll("[\\r\\n]+", StringUtils.SPACE).trim();
        return checkScriptValue(singleLine, label);
    }
}
