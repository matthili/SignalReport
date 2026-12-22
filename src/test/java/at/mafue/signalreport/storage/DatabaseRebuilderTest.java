package at.mafue.signalreport.storage;

import at.mafue.signalreport.measurement.Measurement;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Neuaufbau der Twin-Datenbank: Vereinigung von Primary und Shadow, Stunden-Fallback bei
 * unlesbaren Bereichen, Dateitausch mit Quarantaene, Marker-gesteuerter Neuaufbau beim Start.
 * Arbeitet mit echten H2-Dateien unter ./data/test-rebuild*.
 */
class DatabaseRebuilderTest
{
    private static final String BASE = "./data/test-rebuild";
    private static final Instant T0 = Instant.parse("2026-08-18T10:30:00Z");

    private final List<String> progress = new ArrayList<>();

    @BeforeEach
    @AfterEach
    void cleanFiles() throws IOException
    {
        for (String suffix : new String[]{".mv.db", "-shadow.mv.db", "-rebuild.mv.db", ".trace.db",
                "-shadow.trace.db", "-rebuild.trace.db", DatabaseRebuilder.MARKER_SUFFIX,
                DatabaseRebuilder.FAILED_SUFFIX, DatabaseRebuilder.SWAPPING_SUFFIX})
            {
            Files.deleteIfExists(Paths.get(BASE + suffix));
            }
        deleteTestQuarantine();
        try (Stream<Path> reports = Files.list(Paths.get("./data")))
            {
            reports.filter(p -> p.getFileName().toString().startsWith("test-rebuild_rebuild-report_"))
                    .forEach(p -> p.toFile().delete());
            }
    }

