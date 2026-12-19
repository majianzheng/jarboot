package io.github.majianzheng.jarboot.monitor;

import io.github.majianzheng.jarboot.monitor.vo.MonitMetric;
import io.github.majianzheng.jarboot.monitor.vo.MonitMetricDao;
import io.github.majianzheng.jarboot.monitor.vo.Server;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import javax.annotation.Resource;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;
import org.springframework.transaction.annotation.Transactional;

/**
 * 监控服务
 * @author majianzheng
 */
@Service
public class MonitorService {
    private static final Logger logger = LoggerFactory.getLogger(MonitorService.class);

    /**
     * 采样间隔(ms)：默认10秒
     */
    private static final long SAMPLE_INTERVAL_MS = 10_000L;

    /**
     * 历史数据保留时长：默认只保留最近6小时
     */
    private static final long RETENTION_HOURS = 6;

    @Resource
    private MonitMetricDao monitMetricDao;

    public Server getServerInfo() {
        Server server = new Server();
        server.setValueTo();
        return server;
    }

    /**
     * 后台定时采样落库，并清理过期数据。
     * 采样间隔 10s；每小时整点清理一次 6 小时前的旧数据。
     */
    @Scheduled(fixedDelay = SAMPLE_INTERVAL_MS)
    public void sample() {
        try {
            Server server = new Server();
            server.setValueTo();
            MonitMetric metric = new MonitMetric();
            metric.setClusterNode("");
            metric.setHostName(server.getSys().getComputerName());
            metric.setCpuNum(server.getCpu().getCpuNum());
            double totalCpu = server.getCpu().getTotal();
            metric.setCpuUsed(percent(server.getCpu().getUsed(), totalCpu));
            metric.setCpuSys(percent(server.getCpu().getSys(), totalCpu));
            metric.setCpuFree(percent(server.getCpu().getFree(), totalCpu));
            metric.setMemTotal((long) server.getMem().getTotal());
            metric.setMemUsed((long) server.getMem().getUsed());
            metric.setJvmTotal((long) server.getJvm().getTotal());
            metric.setJvmUsed((long) server.getJvm().getTotal() - (long) server.getJvm().getFree());
            metric.setSampleTime(System.currentTimeMillis());
            monitMetricDao.save(metric);
        } catch (Exception e) {
            logger.warn("采样监控指标失败", e);
        }
    }

    /**
     * 每小时整点清理一次过期历史数据（6小时前）
     */
    @Scheduled(cron = "0 0 0/1 * * ?")
    @Transactional
    public void cleanExpired() {
        try {
            long boundary = System.currentTimeMillis() - RETENTION_HOURS * 60 * 60 * 1000L;
            monitMetricDao.deleteBySampleTimeBefore(boundary);
        } catch (Exception e) {
            logger.warn("清理过期监控数据失败", e);
        }
    }

    /**
     * 查询历史监控指标
     * @param clusterNode 集群节点（null/空表示本机）
     * @param start 起始时间戳(ms)，可为null
     * @param end 结束时间戳(ms)，可为null
     * @return 按时间升序的指标列表
     */
    public List<MonitMetric> getHistory(String clusterNode, Long start, Long end) {
        String node = (null == clusterNode || clusterNode.isEmpty()) ? "" : clusterNode;
        long now = System.currentTimeMillis();
        long s = (null == start || start < 0) ? now - RETENTION_HOURS * 60L * 60 * 1000 : start;
        long e = (null == end || end < 0) ? now : end;
        return monitMetricDao.findByClusterNodeAndSampleTimeBetweenOrderBySampleTimeAsc(node, s, e);
    }

    /**
     * 计算百分比(0-100)，保留两位小数
     */
    private double percent(double value, double total) {
        if (total <= 0) {
            return 0;
        }
        return BigDecimal.valueOf(value)
                .divide(BigDecimal.valueOf(total), 4, RoundingMode.HALF_UP)
                .multiply(BigDecimal.valueOf(100))
                .setScale(2, RoundingMode.HALF_UP)
                .doubleValue();
    }
}
