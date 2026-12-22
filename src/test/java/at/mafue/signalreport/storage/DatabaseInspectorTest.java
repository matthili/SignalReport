package at.mafue.signalreport.storage;

import at.mafue.signalreport.measurement.Measurement;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.time.Instant;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Erkennung von Datenbank-Dateien aus der Zeit bis 2.0.1 am gespeicherten {@code WRITE_DELAY = 0}.
 * Arbeitet mit echten H2-Dateien in einem temporaeren Ordner; die Mindestgroesse wird fuer die
 * Tests auf 1 Byte gesetzt.
 */
class DatabaseInspectorTest
{
    @TempDir
    Path dir;

    private String base(String name)
    {
        return dir.resolve(name).toString();
    }

    /** Oeffnet die Datei einmal so, wie es das Programm bis 2.0.1 tat (WRITE_DELAY=0 in der URL). */
    private static void openLikeOldVersion(String jdbcBase) throws SQLException
    {
        try (Connection c = DriverManager.getConnection("jdbc:h2:" + jdbcBase + ";DB_CLOSE_ON_EXIT=FALSE;WRITE_DELAY=0", "sa", ""))
            {
            H2MeasurementRepository.createSchema(c);
            }
    }

    private static void createCurrent(String base) throws SQLException
    {
        H2MeasurementRepository repo = new H2MeasurementRepository(base);
        repo.saveAll(List.of(new Measurement("8.8.8.8", 12.0, true, "PING", Instant.parse("2026-08-18T10:30:00Z"),
                "192.168.1.100", "fe80::1", "85.182.1.1", "::1", "inspecthost")));
        repo.close();
    }

    @Test
    void testCurrentDatabaseIsNotLegacy() throws Exception
    {
        String base = base("aktuell");
        createCurrent(base);

        DatabaseInspector.Finding finding = DatabaseInspector.inspect(base, 1);

        assertEquals(2, finding.files().size());
        assertFalse(finding.legacyFilePresent(), "eine mit der heutigen URL angelegte Datei ist nicht alt");
        for (DatabaseInspector.FileFinding f : finding.files())
            {
            assertTrue(f.inspected(), f.describe());
            assertFalse(f.legacy(), f.describe());
            assertEquals("", f.error(), f.describe());
            assertTrue(f.sizeBytes() > 0);
            assertTrue(f.chunkCount() >= 1, f.describe());
            assertTrue(f.describe().contains("aktuelles Format"), f.describe());
            }
    }

    @Test
    void testFileWrittenByOldVersionIsLegacy() throws Exception
    {
        String base = base("alt");
        createCurrent(base);
        openLikeOldVersion(base);            // nur die Primary traegt das Merkmal

        DatabaseInspector.Finding finding = DatabaseInspector.inspect(base, 1);

        assertTrue(finding.legacyFilePresent());
        DatabaseInspector.FileFinding primary = finding.files().get(0);
        DatabaseInspector.FileFinding shadow = finding.files().get(1);
        assertEquals("Primary", primary.name());
        assertTrue(primary.legacy(), primary.describe());
        assertTrue(primary.describe().contains("bis 2.0.1"), primary.describe());
        assertEquals("Shadow", shadow.name());
        assertFalse(shadow.legacy(), "die Shadow wurde nie mit WRITE_DELAY=0 geoeffnet");
    }

    @Test
    void testLegacyMarkSurvivesOpeningWithCurrentUrl() throws Exception
    {
        // Das Merkmal bleibt stehen, auch wenn die Datei danach mit der heutigen URL benutzt wird
        String base = base("alt-weiterbenutzt");
        openLikeOldVersion(base);
        openLikeOldVersion(base + "-shadow");
        H2MeasurementRepository repo = new H2MeasurementRepository(base);
        repo.saveAll(List.of(new Measurement("8.8.8.8", 12.0, true, "PING")));
        repo.close();

        DatabaseInspector.Finding finding = DatabaseInspector.inspect(base, 1);

        assertTrue(finding.files().get(0).legacy());
        assertTrue(finding.files().get(1).legacy());
    }

    @Test
    void testRebuildRemovesTheLegacyMark() throws Exception
    {
        String base = base("alt-neuaufbau");
        createCurrent(base);
        openLikeOldVersion(base);
        openLikeOldVersion(base + "-shadow");
        assertTrue(DatabaseInspector.inspect(base, 1).legacyFilePresent());

        new DatabaseRebuilder(base, null).rebuild(true);

        DatabaseInspector.Finding after = DatabaseInspector.inspect(base, 1);
        assertFalse(after.legacyFilePresent(), "nach dem Neuaufbau loest die Pruefung nicht noch einmal aus");
        assertTrue(after.files().get(0).inspected() && after.files().get(1).inspected());
    }

    @Test
    void testSmallAndMissingFilesAreNotOpened() throws Exception
    {
        String base = base("klein");
        createCurrent(base);
        openLikeOldVersion(base);

        // unter der Mindestgroesse: nicht geoeffnet, also auch kein Befund
        DatabaseInspector.Finding small = DatabaseInspector.inspect(base, DatabaseInspector.DEFAULT_MIN_BYTES);
        assertFalse(small.legacyFilePresent());
        assertFalse(small.files().get(0).inspected());
        assertTrue(small.files().get(0).describe().contains("nicht geprueft"), small.files().get(0).describe());

        // keine Dateien
        DatabaseInspector.Finding missing = DatabaseInspector.inspect(base("gibt-es-nicht"), 1);
        assertFalse(missing.legacyFilePresent());
        assertFalse(missing.files().get(0).inspected());
        assertEquals(0L, missing.files().get(0).sizeBytes());
        assertEquals(250_000_000L, DatabaseInspector.DEFAULT_MIN_BYTES);
    }

    @Test
    void testUnreadableFileYieldsNoFindingButAnError() throws Exception
    {
        String base = base("kaputt");
        Files.writeString(Path.of(base + ".mv.db"), "das ist keine H2-Datei ".repeat(500));

        DatabaseInspector.FileFinding primary = DatabaseInspector.inspect(base, 1).files().get(0);

        assertTrue(primary.inspected());
        assertFalse(primary.legacy(), "eine nicht pruefbare Datei loest keinen Neuaufbau aus");
        assertFalse(primary.error().isEmpty());
        assertTrue(primary.describe().contains("Pruefung nicht moeglich"), primary.describe());
    }
}
