package io.github.majianzheng.jarboot.service.impl;

import io.github.majianzheng.jarboot.GuardTestEnv;
import io.github.majianzheng.jarboot.common.JarbootException;
import io.github.majianzheng.jarboot.constant.AuthConst;
import io.github.majianzheng.jarboot.dao.RoleDao;
import io.github.majianzheng.jarboot.dao.UserDao;
import io.github.majianzheng.jarboot.entity.User;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.Mockito;

import java.io.File;
import java.lang.reflect.Field;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 用户的 userDir（工作空间下的目录名）在新建和修改用户时都必须是合法目录名，avatar 只能是文件名。
 */
class UserServiceUserDirTest {
    private GuardTestEnv env;
    private UserServiceImpl service;
    private UserDao userDao;
    private RoleDao roleDao;

    @BeforeEach
    void setUp() throws Exception {
        env = GuardTestEnv.create();
        service = new UserServiceImpl();
        userDao = Mockito.mock(UserDao.class);
        roleDao = Mockito.mock(RoleDao.class);
        Mockito.when(roleDao.existsByRole(Mockito.anyString())).thenReturn(true);
        Mockito.when(userDao.save(Mockito.any())).thenAnswer(inv -> inv.getArgument(0));
        set("userDao", userDao);
        set("roleDao", roleDao);
    }

    @AfterEach
    void tearDown() {
        env.close();
    }

    private void set(String name, Object value) throws Exception {
        Field f = UserServiceImpl.class.getDeclaredField(name);
        f.setAccessible(true);
        f.set(service, value);
    }

    private User saved() {
        ArgumentCaptor<User> captor = ArgumentCaptor.forClass(User.class);
        Mockito.verify(userDao).save(captor.capture());
        return captor.getValue();
    }

    @Test
    void createUserValidatesUserDirAndFallsBackToUsername() {
        service.createUser("alice", "Alice", "12345", "ROLE_ADMIN", null, null);
        assertEquals("alice", saved().getUserDir());
        Mockito.clearInvocations(userDao);
        service.createUser("alice", "Alice", "12345", "ROLE_ADMIN", "", null);
        assertEquals("alice", saved().getUserDir());
        Mockito.clearInvocations(userDao);
        service.createUser("alice", "Alice", "12345", "ROLE_ADMIN", "my_dir1", null);
        assertEquals("my_dir1", saved().getUserDir());
        Mockito.clearInvocations(userDao);
        service.createUser("bob", "Bob", "12345", "ROLE_ADMIN", "项目_目录01", null);
        assertEquals("项目_目录01", saved().getUserDir());
    }


    @Test
    void createUserRejectsIllegalUserDirBeforeSaving() {
        for (String bad : new String[]{"my dir", "  ", "a/b", "a\\b", "..", "../x", "ab", "a".repeat(19), "a.b", "a:b", "C:\\evil", "/etc", "a\u0000b"}) {
            JarbootException e = assertThrows(JarbootException.class,
                    () -> service.createUser("alice", "Alice", "12345", "ROLE_ADMIN", bad, null), bad);
            assertTrue(e.getMessage().startsWith("User dir:") || e.getMessage().startsWith("userDir 非法"), bad + " -> " + e.getMessage());
        }
        Mockito.verify(userDao, Mockito.never()).save(Mockito.any());
    }

    @Test
    void updateUserValidatesUserDirToo() {
        User user = new User();
        user.setUsername("alice");
        user.setUserDir("alice");
        Mockito.when(userDao.findFirstByUsername("alice")).thenReturn(user);
        for (String bad : new String[]{"my dir", "../x", "a/b", "ab", "a".repeat(19)}) {
            JarbootException e = assertThrows(JarbootException.class,
                    () -> service.updateUser("alice", "Alice", "ROLE_ADMIN", bad, null), bad);
            assertTrue(e.getMessage().startsWith("User dir:") || e.getMessage().startsWith("userDir 非法"), bad);
        }
        Mockito.verify(userDao, Mockito.never()).save(Mockito.any());
        // 空值表示不修改
        service.updateUser("alice", "Alice", "ROLE_ADMIN", "", null);
        assertEquals("alice", saved().getUserDir());
        Mockito.clearInvocations(userDao);
        service.updateUser("alice", "Alice", "ROLE_ADMIN", "ops_dir", null);
        assertEquals("ops_dir", saved().getUserDir());
        // 不存在的用户
        JarbootException e = assertThrows(JarbootException.class,
                () -> service.updateUser("nobody", "x", "ROLE_ADMIN", "../x", null));
        assertTrue(e.getMessage().contains("is not exist"), e.getMessage());
    }

    @Test
    void avatarIsStoredUnderDataDirAndRejectsPathCharacters() throws Exception {
        service.createUser("alice", "Alice", "12345", "ROLE_ADMIN", null, "<img src=x>");
        File avatar = new File(env.home, "data/avatar/alice");
        assertTrue(avatar.isFile());
        assertEquals("<img src=x>", service.getAvatar("alice"));
        assertEquals("", service.getAvatar("bob"));
        assertEquals("", service.getAvatar(" nobody "));
        for (String bad : new String[]{"../alice", "..", "a/b", "a\\b", "/etc/passwd", "", "  ", null, "a\u0000b"}) {
            JarbootException e = assertThrows(JarbootException.class, () -> service.getAvatar(bad), String.valueOf(bad));
            assertTrue(e.getMessage().startsWith("用户名非法") || e.getMessage().startsWith("Illegal username"), e.getMessage());
        }
        Mockito.clearInvocations(userDao);
        assertFalse(new File(env.home, "data/avatar/../x").exists());
    }
}
