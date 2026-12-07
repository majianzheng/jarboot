package io.github.majianzheng.jarboot.tools.client.command;

import io.github.majianzheng.jarboot.api.cmd.annotation.Description;
import io.github.majianzheng.jarboot.api.cmd.annotation.Name;
import io.github.majianzheng.jarboot.api.cmd.annotation.Summary;
import io.github.majianzheng.jarboot.api.pojo.HostInfo;
import io.github.majianzheng.jarboot.api.pojo.ServerRuntimeInfo;
import io.github.majianzheng.jarboot.common.utils.StringUtils;
import io.github.majianzheng.jarboot.text.ui.TableElement;
import io.github.majianzheng.jarboot.text.util.RenderUtil;
import io.github.majianzheng.jarboot.tools.client.help.CliExamples;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 服务端信息
 * @author majianzheng
 */
@Name("info")
@Summary("显示 Jarboot 服务端信息：版本、是否集群模式、机器码，以及集群下的各节点")
@Description("只读操作。可用于确认连接的是哪个服务端、其版本，以及集群中有哪些在线节点。"
        + "加 --json 输出结构化数据。")
@CliExamples({"info", "info --json"})
public class InfoCommand extends AbstractClientCommand {
    @Override
    public void run() {
        final ServerRuntimeInfo runtimeInfo = proxy.getRuntimeInfo();
        final boolean cluster = StringUtils.isNotEmpty(runtimeInfo.getHost());
        // 集群模式下列出各节点；单机模式下为空列表
        final List<Map<String, Object>> hosts = new ArrayList<>();
        if (cluster) {
            for (HostInfo hostInfo : client.getOnlineClusterHosts()) {
                final Map<String, Object> item = new LinkedHashMap<>(4);
                item.put("name", hostInfo.getName());
                item.put("host", hostInfo.getHost());
                item.put("state", null == hostInfo.getState() ? null : hostInfo.getState().name());
                hosts.add(item);
            }
        }
        if (json) {
            final Map<String, Object> result = new LinkedHashMap<>(8);
            result.put("version", runtimeInfo.getVersion());
            result.put("clusterMode", cluster);
            result.put("clusterHost", cluster ? runtimeInfo.getHost() : null);
            result.put("machineCode", runtimeInfo.getMachineCode());
            result.put("os", runtimeInfo.getOs());
            result.put("jdk", runtimeInfo.getJdk());
            result.put("pid", runtimeInfo.getPid());
            result.put("clusterHosts", hosts);
            printlnJson(result);
            return;
        }
        TableElement table = new TableElement();
        table.rightCellPadding(1).rightCellPadding(1);
        table.row(true, "NAME", "DESCRIPTION");
        table.row("Jarboot Version", runtimeInfo.getVersion());
        table.row("Jarboot Host", withDefault(runtimeInfo.getHost()));
        table.row("Cluster Mode", cluster ? "Yes" : "No");
        table.row("Machine Code", runtimeInfo.getMachineCode());
        println(RenderUtil.render(table, tableWidth()));
        if (cluster) {
            println("Cluster hosts:");
            table = new TableElement();
            table.rightCellPadding(1).rightCellPadding(1);
            table.row(true, "NAME", "HOST", "STATE");
            for (Map<String, Object> host : hosts) {
                table.row(withDefault(host.get("name")), withDefault(host.get("host")), withDefault(host.get("state")));
            }
            println(RenderUtil.render(table, tableWidth()));
        }
    }

    private String withDefault(Object value) {
        return null == value || StringUtils.isEmpty(value.toString()) ? "-" : value.toString();
    }

    @Override
    public void cancel() {// default implementation ignored
    }
}
