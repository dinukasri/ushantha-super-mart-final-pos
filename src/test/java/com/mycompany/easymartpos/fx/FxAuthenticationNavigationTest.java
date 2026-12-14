package com.mycompany.easymartpos.fx;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.mycompany.easymartpos.DashboardForm;
import com.mycompany.easymartpos.EasyMartPOS;
import com.mycompany.easymartpos.JavaFxPOSApplication;
import com.mycompany.easymartpos.LoginForm;
import java.lang.reflect.Method;
import javafx.application.Application;
import org.junit.jupiter.api.Test;

class FxAuthenticationNavigationTest {
    @Test
    void applicationEntryPointsExposeTheJavaFxLaunchersWithoutStartingTheApplication() throws Exception {
        assertTrue(Application.class.isAssignableFrom(JavaFxPOSApplication.class));
        assertMainMethod(EasyMartPOS.class);
        assertMainMethod(LoginForm.class);
        assertMainMethod(DashboardForm.class);
    }

    @Test
    void routerProvidesJavaFxAuthenticationAndAccountNavigation() throws Exception {
        assertNotNull(FxRouter.class.getDeclaredMethod("showLogin", LoginMode.class));
        assertNotNull(FxRouter.class.getDeclaredMethod("showDashboard"));
        assertNotNull(FxRouter.class.getDeclaredMethod("showUserAccounts"));
        assertNotNull(FxRouter.class.getDeclaredMethod("showChangePasswordDialog"));
        assertNotNull(FxRouter.class.getDeclaredMethod("openLegacyScreen", String.class));
        assertNotNull(FxRouter.class.getDeclaredMethod("logout"));
    }

    private static void assertMainMethod(Class<?> entryPoint) throws Exception {
        Method main = entryPoint.getDeclaredMethod("main", String[].class);
        assertTrue(java.lang.reflect.Modifier.isStatic(main.getModifiers()));
        assertTrue(java.lang.reflect.Modifier.isPublic(main.getModifiers()));
    }
}
