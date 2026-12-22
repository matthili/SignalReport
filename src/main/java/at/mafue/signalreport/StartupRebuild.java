package at.mafue.signalreport;

import at.mafue.signalreport.storage.DatabaseInspector;
import at.mafue.signalreport.storage.DatabaseRebuilder;
import at.mafue.signalreport.web.MaintenanceServer;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.time.Instant;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.FutureTask;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;

/**
 * Prueft beim Programmstart, vor dem Oeffnen der Datenbank, ob sie neu aufgebaut werden muss,
 * und erledigt das gleich. Ersetzt die Skripte dbrebuild.bat/dbrebuild.sh (bis 2.4.0).
 * <p>
 * <b>Anlaesse:</b>
 * <ul>
 *   <li>Ein Neuaufbau ist vorgemerkt (Marker-Datei): nach einem Lesefehler im Betrieb oder vom
 *       Admin ueber die Einstellungen.</li>
 *   <li>Eine der Dateien stammt aus der Zeit bis 2.0.1 und ist gross ({@link DatabaseInspector}).
 *       Das kann nur beim Start der Fall sein, im Betrieb entsteht so eine Datei nicht mehr.</li>
 * </ul>
 * <b>Ablauf:</b> Der Neuaufbau laeuft als eigener Java-Prozess ({@link RebuildProcess}); laesst
 * der sich nicht starten, im laufenden Prozess. Waehrenddessen zeigt ein Uebergangs-Webserver
 * auf dem normalen Port die Hinweisseite ({@link MaintenanceServer}). Scheitert der Neuaufbau,
 * startet das Programm mit den alten Dateien und versucht es nicht von selbst erneut: Der
 * Fehlschlag steht in {@code <pfad>.REBUILD_FAILED}, eine Vormerkung ist damit verbraucht
 * ({@link DatabaseRebuilder#markFailed}); so baut weder das Repository gleich danach im
 * Dienst-Prozess neu auf noch jeder weitere Start. Der Admin kann den Neuaufbau in den
 * Einstellungen neu vormerken.
 * <p>
 * <b>Stopp waehrenddessen:</b> Vor dem Dateitausch wird der Neuaufbau-Prozess abgebrochen, die
 * alten Dateien sind dann unveraendert und der Anlass bleibt bestehen. Waehrend des Tauschs
 * (wenige Sekunden) wird auf sein Ende gewartet.
 */
public final class StartupRebuild
{
    private static final Logger logger = LoggerFactory.getLogger(StartupRebuild.class);

    /** Anlass des Neuaufbaus mit dem Text der Hinweisseite. */
    public enum Reason
    {
        REQUESTED("maintenance.reasonRequested"),
        LEGACY_FILE("maintenance.reasonLegacy");

        private final String messageKey;

        Reason(String messageKey)
        {
            this.messageKey = messageKey;
        }

        public String messageKey()
        {
            return messageKey;
        }
    }

    public enum Outcome
    {
        /** Kein Anlass, nichts getan. */
        NOT_NEEDED,
        /** Neu aufgebaut, die neuen Dateien sind eingesetzt. */
        REBUILT,
        /** Fehlgeschlagen, die alten Dateien sind unveraendert. */
        FAILED,
        /** Wegen eines Stopps abgebrochen, die alten Dateien sind unveraendert. */
        ABORTED
    }

    /**
     * @param stopRequested true: waehrend des Neuaufbaus kam ein Stopp, das Programm soll sich
     *                      beenden statt weiter zu starten
     */
    public record Result(Outcome outcome, boolean stopRequested)
    {
    }

    /** Startet einen Neuaufbau; die Ausgabezeilen gehen an {@code lines}. */
    public interface Runner
    {
        Run start(Consumer<String> lines) throws IOException;
    }

    /** Ein laufender Neuaufbau. */
    public interface Run
    {
        /** Wartet auf das Ende und liefert den Exit-Code (0 = Erfolg). */
        int waitFor() throws InterruptedException;

        /** false: Der Lauf laesst sich nicht abbrechen (Neuaufbau im laufenden Prozess). */
        boolean abortable();

        /** Bricht ab; nur vor dem Dateitausch und nur, wenn {@link #abortable()}. */
        void abort();
    }

    private static final String OUTPUT_PREFIX = "[rebuild-db] ";

    private final String dbPath;
    private final int port;
    private final long minBytes;
    private final Runner runner;

    private final AtomicBoolean stopRequested = new AtomicBoolean(false);
    private volatile boolean aborted = false;
    private volatile Run run;
    private volatile Reason reason;
    private volatile Instant startedAt;
    private volatile String progress = "";
    private volatile String lastLine = "";
    /** Die letzten Ausgabezeilen, fuer das Log nach einem Fehlschlag (z. B. JVM-Absturzmeldung). */
    private static final int RECENT_LINES = 15;
    private final java.util.ArrayDeque<String> recentLines = new java.util.ArrayDeque<>();

