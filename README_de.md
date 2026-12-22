<p align="center">
  <img src="src/main/resources/web/logo_mit_schriftzug_dark_git.png" alt="SignalReport" width="500">
</p>

<p align="center">
  <a href="https://openjdk.org/"><img src="https://img.shields.io/badge/Java-21+-007396?logo=java" alt="Java 21+"></a>
  <a href="https://opensource.org/licenses/MIT"><img src="https://img.shields.io/badge/License-MIT-green.svg" alt="License: MIT"></a>
  <a href="https://junit.org/"><img src="https://img.shields.io/badge/Tests-278%20passing-brightgreen" alt="JUnit Tests"></a>
  <img src="https://img.shields.io/badge/version-2.5.0-blue" alt="Version 2.5.0">
</p>

<p align="center">
  <a href="README.md">English</a> | <b>Deutsch</b>
</p>

Ein professionelles, Open-Source Monitoring-Tool zur kontinuierlichen Überwachung deiner Internet-Qualität – mit PDF-Berichten für Provider-Beschwerden, IP-Tracking und DNS-Benchmark.

> 💡 **Warum SignalReport?**  
> *"Mein Internet ist langsam!"* reicht bei Providern nicht. Mit SignalReport lieferst du **nachweisbare, quantifizierte Belege** – nicht nur Bauchgefühl.

