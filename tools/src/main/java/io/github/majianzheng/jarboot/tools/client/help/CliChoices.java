package io.github.majianzheng.jarboot.tools.client.help;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * 位置参数的可选取值。与 {@link io.github.majianzheng.jarboot.api.cmd.annotation.Argument} 一起写在 setter 上。
 * <p>
 * 公共注解 {@code @Argument} 被 agent 侧诊断命令共用，不具备 choices 属性；CLI 的取值约束由本注解表达，
 * 不改动公共 API。声明后帮助文本与 JSON schema 会给出可选值，参数解析时也会校验。
 * @author majianzheng
 */
@Documented
@Retention(RetentionPolicy.RUNTIME)
@Target({ElementType.METHOD})
public @interface CliChoices {

    /**
     * 可选取值。
     * @return 可选取值
     */
    String[] value();
}
