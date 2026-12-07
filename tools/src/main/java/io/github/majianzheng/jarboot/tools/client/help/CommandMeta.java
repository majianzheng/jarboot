package io.github.majianzheng.jarboot.tools.client.help;

import io.github.majianzheng.jarboot.api.cmd.annotation.Argument;
import io.github.majianzheng.jarboot.api.cmd.annotation.DefaultValue;
import io.github.majianzheng.jarboot.api.cmd.annotation.Description;
import io.github.majianzheng.jarboot.api.cmd.annotation.Option;
import io.github.majianzheng.jarboot.api.cmd.annotation.Summary;
import io.github.majianzheng.jarboot.common.utils.StringUtils;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

/**
 * 命令元数据：由命令类上的注解自动生成，是帮助信息的唯一事实来源。
 * <p>
 * 面向人的帮助文本与面向 AI 的 JSON schema 均由本类渲染，不另行手写，避免帮助与实际参数定义脱节。
 * @author majianzheng
 */
public final class CommandMeta {

    /** 参数种类 */
    public enum Kind {
        /** 布尔开关，如 {@code -a}，不接收值 */
        FLAG,
        /** 接收单个值 */
        VALUE,
        /** 接收多个值 */
        LIST
    }

    /** 退出码：成功 */
    public static final int EXIT_SUCCESS = 0;
    /** 退出码：命令已执行，但执行失败（服务端返回失败、超时或运行出错） */
    public static final int EXIT_FAILURE = 1;
    /** 退出码：用法错误（未知命令、未知选项、缺少必填参数），请求未发往服务端 */
    public static final int EXIT_USAGE = 2;
    /** 退出码：登录失败（未提供认证信息、认证错误或服务端不可达） */
    public static final int EXIT_AUTH = 3;

    /** 所有命令统一支持、无需在各命令上声明的外层选项 */
    public static final List<Param> COMMON_OPTIONS;

    /** 帮助选项的标准写法（长短各一），各命令无需声明即支持 */
    public static final String HELP_SHORT = "help";
    public static final String JSON_SHORT = "json";

    static {
        final List<Param> common = new ArrayList<>(4);
        common.add(new Param("help", HELP_SHORT, Kind.FLAG, false, "显示本命令的帮助信息并退出", null,
                Collections.emptyList()));
        common.add(new Param("json", JSON_SHORT, Kind.FLAG, false,
                "以 JSON 格式输出结果（供程序/AI 解析），而不是面向人的表格或文本", null, Collections.emptyList()));
        COMMON_OPTIONS = Collections.unmodifiableList(common);
    }

    /** 一个选项或位置参数的定义 */
    public static final class Param {
        private final String name;
        private final String shortName;
        private final Kind kind;
        private final boolean required;
        private final String description;
        private final String defaultValue;
        private final List<String> choices;

        Param(String name, String shortName, Kind kind, boolean required, String description,
              String defaultValue, List<String> choices) {
            this.name = name;
            this.shortName = shortName;
            this.kind = kind;
            this.required = required;
            this.description = description;
            this.defaultValue = defaultValue;
            this.choices = Collections.unmodifiableList(new ArrayList<>(choices));
        }

        public String getName() {
            return name;
        }

        /** 短名，没有则为 null */
        public String getShortName() {
            return shortName;
        }

        public Kind getKind() {
            return kind;
        }

        public boolean isRequired() {
            return required;
        }

        public String getDescription() {
            return description;
        }

        /** 默认值，没有则为 null */
        public String getDefaultValue() {
            return defaultValue;
        }

        public List<String> getChoices() {
            return choices;
        }

        /** JSON schema 中的类型名：array / boolean / string */
        public String getJsonType() {
            if (kind == Kind.LIST) {
                return "array";
            }
            if (kind == Kind.FLAG) {
                return "boolean";
            }
            return "string";
        }

        /**
         * 用法行中的写法，如 {@code -s <service>}、{@code --all}。
         * @return 用法片段
         */
        public String usageToken() {
            final String value = "<" + name + ">";
            if (kind == Kind.FLAG) {
                return null == shortName ? "--" + name : "-" + shortName;
            }
            if (null == shortName) {
                return "--" + name + " " + value;
            }
            return "-" + shortName + " " + value;
        }
    }

    private final String name;
    private final String summary;
    private final String description;
    private final List<Param> options;
    private final List<Param> arguments;
    private final List<String> examples;

