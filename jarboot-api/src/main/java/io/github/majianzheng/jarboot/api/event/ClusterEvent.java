package io.github.majianzheng.jarboot.api.event;

/**
 * Cluster event
 * @author majianzheng
 */
public class ClusterEvent implements JarbootEvent {
    private boolean flag = true;

    public void marked() {
        flag = false;
    }

    public boolean canNotify() {
        return flag;
    }

    /**
     * JSON 协议序列化支持：flag 必须随事件跨节点传输，
     * 否则对端收到事件后 canNotify() 恒为 true，会造成集群间循环广播。
     * @return 是否继续向其他集群节点广播
     */
    public boolean isFlag() {
        return flag;
    }

    public void setFlag(boolean flag) {
        this.flag = flag;
    }
}
