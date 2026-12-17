package com.chua.starter.common.support.auth;

import com.chua.starter.common.support.annotations.Permission;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 权限作用域门户测试：入口 = {@link PrincipalScope} 与 {@link PrincipalContext}。
 *
 * <p>钉住契约级语义：<b>默认 NONE 全放行</b>（存量端点行为不变）、USER 只允许本系统登录用户、
 * TEAM 只允许纯凭据接入方；作用域名解析大小写不敏感、未知值回落 NONE。
 * 另断言 {@code @Permission} 的 scope 默认值，防止有人把它改成非 NONE 而静默收紧存量接口。</p>
 */
class PermissionScopePortalTest {

    @AfterEach
    void cleanup() {
        PrincipalContext.clear();
    }

    @Test
    void permissionScopeDefaultsToNoneSoExistingEndpointsStayOpen() throws Exception {
        assertEquals(PrincipalScope.NONE, Permission.class.getMethod("scope").getDefaultValue(),
                "@Permission.scope 默认必须是 NONE，否则所有存量端点会被静默收紧");
    }

    @Test
    void parseIsCaseInsensitiveAndFallsBackToNone() {
        assertEquals(PrincipalScope.NONE, PrincipalScope.parse(null));
        assertEquals(PrincipalScope.NONE, PrincipalScope.parse("   "));
        assertEquals(PrincipalScope.NONE, PrincipalScope.parse("unknown-scope"));
        assertEquals(PrincipalScope.USER, PrincipalScope.parse("user"));
        assertEquals(PrincipalScope.USER, PrincipalScope.parse("USER"));
        assertEquals(PrincipalScope.TEAM, PrincipalScope.parse(" Team "));
    }

    @Test
    void noneAllowsEveryCaller() {
        assertTrue(PrincipalScope.NONE.allows(PrincipalScope.USER));
        assertTrue(PrincipalScope.NONE.allows(PrincipalScope.TEAM));
        assertTrue(PrincipalScope.NONE.allows(PrincipalScope.NONE));
    }

    @Test
    void userScopeRejectsTeamAndAnonymous() {
        assertTrue(PrincipalScope.USER.allows(PrincipalScope.USER));
        assertFalse(PrincipalScope.USER.allows(PrincipalScope.TEAM), "本地用户端点不得接受纯凭据接入方");
        assertFalse(PrincipalScope.USER.allows(PrincipalScope.NONE));
        assertFalse(PrincipalScope.USER.allows(null));
    }

    @Test
    void teamScopeRejectsLocalUsersAndAnonymous() {
        assertTrue(PrincipalScope.TEAM.allows(PrincipalScope.TEAM));
        assertFalse(PrincipalScope.TEAM.allows(PrincipalScope.USER), "接入方端点不得接受本地登录用户");
        assertFalse(PrincipalScope.TEAM.allows(PrincipalScope.NONE));
    }

    @Test
    void contextStartsAnonymousAndStoresTeamIdentityWithoutRequest() {
        assertEquals(PrincipalScope.NONE, PrincipalContext.current().scope(), "无写入时应为未标注身份");
        PrincipalContext.set(PrincipalScope.TEAM, "owner-1", "aksk");
        PrincipalContext.Principal principal = PrincipalContext.current();
        assertEquals(PrincipalScope.TEAM, principal.scope());
        assertEquals("owner-1", principal.id());
        assertEquals("aksk", principal.credentialId());
        PrincipalContext.clear();
        assertEquals(PrincipalScope.NONE, PrincipalContext.current().scope(), "清理后不得残留上一个调用的身份");
    }
}
