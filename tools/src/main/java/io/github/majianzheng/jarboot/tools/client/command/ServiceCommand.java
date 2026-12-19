package io.github.majianzheng.jarboot.tools.client.command;

import io.github.majianzheng.jarboot.api.cmd.annotation.*;
import io.github.majianzheng.jarboot.api.constant.CommonConst;
import io.github.majianzheng.jarboot.api.constant.TaskLifecycle;
import io.github.majianzheng.jarboot.api.event.JarbootEvent;
import io.github.majianzheng.jarboot.api.event.Subscriber;
import io.github.majianzheng.jarboot.api.event.TaskLifecycleEvent;
import io.github.majianzheng.jarboot.api.pojo.ServiceInstance;
import io.github.majianzheng.jarboot.common.utils.StringUtils;
import io.github.majianzheng.jarboot.text.util.RenderUtil;
import io.github.majianzheng.jarboot.tools.client.ClientCommandBuilder;
import io.github.majianzheng.jarboot.tools.client.help.CliChoices;
import io.github.majianzheng.jarboot.tools.client.help.CliExamples;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;

/**
 * 服务生命周期命令
 * @author majianzheng
 */
@Name("service")
@Summary("启动、停止、重启服务，或查看服务状态")
@Description("对 Jarboot 管理的服务执行生命周期操作。启动/停止/重启会等待各服务达到目标状态后返回，"
        + "超过等待时间仍未达到则以失败结束。status 直接输出服务的当前状态。")
@CliExamples({
        "service status",
        "service start demo-service",
        "service stop demo-service",
        "service restart demo-service",
        "service start demo-a,demo-b",
        "service -a stop",
        "service status --json"
})
public class ServiceCommand extends AbstractClientCommand implements Subscriber<TaskLifecycleEvent> {
    private static final String ACTION_START = "start";
    private static final String ACTION_STOP = "stop";
    private static final String ACTION_RESTART = "restart";
    private static final String ACTION_STATUS = "status";
    /** action 的全部合法取值 */
    private static final List<String> ACTIONS = Arrays.asList(ACTION_START, ACTION_STOP, ACTION_RESTART, ACTION_STATUS);
    /** 等待服务达到目标状态的时间（秒） */
    private static final long WAIT_SECONDS = 30;

    private String action;
    private List<String> serviceNames;
    private Boolean all;
    private CountDownLatch latch;

    @Argument(argName = "action", index = 0)
    @CliChoices({ACTION_START, ACTION_STOP, ACTION_RESTART, ACTION_STATUS})
    @Description("要执行的操作：start 启动，stop 停止，restart 重启，status 查看状态")
    public void setAction(String action) {
        // @CliChoices 是帮助中对外承诺的约束，在此真正校验，保证承诺与行为一致
        if (null != action && !ACTIONS.contains(action.trim())) {
            throw new ClientCommandBuilder.UsageException(
                    "service 的参数 action 只能是 " + String.join(" | ", ACTIONS) + "，实际为：" + action, "service");
        }
        this.action = action.trim();
    }

    @Argument(argName = "name", index = 1, required = false)
    @Description("服务名，多个用英文逗号分隔。集群模式下可在名字后用 @ 指定主机，如 demo@10.0.0.1:9899。"
            + "使用 -a 或 action 为 status 时可省略")
    public void setServiceNames(String serviceNames) {
        this.serviceNames = Arrays.stream(serviceNames.split(",")).map(String::trim).collect(Collectors.toList());
    }

    @Option(longName = "all", shortName = "a", flag = true)
    @Description("作用于全部服务，此时无需指定服务名")
    public void setAll(Boolean all) {
        this.all = all;
    }

    @Override
    public void run() {
        final List<ServiceInstance> service = getServiceList();
        if (null == service || service.isEmpty()) {
            // 指定了服务名却一个都没匹配到：对调用方而言这是失败，而不是"需要看帮助"
            throw failed("未找到匹配的服务：" + String.join(",", serviceNames));
        }
        if (ACTION_STATUS.equals(action)) {
            echoServices();
            return;
        }
        client.registerSubscriber(this);
        final String tips = "Service " + String.join(",", serviceNames) + " " + action;
        try {
            latch = new CountDownLatch(service.size());
            switch (action) {
                case ACTION_START:
                    client.startService(service);
                    break;
                case ACTION_STOP:
                    client.stopService(service);
                    break;
                case ACTION_RESTART:
                    client.restartService(service);
                    break;
                default:
                    // @CliChoices 已在参数解析阶段校验，此处仅为防御
                    throw new ClientCommandBuilder.UsageException(
                            "action 只能是 start、stop、restart 或 status，实际为：" + action, "service");
            }
            if (!latch.await(WAIT_SECONDS, TimeUnit.SECONDS)) {
                throw failed(tips + " 在 " + WAIT_SECONDS + " 秒内未达到目标状态（超时）");
            }
            println(tips + " success.");
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw failed(tips + " 被中断");
        } finally {
            client.deregisterSubscriber(this);
        }
    }

