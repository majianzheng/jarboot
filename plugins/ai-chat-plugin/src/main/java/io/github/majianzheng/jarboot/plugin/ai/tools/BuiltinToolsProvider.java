package io.github.majianzheng.jarboot.plugin.ai.tools;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import io.github.majianzheng.jarboot.api.mcp.McpDiagnoseExecutor;
import io.github.majianzheng.jarboot.api.pojo.ServiceInstance;
import io.github.majianzheng.jarboot.api.service.ServiceManager;
import io.github.majianzheng.jarboot.plugin.ai.model.AiModelConfig;
import io.github.majianzheng.jarboot.plugin.ai.service.AiConfigService;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.ApplicationContext;
import org.springframework.stereotype.Component;

import javax.annotation.Resource;
import java.io.File;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 内置工具提供者：注册 AI 模型可调用的「常用工具」。
 *
 * <p>与 MCP 的关键区别：诊断命令目录、Jarboot 业务信息等<b>直接注入系统提示</b>，
 * 不再提供 {@code list_commands} / {@code command_help} 这类「查目录」工具，
 * 模型无需额外调用工具即可知道有哪些诊断命令及其参数格式。</p>
 *
 * <p>工具分组：</p>
 * <ul>
 *   <li>核心：获取当前时间、询问用户</li>
 *   <li>服务管理：list/get/start/stop/restart</li>
 *   <li>在线诊断：execute_command（目录已注入上下文）</li>
 *   <li>脚本执行：run_script（powershell / gitbash / wsl / bash）</li>
 *   <li>工作空间检索：list_files / read_file / search_text</li>
 *   <li>联网搜索：web_search（Parallel MCP 优先）</li>
 * </ul>
 *
 * @author majianzheng
 */
@Component
public class BuiltinToolsProvider {

    @Resource
    private ServiceManager serviceManager;

    @Resource
    private AiConfigService aiConfigService;

    @Resource
    private McpDiagnoseExecutor diagnoseExecutor;

    @Resource
    private ApplicationContext applicationContext;

    @Value("${JARBOOT_HOME:}")
    private String jarbootHome;

    @Value("${jarboot.services.workspace:}")
    private String workspaceConfig;

    private volatile AiToolRegistry registry;
    private volatile WorkspaceTools workspaceTools;

    /**
     * 构建全部工具注册表。
     * @return 注册表
     */
    public AiToolRegistry build() {
        if (null != registry) {
            return registry;
        }
        synchronized (this) {
            if (null != registry) {
                return registry;
            }
            AiToolRegistry r = new AiToolRegistry();
            r.register(getCurrentTimeTool());
            r.register(askUserTool());
            r.register(listServicesTool());
            r.register(getServiceTool());
            r.register(startServiceTool());
            r.register(stopServiceTool());
            r.register(restartServiceTool());
            r.register(executeCommandTool());
            r.register(webSearchTool());
            r.register(webFetchTool());
            // 全部工具始终注册；由设置页「工具列表」的 disabledTools 逐个开关控制
            r.register(runScriptTool());
            r.register(listFilesTool());
            r.register(readFileTool());
            r.register(searchTextTool());
            registry = r;
            return r;
        }
    }

    /** 诊断命令目录（注入系统提示用；通过反射读取 server 的目录 Bean） */
    public String diagnosticCatalog() {
        try {
            Object bean = applicationContext.getBean("diagnoseCommandCatalog");
            java.lang.reflect.Method m = bean.getClass().getMethod("describe", String.class);
            Object r = m.invoke(bean, (Object) null);
            return null == r ? "" : String.valueOf(r);
        } catch (Exception e) {
            return "";
        }
    }

    /** 工作空间根目录 */
    public File workspaceRoot() {
        if (null != workspaceConfig && !workspaceConfig.isBlank()) {
            File f = new File(workspaceConfig);
            if (f.isDirectory()) {
                return f;
            }
        }
        return new File(jarbootHome, "workspace");
    }

    // ==================== 核心工具 ====================

    private AiTool getCurrentTimeTool() {
        ObjectNode schema = AiToolRegistry.objectSchema();
        AiToolRegistry.property(schema, "tz", "string", "可选，时区，如 Asia/Shanghai、UTC，默认为 Asia/Shanghai");
        return new AiTool("get_current_time", "获取当前时间",
                "获取指定时区的当前日期时间。需要当前日期、时间、今天是几号/星期几时使用此工具。", "核心", schema, params -> {
            String tz = getString(params, "tz", "Asia/Shanghai");
            ZonedDateTime now = ZonedDateTime.now(java.time.ZoneId.of(tz));
            return now.format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss (EEEE)"));
        });
    }

