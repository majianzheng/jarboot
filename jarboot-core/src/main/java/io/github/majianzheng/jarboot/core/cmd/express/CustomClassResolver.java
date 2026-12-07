package io.github.majianzheng.jarboot.core.cmd.express;

import ognl.ClassResolver;
import ognl.OgnlContext;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * @author majianzheng
 */
public class CustomClassResolver implements ClassResolver {

    public static final CustomClassResolver CUSTOM_CLASS_RESOLVER = new CustomClassResolver();

    private final Map<String, Class<?>> classes = new ConcurrentHashMap<>(101);

    private CustomClassResolver() {

    }

    /**
     * OGNL 3.4 起：第二个参数由 Map 变为 OgnlContext，返回类型变为泛型。解析逻辑保持不变。
     * @param className 类名
     * @param context OGNL上下文
     * @param <T> 类类型
     * @return 解析到的类
     * @throws ClassNotFoundException 找不到类
     */
    @SuppressWarnings({"unchecked", "java:S3824", "PMD.UndefineMagicConstantRule"})
    @Override
    public <T> Class<T> classForName(String className, OgnlContext context) throws ClassNotFoundException {
        Class<?> result = null;

        if ((result = classes.get(className)) == null) {
            try {
                ClassLoader classLoader = Thread.currentThread().getContextClassLoader();
                if (classLoader != null) {
                    result = classLoader.loadClass(className);
                } else {
                    result = Class.forName(className);
                }
            } catch (ClassNotFoundException ex) {
                if (className.indexOf('.') == -1) {
                    result = Class.forName("java.lang." + className);
                    classes.put("java.lang." + className, result);
                }
            }
            classes.put(className, result);
        }
        return (Class<T>) result;
    }
}
