package com.mycompany.easymartpos.fx;

import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.assertEquals;

class SessionWindowRegistryTest {
    @Test
    void logoutClosesEveryRegisteredWindowAndClearsTheRegistry() throws Exception {
        SessionWindowRegistry registry = new SessionWindowRegistry();
        AtomicInteger closed = new AtomicInteger();
        registry.register(closed::incrementAndGet);
        registry.register(closed::incrementAndGet);

        registry.closeAll();
        registry.closeAll();

        assertEquals(2, closed.get());
    }

    @Test
    void manuallyClosedWindowsCanBeUnregisteredBeforeLogout() throws Exception {
        SessionWindowRegistry registry = new SessionWindowRegistry();
        AtomicInteger closed = new AtomicInteger();
        AutoCloseable registration = registry.register(closed::incrementAndGet);

        registration.close();
        registry.closeAll();

        assertEquals(0, closed.get());
    }
}