    @Test
    void testRebuildUnitesPrimaryAndShadowAndSwapsFiles() throws Exception
    {
        // Arrange: Twin-DB mit 3 gemeinsamen Messungen, Host, Dienst-Pruefung
        H2MeasurementRepository repo = new H2MeasurementRepository(BASE);
        repo.saveAll(List.of(
                row(T0, "8.8.8.8", "PING", true),
                row(T0, "google.com", "DNS", true),
                row(T0, "https://example.com", "HTTP", false)));
        repo.saveServiceCheck(new ServiceCheck(T0, "web-example", "REACHABLE", "HTTP 200", 200, "93.184.216.34", 120.0));
        repo.trackIpChange("1.2.3.4", "rebuildhost");
        // Stundenwerte und Wasserstandsmarke der Verdichtung (3 Typ/Ziel-Paare in der Stunde von T0)
        Instant hour = T0.truncatedTo(ChronoUnit.HOURS);
        new RollupService(repo).rollupHour(hour);
        repo.setRollupWatermark(hour);
        repo.close();
        // ein Stundenwert nur in der Shadow (naechste Stunde) -> Vereinigung
        insertHourlyRaw(BASE + "-shadow", hour.plus(1, ChronoUnit.HOURS), "PING", "8.8.8.8", 12);

        // nur in der Primary: eine zusaetzliche Zeile; nur in der Shadow: eine andere + excluded-Flag
        insertRaw(BASE, T0.plusSeconds(10), "8.8.8.8", "PING", 15.0, true, false);
        insertRaw(BASE + "-shadow", T0.plusSeconds(20), "8.8.8.8", "PING", 16.0, true, false);
        markExcluded(BASE + "-shadow", T0, "DNS");
        // IP-Wechsel: dieselbe Aenderung mit 2 s Zeitversatz in beiden Twins (= eine Aenderung),
        // dazu eine weitere nur in der Primary
        insertIpChangeRaw(BASE, T0, "1.2.3.4", "5.6.7.8", "CHANGE", "rebuildhost");
        insertIpChangeRaw(BASE + "-shadow", T0.plusSeconds(2), "1.2.3.4", "5.6.7.8", "CHANGE", "rebuildhost");
        insertIpChangeRaw(BASE, T0.plusSeconds(120), "5.6.7.8", "9.9.9.9", "CHANGE", "rebuildhost");
        long oldPrimarySize = Files.size(Paths.get(BASE + ".mv.db"));

        // Act
        RebuildReport report = new DatabaseRebuilder(BASE, progress::add).rebuild(true);

        // Assert: Vereinigung = 3 gemeinsame + 1 nur Primary + 1 nur Shadow
        assertEquals(5, report.unionMeasurements, report.toText());
        assertTrue(report.swapped);
        assertNotNull(report.quarantineDir);
        assertTrue(Files.exists(report.quarantineDir.resolve("test-rebuild.mv.db")), "alte Primary in Quarantaene");
        assertTrue(Files.exists(report.quarantineDir.resolve("test-rebuild-shadow.mv.db")), "alte Shadow in Quarantaene");
        assertEquals(0, report.unreadableRangeCount());
        assertEquals(1, report.hosts);
        assertEquals(1, report.serviceChecks);
        assertEquals(3, report.ipChanges, "INITIAL (beide Twins, Zeitversatz) + CHANGE (beide, 2 s versetzt) + CHANGE (nur Primary)");
        assertEquals(4, report.hourlyRollups, "3 Stundenwerte aus beiden Twins + 1 nur aus der Shadow");
        assertNotNull(report.reportFile);
        assertTrue(Files.exists(report.reportFile));
        assertTrue(report.toText().contains("Vereinigung"));

        // neue Dateien: Primary und Shadow identisch gross, Primary nicht groesser als die alte
        long newPrimary = Files.size(Paths.get(BASE + ".mv.db"));
        assertEquals(newPrimary, Files.size(Paths.get(BASE + "-shadow.mv.db")), "Shadow ist eine Kopie der neuen Primary");
        assertTrue(newPrimary <= oldPrimarySize, "neue Datei darf nicht groesser sein als die alte");

        // Inhalt ueber das Repository pruefen
        H2MeasurementRepository rebuilt = new H2MeasurementRepository(BASE);
        try
            {
            List<Measurement> all = rebuilt.findAll();
            assertEquals(5, all.size());
            Measurement dns = all.stream().filter(m -> "DNS".equals(m.getType())).findFirst().orElseThrow();
            assertTrue(dns.isExcluded(), "excluded-Flag aus der Shadow muss uebernommen werden (ODER)");
            assertEquals(1, rebuilt.getAllHosts().size());
            assertEquals(1, rebuilt.findLatestServiceChecks().size());
            assertEquals(4, rebuilt.countHourlyRollups(), "Stundenwerte ueberstehen den Neuaufbau");
            assertEquals(hour, rebuilt.getRollupWatermark(), "Wasserstandsmarke ueberstehen den Neuaufbau");
            HourlyRollup shadowOnly = rebuilt.findHourlyRollups("PING", hour.plus(1, ChronoUnit.HOURS), hour.plus(2, ChronoUnit.HOURS)).get(0);
            assertEquals(12, shadowOnly.getSampleCount());
            } finally
            {
            rebuilt.close();
            }
    }

