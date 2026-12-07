package io.github.majianzheng.jarboot.core.cmd.express;

import ognl.ClassResolver;
import ognl.OgnlContext;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 *
 * @author majianzheng
 * 以下代码基于开源项目Arthas适配修改
 */
public class ClassLoaderClassResolver implements ClassResolver {

    private ClassLoader classLoader;

    private Map<String, Class<?>> classes = new ConcurrentHashMap<>(101);

    public ClassLoaderClassResolver(ClassLoader classLoader) {
        this.classLoader = classLoader;
    }

    /**
     * OGNL 3.4 起：第二个参数由 Map 变为 OgnlContext，返回类型变为泛型。解析逻辑保持不变。
     * @param className 类名
     * @param context OGNL上下文
     * @param <T> 类类型
     * @return 解析到的类，找不到时返回null
     * @throws ClassNotFoundException 找不到类
     */
    @SuppressWarnings("unchecked")
    @Override
    public <T> Class<T> classForName(String className, OgnlContext context) throws ClassNotFoundException {
        Class<?> result = null;

        if ((result = classes.get(className)) == null) {
            try {
                result = classLoader.loadClass(className);
            } catch (ClassNotFoundException ex) {
                final char dot = '.';
                if (className.indexOf(dot) == -1) {
                    result = Class.forName("java.lang." + className);
                    classes.put("java.lang." + className, result);
                }
            }
            if (result == null) {
                return null;
            }
            classes.put(className, result);
        }
        return (Class<T>) result;
    }

}
