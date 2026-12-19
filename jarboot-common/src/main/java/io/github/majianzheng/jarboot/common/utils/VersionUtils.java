package io.github.majianzheng.jarboot.common.utils;

import java.io.InputStream;
import java.util.Comparator;
import java.util.Objects;
import java.util.Properties;

/**
 * Version utils.
 *
 * @author majianzheng
 */
@SuppressWarnings({"squid:S1444", "squid:ClassVariableVisibilityCheck"})
public class VersionUtils {
    
    public static String version;
    
    private static String clientVersion;
    
    /**
     * current version.
     */
    public static final String VERSION_PLACEHOLDER = "${project.version}";
    
    private static final String JARBOOT_VERSION_FILE = "jarboot-version.txt";
    
    static {
        try (InputStream in = VersionUtils.class.getClassLoader().getResourceAsStream(JARBOOT_VERSION_FILE)) {
            Properties props = new Properties();
            props.load(in);
            String val = props.getProperty("version");
            if (val != null && !VERSION_PLACEHOLDER.equals(val)) {
                version = val;
                clientVersion = "Jarboot:v" + VersionUtils.version;
            }
        } catch (Exception e) {
            //ignore
        }
    }
    
    private static final Comparator<String> STRING_COMPARATOR = String::compareTo;
    
    /**
     * compare two version who is latest.
     *
     * @param versionA version A, like x.y.z(-beta)
     * @param versionB version B, like x.y.z(-beta)
     * @return compare result
     */
    public static int compareVersion(final String versionA, final String versionB) {
        final String[] sA = versionA.split("\\.");
        final String[] sB = versionB.split("\\.");
        int expectSize = 3;
        if (sA.length != expectSize || sB.length != expectSize) {
            throw new IllegalArgumentException("version must be like x.y.z(-beta)");
        }
        int first = Objects.compare(sA[0], sB[0], STRING_COMPARATOR);
        if (first != 0) {
            return first;
        }
        int second = Objects.compare(sA[1], sB[1], STRING_COMPARATOR);
        if (second != 0) {
            return second;
        }
        return Objects.compare(sA[2].split("-")[0], sB[2].split("-")[0], STRING_COMPARATOR);
    }
    
    public static String getFullClientVersion() {
        return clientVersion;
    }

    /**
     * 去掉版本号前的 v/V 与空白，如 "v3.5.1" -> "3.5.1"
     * @param version 原始版本号
     * @return 规范化后的版本号，null 返回 null
     */
    public static String normalizeVersion(String version) {
        if (null == version) {
            return null;
        }
        String value = version.trim();
        while (value.startsWith("v") || value.startsWith("V")) {
            value = value.substring(1);
        }
        return value.trim();
    }

    /**
     * 宽松的语义化版本比较（用于检查新版本）：
     * 按点号逐段比较数字（10 大于 9，缺失段按 0），带预发布后缀的版本小于同号正式版（1.0.0-beta &lt; 1.0.0），
     * 预发布段之间按 alpha &lt; beta &lt; rc &lt; 其他 字典序比较。不抛异常，解析不了的段按字符串比较。
     *
     * @param versionA 版本 A，如 3.5.1 / v3.5.1 / 3.5.1-beta
     * @param versionB 版本 B
     * @return A 新于 B 返回正数，相等 0，旧于 B 返回负数
     */
    public static int compareSemantic(String versionA, String versionB) {
        String a = normalizeVersion(versionA);
        String b = normalizeVersion(versionB);
        if (Objects.equals(a, b)) {
            return 0;
        }
        if (null == a || a.isEmpty()) {
            return -1;
        }
        if (null == b || b.isEmpty()) {
            return 1;
        }
        String[] partsA = splitMainAndPre(a);
        String[] partsB = splitMainAndPre(b);
        String[] numsA = partsA[0].split("\\.");
        String[] numsB = partsB[0].split("\\.");
        int size = Math.max(numsA.length, numsB.length);
        for (int i = 0; i < size; i++) {
            int result = compareSegment(i < numsA.length ? numsA[i] : "0", i < numsB.length ? numsB[i] : "0");
            if (0 != result) {
                return result;
            }
        }
        String preA = partsA[1];
        String preB = partsB[1];
        if (preA.isEmpty() && preB.isEmpty()) {
            return 0;
        }
        // 正式版 > 预发布版
        if (preA.isEmpty()) {
            return 1;
        }
        if (preB.isEmpty()) {
            return -1;
        }
        int rankDiff = preRank(preA) - preRank(preB);
        if (0 != rankDiff) {
            return rankDiff;
        }
        // RC1 与 rc1 视为同一个预发布版本
        return preA.compareToIgnoreCase(preB);
    }

    private static String[] splitMainAndPre(String version) {
        int idx = version.indexOf('-');
        if (idx < 0) {
            idx = version.indexOf('+');
        }
        if (idx < 0) {
            return new String[]{version, ""};
        }
        return new String[]{version.substring(0, idx), version.substring(idx + 1)};
    }

    private static int compareSegment(String a, String b) {
        if (a.matches("\\d+") && b.matches("\\d+")) {
            // 纯数字：先比位数再比字典序，避免超长数字溢出
            String x = a.replaceFirst("^0+(?!$)", "");
            String y = b.replaceFirst("^0+(?!$)", "");
            return x.length() != y.length() ? x.length() - y.length() : x.compareTo(y);
        }
        return a.compareTo(b);
    }

    private static int preRank(String pre) {
        String lower = pre.toLowerCase();
        if (lower.startsWith("alpha")) {
            return 1;
        }
        if (lower.startsWith("beta")) {
            return 2;
        }
        if (lower.startsWith("rc")) {
            return 3;
        }
        return 4;
    }

    private VersionUtils() {}
}
