package io.github.majianzheng.jarboot.config;

import java.util.regex.Pattern;

/**
 * 访问设备类型识别（纯函数，无第三方依赖）。
 * <p>用于决定首个 HTML 请求下发电脑版还是移动版控制台。识别只看 User-Agent；
 * iPadOS 13+ 的 Safari 会把 UA 伪装成 Macintosh，服务端无法区分，由前端再用 maxTouchPoints 二次确认。
 * 用户手动切换的偏好（Cookie）优先级高于这里的判定，见 {@link UiEntryController}。</p>
 *
 * @author majianzheng
 */
public final class DeviceDetector {
    /** 电脑端（含无法识别的 UA） */
    public static final String PC = "pc";
    /** 手机 */
    public static final String PHONE = "phone";
    /** 平板 */
    public static final String TABLET = "tablet";

    private static final Pattern IPAD_PATTERN = Pattern.compile("iPad|iPod");
    /** 平板：Android 不带 Mobile；HarmonyOS/鸿蒙 带 Pad/Tablet；通用 Tablet/Kindle/Silk */
    private static final Pattern TABLET_PATTERN = Pattern.compile(
            "Tablet|Kindle|Silk|Galaxy Tab|SM-T\\d|MediaPad|MatePad|Tab S|Tab A|\\bPad\\b",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern ANDROID_PATTERN = Pattern.compile("Android|HarmonyOS|Harmony|OpenHarmony|ArkWeb", Pattern.CASE_INSENSITIVE);
    private static final Pattern MOBILE_PATTERN = Pattern.compile("Mobile|iPhone|iPod|Windows Phone|Phone", Pattern.CASE_INSENSITIVE);
    private static final Pattern ANDROID_MOBILE_PATTERN = Pattern.compile("Android.*Mobile|HarmonyOS.*Mobile|OpenHarmony.*Mobile", Pattern.CASE_INSENSITIVE);

    private DeviceDetector() {
    }

    /**
     * 判定设备类型。
     *
     * @param userAgent 请求头 User-Agent，可为 null
     * @return {@link #PHONE} / {@link #TABLET} / {@link #PC}
     */
    public static String detect(String userAgent) {
        if (null == userAgent || userAgent.trim().isEmpty()) {
            return PC;
        }
        final String ua = userAgent.trim();
        if (IPAD_PATTERN.matcher(ua).find()) {
            // iPad 一律按平板；iPod 按 iPhone 的手机版处理
            return ua.contains("iPad") ? TABLET : PHONE;
        }
        if (ANDROID_PATTERN.matcher(ua).find()) {
            // 安卓/鸿蒙：UA 带 Mobile 的是手机，不带的（平板普遍如此）按平板
            if (ANDROID_MOBILE_PATTERN.matcher(ua).find() || (MOBILE_PATTERN.matcher(ua).find() && !TABLET_PATTERN.matcher(ua).find())) {
                return PHONE;
            }
            return TABLET;
        }
        if (MOBILE_PATTERN.matcher(ua).find()) {
            return PHONE;
        }
        if (TABLET_PATTERN.matcher(ua).find()) {
            return TABLET;
        }
        return PC;
    }

    /** 是否应下发移动版控制台（手机或平板） */
    public static boolean isMobileDevice(String userAgent) {
        return !PC.equals(detect(userAgent));
    }
}