    private AiTool askUserTool() {
        ObjectNode schema = AiToolRegistry.objectSchema();
        AiToolRegistry.property(schema, "question", "string", "要询问用户的问题");
        AiToolRegistry.property(schema, "options", "array", "可选，选项列表");
        AiToolRegistry.property(schema, "multiple", "boolean", "可选，是否允许多选");
        AiToolRegistry.required(schema, "question");
        return new AiTool("ask_user", "询问用户",
                "当信息不足、存在歧义或需要用户决策时，向用户提出问题。调用后本轮回答结束，等待用户在下一轮回复。", "核心", schema, params -> {
            String q = getString(params, "question", "");
            if (q.isBlank()) {
                throw new IllegalArgumentException("question is required");
            }
            StringBuilder sb = new StringBuilder("【需要用户确认】").append(q);
            JsonNode options = params.get("options");
            if (null != options && options.isArray() && !options.isEmpty()) {
                sb.append("\n可选项：");
                for (int i = 0; i < options.size(); i++) {
                    sb.append("\n").append(i + 1).append(". ").append(options.get(i).asText());
                }
            }
            if (params.path("multiple").asBoolean(false)) {
                sb.append("\n（可多选）");
            }
            return sb.toString();
        });
    }

    // ==================== 服务管理 ====================

    private AiTool listServicesTool() {
        ObjectNode schema = AiToolRegistry.objectSchema();
        AiToolRegistry.property(schema, "keyword", "string", "可选关键字，模糊匹配服务名/组名");
        return new AiTool("list_services", "服务列表",
                "列出 Jarboot 管理的所有服务及其状态", "服务管理", schema, this::doListServices);
    }

    private AiTool getServiceTool() {
        ObjectNode schema = AiToolRegistry.objectSchema();
        AiToolRegistry.property(schema, "name", "string", "服务名（即 jar 文件上级目录名）");
        AiToolRegistry.required(schema, "name");
        return new AiTool("get_service", "查询服务",
                "获取指定服务的配置与状态信息", "服务管理", schema, this::doGetService);
    }

    private AiTool startServiceTool() {
        ObjectNode schema = AiToolRegistry.objectSchema();
        AiToolRegistry.property(schema, "services", "array", "要启动的服务名列表");
        AiToolRegistry.required(schema, "services");
        return new AiTool("start_service", "启动服务",
                "启动一个或多个服务", "服务管理", schema, this::doStartService);
    }

    private AiTool stopServiceTool() {
        ObjectNode schema = AiToolRegistry.objectSchema();
        AiToolRegistry.property(schema, "services", "array", "要停止的服务名列表");
        AiToolRegistry.required(schema, "services");
        return new AiTool("stop_service", "停止服务",
                "停止一个或多个服务", "服务管理", schema, this::doStopService);
    }

    private AiTool restartServiceTool() {
        ObjectNode schema = AiToolRegistry.objectSchema();
        AiToolRegistry.property(schema, "services", "array", "要重启的服务名列表");
        AiToolRegistry.required(schema, "services");
        return new AiTool("restart_service", "重启服务",
                "重启一个或多个服务", "服务管理", schema, this::doRestartService);
    }

    // ==================== 在线诊断 ====================

    private AiTool executeCommandTool() {
        ObjectNode schema = AiToolRegistry.objectSchema();
        AiToolRegistry.property(schema, "service_id", "string", "目标服务/进程的唯一 id(sid)，可通过 list_services 获取");
        AiToolRegistry.property(schema, "command", "string", "诊断命令，如 jvm、thread -n 10、heapdump、jad 类名 等");
        AiToolRegistry.property(schema, "timeout_ms", "integer", "可选，执行超时毫秒数，默认 60000");
        AiToolRegistry.required(schema, "service_id", "command");
        return new AiTool("execute_command", "执行诊断命令",
                "向目标 Java 进程执行在线诊断命令并返回输出。可用命令及参数格式已在系统提示中给出，无需再调用工具查询。", "在线诊断", schema, params -> {
            String sid = getString(params, "service_id", "");
            String command = getString(params, "command", "");
            if (sid.isBlank()) {
                throw new IllegalArgumentException("service_id is required");
            }
            if (command.isBlank()) {
                throw new IllegalArgumentException("command is required");
            }
            long timeout = 60000;
            JsonNode t = params.get("timeout_ms");
            if (null != t && t.isNumber()) {
                timeout = t.asLong();
            }
            try {
                return diagnoseExecutor.execute(sid, command, timeout);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return "命令执行被中断";
            }
        });
    }

    // ==================== 脚本执行 ====================