    @Test
    void testHourFallbackSkipsOnlyUnreadableHourOfOneSource() throws Exception
    {
        H2MeasurementRepository repo = new H2MeasurementRepository(BASE);
        repo.saveAll(List.of(row(T0, "8.8.8.8", "PING", true)));                       // 10:30 in beiden
        repo.saveAll(List.of(row(T0.plus(3, ChronoUnit.HOURS), "8.8.8.8", "PING", true))); // 13:30 in beiden
        repo.close();
        insertRaw(BASE, T0.plusSeconds(600), "8.8.8.8", "PING", 11.0, true, false);                  // 10:40 nur Primary (lesbar)
        insertRaw(BASE, T0.plus(3, ChronoUnit.HOURS).plusSeconds(600), "8.8.8.8", "PING", 12.0, true, false); // 13:40 nur Primary (unlesbare Stunde)

        Instant badHourStart = Instant.parse("2026-08-18T13:00:00Z");
        Instant badHourEnd = Instant.parse("2026-08-18T14:00:00Z");

        // Simulierte Korruption: der ganze Tag und die Stunde 13-14 Uhr sind in der Primary unlesbar
        DatabaseRebuilder rebuilder = new DatabaseRebuilder(BASE, progress::add)
        {
            @Override
            protected List<MeasurementRow> readMeasurements(SourceDb src, Instant from, Instant to) throws SQLException
            {
                if ("Primary".equals(src.name))
                    {
                    boolean wholeDay = ChronoUnit.HOURS.between(from, to) >= 24;
                    boolean badHour = !from.isBefore(badHourStart) && !to.isAfter(badHourEnd);
                    if (wholeDay || badHour)
                        {
                        throw new SQLException("File corrupted while reading record (simuliert)", "90030", 90030);
                        }
                    }
                return super.readMeasurements(src, from, to);
            }
        };

        RebuildReport report = rebuilder.rebuild(true);

        // 2 gemeinsame + 10:40 (nur Primary, lesbare Stunde) = 3; 13:40 geht verloren, weil nur in der unlesbaren Stunde der Primary
        assertEquals(3, report.unionMeasurements, report.toText());
        RebuildReport.SourceSummary primary = report.sources.stream().filter(s -> "Primary".equals(s.name)).findFirst().orElseThrow();
        assertEquals(1, primary.unreadableRanges.size(), report.toText());
        assertTrue(primary.unreadableRanges.get(0).startsWith("2026-08-18 13:00 bis 2026-08-18 14:00"), primary.unreadableRanges.get(0));
        assertTrue(progress.stream().anyMatch(p -> p.contains("stundenweise")), String.join("\n", progress));
    }

    @Test
    void testMarkerTriggersRebuildAtRepositoryStart() throws Exception
    {
        H2MeasurementRepository repo = new H2MeasurementRepository(BASE);
        repo.saveAll(List.of(row(T0, "8.8.8.8", "PING", true), row(T0, "google.com", "DNS", true)));
        repo.close();

        DatabaseRebuilder.requestRebuild(BASE, "Testfall: simulierter Lesefehler");
        assertTrue(DatabaseRebuilder.isRebuildRequested(BASE));

        // Act: der Konstruktor fuehrt den Neuaufbau aus, bevor er die Twins oeffnet
        H2MeasurementRepository restarted = new H2MeasurementRepository(BASE);
        try
            {
            assertFalse(DatabaseRebuilder.isRebuildRequested(BASE), "Marker muss nach dem Neuaufbau entfernt sein");
            assertEquals(2, restarted.findAll().size(), "Daten muessen den Neuaufbau unveraendert ueberstehen");
            } finally
            {
            restarted.close();
            }
        assertTrue(Files.exists(Paths.get("./data/quarantine")), "alte Dateien liegen in der Quarantaene");
    }

    @Test
    void testSuccessfulRebuildClearsFailureAndSwapMarker() throws Exception
    {
        H2MeasurementRepository repo = new H2MeasurementRepository(BASE);
        repo.saveAll(List.of(row(T0, "8.8.8.8", "PING", true)));
        repo.close();
        DatabaseRebuilder.markFailed(BASE, "frueherer Fehlschlag");
        assertTrue(DatabaseRebuilder.hasFailed(BASE));
        assertTrue(DatabaseRebuilder.failureReason(BASE).endsWith("frueherer Fehlschlag"), DatabaseRebuilder.failureReason(BASE));
        assertNull(DatabaseRebuilder.latestReport(BASE), "noch kein Bericht");

        RebuildReport report = new DatabaseRebuilder(BASE, progress::add).rebuild(true);

        assertTrue(report.swapped);
        assertFalse(DatabaseRebuilder.hasFailed(BASE), "ein gelungener Neuaufbau raeumt den alten Fehlschlag weg");
        assertEquals("", DatabaseRebuilder.failureReason(BASE));
        assertFalse(DatabaseRebuilder.isSwapping(BASE), "die Tausch-Markierung ist nach dem Tausch wieder weg");
        assertTrue(progress.stream().anyMatch(p -> p.startsWith("Tausche die Dateien aus")), String.join("\n", progress));
        assertEquals(report.reportFile.getFileName(), DatabaseRebuilder.latestReport(BASE).getFileName());
    }

