package at.mafue.signalreport;

import at.mafue.signalreport.i18n.I18n;
import at.mafue.signalreport.measurement.Measurement;
import at.mafue.signalreport.storage.DatabaseInspector;
import at.mafue.signalreport.storage.DatabaseRebuilder;
import at.mafue.signalreport.storage.H2MeasurementRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.net.ServerSocket;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Start-Steuerung des Datenbank-Neuaufbaus: Anlaesse (vorgemerkt, Datei bis 2.0.1), Ergebnis je
 * Exit-Code, Abbruch bei einem Stopp (nur vor dem Dateitausch), Hinweisseite und der Rueckfall
 * auf den Neuaufbau im laufenden Prozess. Der Neuaufbau-Prozess selbst ist durch einen
 * steuerbaren Ersatz vertreten; die Mindestgroesse fuer die Alt-Pruefung ist 1 Byte.
 */
class StartupRebuildTest
{
    @TempDir
    Path dir;

    private String base;

    @BeforeEach
    void setUp()
    {
        I18n.load("de");
        base = dir.resolve("db").toString();
    }

    /** Steuerbarer Ersatz fuer den Neuaufbau-Prozess. */
    private static final class FakeRunner implements StartupRebuild.Runner
    {
        final AtomicInteger starts = new AtomicInteger();
        final CountDownLatch started = new CountDownLatch(1);
        final CountDownLatch finish = new CountDownLatch(1);
        final AtomicInteger aborts = new AtomicInteger();
        final int exitCode;
        final boolean blockUntilReleased;
        final String[] output;

        FakeRunner(int exitCode, boolean blockUntilReleased, String... output)
        {
            this.exitCode = exitCode;
            this.blockUntilReleased = blockUntilReleased;
            this.output = output;
        }

        @Override
        public StartupRebuild.Run start(Consumer<String> lines)
        {
            starts.incrementAndGet();
            for (String line : output) lines.accept(line);
            started.countDown();
            return new StartupRebuild.Run()
            {
                @Override
                public int waitFor() throws InterruptedException
                {
                    if (blockUntilReleased)
                        {
                        assertTrue(finish.await(20, TimeUnit.SECONDS), "der Ersatz-Lauf wurde nie beendet");
                        }
                    return aborts.get() > 0 ? 1 : exitCode;
                }

                @Override
                public boolean abortable()
                {
                    return true;
                }

                @Override
                public void abort()
                {
                    aborts.incrementAndGet();
                    finish.countDown();
                }
            };
        }
    }

    private void createTwin() throws Exception
    {
        H2MeasurementRepository repo = new H2MeasurementRepository(base);
        repo.saveAll(List.of(new Measurement("8.8.8.8", 12.0, true, "PING", Instant.parse("2026-08-18T10:30:00Z"),
                "192.168.1.100", "fe80::1", "85.182.1.1", "::1", "startuphost")));
        repo.close();
    }

    private void markAsOldVersionFile() throws Exception
    {
        try (Connection c = DriverManager.getConnection("jdbc:h2:" + base + ";DB_CLOSE_ON_EXIT=FALSE;WRITE_DELAY=0", "sa", ""))
            {
            assertFalse(c.isClosed());
            }
    }

    private static int freePort() throws IOException
    {
        try (ServerSocket s = new ServerSocket(0))
            {
            return s.getLocalPort();
            }
    }

    @Test
    void testNothingToDoWithoutMarkerAndWithCurrentFiles() throws Exception
    {
        createTwin();
        FakeRunner runner = new FakeRunner(0, false);

        StartupRebuild.Result result = new StartupRebuild(base, 0, 1, runner).runIfNeeded();

        assertEquals(StartupRebuild.Outcome.NOT_NEEDED, result.outcome());
        assertFalse(result.stopRequested());
        assertEquals(0, runner.starts.get(), "ohne Anlass darf kein Neuaufbau starten");
    }

    @Test
    void testRequestedRebuildRuns()
    {
        DatabaseRebuilder.requestRebuild(base, "Testfall");
        FakeRunner runner = new FakeRunner(0, false, "[rebuild-db] Fertig in 0 min 1 s");
        StartupRebuild startup = new StartupRebuild(base, 0, 1, runner);

        assertEquals(StartupRebuild.Reason.REQUESTED, startup.decide());
        StartupRebuild.Result result = startup.runIfNeeded();

        assertEquals(StartupRebuild.Outcome.REBUILT, result.outcome());
        assertFalse(result.stopRequested());
        assertEquals(1, runner.starts.get());
        assertFalse(DatabaseRebuilder.hasFailed(base));
    }

    @Test
    void testOldVersionFileTriggersRebuildOnce() throws Exception
    {
        createTwin();
        markAsOldVersionFile();
        FakeRunner runner = new FakeRunner(0, false);

        assertEquals(StartupRebuild.Reason.LEGACY_FILE, new StartupRebuild(base, 0, 1, runner).decide());
        // unter der echten Mindestgroesse (250 MB) wird die kleine Testdatei gar nicht geprueft
        assertNull(new StartupRebuild(base, 0, DatabaseInspector.DEFAULT_MIN_BYTES, runner).decide());
    }

