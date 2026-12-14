package com.mycompany.easymartpos.fx;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.util.Map;
import javafx.fxml.FXML;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import org.junit.jupiter.api.Test;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;

class UserAccountsControllerTest {
    @Test
    void accountScreenHasValidEnglishBindingsAndControllerActions() throws Exception {
        Document document = parseFxml();
        assertEquals(UserAccountsController.class.getName(),
                document.getDocumentElement().getAttributeNS("http://javafx.com/fxml/1", "controller"));

        Map<String, Class<?>> fields = Map.of(
                "usersTable", TableView.class,
                "usernameColumn", TableColumn.class,
                "roleColumn", TableColumn.class,
                "activeColumn", TableColumn.class,
                "resetPasswordButton", Button.class,
                "toggleUserButton", Button.class,
                "status", Label.class);
        NodeList elements = document.getElementsByTagName("*");
        for (int index = 0; index < elements.getLength(); index++) {
            Element element = (Element) elements.item(index);
            String id = element.getAttributeNS("http://javafx.com/fxml/1", "id");
            if (id.isBlank()) continue;
            Class<?> expectedType = fields.get(id);
            assertNotNull(expectedType, "Unexpected account screen fx:id: " + id);
            assertTrue(expectedType.isAssignableFrom(fxmlType(element.getTagName())),
                    () -> "FXML element type does not match controller field " + id);
            assertTrue(expectedType.isAssignableFrom(UserAccountsController.class.getDeclaredField(id).getType()),
                    () -> "Controller field type does not match FXML element " + id);
        }

        assertAction(document, "returnToDashboard");
        assertAction(document, "addUser");
        assertAction(document, "resetPassword");
        assertAction(document, "toggleUser");
    }

    @Test
    void accountScreenUsesOnlyAvailableEnglishMessages() throws Exception {
        String fxml;
        try (var stream = getClass().getResourceAsStream("/fxml/user-accounts.fxml")) {
            assertNotNull(stream);
            fxml = new String(stream.readAllBytes(), StandardCharsets.UTF_8);
        }
        var keys = java.util.regex.Pattern.compile("%([A-Za-z0-9.]+)").matcher(fxml);
        while (keys.find()) {
            assertNotNull(FxMessages.text(keys.group(1)), "Missing English message " + keys.group(1));
        }
    }

    private Document parseFxml() throws Exception {
        try (var stream = getClass().getResourceAsStream("/fxml/user-accounts.fxml")) {
            assertNotNull(stream);
            var factory = javax.xml.parsers.DocumentBuilderFactory.newInstance();
            factory.setNamespaceAware(true);
            return factory.newDocumentBuilder().parse(stream);
        }
    }

    private static Class<?> fxmlType(String name) throws ClassNotFoundException {
        return switch (name) {
            case "TableView", "TableColumn" -> Class.forName("javafx.scene.control." + name);
            case "Button", "Label" -> Class.forName("javafx.scene.control." + name);
            default -> throw new AssertionError("Unexpected injected account node: " + name);
        };
    }

    private static void assertAction(Document document, String action) throws Exception {
        NodeList elements = document.getElementsByTagName("*");
        boolean found = false;
        for (int index = 0; index < elements.getLength(); index++) {
            Element element = (Element) elements.item(index);
            if (("#" + action).equals(element.getAttribute("onAction"))) {
                var method = UserAccountsController.class.getDeclaredMethod(action);
                assertNotNull(method.getAnnotation(FXML.class));
                found = true;
            }
        }
        assertTrue(found, "The account screen must connect #" + action);
    }
}