    @Test
    void testRequestReasonIsLastLineOfMarker()
    {
        assertEquals("", DatabaseRebuilder.requestReason(BASE));
        DatabaseRebuilder.requestRebuild(BASE, "erster Grund");
        DatabaseRebuilder.requestRebuild(BASE, "zweiter Grund");
        assertTrue(DatabaseRebuilder.requestReason(BASE).endsWith("zweiter Grund"), DatabaseRebuilder.requestReason(BASE));
        DatabaseRebuilder.clearRequest(BASE);
        assertEquals("", DatabaseRebuilder.requestReason(BASE));
    }

    @Test
    void testInterruptedSwapIsCompletedAtNextStart() throws Exception
    {
        // Arrange: fertige neue Datei liegt bereit (wie nach dem Kompaktieren), der Tausch wurde
        // nach dem Verschieben der alten Primary unterbrochen (Primary fehlt, alte Shadow noch da)
        H2MeasurementRepository repo = new H2MeasurementRepository(BASE);
        repo.saveAll(List.of(row(T0, "8.8.8.8", "PING", true), row(T0, "google.com", "DNS", true)));
        repo.close();
        new DatabaseRebuilder(BASE, progress::add).rebuild(false);            // erzeugt nur <BASE>-rebuild.mv.db
        assertTrue(Files.exists(Paths.get(BASE + "-rebuild.mv.db")));
        Files.delete(Paths.get(BASE + ".mv.db"));                              // "alte Primary ist schon in der Quarantaene"
        Files.writeString(DatabaseRebuilder.swappingFile(BASE), "unterbrochen");
        DatabaseRebuilder.requestRebuild(BASE, "war vorgemerkt");

        // Act
        List<String> log = new ArrayList<>();
        assertTrue(DatabaseRebuilder.completeInterruptedSwap(BASE, log::add), String.join("\n", log));

        // Assert: neue Datei ist Primary und Shadow, Markierungen weg, alte Shadow in der Quarantaene
        assertTrue(Files.exists(Paths.get(BASE + ".mv.db")));
        assertFalse(Files.exists(Paths.get(BASE + "-rebuild.mv.db")));
        assertEquals(Files.size(Paths.get(BASE + ".mv.db")), Files.size(Paths.get(BASE + "-shadow.mv.db")));
        assertFalse(DatabaseRebuilder.isSwapping(BASE));
        assertFalse(DatabaseRebuilder.isRebuildRequested(BASE), "der Neuaufbau ist damit erledigt");
        try (Stream<Path> dirs = Files.list(Paths.get("./data/quarantine")))
            {
            assertTrue(dirs.anyMatch(d -> d.getFileName().toString().endsWith("_fortgesetzt")
                    && Files.exists(d.resolve("test-rebuild-shadow.mv.db"))), "alte Shadow muss in der Quarantaene liegen");
            }
        H2MeasurementRepository reopened = new H2MeasurementRepository(BASE);
        try
            {
            assertEquals(2, reopened.findAll().size(), "die Daten der neuen Datei sind da");
            } finally
            {
            reopened.close();
            }

        // ohne unterbrochenen Tausch passiert nichts
        assertFalse(DatabaseRebuilder.completeInterruptedSwap(BASE, log::add));
    }