    @Test
    void testFailedRebuildIsRecordedAndNotRetriedAutomatically() throws Exception
    {
        createTwin();
        markAsOldVersionFile();
        FakeRunner failing = new FakeRunner(3, false, "[rebuild-db] FEHLER: Zielzaehlung weicht ab");

        StartupRebuild.Result result = new StartupRebuild(base, 0, 1, failing).runIfNeeded();

        assertEquals(StartupRebuild.Outcome.FAILED, result.outcome());
        assertTrue(DatabaseRebuilder.hasFailed(base));
        String reason = DatabaseRebuilder.failureReason(base);
        assertTrue(reason.endsWith("(Exit-Code 3); letzte Meldung: FEHLER: Zielzaehlung weicht ab"), reason);

        // naechster Start: Datei ist weiterhin alt, aber kein neuer Versuch von selbst
        FakeRunner second = new FakeRunner(0, false);
        assertEquals(StartupRebuild.Outcome.NOT_NEEDED, new StartupRebuild(base, 0, 1, second).runIfNeeded().outcome());
        assertEquals(0, second.starts.get());

        // vom Admin neu vorgemerkt: laeuft trotz frueherem Fehlschlag
        DatabaseRebuilder.requestRebuild(base, "neu vorgemerkt");
        assertEquals(StartupRebuild.Outcome.REBUILT, new StartupRebuild(base, 0, 1, second).runIfNeeded().outcome());
        assertEquals(1, second.starts.get());
    }

    @Test
    void testFailedRequestedRebuildConsumesTheRequestAndRemovesTheUnfinishedTarget() throws Exception
    {
        // Sonst wuerde das Repository gleich danach im Dienst-Prozess neu aufbauen, und jeder Start wieder
        createTwin();
        DatabaseRebuilder.requestRebuild(base, "Lesefehler im Betrieb");
        Files.writeString(Path.of(base + "-rebuild.mv.db"), "halb geschrieben");
        FakeRunner crashing = new FakeRunner(134, false, "# A fatal error has been detected by the Java Runtime Environment:");

        StartupRebuild.Result result = new StartupRebuild(base, 0, 1, crashing).runIfNeeded();

        assertEquals(StartupRebuild.Outcome.FAILED, result.outcome());
        assertFalse(result.stopRequested(), "das Programm startet mit den alten Dateien weiter");
        assertFalse(DatabaseRebuilder.isRebuildRequested(base), "die Vormerkung ist verbraucht");
        assertTrue(DatabaseRebuilder.failureReason(base).contains("Exit-Code 134"), DatabaseRebuilder.failureReason(base));
        assertFalse(Files.exists(Path.of(base + "-rebuild.mv.db")), "die unfertige Zieldatei ist weggeraeumt");

        // das Repository oeffnet danach die alten Dateien, ohne selbst neu aufzubauen
        H2MeasurementRepository repo = new H2MeasurementRepository(base);
        try
            {
            assertEquals(1, repo.findAll().size());
            } finally
            {
            repo.close();
            }
        assertFalse(Files.isDirectory(dir.resolve("quarantine")), "es wurde nichts getauscht");
    }

    @Test
    void testFailureDuringSwapKeepsTheFinishedTargetForTheNextStart() throws Exception
    {
        // Absturz mitten im Tausch: Primary schon weg, neue Datei fertig, Markierung liegt
        createTwin();
        new DatabaseRebuilder(base, null).rebuild(false);                      // fertige Zieldatei
        DatabaseRebuilder.requestRebuild(base, "Testfall");                    // danach: der Lauf oben nimmt Vormerkungen zurueck
        StartupRebuild.Runner crashingInSwap = lines ->
        {
        Files.writeString(DatabaseRebuilder.swappingFile(base), "Tausch laeuft");
        Files.delete(Path.of(base + ".mv.db"));
        return new FakeRunner(1, false).start(lines);
        };

        StartupRebuild.Result result = new StartupRebuild(base, 0, 1, crashingInSwap).runIfNeeded();

        assertEquals(StartupRebuild.Outcome.FAILED, result.outcome());
        assertTrue(Files.exists(Path.of(base + "-rebuild.mv.db")), "die fertige Zieldatei bleibt fuer das Fortsetzen");

        // der anschliessende Start des Repositories fuehrt den Tausch zu Ende
        H2MeasurementRepository repo = new H2MeasurementRepository(base);
        try
            {
            assertEquals(1, repo.findAll().size());
            } finally
            {
            repo.close();
            }
        assertFalse(DatabaseRebuilder.isSwapping(base));
        assertFalse(DatabaseRebuilder.hasFailed(base), "der Neuaufbau ist damit doch gelungen");
        assertFalse(Files.exists(Path.of(base + "-rebuild.mv.db")));
    }

