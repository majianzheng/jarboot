package io.github.majianzheng.jarboot.monitor.vo;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

/**
 * 资源监控历史指标 DAO
 * @author majianzheng
 */
@Repository
public interface MonitMetricDao extends JpaRepository<MonitMetric, Long> {

    /**
     * 按节点和时间范围查询历史指标（升序）
     * @param clusterNode 集群节点（null/空表示本机）
     * @param start 起始时间戳
     * @param end 结束时间戳
     * @return 指标列表
     */
    List<MonitMetric> findByClusterNodeAndSampleTimeBetweenOrderBySampleTimeAsc(
            String clusterNode, Long start, Long end);

    /**
     * 删除指定时间之前的数据（用于保留策略清理）
     * @param time 保留截止时间戳
     */
    void deleteBySampleTimeBefore(Long time);
}
