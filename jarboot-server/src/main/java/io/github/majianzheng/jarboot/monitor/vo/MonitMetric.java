package io.github.majianzheng.jarboot.monitor.vo;

import io.github.majianzheng.jarboot.entity.AbstractBaseEntity;

import javax.persistence.Entity;
import javax.persistence.Index;
import javax.persistence.Table;

/**
 * 资源监控历史指标（落库）
 * @author majianzheng
 */
@Table(name = MonitMetric.TABLE_NAME, indexes = {
        @Index(name = "idx_monit_cluster_time", columnList = "clusterNode, sampleTime")
})
@Entity
public class MonitMetric extends AbstractBaseEntity {
    public static final String TABLE_NAME = "monit_metric";

    /**
     * 集群节点（本机为空/默认）
     */
    private String clusterNode;

    /**
     * 服务器名称
     */
    private String hostName;

    /**
     * CPU核心数
     */
    private Integer cpuNum;

    /**
     * CPU用户使用率(0-100)
     */
    private Double cpuUsed;

    /**
     * CPU系统使用率(0-100)
     */
    private Double cpuSys;

    /**
     * CPU空闲率(0-100)
     */
    private Double cpuFree;

    /**
     * 系统内存总量(bytes)
     */
    private Long memTotal;

    /**
     * 系统内存已用(bytes)
     */
    private Long memUsed;

    /**
     * JVM内存总量(bytes)
     */
    private Long jvmTotal;

    /**
     * JVM内存已用(bytes)
     */
    private Long jvmUsed;

    /**
     * 采样时间戳(ms)
     */
    private Long sampleTime;

    public String getClusterNode() {
        return clusterNode;
    }

    public void setClusterNode(String clusterNode) {
        this.clusterNode = clusterNode;
    }

    public String getHostName() {
        return hostName;
    }

    public void setHostName(String hostName) {
        this.hostName = hostName;
    }

    public Integer getCpuNum() {
        return cpuNum;
    }

    public void setCpuNum(Integer cpuNum) {
        this.cpuNum = cpuNum;
    }

    public Double getCpuUsed() {
        return cpuUsed;
    }

    public void setCpuUsed(Double cpuUsed) {
        this.cpuUsed = cpuUsed;
    }

    public Double getCpuSys() {
        return cpuSys;
    }

    public void setCpuSys(Double cpuSys) {
        this.cpuSys = cpuSys;
    }

    public Double getCpuFree() {
        return cpuFree;
    }

    public void setCpuFree(Double cpuFree) {
        this.cpuFree = cpuFree;
    }

    public Long getMemTotal() {
        return memTotal;
    }

    public void setMemTotal(Long memTotal) {
        this.memTotal = memTotal;
    }

    public Long getMemUsed() {
        return memUsed;
    }

    public void setMemUsed(Long memUsed) {
        this.memUsed = memUsed;
    }

    public Long getJvmTotal() {
        return jvmTotal;
    }

    public void setJvmTotal(Long jvmTotal) {
        this.jvmTotal = jvmTotal;
    }

    public Long getJvmUsed() {
        return jvmUsed;
    }

    public void setJvmUsed(Long jvmUsed) {
        this.jvmUsed = jvmUsed;
    }

    public Long getSampleTime() {
        return sampleTime;
    }

    public void setSampleTime(Long sampleTime) {
        this.sampleTime = sampleTime;
    }
}
