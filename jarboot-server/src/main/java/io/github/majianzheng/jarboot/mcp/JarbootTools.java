package io.github.majianzheng.jarboot.mcp;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import io.github.majianzheng.jarboot.api.pojo.JvmProcess;
import io.github.majianzheng.jarboot.api.pojo.ServiceInstance;
import io.github.majianzheng.jarboot.api.pojo.ServiceSetting;
import io.github.majianzheng.jarboot.api.service.ServiceManager;
import io.github.majianzheng.jarboot.base.AgentManager;
import io.github.majianzheng.jarboot.common.notify.NotifyReactor;
import io.github.majianzheng.jarboot.event.FuncReceivedEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

/**
 * Jarboot 的 MCP 工具集：进程/服务生命周期管理与在线诊断命令。
 * <p>
 * 全部复用服务端自身能力：服务管理直接注入 {@link ServiceManager}，
 * 诊断命令通过 {@link LocalCommandExecutor} 直连 agent，不依赖 jarboot-client、不绕回自身端口。
 *
 * @author majianzheng
 */
@Component
public class JarbootTools {
    private static final Logger logger = LoggerFactory.getLogger(JarbootTools.class);

    @Autowired
    private ServiceManager serviceManager;

    @Autowired
    private DiagnoseCommandCatalog commandCatalog;

    @Value("${jarboot.mcp.command-timeout-ms:60000}")
    private long commandTimeoutMillis;

    /**
     * 构建全部工具。
     * @return 工具列表
     */
    public List<McpTool> buildTools() {
        List<McpTool> tools = new ArrayList<>(11);
        tools.add(listServices());
        tools.add(getService());
        tools.add(startService());
        tools.add(stopService());
        tools.add(restartService());
        tools.add(startSingleService());
        tools.add(listJvmProcesses());
        tools.add(attachProcess());
        tools.add(executeCommand());
        tools.add(listCommands());
        tools.add(commandHelp());
        return tools;
    }

    /** 列出全部在线诊断命令 */
    public McpTool listCommands() {
        ObjectNode schema = McpJson.objectSchema();
        return new McpTool("list_commands",
                "列出目标 JVM 支持的全部在线诊断命令（jvm/thread/jad/watch/trace/tt/sc/sm/heapdump/dashboard 等）及用途。执行诊断命令前先调用本工具了解可用命令。",
                schema, params -> commandCatalog.describe(null));
    }

    /** 查看单个诊断命令的用法 */
    public McpTool commandHelp() {
        ObjectNode schema = McpJson.objectSchema();
        McpJson.property(schema, "name", "string", "命令名，如 thread、watch、ognl");
        McpJson.required(schema, "name");
        return new McpTool("command_help",
                "查看单个在线诊断命令的详细用法：usage 行、参数、选项及说明。在 execute_command 前调用以确认命令参数格式。",
                schema, params -> commandCatalog.describe(getString(params, "name", "")));
    }

    /** 查看服务列表 */
    public McpTool listServices() {
        ObjectNode schema = McpJson.objectSchema();
        McpJson.property(schema, "keyword", "string", "可选关键字，模糊匹配服务名/组名");
        return new McpTool("list_services", "列出 jarboot 管理的所有服务及其状态",
                schema, this::doListServices);
    }

    private String doListServices(JsonNode params) {
        String keyword = getString(params, "keyword", null);
        String name = getString(params, "name", null);
        ObjectNode result = McpJson.emptyObject();
        List<ServiceInstance> services = serviceManager.getServiceList();
        List<ObjectNode> items = new ArrayList<>(services.size());
        for (ServiceInstance instance : services) {
            if (!match(instance, keyword, name)) {
                continue;
            }
            ObjectNode item = McpJson.emptyObject();
            item.put("name", emptyDefault(instance.getName()));
            item.put("sid", emptyDefault(instance.getSid()));
            item.put("group", emptyDefault(instance.getGroup()));
            item.put("status", emptyDefault(instance.getStatus()));
            item.put("online", null != instance.getOnline() && instance.getOnline());
            item.put("host", emptyDefault(instance.getHost()));
            items.add(item);
        }
        result.set("services", McpJson.MAPPER.valueToTree(items));
        result.put("count", items.size());
        return toJson(result);
    }

    /** 获取单个服务信息 */
    public McpTool getService() {
        ObjectNode schema = McpJson.objectSchema();
        McpJson.property(schema, "name", "string", "服务名（即 jar 文件上级目录名）");
        McpJson.required(schema, "name");
        return new McpTool("get_service", "获取指定服务的配置与状态信息",
                schema, this::doGetService);
    }

    private String doGetService(JsonNode params) {
        String name = getString(params, "name", "");
        if (name.isBlank()) {
            throw new IllegalArgumentException("name is required");
        }
        ServiceInstance instance = serviceManager.getService(name);
        if (null == instance) {
            return toJson(McpJson.emptyObject());
        }
        return toJson(McpJson.MAPPER.valueToTree(instance));
    }

