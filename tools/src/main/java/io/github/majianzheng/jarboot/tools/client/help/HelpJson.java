package io.github.majianzheng.jarboot.tools.client.help;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.majianzheng.jarboot.api.constant.CommonConst;
import io.github.majianzheng.jarboot.common.utils.StringUtils;
import io.github.majianzheng.jarboot.tools.client.JarbootClientCli;

import java.util.List;

/**
 * 面向 AI / 程序的命令定义输出（JSON）。
 * <p>
 * 设计目标：AI 读取这一份输出即可正确构造调用，无需其它文档。
 * 因此除命令与参数外，还包含连接方式、认证方式、多条命令写法与退出码。
 * 字段名保持稳定，不随帮助文案变化。
 * @author majianzheng
 */
public final class HelpJson {

    /** 输出结构版本：字段发生不兼容变更时递增 */
    public static final String SCHEMA_VERSION = "1.0";

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private HelpJson() {
    }

    /**
     * 渲染全部命令的定义。
     * @param commands 全部命令的元数据（已按名称排序）
     * @return JSON 文本
     */
    public static String renderOverview(List<CommandMeta> commands) {
        final ObjectNode root = MAPPER.createObjectNode();
        root.put("schemaVersion", SCHEMA_VERSION);
        root.put("tool", "jarboot-client-cli");
        root.put("description", "Jarboot 命令行客户端：管理服务生命周期，并对 Java 进程执行在线诊断。");

        final ObjectNode invocation = root.putObject("invocation");
        invocation.put("pattern", "client-cli [globalOptions] <command> [options] [arguments]");
        invocation.put("multiCommand", "将多条命令写在同一个引号内，以分号分隔：client-cli \"list ; service status demo\"");
        invocation.putArray("environmentVariables")
                .add(CommonConst.JARBOOT_HOST_ENV + "=服务地址，等价于 -h")
                .add("JARBOOT_USER=用户名，等价于 -u")
                .add("JARBOOT_PWD=密码，等价于 -p")
                .add("JARBOOT_TOKEN=Open API token，等价于 -token，优先于用户名密码");
        invocation.set("globalOptions", toJson(JarbootClientCli.GLOBAL_OPTIONS));

        final ArrayNode list = root.putArray("commands");
        for (CommandMeta meta : commands) {
            list.add(toJson(meta));
        }
        root.set("commonOptions", toJson(CommandMeta.COMMON_OPTIONS));
        root.set("exitCodes", exitCodes());
        return write(root);
    }

    /**
     * 渲染单个命令的定义。
     * @param meta 命令元数据
     * @return JSON 文本
     */
    public static String renderCommand(CommandMeta meta) {
        final ObjectNode root = MAPPER.createObjectNode();
        root.put("schemaVersion", SCHEMA_VERSION);
        root.put("tool", "jarboot-client-cli");
        root.set("command", toJson(meta));
        root.set("commonOptions", toJson(CommandMeta.COMMON_OPTIONS));
        root.set("exitCodes", exitCodes());
        return write(root);
    }

    /**
     * 用法错误也输出结构化 JSON，便于程序区分"请求未发出"与"执行失败"。
     * @param message 错误原因
     * @param command 出错的命令名，可为 null
     * @return JSON 文本
     */
    public static String usageError(String message, String command) {
        final ObjectNode root = failure("usage", CommandMeta.EXIT_USAGE, message);
        if (StringUtils.isNotEmpty(command)) {
            root.put("command", command);
        }
        root.put("howToFix", StringUtils.isEmpty(command)
                ? "运行 client-cli help --json 获取全部命令定义"
                : "运行 client-cli help " + command + " --json 获取该命令定义");
        return write(root);
    }

    /**
     * 登录失败的 JSON。
     * @param message 原因
     * @return JSON 文本
     */
    public static String authFailure(String message) {
        final ObjectNode root = failure("auth", CommandMeta.EXIT_AUTH, message);
        root.put("howToFix", "检查服务地址与认证信息：-h、-token 或 -u/-p，或环境变量 "
                + "JARBOOT_HOST / JARBOOT_TOKEN / JARBOOT_USER 与 JARBOOT_PWD");
        return write(root);
    }

    /**
     * 命令执行失败的 JSON。
     * @param command 命令名
     * @param message 原因
     * @return JSON 文本
     */
    public static String commandFailure(String command, String message) {
        final ObjectNode root = failure("execution", CommandMeta.EXIT_FAILURE, message);
        root.put("command", command);
        return write(root);
    }

    private static ObjectNode failure(String kind, int exitCode, String message) {
        final ObjectNode root = MAPPER.createObjectNode();
        root.put("schemaVersion", SCHEMA_VERSION);
        root.put("ok", false);
        root.put("kind", kind);
        root.put("exitCode", exitCode);
        root.put("message", message);
        return root;
    }

    private static ObjectNode toJson(CommandMeta meta) {
        final ObjectNode node = MAPPER.createObjectNode();
        node.put("name", meta.getName());
        node.put("summary", meta.getSummary());
        node.put("usage", meta.usage());
        final ArrayNode args = node.putArray("arguments");
        for (CommandMeta.Param argument : meta.getArguments()) {
            args.add(toJson(argument, true));
        }
        final ArrayNode opts = node.putArray("options");
        for (CommandMeta.Param option : meta.getOptions()) {
            opts.add(toJson(option, false));
        }
        final ArrayNode examples = node.putArray("examples");
        for (String example : meta.getExamples()) {
            examples.add(example);
        }
        return node;
    }

    private static ObjectNode toJson(CommandMeta.Param param, boolean positional) {
        final ObjectNode node = MAPPER.createObjectNode();
        node.put("name", param.getName());
        if (positional) {
            node.put("position", true);
        } else {
            node.put("short", null == param.getShortName() ? "" : "-" + param.getShortName());
            node.put("long", "--" + param.getName());
        }
        node.put("type", param.getJsonType());
        node.put("required", param.isRequired());
        if (null != param.getDefaultValue()) {
            node.put("default", param.getDefaultValue());
        }
        if (!param.getChoices().isEmpty()) {
            final ArrayNode choices = node.putArray("enum");
            for (String choice : param.getChoices()) {
                choices.add(choice);
            }
        }
        node.put("description", param.getDescription());
        return node;
    }

    private static JsonNode toJson(List<CommandMeta.Param> params) {
        final ArrayNode array = MAPPER.createArrayNode();
        for (CommandMeta.Param param : params) {
            array.add(toJson(param, false));
        }
        return array;
    }

    private static ObjectNode exitCodes() {
        final ObjectNode node = MAPPER.createObjectNode();
        node.put(String.valueOf(CommandMeta.EXIT_SUCCESS), "成功");
        node.put(String.valueOf(CommandMeta.EXIT_FAILURE), "执行失败：服务端返回失败、超时或运行出错");
        node.put(String.valueOf(CommandMeta.EXIT_USAGE), "用法错误：未知命令或选项、缺少必填参数。请求未发往服务端");
        node.put(String.valueOf(CommandMeta.EXIT_AUTH), "登录失败：未提供认证信息、认证错误或服务端不可达");
        return node;
    }

    /**
     * 序列化为 JSON 文本。输入是本类自行构建的 ObjectNode（纯数据），
     * 序列化失败属于不应出现的状态错误，故包装为运行时异常而不要求调用方处理受检异常。
     * @param node 根节点
     * @return JSON 文本
     */
    private static String write(ObjectNode node) {
        try {
            return MAPPER.writeValueAsString(node);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("序列化命令定义失败", e);
        }
    }
}
