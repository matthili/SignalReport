package at.mafue.signalreport.web.view;

import at.mafue.signalreport.i18n.I18n;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/** Hinweisseite zum Datenbank-Neuaufbau: Texte je Sprache und Anlass, Dauer, Farbschema. */
class MaintenancePageRendererTest
{
    private final MaintenancePageRenderer renderer = new MaintenancePageRenderer();

    @AfterAll
    static void resetLanguage()
    {
        I18n.load("de");
    }

    @Test
    void testFormatElapsed()
    {
        assertEquals("0:00 min", MaintenancePageRenderer.formatElapsed(0));
        assertEquals("0:59 min", MaintenancePageRenderer.formatElapsed(59));
        assertEquals("3:39 min", MaintenancePageRenderer.formatElapsed(219));
        assertEquals("61:01 min", MaintenancePageRenderer.formatElapsed(3661));
        assertEquals("0:00 min", MaintenancePageRenderer.formatElapsed(-5));
    }

    @Test
    void testReasonAndThemeAndLanguage()
    {
        I18n.load("de");
        String requested = renderer.render("maintenance.reasonRequested", 10, "", false);
        assertTrue(requested.contains("war vorgemerkt"), requested);
        assertTrue(requested.contains("<body class=\"light\">"));
        assertTrue(requested.contains("<html lang=\"de\">"));
        assertTrue(requested.contains("<dd>…</dd>"), "ohne Fortschritt steht ein Platzhalter");

        I18n.load("en");
        String legacy = renderer.render("maintenance.reasonLegacy", 10, "Tag 3 von 30", true);
        assertTrue(legacy.contains("The database is being rebuilt"), legacy);
        assertTrue(legacy.contains("older program version"), legacy);
        assertTrue(legacy.contains("<body class=\"dark\">"));
        assertTrue(legacy.contains("<html lang=\"en\">"));
        assertTrue(legacy.contains("Tag 3 von 30"));
        assertFalse(legacy.contains("{{") || legacy.contains("__"), "nicht ersetzter Platzhalter: " + legacy);
    }
}