    @Test
    void testCompleteInterruptedSwapLeavesNormalStatesAlone() throws Exception
    {
        // keine Dateien: nichts zu tun
        assertFalse(DatabaseRebuilder.completeInterruptedSwap(BASE, null));

        // Primary vorhanden + liegengebliebene Zieldatei (Abbruch vor dem Tausch): nichts anfassen,
        // nur eine verwaiste Tausch-Markierung entfernen
        H2MeasurementRepository repo = new H2MeasurementRepository(BASE);
        repo.saveAll(List.of(row(T0, "8.8.8.8", "PING", true)));
        repo.close();
        Files.writeString(Paths.get(BASE + "-rebuild.mv.db"), "halb geschrieben");
        Files.writeString(DatabaseRebuilder.swappingFile(BASE), "verwaist");
        long primarySize = Files.size(Paths.get(BASE + ".mv.db"));

        assertFalse(DatabaseRebuilder.completeInterruptedSwap(BASE, null));

        assertEquals(primarySize, Files.size(Paths.get(BASE + ".mv.db")), "die Primary bleibt unangetastet");
        assertTrue(Files.exists(Paths.get(BASE + "-rebuild.mv.db")), "die Zieldatei fasst das Fortsetzen nicht an");
        assertFalse(DatabaseRebuilder.isSwapping(BASE));
    }

    @Test
    void testUnfinishedTargetIsNeverPromotedWithoutSwapMarker() throws Exception
    {
        // Primary fehlt, eine Zieldatei liegt herum, aber ohne Tausch-Markierung: sie kann halb
        // geschrieben sein (abgebrochener Neuaufbau) und darf nicht zur Datenbank werden
        Files.createDirectories(Paths.get("./data"));
        Files.writeString(Paths.get(BASE + "-rebuild.mv.db"), "halb geschrieben");

        assertFalse(DatabaseRebuilder.completeInterruptedSwap(BASE, null));
        assertFalse(Files.exists(Paths.get(BASE + ".mv.db")));
        assertTrue(Files.exists(Paths.get(BASE + "-rebuild.mv.db")));

        // mit Markierung bleibt die fertige Zieldatei beim Aufraeumen liegen, ohne sie wird sie entfernt
        Files.writeString(DatabaseRebuilder.swappingFile(BASE), "Tausch laeuft");
        DatabaseRebuilder.discardUnfinishedTarget(BASE);
        assertTrue(Files.exists(Paths.get(BASE + "-rebuild.mv.db")));
        Files.delete(DatabaseRebuilder.swappingFile(BASE));
        DatabaseRebuilder.discardUnfinishedTarget(BASE);
        assertFalse(Files.exists(Paths.get(BASE + "-rebuild.mv.db")));
    }

    @Test
    void testRefusesWithoutReadableSource()
    {
        DatabaseRebuilder rebuilder = new DatabaseRebuilder("./data/test-rebuild-gibt-es-nicht", progress::add);
        DatabaseRebuilder.RebuildException ex = assertThrows(DatabaseRebuilder.RebuildException.class,
                () -> rebuilder.rebuild(true));
        assertTrue(ex.getMessage().contains("Keine Datenbank-Datei lesbar"), ex.getMessage());
    }

    // ------------------------------------------------------------------------

    private static Measurement row(Instant ts, String target, String type, boolean ok)
    {
        return new Measurement(target, 20.0, ok, type, ts, "192.168.1.100", "fe80::1", "85.182.1.1", "::1", "rebuildhost");
    }