    private CommandMeta(String name, String summary, String description, List<Param> options,
                        List<Param> arguments, List<String> examples) {
        this.name = name;
        this.summary = summary;
        this.description = description;
        this.options = Collections.unmodifiableList(options);
        this.arguments = Collections.unmodifiableList(arguments);
        this.examples = Collections.unmodifiableList(examples);
    }

    /**
     * 从命令类解析元数据。
     * @param name         命令名（已转小写）
     * @param commandClass 命令类
     * @return 元数据
     */
    public static CommandMeta of(String name, Class<?> commandClass) {
        final Summary summary = commandClass.getAnnotation(Summary.class);
        final Description description = commandClass.getAnnotation(Description.class);
        final CliExamples cliExamples = commandClass.getAnnotation(CliExamples.class);
        final List<Param> options = new ArrayList<>();
        final List<Indexed> indexed = new ArrayList<>();
        for (Method method : commandClass.getMethods()) {
            final Option option = method.getAnnotation(Option.class);
            if (null != option) {
                options.add(fromOption(option, method));
            }
            final Argument argument = method.getAnnotation(Argument.class);
            if (null != argument) {
                indexed.add(new Indexed(argument.index(), fromArgument(argument, method)));
            }
        }
        // 选项按名称排序、位置参数按 index 排序，保证输出稳定
        options.sort(Comparator.comparing(Param::getName, String.CASE_INSENSITIVE_ORDER));
        indexed.sort(Comparator.comparingInt(Indexed::getIndex));
        final List<Param> arguments = new ArrayList<>(indexed.size());
        for (Indexed item : indexed) {
            arguments.add(item.getParam());
        }
        return new CommandMeta(name,
                null == summary ? StringUtils.EMPTY : summary.value(),
                null == description ? StringUtils.EMPTY : description.value(),
                options, arguments,
                null == cliExamples ? Collections.emptyList() : Arrays.asList(cliExamples.value()));
    }

    private static Param fromOption(Option option, Method method) {
        final Kind kind = option.flag() ? Kind.FLAG : (option.acceptMultipleValues() ? Kind.LIST : Kind.VALUE);
        final boolean hasShort = !StringUtils.isEmpty(option.shortName());
        final boolean hasLong = !StringUtils.isEmpty(option.longName());
        final String name = hasLong ? option.longName() : (hasShort ? option.shortName() : option.argName());
        return new Param(name, hasShort ? option.shortName() : null, kind, option.required(),
                descriptionOf(method), defaultValueOf(method), Arrays.asList(option.choices()));
    }

    private static Param fromArgument(Argument argument, Method method) {
        final CliChoices choices = method.getAnnotation(CliChoices.class);
        return new Param(argument.argName(), null, Kind.VALUE, argument.required(), descriptionOf(method),
                defaultValueOf(method), null == choices ? Collections.emptyList() : Arrays.asList(choices.value()));
    }

    private static String descriptionOf(Method method) {
        final Description description = method.getAnnotation(Description.class);
        return null == description ? StringUtils.EMPTY : description.value();
    }

    private static String defaultValueOf(Method method) {
        final DefaultValue defaultValue = method.getAnnotation(DefaultValue.class);
        return null == defaultValue ? null : defaultValue.value();
    }

    public String getName() {
        return name;
    }

    public String getSummary() {
        return summary;
    }

    public String getDescription() {
        return description;
    }

    /** 本命令自身声明的选项（不含 {@link #COMMON_OPTIONS}） */
    public List<Param> getOptions() {
        return options;
    }

    public List<Param> getArguments() {
        return arguments;
    }

    public List<String> getExamples() {
        return examples;
    }

    /**
     * 用法行，如 {@code service [options] <action> [name]}。
     * @return 用法行
     */
    public String usage() {
        final StringBuilder sb = new StringBuilder(name);
        if (!options.isEmpty()) {
            sb.append(" [options]");
        }
        for (Param argument : arguments) {
            sb.append(' ').append(argument.isRequired() ? "<" + argument.getName() + ">" : "[" + argument.getName() + "]");
        }
        return sb.toString();
    }

    /** 位置参数及其序号，用于排序 */
    private static final class Indexed {
        private final int index;
        private final Param param;

        Indexed(int index, Param param) {
            this.index = index;
            this.param = param;
        }

        int getIndex() {
            return index;
        }

        Param getParam() {
            return param;
        }
    }
}
