package com.chua.starter.logger.server;

import org.junit.jupiter.api.Test;

import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LoggerIdentityProviderTest {

    @Test
    void appWritePermissionIsScopedToTheNamedApplication() {
        LoggerIdentityProvider.Identity identity = new LoggerIdentityProvider.Identity(
                "user-1", false, Set.of("logger:app:orders:write"));

        assertTrue(identity.canWriteApp("orders"));
        assertFalse(identity.canWriteApp("billing"));
    }

    @Test
    void appWritePermissionCanBeExplicitlyGrantedForAllApplications() {
        LoggerIdentityProvider.Identity identity = new LoggerIdentityProvider.Identity(
                "user-1", false, Set.of("logger:app:*:write"));

        assertTrue(identity.canWriteApp("orders"));
    }

    @Test
    void administratorCanWriteEveryApplication() {
        LoggerIdentityProvider.Identity identity = new LoggerIdentityProvider.Identity(
                "admin-1", true, Set.of());

        assertTrue(identity.canWriteApp("orders"));
    }

    @Test
    void legacyIdentityDoesNotGainAppWritePermission() {
        LoggerIdentityProvider.Identity identity = new LoggerIdentityProvider.Identity("user-1", false);

        assertFalse(identity.canWriteApp("orders"));
    }
}
