package io.github.majianzheng.jarboot.controller;

import io.github.majianzheng.jarboot.cluster.ClusterClient;
import io.github.majianzheng.jarboot.cluster.ClusterClientManager;
import io.github.majianzheng.jarboot.common.pojo.ResponseVo;
import io.github.majianzheng.jarboot.common.utils.HttpResponseUtils;
import io.github.majianzheng.jarboot.monitor.MonitorService;
import io.github.majianzheng.jarboot.monitor.vo.MonitMetric;
import io.github.majianzheng.jarboot.monitor.vo.Server;
import io.github.majianzheng.jarboot.utils.CommonUtils;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import javax.annotation.Resource;
import java.util.Collections;
import java.util.List;

/**
 * 资源监控
 * @author majianzheng
 */
@RequestMapping(value = "/api/jarboot/monitor")
@RestController
public class MonitorController {
    @Resource
    MonitorService monitorService;

    /**
     * 获取服务器运行信息
     * @param clusterNode 集群节点
     * @return 服务器运行信息
     */
    @GetMapping(value = "/server")
    public ResponseVo<Server> getServerInfo(@RequestParam(required = false) String clusterNode) {
        if (CommonUtils.needProxy(clusterNode)) {
            ClusterClient client = ClusterClientManager.getInstance().getClient(clusterNode);
            return HttpResponseUtils.success(client.getServerInfo());
        }
        return HttpResponseUtils.success(monitorService.getServerInfo());
    }

    /**
     * 获取服务器历史监控指标
     * @param clusterNode 集群节点（为空表示本机）
     * @param start 起始时间戳(ms)，可为空
     * @param end 结束时间戳(ms)，可为空
     * @return 按时间升序的监控指标
     */
    @GetMapping(value = "/history")
    public ResponseVo<List<MonitMetric>> getHistory(@RequestParam(required = false) String clusterNode,
                                                    @RequestParam(required = false) Long start,
                                                    @RequestParam(required = false) Long end) {
        if (CommonUtils.needProxy(clusterNode)) {
            ClusterClient client = ClusterClientManager.getInstance().getClient(clusterNode);
            return HttpResponseUtils.success(client.getServerHistory(start, end));
        }
        return HttpResponseUtils.success(monitorService.getHistory(clusterNode, start, end));
    }
}
