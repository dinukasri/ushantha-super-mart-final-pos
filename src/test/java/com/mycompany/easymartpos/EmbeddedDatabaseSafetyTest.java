package com.mycompany.easymartpos;

import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class EmbeddedDatabaseSafetyTest {
    @TempDir Path temporaryDirectory;

    @Test
    void recognizesOnlyAnEntirelyAbsentInstallationAsFresh() throws Exception {
        Path data = temporaryDirectory.resolve("data");
        Path settings = temporaryDirectory.resolve("db.properties");

        assertTrue(EmbeddedDatabase.isFreshInstallation(data, settings));
        assertFalse(Files.exists(data));
        assertFalse(Files.exists(settings));
    }

    @Test
    void preservesAnExistingDatabaseWhenSettingsAreMissing() throws Exception {
        Path data = temporaryDirectory.resolve("data");
        Path settings = temporaryDirectory.resolve("db.properties");
        Path marker = Files.createDirectories(data.resolve("mysql")).resolve("ibdata1");
        Files.writeString(marker, "preserve");

        IllegalStateException error = assertThrows(IllegalStateException.class,
                () -> EmbeddedDatabase.isFreshInstallation(data, settings));

        assertTrue(error.getMessage().contains("No database files were changed"));
        assertEquals("preserve", Files.readString(marker));
        assertFalse(Files.exists(settings));
    }

    @Test
    void preservesSettingsWhenTheDatabaseDirectoryIsMissing() throws Exception {
        Path data = temporaryDirectory.resolve("data");
        Path settings = Files.writeString(temporaryDirectory.resolve("db.properties"), "password=test");

        assertThrows(IllegalStateException.class, () -> EmbeddedDatabase.isFreshInstallation(data, settings));

        assertTrue(Files.isRegularFile(settings));
        assertEquals("password=test", Files.readString(settings));
        assertFalse(Files.exists(data));
    }

    @Test
    void rejectsPartiallyCreatedDatabaseDirectoriesWithoutDeletingThem() throws Exception {
        Path data = Files.createDirectories(temporaryDirectory.resolve("data"));
        Path marker = Files.writeString(data.resolve("partial"), "preserve");
        Path settings = temporaryDirectory.resolve("db.properties");

        assertThrows(IllegalStateException.class, () -> EmbeddedDatabase.isFreshInstallation(data, settings));

        assertEquals("preserve", Files.readString(marker));
    }
}