    @Test
    void testStopBeforeSwapAbortsAndKeepsTheRequest() throws Exception
    {
        DatabaseRebuilder.requestRebuild(base, "Testfall");
        FakeRunner runner = new FakeRunner(0, true);
        StartupRebuild startup = new StartupRebuild(base, 0, 1, runner);
        AtomicReference<StartupRebuild.Result> result = new AtomicReference<>();
        Thread thread = new Thread(() -> result.set(startup.runIfNeeded()));
        thread.start();
        assertTrue(runner.started.await(10, TimeUnit.SECONDS));

        startup.requestStop();
        thread.join(10_000);

        assertFalse(thread.isAlive());
        assertEquals(StartupRebuild.Outcome.ABORTED, result.get().outcome());
        assertTrue(result.get().stopRequested());
        assertEquals(1, runner.aborts.get());
        assertFalse(DatabaseRebuilder.hasFailed(base), "ein Abbruch ist kein Fehlschlag");
        assertTrue(DatabaseRebuilder.isRebuildRequested(base), "der naechste Start versucht es erneut");
    }

    @Test
    void testStopDuringSwapWaitsForTheEnd() throws Exception
    {
        DatabaseRebuilder.requestRebuild(base, "Testfall");
        FakeRunner runner = new FakeRunner(0, true);
        StartupRebuild startup = new StartupRebuild(base, 0, 1, runner);
        AtomicReference<StartupRebuild.Result> result = new AtomicReference<>();
        Thread thread = new Thread(() -> result.set(startup.runIfNeeded()));
        thread.start();
        assertTrue(runner.started.await(10, TimeUnit.SECONDS));
        Files.writeString(DatabaseRebuilder.swappingFile(base), "Tausch laeuft");

        startup.requestStop();
        thread.join(500);
        assertTrue(thread.isAlive(), "waehrend des Dateitauschs wird nicht abgebrochen");
        assertEquals(0, runner.aborts.get());

        runner.finish.countDown();   // der Tausch ist fertig
        thread.join(10_000);
        assertEquals(StartupRebuild.Outcome.REBUILT, result.get().outcome());
        assertTrue(result.get().stopRequested(), "danach beendet sich das Programm, statt zu starten");
    }

    @Test
    void testNoticePageIsServedAndLocalStopRequestAborts() throws Exception
    {
        DatabaseRebuilder.requestRebuild(base, "Testfall");
        FakeRunner runner = new FakeRunner(0, true, "[rebuild-db] Primary: 1,2 MB, 3 Messzeilen laut Index");
        int port = freePort();
        StartupRebuild startup = new StartupRebuild(base, port, 1, runner);
        AtomicReference<StartupRebuild.Result> result = new AtomicReference<>();
        Thread thread = new Thread(() -> result.set(startup.runIfNeeded()));
        thread.start();
        assertTrue(runner.started.await(10, TimeUnit.SECONDS));

        HttpClient client = HttpClient.newHttpClient();
        HttpResponse<String> page = client.send(HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + "/")).GET().build(),
                HttpResponse.BodyHandlers.ofString());
        assertEquals(503, page.statusCode());
        assertTrue(page.body().contains("Datenbank wird neu aufgebaut"), page.body());
        assertTrue(page.body().contains("war vorgemerkt"), page.body());
        assertTrue(page.body().contains("Primary: 1,2 MB, 3 Messzeilen laut Index"), "letzte Fortschrittsmeldung fehlt");

        HttpResponse<String> stop = client.send(HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + "/api/system/shutdown"))
                .POST(HttpRequest.BodyPublishers.noBody()).build(), HttpResponse.BodyHandlers.ofString());
        assertEquals(200, stop.statusCode(), stop.body());

        thread.join(10_000);
        assertFalse(thread.isAlive());
        assertEquals(StartupRebuild.Outcome.ABORTED, result.get().outcome());
        assertTrue(result.get().stopRequested());
        assertFalse(StopCommand.isPortOpen(port), "die Hinweisseite gibt den Port wieder frei");
    }

    @Test
    void testFallsBackToInProcessRebuildWhenNoProcessCanBeStarted() throws Exception
    {
        createTwin();
        DatabaseRebuilder.requestRebuild(base, "Testfall");
        StartupRebuild.Runner broken = lines ->
        {
        throw new IOException("java nicht gefunden");
        };

        StartupRebuild.Result result = new StartupRebuild(base, 0, 1, broken).runIfNeeded();

        assertEquals(StartupRebuild.Outcome.REBUILT, result.outcome());
        assertFalse(DatabaseRebuilder.isRebuildRequested(base));
        assertTrue(Files.isDirectory(dir.resolve("quarantine")), "die alten Dateien liegen in der Quarantaene");
        H2MeasurementRepository reopened = new H2MeasurementRepository(base);
        try
            {
            assertEquals(1, reopened.findAll().size());
            } finally
            {
            reopened.close();
            }
    }
}
