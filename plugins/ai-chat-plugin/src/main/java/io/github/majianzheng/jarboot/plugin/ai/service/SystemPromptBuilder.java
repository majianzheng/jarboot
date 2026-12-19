package io.github.majianzheng.jarboot.plugin.ai.service;

import com.fasterxml.jackson.databind.JsonNode;
import io.github.majianzheng.jarboot.common.utils.JsonUtils;

/**
 * 系统提示词构建器：把 Jarboot 业务信息、在线诊断命令目录、工作空间路径等
 * <b>直接注入上下文</b>，而不是让模型再调用工具去查（与 MCP 的关键区别）。
 *
 * @author majianzheng
 */
public final class SystemPromptBuilder {
    private SystemPromptBuilder() {
    }

    /** 内置角色提示（固定使用，不再支持用户自定义系统提示词） */
    private static final String DEFAULT_ROLE =
            "你是 Jarboot 平台的 AI 助手，用于协助用户进行服务管理、在线诊断、脚本执行与日常问答。" +
            "回答请使用与用户提问相同的语言（默认中文）。";

    private static final String JARBOOT_INTRO =
            "\n\n## Jarboot 平台说明\n" +
            "Jarboot 是一个 Java 进程启动器与在线诊断平台：\n" +
            "- 以「服务（service）」为单位管理 Java 进程；服务名即 workspace 下的目录名，目录内含启动 jar、lib、conf 等。\n" +
            "- 服务有状态：RUNNING / STOPPED / STARTING / STOPPING 等；可按名称查询、启动、停止、重启。\n" +
            "- 服务可分组（group），可配置 JDK 路径、VM 参数、环境变量；支持查看控制台日志与 CPU/内存/JVM/磁盘监控。\n" +
            "- 支持不重启的在线诊断：thread、jvm、jad、watch、trace、tt、sm、heapdump、dashboard 等命令。\n" +
            "- 涉及启停/重启服务等有副作用的操作，请先确认用户意图再执行。\n";

    /**
     * 构建系统提示词。
     *
     * @param diagnosticCatalogJson 诊断命令目录 JSON（可为空）
     * @param workspacePath 工作空间根目录（可为空）
     * @return 系统提示词
     */
    public static String build(String diagnosticCatalogJson, String workspacePath) {
        StringBuilder sb = new StringBuilder(DEFAULT_ROLE);
        sb.append(JARBOOT_INTRO);
        if (!isBlank(workspacePath)) {
            sb.append("- 工作空间根目录：").append(workspacePath).append('\n');
        }
        if (!isBlank(diagnosticCatalogJson)) {
            String formatted = formatCatalog(diagnosticCatalogJson);
            if (!isBlank(formatted)) {
                sb.append("\n## 在线诊断命令目录\n");
                sb.append(formatted);
                sb.append("\n执行诊断命令请直接调用 execute_command 工具（需要 service_id 与 command），命令格式以上面的用法为准。\n");
            }
        }
        sb.append("\n## 工具使用约定\n")
          .append("- 服务管理：list_services / get_service / start_service / stop_service / restart_service。\n")
          .append("- 在线诊断：execute_command（命令目录已在上文给出，无需再查询）。\n")
          .append("- 脚本执行：run_script（可指定 powershell / gitbash / wsl / bash）。\n")
          .append("- 工作空间检索：list_files / read_file / search_text（均限制在工作空间内）。\n")
          .append("- 联网搜索：web_search（默认走免费的 Parallel Search MCP）。\n")
          .append("- 信息不足或需要用户决策时：ask_user 向用户提问。\n");
        return sb.toString();
    }

    /** 把诊断命令目录 JSON 格式化成紧凑清单（节省 token） */
    static String formatCatalog(String json) {
        try {
            JsonNode root = JsonUtils.readAsJsonNode(json);
            JsonNode cmds = null == root ? null : root.path("commands");
            if (null == cmds || !cmds.isArray() || cmds.isEmpty()) {
                return "";
            }
            StringBuilder sb = new StringBuilder();
            for (JsonNode c : cmds) {
                String name = c.path("name").asText("");
                if (name.isBlank()) {
                    continue;
                }
                sb.append("- ").append(name);
                String summary = c.path("summary").asText("");
                if (!summary.isBlank()) {
                    sb.append("：").append(summary);
                }
                String usage = c.path("usage").asText("");
                if (!usage.isBlank()) {
                    sb.append("\n  用法：").append(usage);
                }
                sb.append('\n');
            }
            return sb.toString();
        } catch (Exception e) {
            return "";
        }
    }

    private static boolean isBlank(String s) {
        return null == s || s.trim().isEmpty();
    }
}