    private static void insertRaw(String base, Instant ts, String target, String type, double latency,
                                  boolean ok, boolean excluded) throws SQLException
    {
        try (Connection c = DriverManager.getConnection("jdbc:h2:" + base + ";DB_CLOSE_ON_EXIT=FALSE", "sa", "");
             PreparedStatement ps = c.prepareStatement("""
                     INSERT INTO measurements (timestamp, target, latency_ms, success, type, local_ipv4, local_ipv6,
                      external_ipv4, external_ipv6, host_hash, excluded) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)"""))
            {
            ps.setTimestamp(1, Timestamp.from(ts));
            ps.setString(2, target);
            ps.setDouble(3, latency);
            ps.setBoolean(4, ok);
            ps.setString(5, type);
            ps.setString(6, "192.168.1.100");
            ps.setString(7, "fe80::1");
            ps.setString(8, "85.182.1.1");
            ps.setString(9, "::1");
            ps.setString(10, "rebuildhost");
            ps.setBoolean(11, excluded);
            ps.executeUpdate();
            }
    }

    private static void insertIpChangeRaw(String base, Instant ts, String oldIp, String newIp, String type,
                                          String hostHash) throws SQLException
    {
        try (Connection c = DriverManager.getConnection("jdbc:h2:" + base + ";DB_CLOSE_ON_EXIT=FALSE", "sa", "");
             PreparedStatement ps = c.prepareStatement(
                     "INSERT INTO ip_changes (timestamp, old_ip, new_ip, change_type, host_hash) VALUES (?, ?, ?, ?, ?)"))
            {
            ps.setTimestamp(1, Timestamp.from(ts));
            ps.setString(2, oldIp);
            ps.setString(3, newIp);
            ps.setString(4, type);
            ps.setString(5, hostHash);
            ps.executeUpdate();
            }
    }

    private static void insertHourlyRaw(String base, Instant hourStart, String type, String target, int samples) throws SQLException
    {
        try (Connection c = DriverManager.getConnection("jdbc:h2:" + base + ";DB_CLOSE_ON_EXIT=FALSE", "sa", "");
             PreparedStatement ps = c.prepareStatement("""
                     INSERT INTO measurement_hourly (hour_start, type, target, host_hash, sample_count, ok_count, excluded_count,
                      min_ms, avg_ms, median_ms, p95_ms, max_ms, max_at, jitter_ms) VALUES (?, ?, ?, ?, ?, ?, 0, 1, 2, 2, 3, 3, ?, 0.5)"""))
            {
            ps.setTimestamp(1, Timestamp.from(hourStart));
            ps.setString(2, type);
            ps.setString(3, target);
            ps.setString(4, "rebuildhost");
            ps.setInt(5, samples);
            ps.setInt(6, samples);
            ps.setTimestamp(7, Timestamp.from(hourStart.plusSeconds(30)));
            ps.executeUpdate();
            }
    }

    private static void markExcluded(String base, Instant ts, String type) throws SQLException
    {
        try (Connection c = DriverManager.getConnection("jdbc:h2:" + base + ";DB_CLOSE_ON_EXIT=FALSE", "sa", "");
             PreparedStatement ps = c.prepareStatement("UPDATE measurements SET excluded = TRUE WHERE timestamp = ? AND type = ?"))
            {
            ps.setTimestamp(1, Timestamp.from(ts));
            ps.setString(2, type);
            assertEquals(1, ps.executeUpdate());
            }
    }

    /** Entfernt nur Quarantaene-Ordner, die Dateien dieses Tests enthalten. */
    private static void deleteTestQuarantine() throws IOException
    {
        Path quarantine = Paths.get("./data/quarantine");
        if (!Files.isDirectory(quarantine)) return;
        try (Stream<Path> dirs = Files.list(quarantine))
            {
            for (Path dir : dirs.filter(d -> d.getFileName().toString().startsWith("rebuild_")).toList())
                {
                boolean ours;
                try (Stream<Path> files = Files.list(dir))
                    {
                    ours = files.anyMatch(f -> f.getFileName().toString().startsWith("test-rebuild"));
                    }
                if (ours)
                    {
                    try (Stream<Path> walk = Files.walk(dir))
                        {
                        walk.sorted(Comparator.reverseOrder()).forEach(p -> p.toFile().delete());
                        }
                    }
                }
            }
    }
}
