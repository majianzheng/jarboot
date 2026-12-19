package io.github.majianzheng.jarboot.config;

import org.springframework.core.annotation.Order;
import org.springframework.boot.autoconfigure.security.SecurityProperties;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import javax.servlet.FilterChain;
import javax.servlet.ServletException;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.Arrays;
import java.util.List;

/**
 * 控制台入口分发：手机 / Pad 等触屏设备访问时自动下发移动版控制台（/jarboot/m/），
 * 其余设备照原逻辑返回电脑版 index.html。仅按 User-Agent 自动识别，不提供手动切换。
 * <p>做成 Filter 而不是 Controller：电脑版入口必须继续由静态资源处理器返回 index.html，
 * 若由 Controller 接管再 forward 会再次命中自身。Filter 位于 Spring Security 之前，
 * 只做 302，不涉及任何业务数据。</p>
 * <p>两套前端的静态资源路径互不重叠（电脑版 /jarboot/assets/*，移动版 /jarboot/m/*），只需分发入口 HTML。</p>
 *
 * @author majianzheng
 */
@Component
// 必须排在 Spring Security 过滤链（SecurityProperties.DEFAULT_FILTER_ORDER = -100）之前：
// 未登录访问 /jarboot/ 时安全链会直接 401，入口分发就没有机会执行
@Order(SecurityProperties.DEFAULT_FILTER_ORDER - 10)
public class UiEntryFilter extends OncePerRequestFilter {
    /** 移动版入口 */
    public static final String MOBILE_ENTRY = "/jarboot/m/";
    /** 移动版入口目录（不带斜杠的写法） */
    public static final String MOBILE_DIR = "/jarboot/m";
    /** 移动版入口 HTML（Spring 静态处理器不会为目录请求自动补 index.html） */
    public static final String MOBILE_INDEX = "/jarboot/m/index.html";
    /** 电脑版入口 */
    public static final String PC_ENTRY = "/jarboot/index.html";
    /** 会参与分发的电脑版入口地址（含生产环境 "/" 跳转后的目标） */
    private static final List<String> PC_ENTRIES = Arrays.asList("/jarboot", "/jarboot/", PC_ENTRY);

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        final String path = pathOf(request);
        if (!"GET".equalsIgnoreCase(request.getMethod())) {
            chain.doFilter(request, response);
            return;
        }
        if (MOBILE_ENTRY.equals(path) || MOBILE_DIR.equals(path)) {
            // /jarboot/m 与 /jarboot/m/ 直接 forward 到 index.html，地址栏保持干净的 /jarboot/m/（hash 路由 base 依赖它）
            response.setHeader("Cache-Control", "no-cache");
            request.getRequestDispatcher(MOBILE_INDEX).forward(request, response);
            return;
        }
        if (PC_ENTRIES.contains(path)) {
            if (useMobile(request)) {
                redirect(response, request, MOBILE_ENTRY);
            } else if (!PC_ENTRY.equals(path)) {
                // 电脑版：/jarboot、/jarboot/ 统一落到静态 index.html（它由安全配置放行，再由前端路由到登录页）
                redirect(response, request, PC_ENTRY);
            } else {
                chain.doFilter(request, response);
            }
            return;
        }
        chain.doFilter(request, response);
    }

    /** 是否下发移动版：仅按 User-Agent 识别 */
    static boolean useMobile(HttpServletRequest request) {
        return DeviceDetector.isMobileDevice(request.getHeader("User-Agent"));
    }

    /** 去掉 contextPath 的请求路径，空则 "/" */
    static String pathOf(HttpServletRequest request) {
        String uri = request.getRequestURI();
        final String ctx = request.getContextPath();
        if (null != ctx && !ctx.isEmpty() && null != uri && uri.startsWith(ctx)) {
            uri = uri.substring(ctx.length());
        }
        if (null == uri || uri.isEmpty()) {
            return "/";
        }
        final int q = uri.indexOf('?');
        return q >= 0 ? uri.substring(0, q) : uri;
    }

    private static void redirect(HttpServletResponse response, HttpServletRequest request, String location) throws IOException {
        response.setHeader("Cache-Control", "no-store");
        response.sendRedirect(request.getContextPath() + location);
    }
}
