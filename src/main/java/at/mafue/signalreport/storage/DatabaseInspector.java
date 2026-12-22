package at.mafue.signalreport.storage;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;

/**
 * Prueft vor dem Oeffnen der Datenbank, ob eine der beiden Dateien noch aus der Zeit bis
 * Version 2.0.1 stammt und nie neu aufgebaut wurde. Solche Dateien konnten auf ein Vielfaches
 * der Nutzdaten anwachsen (siehe {@link DatabaseRebuilder}); gefundene Dateien baut
 * {@code StartupRebuild} beim Start einmalig neu auf.
 * <p>
 * <b>Erkennungsmerkmal:</b> Bis 2.0.1 stand {@code WRITE_DELAY=0} in der JDBC-URL. H2 fuehrt
 * URL-Einstellungen als {@code SET}-Anweisung aus und speichert {@code WRITE_DELAY} dabei in der
 * Datenbank ({@code org.h2.command.dml.Set}: {@code addOrUpdateSetting}). Wirksam ist beim Oeffnen
 * zwar der Wert aus der URL bzw. der Standard ({@code org.h2.engine.Database}, Zeile 383), die
 * gespeicherte Zeile bleibt aber stehen und erscheint in {@code INFORMATION_SCHEMA.SETTINGS} als
 * {@code WRITE_DELAY = 0}. Der Neuaufbau legt eine neue Datei ohne diese Einstellung an, danach
 * ist das Merkmal weg; die Pruefung loest also hoechstens einmal aus.
 * <p>
 * Dateien unter der Mindestgroesse werden gar nicht geoeffnet: Dort lohnt ein Neuaufbau nicht,
 * und der normale Start bleibt unberuehrt.
 * <p>
 * <b>Geoeffnet wird normal, nicht nur lesend.</b> In einer nur lesend geoeffneten Datenbank laedt
 * H2 die gespeicherten Einstellungen nicht ({@code Set.addOrUpdateSetting} kehrt bei
 * {@code database.isReadOnly()} sofort zurueck), das Merkmal waere dort unsichtbar. Der Start
 * oeffnet dieselben Dateien unmittelbar danach ohnehin zum Schreiben. Die Pruefung setzt nur eine
 * Abfrage ab und legt keine Trace-Datei an; beim Schliessen erledigt H2 seine uebliche Hausarbeit
 * (fasst Chunks zusammen), wie bei jedem Oeffnen. Gemessen mit zwei gesunden Dateien von je
 * 989 MB: 0,5 bis 0,8 s fuer beide, Dateigroesse unveraendert.
 */
public final class DatabaseInspector
{
    /**
     * Ab dieser Dateigroesse wird eine Datei geprueft: 250 MB, dezimal gerechnet wie die
     * Groessenangaben im Neuaufbau-Bericht und in den Einstellungen (1 MB = 1.000.000 Byte).
     */
    public static final long DEFAULT_MIN_BYTES = 250_000_000L;

    /** Wie der normale Start (ohne WRITE_DELAY), aber nur vorhandene Dateien und ohne Trace-Datei. */
    private static final String OPEN_SUFFIX = ";IFEXISTS=TRUE;TRACE_LEVEL_FILE=0;DB_CLOSE_ON_EXIT=FALSE";

    /**
     * Befund zu einer Datei.
     *
     * @param inspected      false: zu klein oder nicht vorhanden, nicht geoeffnet
     * @param legacy         true: gespeichertes {@code WRITE_DELAY = 0} gefunden (Datei bis 2.0.1)
     * @param chunksFillRate Anteil lebender Daten in den Chunks in Prozent laut H2, -1 = unbekannt
     * @param chunkCount     Anzahl Chunks laut H2, -1 = unbekannt
     * @param error          Fehlertext, wenn die Datei sich nicht pruefen liess, sonst leer
     */
    public record FileFinding(String name, Path file, long sizeBytes, boolean inspected, boolean legacy,
                              int chunksFillRate, long chunkCount, String error)
    {
        public String describe()
        {
            if (!inspected)
                {
                return name + ": " + RebuildReport.formatBytes(sizeBytes) + ", nicht geprueft";
                }
            if (!error.isEmpty())
                {
                return name + ": " + RebuildReport.formatBytes(sizeBytes) + ", Pruefung nicht moeglich (" + error + ")";
                }
            return String.format("%s: %s, %s, Chunks %,d, lebende Daten in den Chunks %d %%", name,
                    RebuildReport.formatBytes(sizeBytes),
                    legacy ? "aus der Zeit bis 2.0.1" : "aktuelles Format", chunkCount, chunksFillRate);
        }
    }

