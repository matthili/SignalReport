package at.mafue.signalreport.web.api;

import at.mafue.signalreport.i18n.I18n;
import at.mafue.signalreport.storage.DatabaseRebuilder;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.javalin.Javalin;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Datenbank-Status und Vormerken eines Neuaufbaus gegen echten Javalin auf Zufallsport, mit
 * einem Datenbankpfad in einem temporaeren Ordner (ohne Config-Singleton, ohne geoeffnete DB).
 */
class DatabaseRoutesTest
{
    private static final ObjectMapper MAPPER = new ObjectMapper();

    @TempDir
    Path dir;

    private final HttpClient client = HttpClient.newHttpClient();
    private Javalin app;
    private String base;

    @BeforeEach
    void start()
    {
        I18n.load("de");
        base = dir.resolve("signalreport").toString();
        app = Javalin.create(c -> c.showJavalinBanner = false);
        DatabaseRoutes.register(app, () -> base);
        app.start(0);
    }

    @AfterEach
    void stop()
    {
        app.stop();
    }

    private JsonNode status() throws Exception
    {
        HttpResponse<String> response = client.send(HttpRequest.newBuilder(
                URI.create("http://127.0.0.1:" + app.port() + DatabaseRoutes.STATUS_PATH)).GET().build(),
                HttpResponse.BodyHandlers.ofString());
        assertEquals(200, response.statusCode(), response.body());
        return MAPPER.readTree(response.body());
    }

    private HttpResponse<String> post(String json) throws Exception
    {
        return client.send(HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + app.port() + DatabaseRoutes.REQUEST_PATH))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(json)).build(), HttpResponse.BodyHandlers.ofString());
    }

    @Test
    void testStatusReportsSizesAndState() throws Exception
    {
        JsonNode empty = status();
        assertEquals(0L, empty.get("primaryBytes").asLong());
        assertEquals(0L, empty.get("shadowBytes").asLong());
        assertFalse(empty.get("rebuildRequested").asBoolean());
        assertEquals("", empty.get("lastFailure").asText());
        assertEquals(0L, empty.get("lastFailureEpoch").asLong());
        assertEquals(0L, empty.get("lastRebuildEpoch").asLong());

        Files.writeString(Path.of(base + ".mv.db"), "x".repeat(1000));
        Files.writeString(Path.of(base + "-shadow.mv.db"), "x".repeat(700));
        Files.writeString(dir.resolve("signalreport_rebuild-report_2026-10-04_18-30-00.txt"), "alt");
        Files.writeString(dir.resolve("signalreport_rebuild-report_2026-12-22_09-15-00.txt"), "neu");
        DatabaseRebuilder.markFailed(base, "Neuaufbau beim Start fehlgeschlagen (Exit-Code 1)");

        JsonNode s = status();
        assertEquals(1000L, s.get("primaryBytes").asLong());
        assertEquals(700L, s.get("shadowBytes").asLong());
        assertEquals("Neuaufbau beim Start fehlgeschlagen (Exit-Code 1)", s.get("lastFailure").asText(),
                "der Zeitpunkt steht getrennt in lastFailureEpoch");
        long failedAgo = java.time.Instant.now().getEpochSecond() - s.get("lastFailureEpoch").asLong();
        assertTrue(failedAgo >= 0 && failedAgo < 60, "lastFailureEpoch: " + s);
        assertEquals("signalreport_rebuild-report_2026-12-22_09-15-00.txt", s.get("lastRebuildReport").asText());
        assertTrue(s.get("lastRebuildEpoch").asLong() > 0);
    }

    @Test
    void testRequestAndCancelRebuild() throws Exception
    {
        HttpResponse<String> requested = post("{\"requested\":true}");
        assertEquals(200, requested.statusCode(), requested.body());
        assertTrue(MAPPER.readTree(requested.body()).get("rebuildRequested").asBoolean());
        assertTrue(DatabaseRebuilder.isRebuildRequested(base));
        assertTrue(DatabaseRebuilder.requestReason(base).endsWith(DatabaseRoutes.ADMIN_REASON));

        // erneut vormerken: die Marker-Datei waechst nicht
        long size = Files.size(DatabaseRebuilder.markerFile(base));
        assertEquals(200, post("{\"requested\":true}").statusCode());
        assertEquals(size, Files.size(DatabaseRebuilder.markerFile(base)));
        assertTrue(status().get("rebuildRequested").asBoolean());

        HttpResponse<String> cancelled = post("{\"requested\":false}");
        assertEquals(200, cancelled.statusCode(), cancelled.body());
        assertFalse(MAPPER.readTree(cancelled.body()).get("rebuildRequested").asBoolean());
        assertFalse(DatabaseRebuilder.isRebuildRequested(base));
    }

    @Test
    void testInvalidRequestBodyIsRejected() throws Exception
    {
        for (String body : new String[]{"", "kein json", "{}", "{\"requested\":\"ja\"}", "{\"requested\":1}"})
            {
            HttpResponse<String> response = post(body);
            assertEquals(400, response.statusCode(), "Body: " + body + " -> " + response.body());
            }
        assertFalse(DatabaseRebuilder.isRebuildRequested(base), "ein ungueltiger Aufruf merkt nichts vor");
    }
}
