package com.mycompany.easymartpos.repository;

import com.mycompany.easymartpos.model.ProductInput;
import java.lang.reflect.Proxy;
import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ProductRepositoryStockTransactionTest {
    @Test
    void rollsBackProductMetadataWhenConcurrentStockMakesTheRequestedTargetStale() {
        FakeDatabase database = new FakeDatabase();
        ProductRepository repository = new ProductRepository(() -> database.connection());
        ProductInput product = new ProductInput(7, "123", "Test product", 1,
                amount("180"), amount("250"), null, BigDecimal.ZERO, BigDecimal.ZERO, null);

        IllegalStateException error = assertThrows(IllegalStateException.class, () ->
                repository.saveWithStockTarget(product, 19, amount("9"), amount("12"), "Product edit"));

        assertTrue(error.getMessage().contains("Stock changed since this product was loaded"));
        assertEquals(1, database.productUpdates);
        assertTrue(database.rolledBack, "the metadata update must be rolled back with the stale stock request");
        assertFalse(database.committed);
    }

    private static BigDecimal amount(String value) { return new BigDecimal(value); }

    private static final class FakeDatabase {
        private int productUpdates;
        private boolean rolledBack;
        private boolean committed;

        private Connection connection() {
            return (Connection) Proxy.newProxyInstance(getClass().getClassLoader(), new Class<?>[]{Connection.class},
                    (proxy, method, args) -> switch (method.getName()) {
                        case "getMetaData" -> metadata();
                        case "prepareStatement" -> statement((String) args[0]);
                        case "commit" -> { committed = true; yield null; }
                        case "rollback" -> { rolledBack = true; yield null; }
                        default -> defaultValue(method.getReturnType());
                    });
        }

        private DatabaseMetaData metadata() {
            return (DatabaseMetaData) Proxy.newProxyInstance(getClass().getClassLoader(),
                    new Class<?>[]{DatabaseMetaData.class}, (proxy, method, args) ->
                            "getColumns".equals(method.getName()) ? resultSet("", false) : defaultValue(method.getReturnType()));
        }

        private PreparedStatement statement(String sql) {
            return (PreparedStatement) Proxy.newProxyInstance(getClass().getClassLoader(),
                    new Class<?>[]{PreparedStatement.class}, (proxy, method, args) -> {
                        if ("executeQuery".equals(method.getName())) {
                            if (sql.startsWith("SELECT selling_price")) return resultSet(sql, true);
                            if (sql.startsWith("SELECT product_id FROM products")) return resultSet(sql, true);
                            if (sql.startsWith("SELECT batch_id, quantity_available")) return resultSet(sql, true);
                        }
                        if ("executeUpdate".equals(method.getName())) {
                            if (sql.startsWith("UPDATE products SET barcode")) productUpdates++;
                            return 1;
                        }
                        return defaultValue(method.getReturnType());
                    });
        }

        private ResultSet resultSet(String sql, boolean hasRow) {
            boolean[] first = {true};
            return (ResultSet) Proxy.newProxyInstance(getClass().getClassLoader(), new Class<?>[]{ResultSet.class},
                    (proxy, method, args) -> {
                        if ("next".equals(method.getName())) {
                            if (!hasRow || !first[0]) return false;
                            first[0] = false;
                            return true;
                        }
                        if ("getBigDecimal".equals(method.getName())) {
                            return sql.startsWith("SELECT batch_id") ? amount("10") : amount("250");
                        }
                        if ("getInt".equals(method.getName())) {
                            return "batch_id".equals(args[0]) ? 46 : 7;
                        }
                        if ("getDate".equals(method.getName())) return null;
                        return defaultValue(method.getReturnType());
                    });
        }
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
