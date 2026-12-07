package io.github.majianzheng.jarboot.core.cmd.express;

import io.github.majianzheng.jarboot.core.utils.LogUtils;
import org.junit.Assert;
import org.junit.BeforeClass;
import org.junit.Test;

import java.io.File;
import java.nio.file.Files;

/**
 * OGNL 表达式执行器的回归测试。
 * 用于固定 OGNL 3.4 适配后的行为：变量绑定、私有成员访问、重置，以及两个工厂入口。
 * @author majianzheng
 */
public class OgnlExpressTest {

    private static final int ANSWER = 42;

    @SuppressWarnings("unused")
    private static class Demo {
        private String name;

        Demo() {
            this("demo");
        }

        Demo(String name) {
            this.name = name;
        }

        public int add(int a, int b) {
            return a + b;
        }
    }

    /**
     * jarboot-core 中各类的 logger 均在类加载时从 LogUtils 静态获取，
     * 正常由 agent 启动流程（JarbootBootstrap）先行初始化。
     * 单测没有该流程，因此这里在临时目录上初始化一次（LogUtils#init 自带幂等保护）。
     */
    @BeforeClass
    public static void initLog() throws Exception {
        File logHome = Files.createTempDirectory("jarboot-ognl-test").toFile();
        LogUtils.init(logHome.getAbsolutePath(), "ognl-test");
        Assert.assertNotNull("LogUtils must be initialised, otherwise errors in OgnlExpress#get are masked by an NPE",
                LogUtils.getLogger());
    }

    @Test
    public void testBindVariable() throws ExpressException {
        Express express = new OgnlExpress();
        express.bind("cost", 100);
        // 上下文变量需以 # 引用，与 OGNL 标准语义一致
        Assert.assertEquals(100, express.get("#cost"));
        Assert.assertEquals(101, express.get("#cost + 1"));
        Assert.assertEquals("cost:100", express.get("\"cost:\" + #cost"));
    }

    @Test
    public void testBindRootObject() throws ExpressException {
        Express express = new OgnlExpress().bind(new Demo());
        // 根对象：直接访问属性与方法
        Assert.assertEquals("demo", express.get("name"));
        Assert.assertEquals(3, express.get("add(1, 2)"));
    }

    @Test
    public void testAllowPrivateMemberAccess() throws ExpressException {
        // DefaultMemberAccess(true) 的替代实现必须真正放开私有成员的访问
        Express express = new OgnlExpress().bind(new Demo());
        Assert.assertEquals("demo", express.get("name"));
        Assert.assertEquals("DEMO", express.get("name.toUpperCase()"));
    }

    @Test
    public void testStaticClassReference() throws ExpressException {
        Express express = new OgnlExpress();
        Assert.assertEquals("42", express.get("@java.lang.String@valueOf(42)"));
        Assert.assertEquals(Integer.MAX_VALUE, express.get("@java.lang.Integer@MAX_VALUE"));
    }

    @Test
    public void testIsExpression() throws ExpressException {
        Express express = new OgnlExpress();
        express.bind("cost", 10);
        Assert.assertTrue(express.is("#cost > 5"));
        Assert.assertFalse(express.is("#cost > 50"));
    }

    @Test
    public void testResetClearsContext() throws ExpressException {
        Express express = new OgnlExpress();
        express.bind("cost", 100).bind(new Demo());
        Assert.assertEquals(100, express.get("#cost"));

        express.reset();
        // reset 后上下文被清空，原先绑定的变量不再可用，可重新绑定
        express.bind("cost", 7);
        Assert.assertEquals(7, express.get("#cost"));
        // 重新绑定根对象后可正常访问
        express.bind(new Demo());
        Assert.assertEquals("demo", express.get("name"));
    }

    @Test
    public void testInvalidExpressionThrows() {
        Express express = new OgnlExpress();
        try {
            // 语法上不合法的表达式必须抛出 ExpressException，而不是返回 null 或抛出其它类型
            express.get("#cost ++ + +");
            Assert.fail("expected ExpressException");
        } catch (ExpressException e) {
            Assert.assertTrue(e.getMessage().contains("#cost ++ + +"));
            // 原始的 OGNL 异常必须作为 cause 保留，便于排查
            Assert.assertNotNull(e.getCause());
        }
    }

    @Test
    public void testThreadLocalExpress() throws ExpressException {
        // AdviceListenerAdapter / WatchAdviceListener 的入口：reset().bind(root)
        Express express = ExpressFactory.threadLocalExpress(new Demo());
        Assert.assertEquals("demo", express.get("name"));

        // 同一线程再次获取会先 reset，之前的根对象被替换
        Express again = ExpressFactory.threadLocalExpress(new Demo("other"));
        Assert.assertEquals("other", again.get("name"));
    }

    @Test
    public void testUnpooledExpress() throws ExpressException {
        // OgnlCommand 的入口：按指定 ClassLoader 解析类
        Express express = ExpressFactory.unpooledExpress(getClass().getClassLoader());
        Assert.assertEquals(ANSWER, express.get("@java.lang.Integer@valueOf(\"42\")"));

        // 传入 null 时回退到系统类加载器，同样可正常解析类
        Express byNullLoader = ExpressFactory.unpooledExpress(null);
        Assert.assertEquals(ANSWER, byNullLoader.get("@java.lang.Integer@valueOf(\"42\")"));
    }

    @Test
    public void testCustomClassResolverCaches() throws ClassNotFoundException {
        CustomClassResolver resolver = CustomClassResolver.CUSTOM_CLASS_RESOLVER;
        Class<?> first = resolver.classForName("java.lang.String", null);
        Class<?> second = resolver.classForName("java.lang.String", null);
        Assert.assertSame(String.class, first);
        Assert.assertSame(first, second);
    }

    @Test
    public void testClassLoaderClassResolver() throws ClassNotFoundException {
        ClassLoaderClassResolver resolver = new ClassLoaderClassResolver(getClass().getClassLoader());
        Assert.assertSame(String.class, resolver.classForName("java.lang.String", null));
        // 未带包名的简单类名回退到 java.lang
        Assert.assertSame(Integer.class, resolver.classForName("Integer", null));
        // 解析不到时返回 null（与原实现一致）
        Assert.assertNull(resolver.classForName("com.not.exists.Missing", null));
    }

    @Test(expected = ExpressException.class)
    public void testNullExpressionThrows() throws ExpressException {
        new OgnlExpress().get(null);
    }

    @Test
    public void testIsRequiresBooleanResult() throws ExpressException {
        final Express express = new OgnlExpress().bind("cost", 10);
        // 非布尔表达式应判为 false，而不是抛异常或误判为 true
        Assert.assertFalse(express.is("#cost"));
        Assert.assertTrue(express.is("true"));
        Assert.assertFalse(express.is("false"));
    }

    @Test
    public void testResetStillAllowsPrivateAccess() throws ExpressException {
        final Express express = new OgnlExpress().bind(new Demo());
        express.reset();
        express.bind(new Demo("after-reset"));
        // reset 重建上下文后，MemberAccess 仍应允许访问私有字段
        Assert.assertEquals("after-reset", express.get("name"));
    }

    @Test
    public void testClassLoaderResolverFindsTestClass() throws ClassNotFoundException {
        final ClassLoaderClassResolver resolver =
                new ClassLoaderClassResolver(getClass().getClassLoader());
        final Class<?> found = resolver.classForName(OgnlExpressTest.class.getName(), null);
        Assert.assertSame(OgnlExpressTest.class, found);
    }
}
