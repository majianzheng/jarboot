package io.github.majianzheng.jarboot.core.cmd.express;

import io.github.majianzheng.jarboot.core.utils.LogUtils;
import ognl.ClassResolver;
import ognl.MemberAccess;
import ognl.Ognl;
import ognl.OgnlContext;
import org.slf4j.Logger;

import java.lang.reflect.AccessibleObject;
import java.lang.reflect.Member;

/**
 * @author majianzheng
 * 以下代码基于开源项目Arthas适配修改
 */
public class OgnlExpress implements Express {
    private static final Logger logger = LogUtils.getLogger();

    private Object bindObject;
    private OgnlContext context;

    /**
     * 替代 OGNL 3.4 中被移除的 DefaultMemberAccess(true)，语义保持一致：允许访问私有成员。
     * <p>
     * 注意 MemberAccess 的契约是三个方法的配合，仅实现 isAccessible 返回 true 并不能访问私有成员：
     * setup 负责在访问前调用 setAccessible(true) 并返回需还原的原状态，restore 负责访问后还原。
     * OGNL 3.4 的 AbstractMemberAccess 中这两个方法是空实现，因此这里直接实现 MemberAccess。
     */
    private static final MemberAccess MEMBER_ACCESS = new MemberAccess() {
        @Override
        public Object setup(OgnlContext context, Object target, Member member, String propertyName) {
            Object state = null;
            if (isAccessible(context, target, member, propertyName) && member instanceof AccessibleObject) {
                AccessibleObject accessible = (AccessibleObject) member;
                if (!accessible.isAccessible()) {
                    state = Boolean.FALSE;
                    accessible.setAccessible(true);
                }
            }
            return state;
        }

        @Override
        public void restore(OgnlContext context, Object target, Member member, String propertyName, Object state) {
            if (state instanceof Boolean && member instanceof AccessibleObject) {
                ((AccessibleObject) member).setAccessible((Boolean) state);
            }
        }

        @Override
        public boolean isAccessible(OgnlContext context, Object target, Member member, String propertyName) {
            return true;
        }
    };

    public OgnlExpress() {
        this(CustomClassResolver.CUSTOM_CLASS_RESOLVER);
    }

    public OgnlExpress(ClassResolver classResolver) {
        // OGNL 3.4 起 OgnlContext 不再提供无参构造器和 setClassResolver/setMemberAccess，
        // 只能通过构造器注入，因此统一在这里创建上下文。
        context = newContext(classResolver);
    }

    @SuppressWarnings("squid:S2139")
    @Override
    public Object get(String express) throws ExpressException {
        if (express == null || express.trim().isEmpty()) {
            // OGNL 对空表达式会抛出 AssertionError（Error 而非 Exception），
            // 这里显式转换为接口承诺的 ExpressException，避免错误类型泄漏到调用方
            throw new ExpressException(express,
                    new IllegalArgumentException("expression is null or blank: " + express));
        }
        try {
            return Ognl.getValue(express, context, bindObject);
        } catch (Exception e) {
            logger.error("Error during evaluating the expression:", e);
            throw new ExpressException(express, e);
        }
    }

    @Override
    public boolean is(String express) throws ExpressException {
        final Object ret = get(express);
        return ret instanceof Boolean && (Boolean) ret;
    }

    @Override
    public Express bind(Object object) {
        this.bindObject = object;
        return this;
    }

    @Override
    public Express bind(String name, Object value) {
        context.put(name, value);
        return this;
    }

    @Override
    public Express reset() {
        // 与原实现一致：清空上下文后固定使用 CUSTOM_CLASS_RESOLVER，并保持允许访问私有成员
        context = newContext(CustomClassResolver.CUSTOM_CLASS_RESOLVER);
        return this;
    }

    private static OgnlContext newContext(ClassResolver classResolver) {
        // allow private field access
        return new OgnlContext(classResolver, null, MEMBER_ACCESS);
    }
}
