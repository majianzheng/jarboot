package io.github.majianzheng.jarboot.tools.client.help;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * 命令示例。示例是 CLI 的文档属性，显式声明而非从描述文本中解析，供帮助文本与 JSON schema 共同使用。
 * <p>每个元素为一个示例命令行（不含 {@code jarboot$>} 提示符）。
 * @author majianzheng
 */
@Documented
@Retention(RetentionPolicy.RUNTIME)
@Target({ElementType.TYPE})
public @interface CliExamples {

    /**
     * 示例命令行列表。
     * @return 示例
     */
    String[] value();
}