    private AiTool runScriptTool() {
        ObjectNode schema = AiToolRegistry.objectSchema();
        AiToolRegistry.property(schema, "script", "string", "要执行的脚本内容");
        AiToolRegistry.property(schema, "shell", "string", "可选，脚本类型：powershell / gitbash / wsl / bash；不填用设置里的默认值");
        AiToolRegistry.property(schema, "workdir", "string", "可选，工作目录（相对工作空间），默认工作空间根目录");
        AiToolRegistry.property(schema, "timeout_seconds", "integer", "可选，超时秒数，默认取设置值");
        AiToolRegistry.required(schema, "script");
        return new AiTool("run_script", "执行脚本",
                "在 Jarboot 所在主机执行脚本。Windows 支持 PowerShell / Git Bash / WSL，Linux/macOS 使用 bash。"
                        + "适合批量运维、查看系统信息、执行构建命令等。", "脚本执行", schema, params -> {
            String script = getString(params, "script", "");
            String shell = getString(params, "shell", "");
            String workdir = getString(params, "workdir", "");
            int timeout = 0;
            JsonNode t = params.get("timeout_seconds");
            if (null != t && t.isNumber()) {
                timeout = t.asInt();
            }
            AiModelConfig config = aiConfigService.getConfig();
            if (timeout <= 0 && null != config.getScriptTimeoutSeconds()) {
                timeout = config.getScriptTimeoutSeconds();
            }
            return scriptTool().run(script, shell, config.getScriptShell(), workdir, timeout);
        });
    }

    // ==================== 工作空间检索 ====================

    private AiTool listFilesTool() {
        ObjectNode schema = AiToolRegistry.objectSchema();
        AiToolRegistry.property(schema, "path", "string", "可选，相对工作空间的目录，默认根目录");
        AiToolRegistry.property(schema, "recursive", "boolean", "可选，是否递归，默认 false");
        AiToolRegistry.property(schema, "max_depth", "integer", "可选，递归最大深度，默认 3");
        AiToolRegistry.property(schema, "max_entries", "integer", "可选，最多条目数，默认 200");
        return new AiTool("list_files", "列出文件",
                "列出 Jarboot 工作空间内的目录与文件（限制在工作空间内）", "工作空间", schema, params -> workspaceTools().listFiles(
                getString(params, "path", ""),
                params.path("recursive").asBoolean(false),
                params.path("max_depth").asInt(0),
                params.path("max_entries").asInt(0)));
    }

    private AiTool readFileTool() {
        ObjectNode schema = AiToolRegistry.objectSchema();
        AiToolRegistry.property(schema, "path", "string", "相对工作空间的文件路径");
        AiToolRegistry.property(schema, "max_chars", "integer", "可选，最多读取字符数，默认 20000");
        AiToolRegistry.required(schema, "path");
        return new AiTool("read_file", "读取文件",
                "读取 Jarboot 工作空间内的文本文件内容（限制在工作空间内，自动跳过二进制）", "工作空间", schema, params -> workspaceTools().readFile(
                getString(params, "path", ""),
                params.path("max_chars").asInt(0)));
    }

    private AiTool searchTextTool() {
        ObjectNode schema = AiToolRegistry.objectSchema();
        AiToolRegistry.property(schema, "pattern", "string", "要检索的文本（按字面量匹配，不区分大小写可选）");
        AiToolRegistry.property(schema, "path", "string", "可选，起始目录（相对工作空间），默认根目录");
        AiToolRegistry.property(schema, "case_sensitive", "boolean", "可选，是否区分大小写，默认 false");
        AiToolRegistry.property(schema, "max_results", "integer", "可选，最多结果数，默认 100");
        AiToolRegistry.required(schema, "pattern");
        return new AiTool("search_text", "全局搜索",
                "在 Jarboot 工作空间内全局检索文本内容（限制在工作空间内，自动跳过二进制与 .git/node_modules）", "工作空间", schema, params -> workspaceTools().searchText(
                getString(params, "pattern", ""),
                getString(params, "path", ""),
                params.path("case_sensitive").asBoolean(false),
                params.path("max_results").asInt(0)));
    }

    // ==================== 联网搜索 ====================

    private AiTool webSearchTool() {
        ObjectNode schema = AiToolRegistry.objectSchema();
        AiToolRegistry.property(schema, "query", "string", "搜索关键词");
        AiToolRegistry.property(schema, "max_results", "integer", "最多返回条数，默认 8，最大 15");
        AiToolRegistry.required(schema, "query");
        return new AiTool("web_search", "联网搜索",
                "在网络上搜索信息并返回真实网页结果（标题/链接/正文摘录）。默认走免费的 Parallel Search MCP"
                        + "（无需 API Key），并按配置顺序回退到 Bing / 百度。适用于实时资讯、事件、问答等需要联网查询的场景。", "联网搜索", schema, params -> {
            WebSearchTool.Config cfg = new WebSearchTool.Config();
            AiModelConfig config = aiConfigService.getConfig();
            if (null != config.getSearchProviders() && !config.getSearchProviders().isEmpty()) {
                cfg.providers = config.getSearchProviders();
            }
            cfg.parallelApiKey = config.getParallelApiKey();
            JsonNode maxNode = params.get("max_results");
            if (null != maxNode && maxNode.isValueNode()) {
                try {
                    cfg.maxResults = Integer.parseInt(maxNode.asText());
                } catch (Exception ignore) {
                    /* 用默认值 */
                }
            }
            return WebSearchTool.search(getString(params, "query", ""), cfg);
        });
    }

