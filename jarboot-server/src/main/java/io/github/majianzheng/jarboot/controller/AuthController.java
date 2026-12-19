package io.github.majianzheng.jarboot.controller;

import io.github.majianzheng.jarboot.api.constant.CommonConst;
import io.github.majianzheng.jarboot.cluster.ClusterClientManager;
import io.github.majianzheng.jarboot.common.JarbootException;
import io.github.majianzheng.jarboot.common.annotation.EnableAuditLog;
import io.github.majianzheng.jarboot.common.pojo.ResponseVo;
import io.github.majianzheng.jarboot.common.utils.HttpResponseUtils;
import io.github.majianzheng.jarboot.common.utils.StringUtils;
import io.github.majianzheng.jarboot.constant.AuthConst;
import io.github.majianzheng.jarboot.entity.User;
import io.github.majianzheng.jarboot.security.JarbootUser;
import io.github.majianzheng.jarboot.security.JwtTokenManager;
import io.github.majianzheng.jarboot.service.OpenApiService;
import io.github.majianzheng.jarboot.service.UserService;
import io.github.majianzheng.jarboot.utils.CommonUtils;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.*;

import javax.annotation.Resource;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;
import org.springframework.http.HttpHeaders;

/**
 * 鉴权接口
 * @author majianzheng
 */
@RequestMapping(value = CommonConst.AUTH_CONTEXT)
@RestController
public class AuthController {
    private static final String PARAM_USERNAME = "username";

    private static final String PARAM_PASSWORD = "password";

    private static final String FORWARDED_PROTO_HEADER = "X-Forwarded-Proto";

    @Resource
    private JwtTokenManager jwtTokenManager;
    @Resource
    private AuthenticationManager authenticationManager;
    @Resource
    private UserService userService;

    @Value("${jarboot.token.expire.seconds:7776000}")
    private long expireSeconds;