    /** Befund zu Primary und Shadow. */
    public record Finding(List<FileFinding> files)
    {
        /** true, wenn mindestens eine gepruefte Datei aus der Zeit bis 2.0.1 stammt. */
        public boolean legacyFilePresent()
        {
            return files.stream().anyMatch(FileFinding::legacy);
        }
    }

    private DatabaseInspector()
    {
    }

    public static Finding inspect(String dbPath)
    {
        return inspect(dbPath, DEFAULT_MIN_BYTES);
    }

    public static Finding inspect(String dbPath, long minBytes)
    {
        List<FileFinding> files = new ArrayList<>();
        files.add(inspectFile("Primary", dbPath, Paths.get(dbPath + ".mv.db"), minBytes));
        files.add(inspectFile("Shadow", dbPath + "-shadow", Paths.get(dbPath + "-shadow.mv.db"), minBytes));
        return new Finding(List.copyOf(files));
    }

    static FileFinding inspectFile(String name, String jdbcBase, Path file, long minBytes)
    {
        long size;
        try
            {
            size = Files.exists(file) ? Files.size(file) : 0L;
            } catch (IOException e)
            {
            size = 0L;
            }
        if (size == 0L || size < minBytes)
            {
            return new FileFinding(name, file, size, false, false, -1, -1, "");
            }

        boolean legacy = false;
        int fillRate = -1;
        long chunks = -1;
        try
            {
            Class.forName("org.h2.Driver");
            try (Connection c = DriverManager.getConnection("jdbc:h2:" + jdbcBase + OPEN_SUFFIX, "sa", "");
                 Statement st = c.createStatement();
                 ResultSet rs = st.executeQuery("SELECT SETTING_NAME, SETTING_VALUE FROM INFORMATION_SCHEMA.SETTINGS "
                         + "WHERE SETTING_NAME IN ('WRITE_DELAY', 'info.CHUNKS_FILL_RATE', 'info.CHUNK_COUNT')"))
                {
                while (rs.next())
                    {
                    String key = rs.getString(1);
                    String value = rs.getString(2);
                    // Zwei WRITE_DELAY-Zeilen sind moeglich: die gespeicherte und die wirksame (500,
                    // weil diese Verbindung ohne den Parameter oeffnet). Eine 0 kann nur gespeichert sein.
                    if ("WRITE_DELAY".equals(key) && "0".equals(value))
                        {
                        legacy = true;
                        } else if ("info.CHUNKS_FILL_RATE".equals(key))
                        {
                        fillRate = parseInt(value);
                        } else if ("info.CHUNK_COUNT".equals(key))
                        {
                        chunks = parseInt(value);
                        }
                    }
                }
            } catch (SQLException | ClassNotFoundException e)
            {
            // Nicht pruefbar (z. B. beschaedigt): kein Befund; der normale Start entscheidet weiter.
            String message = e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
            return new FileFinding(name, file, size, true, false, -1, -1, firstLine(message));
            }
        return new FileFinding(name, file, size, true, legacy, fillRate, chunks, "");
    }

    private static int parseInt(String value)
    {
        try
            {
            return Integer.parseInt(value);
            } catch (NumberFormatException e)
            {
            return -1;
            }
    }

    private static String firstLine(String message)
    {
        int nl = message.indexOf('\n');
        String line = nl >= 0 ? message.substring(0, nl) : message;
        return line.length() > 200 ? line.substring(0, 200) : line;
    }
}
