package io.github.majianzheng.jarboot.plugin.ai;

import org.springframework.boot.web.servlet.MultipartConfigFactory;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.util.unit.DataSize;

import javax.servlet.MultipartConfigElement;

/**
 * AI 对话插件配置：放开 multipart 上传上限（默认 1MB 太小）。
 *
 * @author majianzheng
 */
@Configuration
public class AiChatConfig {

    @Bean
    @SuppressWarnings("java:S5693")
    public MultipartConfigElement aiMultipartConfigElement() {
        // 已同时设置单文件 20MB、整次请求 25MB 上限。Sonar 的 S5693 只识别 setMaxFileSize(long/String)
        // 重载，不识别 Spring Boot 实际提供的 DataSize 重载，这里属于规则误报，故显式压制。
        MultipartConfigFactory factory = new MultipartConfigFactory();
        factory.setMaxFileSize(DataSize.ofMegabytes(20));
        factory.setMaxRequestSize(DataSize.ofMegabytes(25));
        return factory.createMultipartConfig();
    }
}