    /** 启动服务 */
    public McpTool startService() {
        ObjectNode schema = McpJson.objectSchema();
        McpJson.property(schema, "services", "array", "要启动的服务名列表");
        McpJson.required(schema, "services");
        return new McpTool("start_service", "启动一个或多个服务",
                schema, this::doStartService);
    }

    private String doStartService(JsonNode params) {
        List<String> services = getStringList(params);
        if (services.isEmpty()) {
            throw new IllegalArgumentException("services is required");
        }
        serviceManager.startService(services);
        return "服务已启动: " + services;
    }

    /** 停止服务 */
    public McpTool stopService() {
        ObjectNode schema = McpJson.objectSchema();
        McpJson.property(schema, "services", "array", "要停止的服务名列表");
        McpJson.required(schema, "services");
        return new McpTool("stop_service", "停止一个或多个服务",
                schema, this::doStopService);
    }

    private String doStopService(JsonNode params) {
        List<String> services = getStringList(params);
        if (services.isEmpty()) {
            throw new IllegalArgumentException("services is required");
        }
        serviceManager.stopService(services);
        return "服务已停止: " + services;
    }

    /** 重启服务 */
    public McpTool restartService() {
        ObjectNode schema = McpJson.objectSchema();
        McpJson.property(schema, "services", "array", "要重启的服务名列表");
        McpJson.required(schema, "services");
        return new McpTool("restart_service", "重启一个或多个服务",
                schema, this::doRestartService);
    }

    private String doRestartService(JsonNode params) {
        List<String> services = getStringList(params);
        if (services.isEmpty()) {
            throw new IllegalArgumentException("services is required");
        }
        serviceManager.restartService(services);
        return "服务已重启: " + services;
    }

    /** 按自定义配置启动单个服务 */
    public McpTool startSingleService() {
        ObjectNode schema = McpJson.objectSchema();
        McpJson.property(schema, "name", "string", "服务名");
        McpJson.property(schema, "command", "string", "自定义启动命令，为空则使用目录内唯一 jar 的 -jar 选项");
        McpJson.property(schema, "args", "string", "传入 main 函数的启动参数");
        McpJson.property(schema, "workDirectory", "string", "工作目录");
        McpJson.property(schema, "jdkPath", "string", "指定 JDK 路径");
        McpJson.required(schema, "name");
        return new McpTool("start_single_service", "按自定义配置启动单个服务",
                schema, this::doStartSingleService);
    }

    private String doStartSingleService(JsonNode params) {
        ServiceSetting setting = new ServiceSetting(getString(params, "name", ""));
        if (setting.getName().isBlank()) {
            throw new IllegalArgumentException("name is required");
        }
        setting.setCommand(getString(params, "command", null));
        setting.setArgs(getString(params, "args", null));
        setting.setWorkDirectory(getString(params, "workDirectory", null));
        setting.setJdkPath(getString(params, "jdkPath", null));
        String group = getString(params, "group", null);
        if (null != group) {
            setting.setGroup(group);
        }
        serviceManager.startSingleService(setting);
        return "已提交启动: " + setting.getName();
    }

    /** 查看未被管理的 JVM 进程 */
    public McpTool listJvmProcesses() {
        ObjectNode schema = McpJson.objectSchema();
        McpJson.property(schema, "keyword", "string", "可选关键字，模糊匹配进程名/pid");
        return new McpTool("list_jvm_processes", "列出当前机器上未被服务管理的 JVM 进程",
                schema, this::doListJvmProcesses);
    }

    private String doListJvmProcesses(JsonNode params) {
        String keyword = getString(params, "keyword", null);
        List<JvmProcess> processes = serviceManager.getJvmProcesses();
        List<ObjectNode> items = new ArrayList<>(processes.size());
        for (JvmProcess process : processes) {
            if (null != keyword && !keyword.isBlank()
                    && !containsIgnoreCase(process.getName(), keyword)
                    && !containsIgnoreCase(process.getPid(), keyword)) {
                continue;
            }
            ObjectNode item = McpJson.emptyObject();
            item.put("name", emptyDefault(process.getName()));
            item.put("pid", emptyDefault(process.getPid()));
            item.put("sid", emptyDefault(process.getSid()));
            item.put("status", emptyDefault(process.getStatus()));
            item.put("remote", emptyDefault(process.getRemote()));
            if (null != process.getTrusted()) {
                item.put("trusted", process.getTrusted());
            }
            items.add(item);
        }
        ObjectNode result = McpJson.emptyObject();
        result.set("processes", McpJson.MAPPER.valueToTree(items));
        result.put("count", items.size());
        return toJson(result);
    }

