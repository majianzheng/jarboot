package io.github.majianzheng.jarboot.tools.client;

import io.github.majianzheng.jarboot.tools.client.command.AbstractClientCommand;
import io.github.majianzheng.jarboot.tools.client.command.ClientHelpCommand;
import io.github.majianzheng.jarboot.tools.client.command.DeployCommand;
import io.github.majianzheng.jarboot.tools.client.command.InfoCommand;
import io.github.majianzheng.jarboot.tools.client.command.ListCommand;
import io.github.majianzheng.jarboot.tools.client.command.ServiceCommand;
import io.github.majianzheng.jarboot.tools.client.help.CommandMeta;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * CLI 命令注册表：「有哪些命令」的唯一出处。命令分发与帮助输出都从这里获取命令定义。
 * <p>
 * 新增命令只需在 {@link #register} 处登记，帮助文本与 JSON schema 会自动生成。
 * @author majianzheng
 */
public final class ClientCommandRegistry {

    private static final Map<String, Class<? extends AbstractClientCommand>> CLASSES = new LinkedHashMap<>(16);
    private static final Map<String, CommandMeta> METAS = new LinkedHashMap<>(16);

    static {
        register("list", ListCommand.class);
        register("service", ServiceCommand.class);
        register("help", ClientHelpCommand.class);
        register("info", InfoCommand.class);
        register("deploy", DeployCommand.class);
    }

    private ClientCommandRegistry() {
    }

    private static void register(String name, Class<? extends AbstractClientCommand> clazz) {
        CLASSES.put(name, clazz);
        METAS.put(name, CommandMeta.of(name, clazz));
    }

    /**
     * 命令类。
     * @param name 命令名（大小写不敏感）
     * @return 命令类；未注册返回 null
     */
    public static Class<? extends AbstractClientCommand> commandClass(String name) {
        if (null == name) {
            return null;
        }
        return CLASSES.get(name.toLowerCase());
    }

    /**
     * 命令元数据。
     * @param name 命令名（大小写不敏感）
     * @return 元数据；未注册返回 null
     */
    public static CommandMeta find(String name) {
        if (null == name) {
            return null;
        }
        return METAS.get(name.trim().toLowerCase());
    }

    /**
     * 是否为已注册命令。
     * @param name 命令名
     * @return 是否
     */
    public static boolean isCommand(String name) {
        return null != commandClass(name);
    }

    /**
     * 全部命令元数据，按名称排序。
     * @return 不可变列表
     */
    public static List<CommandMeta> all() {
        final List<CommandMeta> list = new ArrayList<>(METAS.values());
        list.sort(Comparator.comparing(CommandMeta::getName, String.CASE_INSENSITIVE_ORDER));
        return Collections.unmodifiableList(list);
    }
}
