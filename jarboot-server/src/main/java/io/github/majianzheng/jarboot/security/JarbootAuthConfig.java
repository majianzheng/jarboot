package io.github.majianzheng.jarboot.security;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.config.BeanIds;
import org.springframework.security.config.annotation.authentication.configuration.AuthenticationConfiguration;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configuration.WebSecurityCustomizer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.security.web.util.matcher.AntPathRequestMatcher;
import org.springframework.security.web.util.matcher.RequestMatcher;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;
import org.springframework.web.filter.CorsFilter;

import java.util.stream.Stream;


/**
 * @author majianzheng
 */
@Configuration
@EnableMethodSecurity
@EnableWebSecurity
@SuppressWarnings({"java:S6830"})
public class JarbootAuthConfig {

    @Bean
    public CorsFilter corsFilter() {
        CorsConfiguration corsConfiguration = new CorsConfiguration();
        corsConfiguration.addAllowedOriginPattern("*");
        corsConfiguration.addAllowedHeader("*");
        corsConfiguration.addAllowedMethod("*");
        corsConfiguration.setAllowCredentials(true);
        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/**", corsConfiguration);
        return new CorsFilter(source);
    }

    @Bean
    public WebSecurityCustomizer webSecurityCustomizer() {
        return web -> web.ignoring().requestMatchers(
                Stream.of( "/**/*.png", "/**/*.ico", "/**/*.html", "/**/*.js", "/**/*.css", "/**/*.md", "/**/*.map", "/**/*.svg",
                        "/**/*.woff", "/**/*.woff2", "/**/*.ttf", "/**/*.eot", "/**/*.wasm", "/**/*.txt", "/**/*.json",
                        "/jarboot/preferences/productName")
                        .map(this::createStaticMatcher).toArray(RequestMatcher[]::new)
        ).requestMatchers(
                new AntPathRequestMatcher("/api/jarboot/auth/login"),
                new AntPathRequestMatcher("/api/jarboot/auth/openApiToken"),
                new AntPathRequestMatcher("/**/public/**"),
                // 移动端入口目录（index.html 由静态资源处理器补全，无扩展名，需单独放行；接口仍需登录）
                new AntPathRequestMatcher("/jarboot/m", HttpMethod.GET.name()),
                new AntPathRequestMatcher("/jarboot/m/", HttpMethod.GET.name()),
                new AntPathRequestMatcher("/", HttpMethod.GET.name()),
                new AntPathRequestMatcher("/error"));
    }

    private AntPathRequestMatcher createStaticMatcher(String url) {
        return new AntPathRequestMatcher(url, HttpMethod.GET.name());
    }

    @Bean(name = BeanIds.AUTHENTICATION_MANAGER)
    public AuthenticationManager authenticationManagerBean(AuthenticationConfiguration config) throws Exception {
        return config.getAuthenticationManager();
    }

    @Bean
    public SecurityFilterChain filterChain(HttpSecurity http, JwtTokenManager tokenProvider) throws Exception {
        // 前后端分离的单页应用（Cookie维持登录态）无法使用Spring Security默认的CSRF Token机制，故关闭；
        // CSRF 防护由以下措施承担：登录态Cookie设置 SameSite=Lax（见 AuthController#newCookie），
        // 以及 {@link OriginCsrfFilter} 对非安全方法请求的 Origin 同源校验（跨站的修改请求返回403）。
        http.csrf().disable().cors()
                .and().sessionManagement().sessionCreationPolicy(SessionCreationPolicy.STATELESS)
                .and().exceptionHandling().authenticationEntryPoint(new JwtAuthenticationEntryPoint());
        // disable cache
        http.headers().cacheControl();

        http.addFilterBefore(new JwtAuthenticationTokenFilter(tokenProvider),
                UsernamePasswordAuthenticationFilter.class).httpBasic();

        return http.build();
    }
    
    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }
}
