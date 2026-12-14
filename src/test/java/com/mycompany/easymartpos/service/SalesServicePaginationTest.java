package com.mycompany.easymartpos.service;

import java.lang.reflect.Proxy;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SalesServicePaginationTest {
    @AfterEach
    void clearSession() {
        Session.clear();
    }

    @Test
    void appliesDatabaseLimitAndOffsetToJavaFxSalesHistoryQueries() throws Exception {
        Session.start(1, "admin", "ADMIN");
        String[] sql = new String[1];
        Map<Integer, Object> parameters = new LinkedHashMap<>();
        SalesService service = new SalesService(() -> recordingConnection(sql, parameters));

        SalesService.SalesPage page = service.searchSalesPage("INV-1", 200, 100);

        assertTrue(sql[0].endsWith("ORDER BY s.sale_date DESC, s.sale_id DESC LIMIT ? OFFSET ?"));
        assertEquals("%INV-1%", parameters.get(1));
        assertEquals("%INV-1%", parameters.get(2));
        assertEquals(101, parameters.get(3), "fetch one extra row to determine whether another page exists");
        assertEquals(200, parameters.get(4));
        assertTrue(page.rows().isEmpty());
        assertFalse(page.hasMore());
    }

    @Test
    void rejectsInvalidPageBoundsBeforeQuerying() {
        SalesService service = new SalesService(() -> {
            throw new AssertionError("Invalid page bounds must be rejected before opening a connection.");
        });

        assertThrows(IllegalArgumentException.class, () -> service.searchSalesPage("", -1, 100));
        assertThrows(IllegalArgumentException.class, () -> service.searchSalesPage("", 0, 0));
        assertThrows(IllegalArgumentException.class, () ->
                service.searchSalesPage("", 0, SalesService.MAX_SALES_PAGE_SIZE + 1));
    }

    @Test
    void removesTheLookaheadRowAndReportsThatMoreSalesAreAvailable() throws Exception {
        Session.start(1, "admin", "ADMIN");
        SalesService service = new SalesService(() ->
                recordingConnection(new String[1], new LinkedHashMap<>(), 2));

        SalesService.SalesPage page = service.searchSalesPage("", 0, 1);

        assertEquals(1, page.rows().size());
        assertEquals(1, page.rows().get(0).saleId());
        assertTrue(page.hasMore());
    }

    @Test
    void preservesTheExistingUnboundedSearchMethodForSwingCallers() throws Exception {
        Session.start(1, "admin", "ADMIN");
        String[] sql = new String[1];
        SalesService service = new SalesService(() -> recordingConnection(sql, new LinkedHashMap<>()));

        service.searchSales("");

        assertFalse(sql[0].contains(" LIMIT "));
        assertTrue(sql[0].contains("ORDER BY s.sale_date DESC, s.sale_id DESC"));
    }

    private Connection recordingConnection(String[] sql, Map<Integer, Object> parameters) {
        return recordingConnection(sql, parameters, 0);
    }

    private Connection recordingConnection(String[] sql, Map<Integer, Object> parameters, int resultCount) {
        return (Connection) Proxy.newProxyInstance(getClass().getClassLoader(), new Class<?>[]{Connection.class},
                (proxy, method, args) -> {
                    if ("prepareStatement".equals(method.getName())) {
                        sql[0] = (String) args[0];
                        return Proxy.newProxyInstance(getClass().getClassLoader(), new Class<?>[]{PreparedStatement.class},
                                (statement, call, values) -> {
                                    if (call.getName().startsWith("set")) {
                                        parameters.put((Integer) values[0], values[1]);
                                    }
                                    if ("executeQuery".equals(call.getName())) return salesResultSet(resultCount);
                                    return defaultValue(call.getReturnType());
                                });
                    }
                    return defaultValue(method.getReturnType());
                });
    }

    private ResultSet salesResultSet(int resultCount) {
        int[] cursor = {-1};
        return (ResultSet) Proxy.newProxyInstance(getClass().getClassLoader(), new Class<?>[]{ResultSet.class},
                (proxy, method, args) -> {
                    if ("next".equals(method.getName())) return ++cursor[0] < resultCount;
                    if ("getInt".equals(method.getName())) return cursor[0] + 1;
                    if ("getString".equals(method.getName())) return switch ((String) args[0]) {
                        case "invoice_number" -> "INV-" + (cursor[0] + 1);
                        case "customer_name" -> "Customer";
                        case "payment_method" -> "CASH";
                        case "sale_status" -> "COMPLETED";
                        default -> null;
                    };
                    if ("getTimestamp".equals(method.getName())) {
                        return Timestamp.valueOf(LocalDateTime.of(2026, 1, 1, 10, 0).plusMinutes(cursor[0]));
                    }
                    if ("getBigDecimal".equals(method.getName())) return java.math.BigDecimal.TEN;
                    return defaultValue(method.getReturnType());
                });
    }

    private static Object defaultValue(Class<?> type) {
        if (!type.isPrimitive()) return null;
        if (type == boolean.class) return false;
        if (type == int.class) return 0;
        if (type == long.class) return 0L;
        if (type == double.class) return 0d;
        if (type == float.class) return 0f;
        if (type == short.class) return (short) 0;
        if (type == byte.class) return (byte) 0;
        if (type == char.class) return '\0';
        return null;
    }
}
