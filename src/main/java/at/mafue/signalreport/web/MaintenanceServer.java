package at.mafue.signalreport.web;

import at.mafue.signalreport.config.Config;
import at.mafue.signalreport.i18n.I18n;
import at.mafue.signalreport.web.api.SystemRoutes;
import at.mafue.signalreport.web.view.MaintenancePageRenderer;
import io.javalin.Javalin;
import io.javalin.http.Context;
import io.javalin.http.Handler;
import io.javalin.http.HandlerType;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Supplier;

/**
 * Uebergangs-Webserver fuer die Zeit eines Datenbank-Neuaufbaus beim Start. Er belegt den
 * normalen Port, solange die Datenbank noch nicht geoeffnet ist, und beantwortet jede Anfrage
 * mit HTTP 503: Seiten mit der Hinweisseite ({@link MaintenancePageRenderer}), API-Pfade mit
 * einer JSON-Meldung. Der lokale Stopp-Endpunkt ({@link SystemRoutes}) funktioniert auch hier,
 * damit {@code signalreport.jar stop} und der Windows-Dienst den Start abbrechen koennen.
 * <p>
 * Kennt weder Datenbank noch Anmeldung; er zeigt nur den Anlass, die Dauer und die letzte
 * Fortschrittsmeldung.
 */
public final class MaintenanceServer
{
    private static final Logger logger = LoggerFactory.getLogger(MaintenanceServer.class);
    public static final String STATUS_PATH = "/api/maintenance/status";
    private static final String RETRY_AFTER_SECONDS = "10";

    /** Was die Hinweisseite zeigt. */
    public record Notice(String reasonKey, Instant startedAt, String progress)
    {
    }

    private final Supplier<Notice> notice;
    private final Runnable stopRequest;
    private final MaintenancePageRenderer renderer = new MaintenancePageRenderer();
    private Javalin app;

    public MaintenanceServer(Supplier<Notice> notice, Runnable stopRequest)
    {
        this.notice = notice;
        this.stopRequest = stopRequest;
    }

    /** Startet den Server; wirft, wenn der Port belegt ist (der Aufrufer macht dann ohne Seite weiter). */
    public void start(int port)
    {
        app = Javalin.create(config -> config.showJavalinBanner = false);

        SystemRoutes.register(app, stopRequest);
        app.get(STATUS_PATH, ctx -> ctx.status(503).header("Retry-After", RETRY_AFTER_SECONDS).json(statusJson()));

        Handler everythingElse = this::answerUnavailable;
        for (HandlerType type : new HandlerType[]{HandlerType.GET, HandlerType.POST, HandlerType.PUT,
                HandlerType.PATCH, HandlerType.DELETE})
            {
            app.addHandler(type, "/", everythingElse);
            app.addHandler(type, "/*", everythingElse);
            }
        app.start(port);
        logger.info("Hinweisseite zum Datenbank-Neuaufbau läuft unter: http://localhost:{}", app.port());
    }

    public int port()
    {
        return app != null ? app.port() : -1;
    }

    public void stop()
    {
        if (app != null)
            {
            app.stop();
            app = null;
            }
    }

    private void answerUnavailable(Context ctx)
    {
        ctx.status(503).header("Retry-After", RETRY_AFTER_SECONDS);
        if (ctx.path().startsWith("/api/"))
            {
            ctx.json(statusJson());
            return;
            }
        Notice n = notice.get();
        ctx.html(renderer.render(n.reasonKey(), elapsedSeconds(n), n.progress(), darkMode()));
    }

    private Map<String, Object> statusJson()
    {
        Notice n = notice.get();
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("maintenance", true);
        m.put("error", I18n.get("maintenance.title"));
        m.put("reason", I18n.get(n.reasonKey()));
        m.put("elapsedSeconds", elapsedSeconds(n));
        m.put("progress", n.progress() == null ? "" : n.progress());
        return m;
    }

    private static long elapsedSeconds(Notice n)
    {
        return n.startedAt() == null ? 0 : Math.max(0, Duration.between(n.startedAt(), Instant.now()).getSeconds());
    }

    private static boolean darkMode()
    {
        Config config = Config.getInstance();
        return config != null && config.getTheme() != null && config.getTheme().isDarkMode();
    }
}
