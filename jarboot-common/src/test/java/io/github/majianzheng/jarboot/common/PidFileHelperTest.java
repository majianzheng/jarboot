package io.github.majianzheng.jarboot.common;

import org.junit.Assert;
import org.junit.Test;

public class PidFileHelperTest {
    @Test
    public void illegalSidIsIgnored() {
        //sid 含路径分隔符或 .. 时不得读到、写到 pid 目录之外，直接忽略
        Assert.assertEquals("", PidFileHelper.getServerPidString("../../evil"));
        Assert.assertEquals("", PidFileHelper.getServerPidString(null));
        Assert.assertEquals("", PidFileHelper.getServerPidString(""));
        PidFileHelper.writePidFile("../../evil");
        PidFileHelper.deletePidFile("../../evil");
        PidFileHelper.writePidFile("a/b");
        PidFileHelper.deletePidFile("a/b");
    }
}
