package com.mycompany.easymartpos.fx;

import java.util.Locale;
import java.util.MissingResourceException;
import java.util.ResourceBundle;

public final class FxMessages {
    private static final String BUNDLE = "com.mycompany.easymartpos.i18n.messages";
    private static final ResourceBundle ENGLISH_MESSAGES = ResourceBundle.getBundle(
            BUNDLE, Locale.ENGLISH,
            ResourceBundle.Control.getNoFallbackControl(ResourceBundle.Control.FORMAT_DEFAULT));

    private FxMessages() { }

    public static String text(String key) {
        try {
            return ENGLISH_MESSAGES.getString(key);
        } catch (MissingResourceException exception) {
            throw new IllegalArgumentException("Missing English message: " + key, exception);
        }
    }

    static ResourceBundle resourceBundle() {
        return ENGLISH_MESSAGES;
    }
}
