package io.github.majianzheng.jarboot.tools.client.command;

import io.github.majianzheng.jarboot.api.cmd.annotation.Description;
import io.github.majianzheng.jarboot.api.cmd.annotation.Name;
import io.github.majianzheng.jarboot.api.cmd.annotation.Summary;
import io.github.majianzheng.jarboot.api.constant.CommonConst;
import io.github.majianzheng.jarboot.api.pojo.ServiceInstance;
import io.github.majianzheng.jarboot.common.utils.StringUtils;
import io.github.majianzheng.jarboot.text.util.RenderUtil;
import io.github.majianzheng.jarboot.tools.client.help.CliExamples;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 列出服务
 * @author majianzheng
 */
@Name("list")
@Summary("列出 Jarboot 管理的全部服务及其名称、分组、状态、所在主机")
@Description("只读操作，不改变任何服务状态。是执行其它操作前获取服务名的推荐方式。"
        + "加 --json 输出结构化数据，便于程序解析。")
@CliExamples({"list", "list --json"})
public class ListCommand extends AbstractClientCommand {
    private static final List<String> HEADER = Arrays.asList("SID", "NAME", "GROUP", "STATUS", "HOST");

    @Override
    public void run() {
        final List<Map<String, Object>> services = new ArrayList<>();
        wrapperList(this.client.getServiceGroup(), services);
        if (json) {
            final Map<String, Object> result = new LinkedHashMap<>(4);
            result.put("count", services.size());
            result.put("services", services);
            printlnJson(result);
            return;
        }
        final List<List<String>> rows = new ArrayList<>(services.size());
        services.forEach(s -> rows.add(Arrays.asList(
                withDefault(s.get("sid")), withDefault(s.get("name")), withDefault(s.get("group")),
                withDefault(s.get("status")), withDefault(s.get("host")))));
        println(RenderUtil.renderTable(HEADER, rows, tableWidth(), null));
    }

    private String withDefault(Object value) {
        return null == value || StringUtils.isEmpty(value.toString()) ? "-" : value.toString();
    }

    private void wrapperList(List<ServiceInstance> list, List<Map<String, Object>> rows) {
        list.forEach(service -> {
            if (CommonConst.NODE_ROOT == service.getNodeType() || CommonConst.NODE_GROUP == service.getNodeType()) {
                wrapperList(service.getChildren(), rows);
            } else {
                final Map<String, Object> item = new LinkedHashMap<>(8);
                item.put("name", service.getName());
                item.put("sid", service.getSid());
                item.put("group", service.getGroup());
                item.put("status", service.getStatus());
                item.put("host", service.getHost());
                item.put("online", null != service.getOnline() && service.getOnline());
                rows.add(item);
            }
        });
    }

    @Override
    public void cancel() { // default implementation ignored

    }
}