    /**
     * @param port Port fuer die Hinweisseite; 0 oder kleiner = keine Seite
     */
    public StartupRebuild(String dbPath, int port)
    {
        this(dbPath, port, DatabaseInspector.DEFAULT_MIN_BYTES, new RebuildProcess());
    }

    StartupRebuild(String dbPath, int port, long minBytes, Runner runner)
    {
        this.dbPath = dbPath;
        this.port = port;
        this.minBytes = minBytes;
        this.runner = runner;
    }

    /** Entscheidet, ob und warum neu aufgebaut wird; null = kein Anlass. */
    Reason decide()
    {
        DatabaseRebuilder.completeInterruptedSwap(dbPath, logger::warn);
        if (DatabaseRebuilder.isRebuildRequested(dbPath))
            {
            logger.warn("Neuaufbau der Datenbank ist vorgemerkt: {}", DatabaseRebuilder.requestReason(dbPath));
            return Reason.REQUESTED;
            }
        if (DatabaseRebuilder.hasFailed(dbPath))
            {
            logger.warn("Der letzte Neuaufbau beim Start ist fehlgeschlagen ({}). Ohne neue Vormerkung in den "
                            + "Einstellungen wird er nicht erneut versucht.",
                    DatabaseRebuilder.failureReason(dbPath));
            return null;
            }
        DatabaseInspector.Finding finding = DatabaseInspector.inspect(dbPath, minBytes);
        for (DatabaseInspector.FileFinding f : finding.files())
            {
            if (f.inspected())
                {
                logger.info("Datenbank-Pruefung beim Start: {}", f.describe());
                }
            }
        if (finding.legacyFilePresent())
            {
            logger.warn("Die Datenbank stammt aus der Zeit bis Version 2.0.1 und wird einmalig neu aufgebaut.");
            return Reason.LEGACY_FILE;
            }
        return null;
    }

    /** Prueft und baut bei Bedarf neu auf; kehrt erst danach zurueck. */
    public Result runIfNeeded()
    {
        Reason why = decide();
        if (why == null)
            {
            return new Result(Outcome.NOT_NEEDED, false);
            }
        reason = why;
        startedAt = Instant.now();

        MaintenanceServer page = startPage();
        Thread shutdownHook = new Thread(this::abortForShutdown, "signalreport-rebuild-shutdown");
        Runtime.getRuntime().addShutdownHook(shutdownHook);
        int exit;
        try
            {
            Run started;
            try
                {
                started = runner.start(this::onLine);
                logger.info("Neuaufbau laeuft als eigener Java-Prozess.");
                } catch (IOException e)
                {
                logger.warn("Eigener Java-Prozess fuer den Neuaufbau nicht startbar ({}); baue im laufenden Prozess neu auf.",
                        e.getMessage());
                started = startInProcess();
                }
            run = started;
            if (stopRequested.get())
                {
                abortUnlessSwapping();   // Stopp kam, bevor der Lauf bekannt war
                }
            exit = started.waitFor();
            } catch (InterruptedException e)
            {
            Thread.currentThread().interrupt();
            exit = -1;
            } finally
            {
            run = null;
            try
                {
                Runtime.getRuntime().removeShutdownHook(shutdownHook);
                } catch (IllegalStateException e)
                {
                // Die JVM faehrt gerade herunter; der Hook laeuft oder ist gelaufen.
                }
            if (page != null)
                {
                page.stop();
                }
            }

        Outcome outcome;
        if (exit == 0)
            {
            outcome = Outcome.REBUILT;
            logger.warn("Neuaufbau der Datenbank abgeschlossen ({} s).",
                    java.time.Duration.between(startedAt, Instant.now()).getSeconds());
            } else if (aborted)
            {
            outcome = Outcome.ABORTED;
            logger.warn("Neuaufbau wegen eines Stopps abgebrochen. Die alten Dateien sind unveraendert, "
                    + "der naechste Start versucht es erneut.");
            } else
            {
            outcome = Outcome.FAILED;
            // Die letzte Ausgabezeile ist nicht zwingend die Ursache (bei einem JVM-Absturz ist es
            // die letzte Fortschrittsmeldung), deshalb als "letzte Meldung" und nicht als Grund.
            String prefix = OUTPUT_PREFIX.trim();
            String last = lastLine.startsWith(prefix) ? lastLine.substring(prefix.length()).trim() : lastLine;
            String detail = "Neuaufbau beim Start fehlgeschlagen (Exit-Code " + exit + ")"
                    + (last.isBlank() ? "" : "; letzte Meldung: " + last);
            logger.error("{} – starte mit den vorhandenen Dateien.", detail);
            synchronized (recentLines)
                {
                for (String line : recentLines)
                    {
                    logger.error("  letzte Ausgabe des Neuaufbaus: {}", line);
                    }
                }
            DatabaseRebuilder.markFailed(dbPath, detail);   // nimmt auch eine Vormerkung zurueck
            }
        if (outcome != Outcome.REBUILT)
            {
            // halb geschriebene Zieldatei nicht liegen lassen (bleibt, falls der Tausch schon lief)
            DatabaseRebuilder.discardUnfinishedTarget(dbPath);
            }
        return new Result(outcome, stopRequested.get());
    }

