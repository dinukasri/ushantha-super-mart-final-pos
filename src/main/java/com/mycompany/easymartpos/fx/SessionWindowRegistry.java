package com.mycompany.easymartpos.fx;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.logging.Level;
import java.util.logging.Logger;

final class SessionWindowRegistry {
    private static final Logger LOGGER = Logger.getLogger(SessionWindowRegistry.class.getName());
    private final Set<Runnable> closers = new LinkedHashSet<>();

    synchronized AutoCloseable register(Runnable closeWindow) {
        if (closeWindow == null) throw new IllegalArgumentException("A window close action is required.");
        closers.add(closeWindow);
        return () -> unregister(closeWindow);
    }

    void closeAll() {
        ArrayList<Runnable> toClose;
        synchronized (this) {
            toClose = new ArrayList<>(closers);
            closers.clear();
        }
        for (Runnable closeWindow : toClose) {
            try {
                closeWindow.run();
            } catch (RuntimeException exception) {
                LOGGER.log(Level.WARNING, "A session window could not be closed during logout.", exception);
            }
        }
    }

    private synchronized void unregister(Runnable closeWindow) {
        closers.remove(closeWindow);
    }
}