    private AiTool webFetchTool() {
        ObjectNode schema = AiToolRegistry.objectSchema();
        AiToolRegistry.property(schema, "url", "string", "要抓取的网页地址（http/https）");
        AiToolRegistry.required(schema, "url");
        return new AiTool("web_fetch", "读取网页",
                "抓取指定网页的正文并返回纯文本（自动去除脚本、样式与标签），用于读取搜索结果里某条链接的详细内容。"
                        + "仅支持公网 http/https 地址。", "联网搜索", schema,
                params -> WebFetchTool.fetch(getString(params, "url", "")));
    }

    // ==================== 服务操作实现 ====================

    private String doListServices(JsonNode params) {
        String keyword = getString(params, "keyword", null);
        List<ServiceInstance> services = serviceManager.getServiceList();
        List<Map<String, Object>> items = new ArrayList<>(services.size());
        for (ServiceInstance instance : services) {
            if (null != keyword && !keyword.isBlank()
                    && !containsIgnoreCase(instance.getName(), keyword)
                    && !containsIgnoreCase(instance.getGroup(), keyword)
                    && !containsIgnoreCase(instance.getSid(), keyword)) {
                continue;
            }
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("name", emptyDefault(instance.getName()));
            item.put("sid", emptyDefault(instance.getSid()));
            item.put("group", emptyDefault(instance.getGroup()));
            item.put("status", emptyDefault(instance.getStatus()));
            item.put("host", emptyDefault(instance.getHost()));
            items.add(item);
        }
        return "服务列表（共 " + items.size() + " 个）：\n" + toText(items);
    }

    private String doGetService(JsonNode params) {
        String name = getString(params, "name", "");
        if (name.isBlank()) {
            throw new IllegalArgumentException("name is required");
        }
        ServiceInstance instance = serviceManager.getService(name);
        if (null == instance) {
            return "服务不存在: " + name;
        }
        return "服务信息：\nname=" + instance.getName()
                + "\nsid=" + instance.getSid()
                + "\ngroup=" + instance.getGroup()
                + "\nstatus=" + instance.getStatus()
                + "\nhost=" + instance.getHost();
    }

    private String doStartService(JsonNode params) {
        List<String> services = getStringList(params);
        if (services.isEmpty()) {
            throw new IllegalArgumentException("services is required");
        }
        validateServicesExist(services, "启动");
        serviceManager.startService(services);
        return "服务已启动: " + services;
    }

    private String doStopService(JsonNode params) {
        List<String> services = getStringList(params);
        if (services.isEmpty()) {
            throw new IllegalArgumentException("services is required");
        }
        validateServicesExist(services, "停止");
        serviceManager.stopService(services);
        return "服务已停止: " + services;
    }

    private String doRestartService(JsonNode params) {
        List<String> services = getStringList(params);
        if (services.isEmpty()) {
            throw new IllegalArgumentException("services is required");
        }
        validateServicesExist(services, "重启");
        serviceManager.restartService(services);
        return "服务已重启: " + services;
    }

    private void validateServicesExist(List<String> services, String action) {
        List<String> known = new ArrayList<>();
        for (ServiceInstance instance : serviceManager.getServiceList()) {
            known.add(instance.getName());
        }
        List<String> missing = new ArrayList<>();
        for (String name : services) {
            if (!known.contains(name)) {
                missing.add(name);
            }
        }
        if (!missing.isEmpty()) {
            throw new IllegalArgumentException("以下服务不存在，无法" + action + ": " + missing);
        }
    }

    // ==================== 内部 ====================

    private WorkspaceTools workspaceTools() {
        if (null == workspaceTools) {
            workspaceTools = new WorkspaceTools(workspaceRoot());
        }
        return workspaceTools;
    }

    private ScriptTool scriptTool() {
        return new ScriptTool(workspaceRoot(), new File(jarbootHome, "data" + File.separator + "ai-chat" + File.separator + "tmp"));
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

    private static boolean containsIgnoreCase(String source, String target) {
        return null != source && source.toLowerCase().contains(target.toLowerCase());
    }

    private static String emptyDefault(String value) {
        return null == value ? "" : value;
    }

    private static String toText(List<Map<String, Object>> items) {
        StringBuilder sb = new StringBuilder();
        for (Map<String, Object> item : items) {
            sb.append("- ");
            sb.append(item.get("name")).append(" (").append(item.get("status")).append(")");
            sb.append("\n");
        }
        return sb.toString();
    }
}
