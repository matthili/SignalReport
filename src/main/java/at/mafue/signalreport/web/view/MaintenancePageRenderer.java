package at.mafue.signalreport.web.view;

import at.mafue.signalreport.i18n.I18n;

/**
 * Hinweisseite, die waehrend eines Datenbank-Neuaufbaus beim Start anstelle der Oberflaeche
 * erscheint. Eigenstaendig (kein Skript, keine externen Dateien) und laedt sich alle
 * {@value #REFRESH_SECONDS} Sekunden neu; sobald der eigentliche Webserver laeuft, landet der
 * naechste Abruf auf der normalen Oberflaeche.
 */
public class MaintenancePageRenderer
{
    static final int REFRESH_SECONDS = 5;

    /**
     * @param reasonKey      i18n-Schluessel des Anlasses
     * @param elapsedSeconds bisherige Dauer des Neuaufbaus
     * @param progress       letzte Fortschrittsmeldung des Neuaufbaus (Klartext, wird maskiert)
     * @param darkMode       dunkles Farbschema wie in den Einstellungen
     */
    public String render(String reasonKey, long elapsedSeconds, String progress, boolean darkMode)
    {
        String html = """
                <!DOCTYPE html>
                <html lang="__LOCALE__">
                <head>
                    <meta charset="UTF-8">
                    <meta name="viewport" content="width=device-width, initial-scale=1">
                    <meta http-equiv="refresh" content="__REFRESH__">
                    <title>SignalReport – {{maintenance.title}}</title>
                    <style>
                        body { margin:0; font-family:-apple-system, 'Segoe UI', Roboto, Arial, sans-serif;
                               background:#f0f2f5; color:#212529; }
                        body.dark { background:#0f1626; color:#e6e9ef; }
                        main { max-width:640px; margin:12vh auto 0; padding:28px 32px; background:#ffffff;
                               border-radius:10px; box-shadow:0 2px 8px rgba(0,0,0,0.12); border-left:5px solid #0d6efd; }
                        body.dark main { background:#16213a; box-shadow:0 2px 8px rgba(0,0,0,0.5); }
                        h1 { font-size:1.5em; margin:0 0 14px 0; }
                        p { line-height:1.5; margin:10px 0; }
                        dl { display:grid; grid-template-columns:max-content 1fr; gap:6px 16px; margin:18px 0; }
                        dt { font-weight:bold; }
                        dd { margin:0; overflow-wrap:anywhere; }
                        .note { font-size:0.9em; color:#6c757d; }
                        body.dark .note { color:#9aa5b8; }
                    </style>
                </head>
                <body class="__THEME__">
                    <main>
                        <h1>🛠️ {{maintenance.title}}</h1>
                        <p>__REASON__</p>
                        <p>{{maintenance.info}}</p>
                        <dl>
                            <dt>{{maintenance.elapsed}}</dt><dd>__ELAPSED__</dd>
                            <dt>{{maintenance.progress}}</dt><dd>__PROGRESS__</dd>
                        </dl>
                        <p class="note">{{maintenance.keep}}</p>
                    </main>
                </body>
                </html>
                """;

        String shownProgress = progress == null || progress.isBlank() ? "…" : progress;
        return I18n.resolve(html)
                .replace("__LOCALE__", I18n.current())
                .replace("__REFRESH__", String.valueOf(REFRESH_SECONDS))
                .replace("__THEME__", darkMode ? "dark" : "light")
                .replace("__REASON__", escape(I18n.get(reasonKey)))
                .replace("__ELAPSED__", formatElapsed(elapsedSeconds))
                .replace("__PROGRESS__", escape(shownProgress));
    }

    static String formatElapsed(long seconds)
    {
        long s = Math.max(0, seconds);
        return String.format("%d:%02d min", s / 60, s % 60);
    }

    static String escape(String text)
    {
        if (text == null)
            {
            return "";
            }
        return text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;");
    }
}
