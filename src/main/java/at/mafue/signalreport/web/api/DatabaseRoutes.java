package at.mafue.signalreport.web.api;

import at.mafue.signalreport.config.Config;
import at.mafue.signalreport.i18n.I18n;
import at.mafue.signalreport.storage.DatabaseRebuilder;
import at.mafue.signalreport.web.ErrorResponse;
import io.javalin.Javalin;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeParseException;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Supplier;

/**
 * Zustand der Datenbank-Dateien und Vormerken eines Neuaufbaus fuer den naechsten Start.
 * <ul>
 *   <li>{@code GET /api/database/status} – Dateigroessen, ob ein Neuaufbau vorgemerkt ist,
 *       letzter Neuaufbau, letzter Fehlschlag (Text und Zeitpunkt)</li>
 *   <li>{@code POST /api/database/rebuild-request} – Body {@code {"requested": true|false}}:
 *       Neuaufbau vormerken oder die Vormerkung zuruecknehmen (nur Admin, siehe AccessControl)</li>
 * </ul>
 * Der Neuaufbau selbst laeuft nie im Betrieb, sondern beim naechsten Start vor dem Oeffnen der
 * Datenbank ({@code StartupRebuild}); der Dienst muss dafuer neu gestartet werden.
 */
public final class DatabaseRoutes
{
    public static final String STATUS_PATH = "/api/database/status";
    public static final String REQUEST_PATH = "/api/database/rebuild-request";
    /** Grund in der Marker-Datei, wenn der Admin den Neuaufbau ueber die Einstellungen vormerkt. */
    public static final String ADMIN_REASON = "Vom Administrator in den Einstellungen vorgemerkt";

    private DatabaseRoutes()
    {
    }

    public static void register(Javalin app)
    {
        register(app, () -> Config.getInstance().getDatabase().getPath());
    }

    public static void register(Javalin app, Supplier<String> dbPath)
    {
        app.get(STATUS_PATH, ctx ->
        {
        try
            {
            ctx.json(status(dbPath.get()));
            } catch (Exception e)
            {
            ctx.status(500).json(new ErrorResponse("Datenbank-Status-Fehler: " + e.getMessage()));
            }
        });

        app.post(REQUEST_PATH, ctx ->
        {
        Object requested;
        try
            {
            requested = ctx.bodyAsClass(Map.class).get("requested");
            } catch (Exception e)
            {
            requested = null;
            }
        if (!(requested instanceof Boolean want))
            {
            ctx.status(400).json(new ErrorResponse(I18n.get("api.invalidRequest")));
            return;
            }
        try
            {
            String path = dbPath.get();
            if (want)
                {
                if (!DatabaseRebuilder.isRebuildRequested(path))
                    {
                    DatabaseRebuilder.requestRebuild(path, ADMIN_REASON);
                    }
                if (!DatabaseRebuilder.isRebuildRequested(path))
                    {
                    ctx.status(500).json(new ErrorResponse(I18n.get("api.rebuildRequestFailed")));
                    return;
                    }
                } else
                {
                DatabaseRebuilder.clearRequest(path);
                }
            ctx.json(status(path));
            } catch (Exception e)
            {
            ctx.status(500).json(new ErrorResponse("Datenbank-Neuaufbau-Fehler: " + e.getMessage()));
            }
        });
    }

    static Map<String, Object> status(String dbPath)
    {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("primaryBytes", size(Paths.get(dbPath + ".mv.db")));
        m.put("shadowBytes", size(Paths.get(dbPath + "-shadow.mv.db")));
        m.put("rebuildRequested", DatabaseRebuilder.isRebuildRequested(dbPath));
        m.put("requestReason", DatabaseRebuilder.requestReason(dbPath));
        // Die Datei haelt je Fehlschlag eine Zeile "<Zeitpunkt> <Text>": getrennt ausliefern,
        // damit die Oberflaeche den Zeitpunkt wie die anderen Zeitangaben formatiert.
        String failure = DatabaseRebuilder.failureReason(dbPath);
        long failureEpoch = 0L;
        int space = failure.indexOf(' ');
        if (space > 0)
            {
            try
                {
                failureEpoch = LocalDateTime.parse(failure.substring(0, space))
                        .atZone(ZoneId.systemDefault()).toEpochSecond();
                failure = failure.substring(space + 1);
                } catch (DateTimeParseException e)
                {
                failureEpoch = 0L;   // kein Zeitpunkt am Zeilenanfang: Text unveraendert
                }
            }
        m.put("lastFailure", failure);
        m.put("lastFailureEpoch", failureEpoch);
        Path report = DatabaseRebuilder.latestReport(dbPath);
        long reportEpoch = 0L;
        if (report != null)
            {
            try
                {
                reportEpoch = Files.getLastModifiedTime(report).toInstant().getEpochSecond();
                } catch (IOException e)
                {
                reportEpoch = 0L;
                }
            }
        m.put("lastRebuildEpoch", reportEpoch);
        m.put("lastRebuildReport", report != null ? report.getFileName().toString() : "");
        return m;
    }

    private static long size(Path file)
    {
        try
            {
            return Files.exists(file) ? Files.size(file) : 0L;
            } catch (IOException e)
            {
            return 0L;
            }
    }
}
