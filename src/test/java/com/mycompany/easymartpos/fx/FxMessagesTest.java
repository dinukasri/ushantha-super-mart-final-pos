package com.mycompany.easymartpos.fx;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;

class FxMessagesTest {
    private static final Pattern SINHALA_CHARACTERS = Pattern.compile("[\\u0D80-\\u0DFF]");

    @Test
    void providesEnglishMessagesRegardlessOfSystemLocale() {
        Locale previousLocale = Locale.getDefault();
        try {
            Locale.setDefault(Locale.forLanguageTag("si"));
            assertEquals("Staff Login", FxMessages.text("login.title"));
            assertEquals("Staff Login", FxMessages.resourceBundle().getString("login.title"));
        } finally {
            Locale.setDefault(previousLocale);
        }
    }

    @Test
    void failsClearlyForMissingTranslationKeys() {
        org.junit.jupiter.api.Assertions.assertThrows(IllegalArgumentException.class,
                () -> FxMessages.text("missing.translation.key"));
    }

    @Test
    void everyJavaFxScreenUsesEnglishMessagesWithoutLanguageSwitchers() throws IOException {
        String[] screens = {"login", "dashboard", "products", "sales-history", "checkout", "user-accounts"};
        Pattern keys = Pattern.compile("%([A-Za-z0-9.]+)");
        for (String screen : screens) {
            var resource = getClass().getResourceAsStream("/fxml/" + screen + ".fxml");
            assertNotNull(resource, "Missing FXML screen: " + screen);
            String fxml;
            try (resource) {
                fxml = new String(resource.readAllBytes(), StandardCharsets.UTF_8);
            }
            assertDoesNotThrow(() -> javax.xml.parsers.DocumentBuilderFactory.newInstance()
                    .newDocumentBuilder().parse(new java.io.ByteArrayInputStream(fxml.getBytes(StandardCharsets.UTF_8))));
            org.junit.jupiter.api.Assertions.assertFalse(SINHALA_CHARACTERS.matcher(fxml).find(),
                    "Screen must not contain Sinhala text: " + screen);
            org.junit.jupiter.api.Assertions.assertFalse(fxml.contains("useSinhala")
                    || fxml.contains("language.sinhala"), "Screen must not offer Sinhala: " + screen);

            Matcher screenKeys = keys.matcher(fxml);
            while (screenKeys.find()) {
                String key = screenKeys.group(1);
                assertNotNull(FxMessages.text(key), "Missing English message " + key + " in " + screen);
            }
        }
        for (String key : FxMessages.resourceBundle().keySet()) {
            org.junit.jupiter.api.Assertions.assertFalse(SINHALA_CHARACTERS.matcher(FxMessages.text(key)).find(),
                    "English bundle must not contain Sinhala text: " + key);
        }
        org.junit.jupiter.api.Assertions.assertNull(getClass().getResource(
                "/com/mycompany/easymartpos/i18n/messages_si.properties"),
                "The unused Sinhala JavaFX bundle should not be packaged.");
    }

    @Test
    void loginSubmitButtonIsConnectedToAnFxmlHandler() throws Exception {
        var resource = getClass().getResourceAsStream("/fxml/login.fxml");
        assertNotNull(resource);
        javax.xml.parsers.DocumentBuilderFactory factory = javax.xml.parsers.DocumentBuilderFactory.newInstance();
        factory.setNamespaceAware(true);
        org.w3c.dom.Document document;
        try (resource) {
            document = factory.newDocumentBuilder().parse(resource);
        }

        String fxmlNamespace = "http://javafx.com/fxml/1";
        assertEquals(LoginController.class.getName(),
                document.getDocumentElement().getAttributeNS(fxmlNamespace, "controller"));
        org.w3c.dom.NodeList buttons = document.getElementsByTagNameNS("*", "Button");
        boolean foundSubmit = false;
        for (int index = 0; index < buttons.getLength(); index++) {
            org.w3c.dom.Element button = (org.w3c.dom.Element) buttons.item(index);
            if ("submit".equals(button.getAttributeNS(fxmlNamespace, "id"))) {
                assertEquals("#submit", button.getAttribute("onAction"));
                foundSubmit = true;
            }
        }
        org.junit.jupiter.api.Assertions.assertTrue(foundSubmit, "Login FXML must contain the submit button.");
        var handler = LoginController.class.getDeclaredMethod("submit");
        org.junit.jupiter.api.Assertions.assertNotNull(handler.getAnnotation(javafx.fxml.FXML.class),
                "The submit action must be accessible to FXMLLoader.");
    }

    @Test
    void dashboardFxmlInjectedFieldTypesMatchController() throws Exception {
        var resource = getClass().getResourceAsStream("/fxml/dashboard.fxml");
        assertNotNull(resource);
        javax.xml.parsers.DocumentBuilderFactory factory = javax.xml.parsers.DocumentBuilderFactory.newInstance();
        factory.setNamespaceAware(true);
        org.w3c.dom.Document document;
        try (resource) {
            document = factory.newDocumentBuilder().parse(resource);
        }

        String fxmlNamespace = "http://javafx.com/fxml/1";
        assertEquals(DashboardController.class.getName(),
                document.getDocumentElement().getAttributeNS(fxmlNamespace, "controller"));
        org.w3c.dom.NodeList elements = document.getElementsByTagName("*");
        for (int index = 0; index < elements.getLength(); index++) {
            org.w3c.dom.Element element = (org.w3c.dom.Element) elements.item(index);
            String fieldName = element.getAttributeNS(fxmlNamespace, "id");
            if (fieldName.isBlank()) {
                continue;
            }
            String packageName = switch (element.getLocalName()) {
                case "VBox", "GridPane", "HBox", "BorderPane" -> "javafx.scene.layout.";
                case "Label", "Button", "ScrollPane" -> "javafx.scene.control.";
                default -> throw new AssertionError("Unexpected injected dashboard node: " + element.getLocalName());
            };
            Class<?> actualType = Class.forName(packageName + element.getLocalName(), false,
                    getClass().getClassLoader());
            Class<?> fieldType = DashboardController.class.getDeclaredField(fieldName).getType();
            org.junit.jupiter.api.Assertions.assertTrue(fieldType.isAssignableFrom(actualType),
                    () -> "dashboard.fxml fx:id=\"" + fieldName + "\" uses " + actualType.getName()
                            + " but DashboardController declares " + fieldType.getName());
        }
    }
}
