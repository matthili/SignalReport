package at.mafue.signalreport.web;

import at.mafue.signalreport.i18n.I18n;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Instant;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Uebergangs-Webserver waehrend des Datenbank-Neuaufbaus: Hinweisseite fuer jede Seite, JSON
 * fuer API-Pfade, jeweils HTTP 503, und der lokale Stopp-Endpunkt. Echter Javalin auf Zufallsport.
 */
class MaintenanceServerTest
{
    private final HttpClient client = HttpClient.newHttpClient();
    private final AtomicInteger stops = new AtomicInteger();
    private volatile String progress = "Primary: 451,7 MB, 4.752.991 Messzeilen laut Index";
    private MaintenanceServer server;

    @BeforeEach
    void start()
    {
        I18n.load("de");
        stops.set(0);
        server = new MaintenanceServer(
                () -> new MaintenanceServer.Notice("maintenance.reasonLegacy", Instant.now().minusSeconds(75), progress),
                stops::incrementAndGet);
        server.start(0);
    }

    @AfterEach
    void stop()
    {
        server.stop();
    }

    private HttpResponse<String> send(String method, String path) throws Exception
    {
        HttpRequest request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + server.port() + path))
                .method(method, HttpRequest.BodyPublishers.noBody()).build();
        return client.send(request, HttpResponse.BodyHandlers.ofString());
    }

    @Test
    void testEveryPageShowsTheNotice() throws Exception
    {
        for (String path : new String[]{"/", "/login", "/setup", "/irgendwo/tief/unten"})
            {
            HttpResponse<String> response = send("GET", path);
            assertEquals(503, response.statusCode(), path);
            assertEquals("10", response.headers().firstValue("Retry-After").orElse(""), path);
            assertTrue(response.headers().firstValue("Content-Type").orElse("").startsWith("text/html"), path);
            String body = response.body();
            assertTrue(body.contains("Datenbank wird neu aufgebaut"), path);
            assertTrue(body.contains("aus einer älteren Programmversion"), "Anlass fehlt: " + path);
            assertTrue(body.contains("http-equiv=\"refresh\" content=\"5\""), "die Seite muss sich selbst neu laden");
            assertTrue(body.contains("1:15 min") || body.contains("1:16 min"), "Dauer fehlt: " + body);
            assertTrue(body.contains("4.752.991 Messzeilen laut Index"), "Fortschritt fehlt");
            assertFalse(body.contains("{{"), "nicht ersetzter Platzhalter");
            }
    }

    @Test
    void testProgressTextIsEscaped() throws Exception
    {
        progress = "<script>alert(1)</script> & \"Pfad\"";
        String body = send("GET", "/").body();
        assertFalse(body.contains("<script>alert(1)</script>"));
        assertTrue(body.contains("&lt;script&gt;alert(1)&lt;/script&gt; &amp; &quot;Pfad&quot;"), body);
    }

    @Test
    void testApiPathsAnswerWithJson() throws Exception
    {
        ObjectMapper mapper = new ObjectMapper();
        for (String[] call : new String[][]{{"GET", "/api/measurements"}, {"POST", "/api/config/update"},
                {"GET", MaintenanceServer.STATUS_PATH}, {"DELETE", "/api/irgendwas"}})
            {
            HttpResponse<String> response = send(call[0], call[1]);
            assertEquals(503, response.statusCode(), call[1]);
            JsonNode json = mapper.readTree(response.body());
            assertTrue(json.get("maintenance").asBoolean(), call[1]);
            assertEquals("Datenbank wird neu aufgebaut", json.get("error").asText(), "app.js zeigt das Feld error an");
            assertTrue(json.get("elapsedSeconds").asLong() >= 75);
            assertEquals(progress, json.get("progress").asText());
            }
        assertEquals(0, stops.get());
    }

    @Test
    void testLocalStopRequestIsForwarded() throws Exception
    {
        HttpResponse<String> response = send("POST", "/api/system/shutdown");
        assertEquals(200, response.statusCode(), response.body());
        assertTrue(response.body().contains("stopping"), response.body());
        assertEquals(1, stops.get(), "der Stopp muss beim Neuaufbau ankommen");
    }
}