> 📜 **Projektgeschichte**  
> SignalReport entstand zwischen Jänner und April 2026 als Abschlussprojekt des Diplomlehrgangs *"Software Developer:in"* am WIFI Wien (Kurs 18195015) und wird seither als persönliches Open-Source-Projekt aktiv weiterentwickelt. Wer den exakten Stand zum Zeitpunkt der Diplomprüfung begutachten möchte, findet diesen als Release [`V1`](https://github.com/matthili/SignalReport/releases/tag/V1).

---

## 🌟 Features

| Kategorie | Funktionen |
|-----------|------------|
| **Monitoring** | 🔁 Kontinuierliche Messung (Ping/DNS/HTTP + Gateways)<br>🧪 Der HTTP-Test bewertet die Leitung, nicht die Website: jede Server-Antwort zählt als erreichbar, nur Timeout und Verbindungsfehler schlagen fehl (der Grund steht im Log)<br>⏱️ Konfigurierbares Intervall (5s–1h, Standard 30s)<br>⏸️ Maintenance-Fenster (Router-Updates)<br>🌐 IP-Tracking (externe IP-Änderungen erkennen) |
| **Störungs-Lokalisierung & Zuverlässigkeit** | 🛰️ Router vs. Internet-Gateway vs. Provider lokalisieren (Traceroute-Gateway-Kette)<br>🐳 virtuelle-Gateway-Erkennung in VM/Docker<br>📈 Verfügbarkeit, Abdeckung, MTBF & MTTR (lückenbewusst)<br>📉 aggregierte Verbindungsausfälle, einzeln aus der Wertung nehmbar |
| **Dienst-Erreichbarkeit** | 🚫 Erkennt, ob Dienste (Facebook, Instagram, X, YouTube, WhatsApp, …) erreichbar oder **gesperrt** sind — unterscheidet DNS- / TCP- / SNI- / Sperrseiten-Filterung<br>🕒 Eigener langsamer Takt (Standard 6 h), Leitungs-gated, **standardmäßig aus**<br>📅 Sperr-/Störungs-Timeline je Dienst im PDF-Bericht<br>📋 Die Dienstliste kommt mit dem Programm und wächst mit jedem Update; deine Ein/Aus-Schalter bleiben erhalten |
| **Visualisierung** | 📊 Live-Charts mit Chart.js<br>📋 Mess-Tabelle pro Messzyklus (aufklappbar)<br>🌡️ Heatmap pro Stunde (aus den verdichteten Stundenwerten)<br>🖥️ Web-Oberfläche (responsiv)<br>🔔 Browser-Push bei Ausfällen/Hoher Latenz |
| **Berichte** | 📄 PDF-Export (24h/7 Tage/12 Monate; Zeiträume über 7 Tage werden aus den Stundenwerten gerechnet und sind auch bei Jahren an Daten in Sekunden fertig)<br>📈 3 Charts (PING/DNS/HTTP) mit Ziel-Änderungs-Markierung<br>🏆 Top 10 schlechteste Messungen (in langen Berichten: schlechteste Stunden)<br>⚠️ Verbindungsausfall-Analyse<br>📤 CSV-Export: Zeitraum gefiltert, alle Rohdaten als ZIP (gestreamt), Stundenwerte als CSV |
| **Sicherheit** | 🔐 Setup-Wizard (Web-basiert, keine CLI, läuft nur einmal)<br>🔑 Challenge-Response-Authentifizierung (SHA-256)<br>👥 Admin/User-Rollen, vom Server durchgesetzt: User lesen, laden Berichte und Exporte, starten DNS-Benchmark und „Jetzt prüfen"; Einstellungen ändert nur der Admin (sonst HTTP 403)<br>🛡️ Passwort wird nie im Klartext übertragen |
| **Datensicherheit** | 🛟 Twin-Datenbank (gespiegelte Schreibvorgänge)<br>🩺 Selbstheilung: Trifft ein Lesezugriff auf eine defekte Seite, weicht er auf den Zwilling aus und merkt einen Neuaufbau vor; der Neuaufbau vereinigt beide Dateien in eine frische, kompakte Datenbank (das erledigt SignalReport selbst beim nächsten Start, solange erscheint eine Hinweisseite; ein Admin kann ihn auch in den Einstellungen vormerken)<br>⚡ Eine Transaktion pro Messrunde, laufende H2-Hintergrund-Kompaktierung<br>🛑 Geordneter Stopp (`signalreport.jar stop`, vom Windows-Dienst genutzt) schließt beide Datenbanken sauber |
| **Daten-Aufbereitung** | 🗜️ Stundenverdichtung: Anzahl, Min / Durchschnitt / Median / 95. Perzentil / Max und Jitter je Stunde, Typ und Ziel (`measurement_hourly`)<br>🧹 Aufbewahrung: unauffällige Rohmessungen, die älter als 90 Tage sind (einstellbar, 0 = nie), werden entfernt; fehlgeschlagene Messungen, das jeweilige Ausfall-Ende, ausgenommene Messungen und Wartungs-Marker bleiben immer erhalten<br>🕒 Aufwendige Schritte nur im Zeitfenster (Standard 03:00–05:00 oder im Maintenance-Fenster); der leichte Stundenschritt läuft laufend; „Jetzt ausführen"-Knopf mit Fortschritt und Status in den Einstellungen<br>🧵 Läuft auf eigenen Datenbankverbindungen mit kurzen Pausen, Messungen und Web-Oberfläche warten nie dahinter |
| **Mehrsprachigkeit** | 🌐 9 Sprachen: Deutsch, English, Français, Italiano, Español, Português, Türkçe, Polski, Українська<br>🔤 Gilt für Web-UI, PDF-Berichte und CSV-Exporte<br>🎛️ Sprachwahl im Setup-Wizard und in den Einstellungen<br>📂 Erweiterbar ohne Neukompilieren: eigene Sprachdatei in `./lang/` ablegen |
| **Konfiguration** | ⚙️ Dynamische Messziele (Ping/DNS/HTTP)<br>🌍 DNS-Benchmark: mitgelieferte Liste öffentlicher Resolver weltweit, mit jedem Update aktualisiert; mitgelieferte Server lassen sich abwählen<br>🧪 Eigene DNS-Server (z. B. Router oder Provider), wahlweise im großen Lauf oder einzeln mit „Nur eigene testen"<br>👤 Benutzer-Info (Provider/Kundennummer für Berichte) |

---

## 🚀 Schnellstart

### Voraussetzungen
- Java 21 oder höher ([Download](https://adoptium.net/))
- (Optional) Maven für Build aus Quelle

### Installation & Start
```bash
# 1. JAR herunterladen (oder mit Maven bauen: mvn clean package)
java -jar signalreport.jar

# 2. Browser öffnen
http://localhost:4567

# 3. Setup-Wizard durchlaufen (Admin-Passwort festlegen)
```

✅ **Fertig!** Die Messung beginnt automatisch – standardmäßig alle 30 Sekunden werden Ping, DNS und HTTP (und ggf. die Gateways) getestet.

---

## 📦 Installation als Dienst

Für den Dauerbetrieb (auch ohne angemeldeten Benutzer) kann SignalReport als Hintergrund-Dienst installiert werden.

### Windows
1. [`signalreport_windows.zip`](deployment/signalreport_windows.zip) herunterladen und entpacken
2. `install.bat` mit Rechtsklick → *"Als Administrator ausführen"* starten
3. Das Skript installiert den Dienst, erstellt eine Desktop-Verknüpfung und richtet die Firewall ein

### macOS / Linux
1. [`signalreport_mac-linux.zip`](deployment/signalreport_mac-linux.zip) herunterladen und entpacken
2. Terminal öffnen und ausführen: `sudo bash install.sh`
3. Der Dienst wird als systemd-Service (Linux) bzw. launchd-Service (macOS) eingerichtet

> 💡 Die [`signalreport.jar`](deployment/signalreport.jar) muss sich im selben Verzeichnis wie die Installations-Skripte befinden.

> 🔄 **Installieren *oder* aktualisieren:** Das Skript erkennt eine bestehende Installation und tauscht dann nur die JAR aus (Dienst stoppen → tauschen → starten) — deine Daten und `config.json` bleiben erhalten. Zum Aktualisieren einfach die neue `signalreport.jar` neben das Skript legen und es erneut ausführen.

### Deinstallation
- **Windows**: `uninstall.bat` Rechtsklick → als Administrator ausführen
- **macOS/Linux**: `sudo bash uninstall.sh` (im Terminal)

Die Deinstallation fragt, was **behalten** werden soll: nichts, die Konfiguration (`config.json`), die Datenbank (deine gesammelten Messdaten) oder beides.

### Datenbank-Neuaufbau (Reparatur und Kompaktierung)
Das erledigt SignalReport selbst; die eigenen Skripte `dbrebuild.bat` / `dbrebuild.sh` (bis 2.4.0) gibt es nicht mehr. Bei jedem Start prüft das Programm, bevor es die Datenbank öffnet, ob ein Neuaufbau ansteht:

- **nach einem Lesefehler** – ein Lesezugriff ist im Betrieb auf eine defekte Seite getroffen und hat den Neuaufbau vorgemerkt,
- **auf Wunsch** – ein Admin hat in der Einstellungs-Karte „Datenbank" auf „Beim nächsten Start neu aufbauen" geklickt und den Dienst danach neu gestartet,
- **alte Datei** – eine Datenbank-Datei ab 250 MB, die zuletzt von Version 2.0.1 oder älter geschrieben und nie neu aufgebaut wurde (solche Dateien konnten auf ein Vielfaches ihres Inhalts anwachsen).

Der Neuaufbau läuft vor dem normalen Start in einem eigenen Java-Prozess: Er vereinigt Primary und Shadow in eine frische, kompakte Datei (Vereinigung beider, Tag für Tag; eine in der einen Datei unlesbare Seite wird durch die andere abgedeckt), verschiebt die alten Dateien nach `data/quarantine/rebuild_<Zeit>/` und schreibt einen Bericht nach `data/signalreport_rebuild-report_<Zeit>.txt`. Solange zeigt die Web-Adresse statt der Oberfläche die Hinweisseite „Datenbank wird neu aufgebaut", und es finden keine Messungen statt; danach startet SignalReport wie gewohnt. Scheitert der Neuaufbau, startet SignalReport mit den vorhandenen Dateien, zeigt den Fehlschlag in der Einstellungs-Karte und versucht es nicht von selbst erneut. Den Dienst während eines Neuaufbaus zu stoppen ist ungefährlich: Die alten Dateien bleiben unberührt, der nächste Start versucht es wieder.

Von der Kommandozeile gibt es denselben Neuaufbau bei gestopptem Dienst, ausgeführt im Datenverzeichnis: `java -XX:TieredStopAtLevel=1 -jar signalreport.jar rebuild-db` (die Option umgeht einen JIT-Compiler-Absturz, der mit JDK 26 aufgetreten ist; der eingebaute Neuaufbau setzt sie selbst).

### Daten-Aufbereitung (Stundenwerte und Aufbewahrung)
Sobald eine Stunde vorbei ist, verdichtet SignalReport seine Rohmessungen zu Stundenwerten und nutzt sie für die Heatmap, für Berichte über mehr als 7 Tage und für den Stundenwerte-CSV-Export. Rohmessungen, die älter als die Aufbewahrungsfrist (Standard 90 Tage) und unauffällig sind (erfolgreich, auf eine erfolgreiche folgend), werden gelöscht; jede fehlgeschlagene Messung, das Ende jedes Ausfalls, ausgenommene Messungen und Wartungs-Marker bleiben für immer. Die aufwendigen Schritte (Nachholen der Historie, Löschen) laufen nur im eingestellten Zeitfenster – standardmäßig 03:00–05:00, wahlweise im Maintenance-Fenster. Eingestellt wird alles in der Einstellungs-Karte „Daten-Aufbereitung", die auch den aktuellen Stand zeigt und „Jetzt ausführen" anbietet (5 Minuten Abkühlphase). Nach einem Update von einer älteren Version verdichtet der erste Lauf die gesamte Historie; bei Monaten an Daten dauert das eine Weile und wird im nächsten Fenster einfach fortgesetzt, falls es nicht fertig wird.

---

## 📸 Screenshots

| Web-Oberfläche | PDF-Bericht (Auszug) | DNS-Benchmark |
|----------------|----------------------|---------------|
| ![Dashboard](docs/screenshots/dashboard.png) | ![PDF Report](docs/screenshots/pdf-report.png) | ![DNS Benchmark](docs/screenshots/dns-benchmark.png) |
| *Live-Charts, Statistiken, Einstellungen* | *Professioneller Bericht für Provider* | *Vergleich globaler DNS-Server* |

---

## ⚙️ Konfiguration

Nach dem ersten Start wird `config.json` erstellt. Wichtige Einstellungen:

```json
{
  "language": "de",
  "measurement": {
    "intervalSeconds": 30,
    "targets": {
      "ping": "8.8.8.8",
      "dns": "google.com",
      "http": "https://example.com"
    }
  },
  "maintenanceWindow": {
    "enabled": true,
    "startHour": 4,
    "startMinute": 0,
    "endHour": 4,
    "endMinute": 10
  },
  "userInfo": {
    "provider": "Oranga",
    "customerId": "08154711",
    "userName": "Matthias F."
  }
}
```

💡 **Tipp**: Änderungen über die Web-Oberfläche (Tab *⚙️ Einstellungen*) werden sofort übernommen und persistiert!

### 🛰️ Störungs-Lokalisierung & virtuelle Gateways

Für die **Störungs-Lokalisierung** (eigener Router vs. Provider) ermittelt SignalReport beim Start per Traceroute den nächsten Router und das Gateway ins Internet. Läuft SignalReport in einer **VM oder einem Container**, kann der erkannte „Router" allerdings ein virtuelles NAT-Gerät sein statt der echten Hardware:

- **Docker-Standard-Bridge** (`172.17.0.0/16`) wird automatisch übersprungen, sofern der echte Router als nächster Hop dahinter sichtbar ist.
- **VirtualBox-/QEMU-NAT** (`10.0.2.0/24`) sowie Docker-Bridges innerhalb eines Containers werden als virtuell erkannt → ein **Warnhinweis** erscheint im Tab *⚙️ Einstellungen* unter *Gateways*.
- **VMware-NAT** (`192.168.x.2`) und ähnliche NATs in echten Heimnetz-Bereichen lassen sich per IP nicht von einem echten Router unterscheiden und werden bewusst **nicht** automatisch markiert (sonst Fehlalarme).

**Lösung** in solchen Fällen: im Tab *⚙️ Einstellungen* unter *Gateways* die echte Router-IP **manuell** setzen, oder für das Internet-Gateway *„nicht kontinuierlich pingen"* aktivieren. Manuell gesetzte IPs lassen sich optional auch über einen IP-Wechsel hinweg beibehalten.

---

## 🌐 Mehrsprachigkeit

SignalReport ist vollständig mehrsprachig – Web-Oberfläche, PDF-Berichte und CSV-Exporte. Mitgeliefert werden **9 Sprachen**:

🇩🇪 Deutsch · 🇬🇧 English · 🇫🇷 Français · 🇮🇹 Italiano · 🇪🇸 Español · 🇵🇹 Português · 🇹🇷 Türkçe · 🇵🇱 Polski · 🇺🇦 Українська

- **Umstellen**: im Setup-Wizard (vor der Passwortvergabe) oder jederzeit im Tab *⚙️ Einstellungen* (bei aktivierter Authentifizierung nur als Admin, weil die Sprache für alle gilt)
- **Standard**: Neuinstallationen übernehmen die Systemsprache (sonst Englisch); bestehende Installationen bleiben auf Deutsch
- **Eigene Sprache hinzufügen** (ohne Neukompilieren): eine `<code>.json`-Datei (z.B. `nl.json`) nach dem Vorbild von [`de.json`](src/main/resources/lang/de.json) in einen Ordner `lang/` neben der `signalreport.jar` legen – sie erscheint automatisch im Sprach-Dropdown
- **Unicode im PDF**: Die DejaVu-Schrift ist eingebettet, daher werden auch Türkisch, Polnisch und kyrillische Schrift (Ukrainisch) korrekt dargestellt

---

## 📊 PDF-Bericht – Perfekt für Provider-Beschwerden

Der 12-Monats-Bericht enthält:
- ✅ Deine Kundendaten (Name, Provider, Kundennummer)
- ✅ Host-Informationen (Hostname, Hash, IPs)
- ✅ 3 Charts mit roten Linien bei Ziel-Änderungen
- ✅ Chronologische Liste der gemessenen Ziele
- ✅ Top 10 schlechteste Messungen (mit Zeitstempel)
- ✅ Top 10 längste Verbindungsausfälle
- ✅ Gesamtanzahl der Ausfälle

> 📌 **So nutzt du den Bericht**:  
> 1. PDF mit "📄 PDF-Bericht (12 Monate)" generieren  
> 2. Als `signalreport-providername-beschwerde-2026-03-25.pdf` speichern  
> 3. An Support-Mail anhängen mit Text:  
> *"Anbei der technische Nachweis für wiederholte Verbindungsprobleme im Zeitraum XX bis YY. Bitte prüfen Sie die Leitung zu meinem Anschluss."*

---

## 🏗️ Projektstruktur

Eine kompakte Übersicht der Verzeichnisse und Klassen findest du in [`docs/ProjectStructure_de.md`](docs/ProjectStructure_de.md), die Architektur in [`docs/Architecture_de.md`](docs/Architecture_de.md).

```
signalreport/
├── src/main/java/at/mafue/signalreport/
│   ├── SignalReportApp.java              # Hauptklasse (Entry Point, Messschleife, geordneter Stopp)
│   ├── StopCommand.java                  # "signalreport.jar stop": bittet die laufende Instanz um sauberes Herunterfahren
│   ├── RebuildCommand.java               # "signalreport.jar rebuild-db": baut die Datenbank aus Primary + Shadow neu auf
│   ├── StartupRebuild.java               # Prüfung vor dem Öffnen der Datenbank: Neuaufbau fällig? Führt ihn mit Hinweisseite aus
│   ├── RebuildProcess.java               # Führt den Neuaufbau als eigenen Java-Prozess aus
│   ├── ServiceReachabilityScheduler.java # Langsamer Dienst-Erreichbarkeits-Lauf + Leitungs-Gate
│   ├── DataPrepScheduler.java            # Daten-Aufbereitung im Hintergrund: Stundenverdichtung, Rückstand + Aufbewahrung im Zeitfenster
│   ├── config/                           # Schlankes Config + eine Datei je Bereich (Measurement, Gateway, ServiceReachability, DataPrep, DnsBenchmark, …), BuiltinCatalog
│   ├── measurement/                      # Measurer-Interface + Ping/Dns/Http, Measurement, DnsBenchmark
│   ├── network/                          # GatewayDiscovery (Traceroute), ServiceReachabilityProbe, NetworkInfo, HostIdentifier
│   ├── storage/                          # H2MeasurementRepository (Twin-DB, Shadow-Fallback), RollupService (Stundenwerte + Aufbewahrung), DatabaseRebuilder + DTOs, DatabaseInspector
│   ├── report/                           # ReliabilityReport, ConnectivityAssessment, ServiceReachabilityAssessment/Report, PdfReportGenerator
│   ├── web/                              # WebServer (Javalin-Orchestrator), AccessControl (Anmeldepflicht + Admin-Rechte), SessionManager, MaintenanceServer
│   │   ├── view/                         #   HtmlPageRenderer, SetupPageRenderer, LoginPageRenderer, MaintenancePageRenderer
│   │   └── api/                          #   13 Routen-Registrare (Measurement, Reliability, ServiceReachability, Settings, DataPrep, Database, System, …)
│   ├── i18n/                             # I18n (9 Sprachen, erweiterbar)
│   └── notification/                     # PushNotificationService
├── src/test/java/at/mafue/signalreport/  # 40 Testklassen, 278 Tests (spiegeln die Pakete oben)
├── src/main/resources/web/               # Statische Assets: app.css, app.js, Logos, Favicons
├── src/main/resources/lang/              # Sprachdateien (de, en, fr, it, es, pt, tr, pl, uk)
├── src/main/resources/catalog/           # Mitgelieferte Listen: DNS-Server und Dienste (mit jedem Update aktualisiert)
├── src/main/resources/fonts/             # DejaVu-Schriften für PDF (Unicode/Kyrillisch)
├── docs/
│   ├── diagrams/                         # PlantUML-Diagramme (.puml + .png)
│   ├── latex/                            # Vollständige LaTeX-Dokumentation
│   └── screenshots/                      # UI-Screenshots
├── deployment/                           # Installations-/Update- und Deinstallations-Skripte (Win/Linux/macOS)
├── config.json                           # Auto-generierte Konfiguration
├── data/                                 # H2-Twin-Datenbank: Primary + Shadow (gitignored)
│   └── quarantine/                       # Defekte DB-Dateien zur Nachanalyse
├── pom.xml                               # Maven-Build-Konfiguration
└── README.md                             # Englische Nutzungsanleitung (diese: README_de.md)
```

---

## 📚 Dokumentation

- **Vollständige LaTeX-Dokumentation als PDF**: [`signalreport-dokumentation.pdf`](docs/latex/signalreport-dokumentation.pdf)
  Enthält UML-Diagramme, Architekturbeschreibung, Implementierungsdetails und Testbericht.
- **Architektur-Kurzübersicht**: [`docs/Architecture_de.md`](docs/Architecture_de.md)
- **Projektstruktur**: [`docs/ProjectStructure_de.md`](docs/ProjectStructure_de.md)
- **UML-Diagramme**: Alle 7 Diagramme als PNG und PlantUML in `docs/diagrams/`:
  - [`class-diagram.png`](docs/diagrams/class-diagram.png) – Klassenstruktur
  - [`component-diagram.png`](docs/diagrams/component-diagram.png) – Komponentenübersicht
  - [`sequence-measurement.png`](docs/diagrams/sequence-measurement.png) – Messungsablauf
  - [`sequence-pdf.png`](docs/diagrams/sequence-pdf.png) – PDF-Export-Prozess
  - [`usecase-diagram.png`](docs/diagrams/usecase-diagram.png) – Use-Cases
  - [`deployment-diagram.png`](docs/diagrams/deployment-diagram.png) – Deployment-Szenarien
  - [`state-diagram-auth.png`](docs/diagrams/state-diagram-auth.png) – Authentifizierungs-Zustände

---

## 🔒 Sicherheitshinweise

- **Challenge-Response Auth**: Passwörter werden nie im Klartext übertragen – SHA-256 mit Einmal-Nonces
- **Session-Management**: 24h Session-Timeout, sichere Cookie-basierte Authentifizierung
- **Authentifizierung**: Für öffentliche IPs (z.B. NAS mit Port-Weiterleitung) **unbedingt aktivieren** (Tab *🔐 Sicherheit*)
- **Rollen**: Bei aktivierter Authentifizierung darf `user` alles ansehen, PDF-Berichte und CSV-Exporte laden, den DNS-Benchmark und „Jetzt prüfen" starten und den Dark Mode umschalten. Einstellungen ändern (Messziele, Intervall, Maintenance-Fenster, Gateways, Kundendaten, Daten-Aufbereitung, Dienst-Erreichbarkeit, eigene DNS-Server, Push, Sprache), Ausfälle aus der Wertung nehmen und die Daten-Aufbereitung starten darf nur `admin`; anderen Sessions antwortet der Server mit HTTP 403, und die Oberfläche zeigt diese Einstellungen nur lesbar. Authentifizierung ein-/ausschalten und das Admin-Passwort ändern verlangen immer das Admin-Passwort selbst.
- **Setup-Passwort**: Admin-Passwort wird beim ersten Start festgelegt – niemals Standardwerte belassen! Das Setup lässt sich nur einmal abschließen; danach leitet `/setup` zur Hauptseite um und `POST /api/setup/complete` wird abgelehnt (403). Ein vergessenes Admin-Passwort lässt sich nur in der `config.json` zurücksetzen.
- **Datenbank**: Alle Daten lokal gespeichert in einer crash-resistenten Twin-Datenbank (Primary + Shadow). Keine Cloud-Abhängigkeit, keine externen APIs (außer ipify.org für externe IP)

---

## 🤝 Mitwirken

SignalReport ist Open Source! Du kannst:
- 🐛 Fehler melden (Issues)
- 💡 Neue Features vorschlagen
- 📝 Dokumentation verbessern
- 🌍 Übersetzungen beisteuern (eine neue `lang/<code>.json` nach Vorbild von [`de.json`](src/main/resources/lang/de.json))

---

## 📜 Lizenz

MIT License – siehe [LICENSE](LICENSE) Datei.  
*Frei nutzbar für private und kommerzielle Zwecke – mit Quellenangabe.*

---

## 🙏 Danksagung

Dieses Projekt nutzt großartige Open-Source-Bibliotheken und Dienste:

**Backend-Bibliotheken (Maven/Java):**
- [Javalin](https://javalin.io/) – Leichtgewichtiges Web-Framework
- [H2 Database](https://www.h2database.com/) – Embedded SQL-Datenbank
- [Jackson](https://github.com/FasterXML/jackson) – JSON-Serialisierung (Config, API)
- [OpenPDF](https://github.com/LibrePDF/OpenPDF) – PDF-Erstellung
- [JFreeChart](https://www.jfree.org/jfreechart/) – Chart-Generierung für PDF-Reports
- [dnsjava](https://dnsjava.org/) – DNS-Queries für Benchmark
- [SLF4J](https://www.slf4j.org/) + [Logback](https://logback.qos.ch/) – Logging
- [JUnit 5](https://junit.org/junit5/) – Test-Framework

**Frontend (Browser):**
- [Chart.js](https://www.chartjs.org/) – Live-Charts im Web-Interface (via CDN)
- [Web Crypto API](https://developer.mozilla.org/en-US/docs/Web/API/Web_Crypto_API) – Client-seitiges SHA-256 Hashing für Challenge-Response Auth

**Schriften:**
- [DejaVu Fonts](https://dejavu-fonts.github.io/) – Eingebettete Unicode-Schrift für PDF-Berichte (Latein, Latein-Erweitert, Kyrillisch)

**Externe Dienste:**
- [ipify.org](https://www.ipify.org/) – Ermittlung der externen IP-Adresse

**Build & Deployment:**
- [Apache Maven](https://maven.apache.org/) – Build-System
- [Apache Commons Daemon](https://commons.apache.org/proper/commons-daemon/) – Service-Installation (procrun/jsvc)

**Dokumentation & Entwicklung:**
- [PlantUML](https://plantuml.com/) – UML-Diagramme
- [LaTeX](https://www.latex-project.org/) – Projektdokumentation
- [EmojiTerra](https://emojiterra.com/) – Emoji-Übersicht
- [StackOverflow](https://stackoverflow.com/) – Fragen/Antworten-Plattform für Softwareentwickler
- [Hitchhiker’s Guide to PlantUML](https://crashedmind.github.io/PlantUMLHitchhikersGuide/) – Nomen est omen

Außerdem gilt mein Dank:

- [Christian Schäfer](https://github.com/chris-cgsit/) – Java-Lehrgang und Projekt-Coaching
- [Serap Kadam](https://github.com/serap) – Unterstützung, Freundschaft, alles rund um Java
- [Angelika Winder] – Unterstützung in allen Lebenslagen (außer bei Java)


---

## 📮 Kontakt & Support

Bei Fragen zur Abschlussarbeit oder technischen Details gerne ein Issue auf GitHub eröffnen.


---

> 🌐 **SignalReport**  
> *Entwickelt mit ❤️ für alle, die wissen wollen, wie stabil ihre Internet-Verbindung ist.*