    /**
     * Stopp-Wunsch waehrend des Neuaufbaus (lokaler Stopp-Endpunkt der Hinweisseite): bricht den
     * Neuaufbau ab, sofern der Dateitausch noch nicht begonnen hat; sonst wird sein Ende abgewartet.
     */
    public void requestStop()
    {
        if (stopRequested.compareAndSet(false, true))
            {
            logger.info("Stopp waehrend des Datenbank-Neuaufbaus angefordert.");
            abortUnlessSwapping();
            }
    }

    /**
     * Bricht den laufenden Neuaufbau hoechstens einmal ab. Wird vom Stopp-Endpunkt, vom
     * Shutdown-Hook und vom Start-Thread (Stopp kam, bevor der Lauf bekannt war) aufgerufen.
     */
    private synchronized void abortUnlessSwapping()
    {
        Run current = run;
        if (current == null || aborted)
            {
            return;
            }
        if (!current.abortable())
            {
            logger.info("Der Neuaufbau laeuft im Programm selbst und laesst sich nicht abbrechen; warte auf sein Ende.");
            return;
            }
        if (DatabaseRebuilder.isSwapping(dbPath))
            {
            logger.info("Der Dateitausch laeuft bereits; warte auf sein Ende.");
            return;
            }
        aborted = true;   // vor dem Abbruch setzen: der Start-Thread liest es, sobald der Lauf endet
        current.abort();
    }

    /** JVM-Ende (SIGTERM, STRG+C): den Neuaufbau-Prozess nicht verwaist weiterlaufen lassen. */
    private void abortForShutdown()
    {
        stopRequested.set(true);
        abortUnlessSwapping();
    }

    private MaintenanceServer startPage()
    {
        if (port <= 0)
            {
            return null;
            }
        MaintenanceServer server = new MaintenanceServer(
                () -> new MaintenanceServer.Notice(reason.messageKey(), startedAt, progress), this::requestStop);
        try
            {
            server.start(port);
            return server;
            } catch (Exception e)
            {
            logger.warn("Hinweisseite nicht startbar (Port {}: {}); der Neuaufbau laeuft ohne sie.", port, e.getMessage());
            return null;
            }
    }

    private void onLine(String line)
    {
        if (line == null || line.isBlank())
            {
            return;
            }
        lastLine = line.trim();
        synchronized (recentLines)
            {
            recentLines.addLast(lastLine);
            if (recentLines.size() > RECENT_LINES)
                {
                recentLines.removeFirst();
                }
            }
        if (line.startsWith(OUTPUT_PREFIX))
            {
            progress = line.substring(OUTPUT_PREFIX.length()).trim();
            logger.info("Neuaufbau: {}", progress);
            } else
            {
            // Bericht und Logzeilen des Neuaufbau-Prozesses: der Prozess schreibt sie selbst ins Log.
            logger.debug("Neuaufbau-Ausgabe: {}", line);
            }
    }

    /** Rueckfall ohne eigenen Prozess: derselbe Neuaufbau im laufenden Programm (nicht abbrechbar). */
    private Run startInProcess()
    {
        FutureTask<Integer> task = new FutureTask<>(() ->
        {
        try
            {
            new DatabaseRebuilder(dbPath, s -> onLine(OUTPUT_PREFIX + s)).rebuild(true);
            return 0;
            } catch (DatabaseRebuilder.RebuildException e)
            {
            onLine(OUTPUT_PREFIX + "FEHLER: " + e.getMessage());
            return 1;
            }
        });
        Thread thread = new Thread(task, "signalreport-rebuild");
        thread.start();
        return new Run()
        {
            @Override
            public int waitFor() throws InterruptedException
            {
                try
                    {
                    return task.get();
                    } catch (ExecutionException e)
                    {
                    onLine(OUTPUT_PREFIX + "FEHLER: " + e.getCause());
                    return 1;
                    }
            }

            @Override
            public boolean abortable()
            {
                return false;   // im laufenden Prozess gibt es keinen sicheren Abbruch
            }

            @Override
            public void abort()
            {
                // nie aufgerufen, siehe abortable()
            }
        };
    }
}