    @Override
    public void cancel() {  // default implementation ignored
    }

    @Override
    public void onEvent(TaskLifecycleEvent event) {
        synchronized (this) {
            switch (action) {
                case ACTION_START:
                case ACTION_RESTART:
                    if (event.getLifecycle() == TaskLifecycle.FINISHED ||
                            event.getLifecycle() == TaskLifecycle.AFTER_STARTED ||
                            event.getLifecycle() == TaskLifecycle.START_FAILED ||
                            event.getLifecycle() == TaskLifecycle.SCHEDULING) {
                        latch.countDown();
                    }
                    break;
                case ACTION_STOP:
                    if (event.getLifecycle() == TaskLifecycle.AFTER_STOPPED ||
                            event.getLifecycle() == TaskLifecycle.STOP_FAILED) {
                        latch.countDown();
                    }
                    break;
                default:
                    break;
            }
        }
    }

    @Override
    public Class<? extends JarbootEvent> subscribeType() {
        return TaskLifecycleEvent.class;
    }

    private void echoServices() {
        final List<ServiceInstance> matched = new ArrayList<>();
        wrapperList(this.client.getServiceGroup(), matched);
        if (json) {
            // 与 list/info 保持一致：--json 时输出结构化数据，供程序/AI 解析
            final List<Map<String, Object>> rows = new ArrayList<>(matched.size());
            matched.forEach(service -> {
                final Map<String, Object> item = new java.util.LinkedHashMap<>(8);
                item.put("name", service.getName());
                item.put("sid", service.getSid());
                item.put("group", service.getGroup());
                item.put("status", service.getStatus());
                item.put("host", service.getHost());
                item.put("online", null != service.getOnline() && service.getOnline());
                rows.add(item);
            });
            final Map<String, Object> result = new java.util.LinkedHashMap<>(4);
            result.put("count", rows.size());
            result.put("services", rows);
            printlnJson(result);
            return;
        }
        final List<List<String>> rows = new ArrayList<>(matched.size());
        matched.forEach(service -> rows.add(Arrays.asList(
                StringUtils.isEmpty(service.getSid()) ? "-" : service.getSid(),
                service.getName(),
                withDefault(service.getGroup()),
                withDefault(service.getStatus()),
                withDefault(service.getHost()))));
        println(RenderUtil.renderTable(HEADER, rows, tableWidth(), null));
    }

    private List<ServiceInstance> getServiceList() {
        if (Boolean.TRUE.equals(all)) {
            final List<ServiceInstance> services = new ArrayList<>();
            this.serviceNames = new ArrayList<>();
            wrapperList(this.client.getServiceGroup(), services);
            return services;
        }
        if (null == serviceNames || serviceNames.isEmpty()) {
            if (ACTION_STATUS.equals(action)) {
                // status 未指定服务名：查看全部
                final List<ServiceInstance> services = new ArrayList<>();
                this.serviceNames = new ArrayList<>();
                wrapperList(this.client.getServiceGroup(), services);
                return services;
            }
            throw new ClientCommandBuilder.UsageException("请指定服务名，或使用 -a 作用于全部服务", "service");
        }
        return serviceNames.stream().map(name -> {
            ServiceInstance instance = new ServiceInstance();
            if (clusterMode) {
                int index = name.indexOf("@");
                if (index > 0) {
                    instance.setHost(name.substring(index + 1).trim());
                    name = name.substring(0, index);
                }
            }
            instance.setName(name);
            return instance;
        }).collect(Collectors.toList());
    }

    /** 递归收集叶子节点（即具体服务），并同步记录服务名 */
    private void wrapperList(List<ServiceInstance> list, List<ServiceInstance> rows) {
        list.forEach(service -> {
            if (CommonConst.NODE_ROOT == service.getNodeType() || CommonConst.NODE_GROUP == service.getNodeType()) {
                wrapperList(service.getChildren(), rows);
            } else {
                if (null != serviceNames) {
                    serviceNames.add(service.getName());
                }
                rows.add(service);
            }
        });
    }

    private static final List<String> HEADER = Arrays.asList("SID", "NAME", "GROUP", "STATUS", "HOST");
}