    /** attach 到指定 JVM 进程 */
    public McpTool attachProcess() {
        ObjectNode schema = McpJson.objectSchema();
        McpJson.property(schema, "pid", "string", "目标 JVM 进程 PID");
        McpJson.required(schema, "pid");
        return new McpTool("attach_process", "attach 到指定 JVM 进程，使其可被在线诊断",
                schema, this::doAttachProcess);
    }

    private String doAttachProcess(JsonNode params) {
        String pid = getString(params, "pid", "");
        if (pid.isBlank()) {
            throw new IllegalArgumentException("pid is required");
        }
        serviceManager.attach(pid);
        return "已 attach 进程: " + pid;
    }

    /** 在线诊断命令执行 */
    public McpTool executeCommand() {
        ObjectNode schema = McpJson.objectSchema();
        McpJson.property(schema, "service_id", "string",
                "目标服务/进程的唯一 id(sid)，可通过 list_services 或 list_jvm_processes 获取");
        McpJson.property(schema, "command", "string",
                "诊断命令，如 jvm、thread -n 10、heapdump、jad 类名 等");
        McpJson.property(schema, "timeout_ms", "number",
                "可选，执行超时毫秒数（默认由服务端配置决定）");
        McpJson.required(schema, "service_id", "command");
        return new McpTool("execute_command", "向目标 Java 进程执行在线诊断命令并返回输出。"
                + "先用 list_commands 了解可用命令、command_help 确认参数格式，再执行。",
                schema, this::doExecuteCommand);
    }

    private String doExecuteCommand(JsonNode params) {
        String serviceId = getString(params, "service_id", "");
        String command = getString(params, "command", "");
        if (serviceId.isBlank()) {
            throw new IllegalArgumentException("service_id is required");
        }
        if (command.isBlank()) {
            throw new IllegalArgumentException("command is required");
        }
        long timeout = commandTimeoutMillis;
        JsonNode timeoutNode = params.get("timeout_ms");
        if (null != timeoutNode && timeoutNode.isNumber()) {
            timeout = timeoutNode.asLong();
        }
        if (!AgentManager.getInstance().isOnline(serviceId)) {
            return "进程 " + serviceId + " 未在线，请先通过 attach_process 附加，或确认服务已启动";
        }
        // 未信任的进程（外部 attach）命令不会下发，失败原因走前端通道、不经过命令结果订阅，
        // 因此先执行信任（幂等，与前端「信任并执行」一致），稍等生效后再下发命令
        trustProcess(serviceId);

        LocalCommandExecutor executor = new LocalCommandExecutor(serviceId, command);
        try {
            return executor.await(timeout);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            executor.cancel();
            return "命令执行被中断";
        } finally {
            executor.close();
        }
    }

    /** 信任指定进程（幂等）：外部 attach 的进程首次执行命令前必须信任 */
    private static void trustProcess(String sid) {
        try {
            final FuncReceivedEvent event =
                    new FuncReceivedEvent(FuncReceivedEvent.FuncCode.TRUST_ONCE_FUNC, UUID.randomUUID().toString());
            event.setSid(sid);
            NotifyReactor.getInstance().publishEvent(event);
            // 信任事件经 NotifyReactor 异步分发，稍等其生效
            TimeUnit.MILLISECONDS.sleep(300);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (Exception e) {
            logger.warn("trust process {} failed: {}", sid, e.getMessage());
        }
    }

    private static String getString(JsonNode params, String name, String defaultValue) {
        JsonNode node = params.get(name);
        if (null == node || node.isNull() || !node.isValueNode()) {
            return defaultValue;
        }
        String value = node.asText();
        return value.isBlank() ? defaultValue : value;
    }

    private static List<String> getStringList(JsonNode params) {
        List<String> list = new ArrayList<>();
        JsonNode node = params.get("services");
        if (null != node && node.isArray()) {
            node.forEach(n -> list.add(n.asText()));
        }
        return list;
    }

    private static boolean match(ServiceInstance instance, String keyword, String name) {
        if (null != name && !name.isBlank() && !name.equals(instance.getName())) {
            return false;
        }
        if (null == keyword || keyword.isBlank()) {
            return true;
        }
        return containsIgnoreCase(instance.getName(), keyword)
                || containsIgnoreCase(instance.getGroup(), keyword)
                || containsIgnoreCase(instance.getSid(), keyword);
    }

    private static boolean containsIgnoreCase(String source, String target) {
        return null != source && source.toLowerCase().contains(target.toLowerCase());
    }

    private static String emptyDefault(String value) {
        return null == value ? "" : value;
    }

    private static String toJson(Object value) {
        try {
            return McpJson.MAPPER.writeValueAsString(value);
        } catch (Exception e) {
            throw new IllegalStateException("MCP 工具结果序列化失败", e);
        }
    }
}