    /**
     * 获取当前登录的用户
     * @return 结果
     */
    @GetMapping(value="/getCurrentUser")
    public ResponseVo<User> getCurrentUser() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        User user = userService.findUserByUsername(authentication.getName());
        return HttpResponseUtils.success(user);
    }

    /**
     * 登入系统
     * @param request http请求
     * @param response http响应
     * @return 结果
     */
    @PostMapping(value="/login")
    @EnableAuditLog("登入系统")
    public ResponseVo<JarbootUser> login(HttpServletRequest request, HttpServletResponse response) {
        String token = CommonUtils.getToken(request);
        String username = request.getParameter(PARAM_USERNAME);
        if (StringUtils.isEmpty(username) && !StringUtils.isBlank(token)) {
            // 已经登录了，鉴定权限
            jwtTokenManager.validateToken(token);
            Authentication authentication = jwtTokenManager.getAuthentication(token);
            SecurityContextHolder.getContext().setAuthentication(authentication);
            username = authentication.getName();
        } else {
            try {
                String password = request.getParameter(PARAM_PASSWORD);
                token = resolveTokenFromUser(username, password);
            } catch (Exception e) {
                return HttpResponseUtils.error(e.getMessage(), e);
            }
        }
        User user = userService.findUserByUsername(username);
        String host = ClusterClientManager.getInstance().getSelfHost();
        JarbootUser jarbootUser = new JarbootUser();
        jarbootUser.setUsername(username);
        jarbootUser.setAccessToken(token);
        jarbootUser.setTokenTtl(expireSeconds);
        jarbootUser.setRoles(user.getRoles());
        jarbootUser.setAvatar(userService.getAvatar(username));
        jarbootUser.setHost(host);
        response.addHeader(HttpHeaders.SET_COOKIE, newCookie(AuthConst.TOKEN_COOKIE_NAME, token, (int)expireSeconds, request));
        if (StringUtils.isNotEmpty(ClusterClientManager.getInstance().getSelfHost())) {
            response.addHeader(HttpHeaders.SET_COOKIE, newCookie(AuthConst.CLUSTER_COOKIE_NAME, host, (int) expireSeconds, request));
        }
        return HttpResponseUtils.success(jarbootUser);
    }

    /**
     * 登出系统
     * @param request http请求
     * @param response http响应
     * @return 结果
     */
    @PostMapping(value="/logout")
    @EnableAuditLog("登出系统")
    public ResponseVo<String> logout(HttpServletRequest request, HttpServletResponse response) {
        String token = CommonUtils.getToken(request);
        jwtTokenManager.validateToken(token);
        SecurityContextHolder.getContext().setAuthentication(null);
        response.addHeader(HttpHeaders.SET_COOKIE, newCookie(AuthConst.TOKEN_COOKIE_NAME, StringUtils.EMPTY, 0, request));
        if (StringUtils.isNotEmpty(ClusterClientManager.getInstance().getSelfHost())) {
            response.addHeader(HttpHeaders.SET_COOKIE, newCookie(AuthConst.CLUSTER_COOKIE_NAME, StringUtils.EMPTY, 0, request));
        }
        return HttpResponseUtils.success("退出成功");
    }

    /**
     * 创建登录态Cookie
     * <p>
     * 前端统一通过 localStorage 中的 token 或服务端读取Cookie的方式使用登录态，JS无需读取该Cookie，因此设置 HttpOnly；
     * SameSite=Lax 用于降低跨站请求伪造风险；
     * Secure 属性仅当登录请求本身为https（或经反向代理以https访问，X-Forwarded-Proto=https）时开启，
     * JarBoot 常部署于内网 http 环境，若强制开启Secure会导致Cookie无法写入而登录失败。
     * Cookie值来源于请求（如集群host），去除CR/LF及控制字符，防止响应头注入。
     * </p>
     * @param name cookie名
     * @param value cookie值
     * @param maxAge 过期时间（秒）
     * @param request 当前请求
     * @return Set-Cookie 响应头的值
     */
    static String newCookie(String name, String value, int maxAge, HttpServletRequest request) {
        StringBuilder sb = new StringBuilder();
        sb.append(name).append("=").append(sanitizeHeaderValue(value));
        sb.append("; Path=/").append("; Max-Age=").append(maxAge);
        // HttpOnly：JS无法读取该Cookie
        sb.append("; HttpOnly");
        // SameSite=Lax：同站请求正常携带，跨站的POST等请求不会携带登录态
        // （当前Servlet API 的Cookie类不支持设置SameSite，因此直接拼接Set-Cookie响应头）
        sb.append("; SameSite=Lax");
        // 仅在https下设置Secure，内网http部署场景下不能强制开启，否则浏览器不会保存该Cookie
        if (isSecureRequest(request)) {
            sb.append("; Secure");
        }
        return sb.toString();
    }

    /**
     * 去除CR/LF及其他控制字符，防止请求值注入到响应头（响应拆分）
     * @param value 原始值
     * @return 净化后的值
     */
    static String sanitizeHeaderValue(String value) {
        if (null == value) {
            return StringUtils.EMPTY;
        }
        return value.replaceAll("[\\r\\n]", "").replaceAll("\\p{Cntrl}", "");
    }

    /**
     * 当前请求是否为https（兼容反向代理传递的 X-Forwarded-Proto）
     * @param request 当前请求
     * @return 是否https
     */
    static boolean isSecureRequest(HttpServletRequest request) {
        if (request.isSecure()) {
            return true;
        }
        String proto = request.getHeader(FORWARDED_PROTO_HEADER);
        if (StringUtils.isBlank(proto)) {
            return false;
        }
        return "https".equalsIgnoreCase(proto.split(",")[0].trim());
    }

    private String resolveTokenFromUser(String userName, String rawPassword) {
        String finalName;
        Authentication authenticate;
        try {
            UsernamePasswordAuthenticationToken authenticationToken = new UsernamePasswordAuthenticationToken(userName,
                    rawPassword);
            authenticate = authenticationManager.authenticate(authenticationToken);

            SecurityContextHolder.getContext().setAuthentication(authenticate);
        } catch (AuthenticationException e) {
            throw new JarbootException(e.getMessage(), e);
        }

        if (null == authenticate || StringUtils.isBlank(authenticate.getName())) {
            finalName = userName;
        } else {
            finalName = authenticate.getName();
        }
        return jwtTokenManager.createToken(finalName);
    }
}
