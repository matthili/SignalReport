# SignalReport – Project Structure

> 🌐 **English** | [Deutsch](ProjectStructure_de.md)

```
SignalReport/
├── src/
│   ├── main/java/at/mafue/signalreport/  # Layered packages (see below)
│   │   ├── SignalReportApp.java          # Main class (entry point + continuous measurement loop + orderly stop)
│   │   ├── StopCommand.java              # "signalreport.jar stop": asks the running instance to shut down cleanly (loopback endpoint)
│   │   ├── RebuildCommand.java           # "signalreport.jar rebuild-db [--no-swap]": database rebuild from the command line
│   │   ├── StartupRebuild.java           # Check before the database is opened (rebuild scheduled / file from up to 2.0.1); runs the rebuild, notice page, safe abort on stop
│   │   ├── RebuildProcess.java           # Runs the rebuild as a Java process of its own (java -XX:TieredStopAtLevel=1 … rebuild-db)
│   │   ├── ServiceReachabilityScheduler.java  # Slow service-reachability loop + line-gate + manual trigger
│   │   ├── DataPrepScheduler.java        # Data preparation (daemon, 1-min tick): hourly condensation, backlog + retention inside the window, "run now" with cooldown
│   │   ├── config/                       # Configuration (Config + one file per aspect)
│   │   │   ├── Config.java               # Singleton facade (load/save, password hashing, defaults)
│   │   │   ├── MeasurementConfig.java    # Measurement settings (interval, …)
│   │   │   ├── Targets.java              # Ping/DNS/HTTP targets
│   │   │   ├── GatewayConfig.java        # Gateway chain (near/far, manual IP, options)
│   │   │   ├── DatabaseConfig.java       # Twin-database settings
│   │   │   ├── WebserverConfig.java      # Web server settings (port, …)
│   │   │   ├── DnsServer.java            # DNS server entry for a benchmark run (built-in or own)
│   │   │   ├── BuiltinCatalog.java       # Built-in lists from /catalog/*.json (DNS servers, services), never written to config.json
│   │   │   ├── DnsBenchmarkConfig.java   # User part of the DNS benchmark: own servers, unchecked built-ins, address check without DNS
│   │   │   ├── CustomDnsServer.java      # One own DNS server (name, IP address, note, "in benchmark" switch)
│   │   │   ├── MaintenanceWindow.java    # Scheduled maintenance window
│   │   │   ├── UserInfo.java             # User/account data
│   │   │   ├── AuthConfig.java           # Authentication settings
│   │   │   ├── PushConfig.java           # Push notification settings
│   │   │   ├── SetupConfig.java          # Setup-wizard state
│   │   │   ├── ThemeConfig.java          # Theme (dark mode)
│   │   │   ├── ServiceReachabilityConfig.java  # Service-reachability settings (enabled, interval, switches that differ from the built-in list)
│   │   │   ├── ServiceTarget.java        # One monitored service (domain, kind, enabled)
│   │   │   └── DataPrepConfig.java       # Data-preparation settings (time window, maintenance-window option, retention days)
│   │   ├── measurement/                  # Measurement engine (strategy pattern)
│   │   │   ├── Measurer.java             # Interface (strategy pattern)
│   │   │   ├── Measurement.java          # Domain model (one cycle / single value)
│   │   │   ├── PingMeasurer.java         # ICMP ping (system ping on Linux/macOS)
│   │   │   ├── DnsMeasurer.java          # DNS resolution measurement
│   │   │   ├── HttpMeasurer.java         # HTTP GET measurement
│   │   │   └── DnsBenchmark.java         # DNS server comparison (virtual threads)
│   │   ├── network/                      # Network topology and identity
│   │   │   ├── GatewayDiscovery.java     # Traceroute-based gateway chain (near/far)
│   │   │   ├── NetworkInfo.java          # IP address discovery (120s cache)
│   │   │   ├── HostIdentifier.java       # Host hash (stable ID)
│   │   │   ├── ServiceReachabilityProbe.java   # Layered probe (DNS/TCP/TLS-SNI/HTTP), parallel via virtual threads
│   │   │   └── ServiceReachabilityResult.java  # Probe result DTO (verdict, method, IP, status, latency)
│   │   ├── storage/                      # Persistence + read DTOs
│   │   │   ├── H2MeasurementRepository.java  # Twin-database access (primary + shadow, read fallback to the shadow on corruption)
│   │   │   ├── DatabaseRebuilder.java    # Rebuild: unites primary + shadow into a fresh compact file, quarantines the old ones; markers, resuming an interrupted swap
│   │   │   ├── DatabaseInspector.java    # Recognises files last written by versions up to 2.0.1 (stored WRITE_DELAY = 0), only from 250 MB
│   │   │   ├── RebuildReport.java        # Rebuild result (sources, unreadable ranges, sizes), written as text report
│   │   │   ├── RollupService.java        # Hourly condensation (measurement_hourly, watermark) + retention rule (keeps failures, outage ends, markers)
│   │   │   ├── HourlyRollup.java         # One hourly value (count, ok/excluded, min/avg/median/P95/max, max time, jitter)
│   │   │   ├── RawRow.java               # Slim raw-row record for the condensation
│   │   │   ├── Statistics.java           # Aggregated statistics DTO
│   │   │   ├── IpChange.java             # Single IP change record
│   │   │   ├── IpChangeStats.java        # IP change statistics DTO
│   │   │   ├── HourlyAverage.java        # Hourly average DTO (heatmap)
│   │   │   ├── HostInfo.java             # Host metadata DTO
│   │   │   └── ServiceCheck.java         # One service-reachability check (service_checks row)
│   │   ├── report/                       # Reporting
│   │   │   ├── ReliabilityReport.java    # Gap-aware metrics (uptime, coverage, MTBF, MTTR, outages)
│   │   │   ├── ConnectivityAssessment.java  # "Who is to blame" verdict (router/gateway/internet)
│   │   │   ├── ServiceReachabilityAssessment.java  # Reachability verdict (reachable/blocked/down)
│   │   │   ├── ServiceReachabilityReport.java  # Episode aggregation (state-change timeline)
│   │   │   └── PdfReportGenerator.java   # PDF export (OpenPDF + JFreeChart)
│   │   ├── web/                          # HTTP layer (Javalin)
│   │   │   ├── WebServer.java            # Orchestrator (Javalin setup, setup gating, route registration)
│   │   │   ├── AccessControl.java        # Login requirement + admin-only endpoints (403 for user sessions)
│   │   │   ├── SessionManager.java       # Challenge-response auth (SHA-256)
│   │   │   ├── MaintenanceServer.java    # Temporary web server during a rebuild at start: every request 503 (notice page / JSON), loopback stop
│   │   │   ├── ErrorResponse.java        # JSON error payload
│   │   │   ├── view/                     # HTML renderers
│   │   │   │   ├── HtmlPageRenderer.java     # HTML rendering of the main page
│   │   │   │   ├── SetupPageRenderer.java    # HTML rendering of the setup wizard
│   │   │   │   ├── LoginPageRenderer.java    # HTML rendering of the login page
│   │   │   │   └── MaintenancePageRenderer.java  # Notice page "The database is being rebuilt" (self-contained, reloads itself)
│   │   │   └── api/                      # Route registrars (static register(app, …deps))
│   │   │       ├── PageRoutes.java       # Page routes (/ with the session's role, login, setup until completed)
│   │   │       ├── MeasurementRoutes.java    # Live measurement + statistics endpoints
│   │   │       ├── ReliabilityRoutes.java    # Connectivity + reliability + outage exclusion
│   │   │       ├── ExportRoutes.java     # PDF/CSV export endpoints (CSV streamed; all data as ZIP; hourly-values CSV)
│   │   │       ├── HostRoutes.java       # Host info + IP-tracking endpoints
│   │   │       ├── DnsRoutes.java        # DNS benchmark endpoints
│   │   │       ├── SettingsRoutes.java   # Config/theme/push settings endpoints
│   │   │       ├── SetupRoutes.java      # Setup-wizard endpoints (completion only once, then 403)
│   │   │       ├── AuthRoutes.java       # Authentication endpoints (nonce/login/logout)
│   │   │       ├── ServiceReachabilityRoutes.java  # Service status/history/settings + check-now (cooldown)
│   │   │       ├── DataPrepRoutes.java   # Data-preparation status + "run now" (cooldown)
│   │   │       ├── DatabaseRoutes.java   # Database status (sizes, last rebuild, failure) + schedule/cancel a rebuild for the next start (admin)
│   │   │       └── SystemRoutes.java     # Loopback-only system endpoint (orderly stop)
│   │   ├── i18n/
│   │   │   └── I18n.java                 # Internationalisation (9 languages, extensible)
│   │   └── notification/
│   │       └── PushNotificationService.java  # Browser notifications
│   ├── test/java/at/mafue/signalreport/  # JUnit 5 suite, packages mirror src (40 classes, 278 tests + 4 opt-in smoke)
│   │   ├── (root)         # ServiceReachabilitySchedulerTest (5, line-gate logic), StopCommandTest (3, stop command against a real Javalin), RebuildCommandTest (1), DataPrepSchedulerTest (5, once-per-day decision, full run + progress, manual run cooldown, non-blocking while a run is active), StartupRebuildTest (10, reasons, result per exit code, abort only before the swap, notice page + stop, in-process fallback), RebuildProcessTest (3, command line, choice of the java executable)
│   │   ├── config/        # ConfigTest (18), MaintenanceWindowTest (7), ServiceReachabilityConfigTest (11, catalog defaults, switches as deviations, migration), DataPrepConfigTest (10, window incl. midnight, maintenance option, retention clamp, JSON), BuiltinCatalogTest (4, built-in lists valid and unique), DnsBenchmarkConfigTest (8, address check without DNS, run composition, validation, migration)
│   │   ├── measurement/   # MeasurementTest (5), MeasurerInterfaceTest (6), HttpMeasurerTest (3, any response counts as reachable, refused connection fails, failure reasons)
│   │   ├── network/       # GatewayDiscoveryTest (15), HostIdentifierTest (4), ServiceReachabilityProbeSmokeTest (network, opt-in)
│   │   ├── storage/       # H2MeasurementRepositoryTest (13, incl. side channel), StatisticsTest (8), ServiceCheckRepositoryTest (3), DatabaseRebuilderTest (9, union/fallback/swap/marker/hourly values, failure and swap markers, resuming an interrupted swap), DatabaseInspectorTest (6, files up to 2.0.1 recognised, mark gone after a rebuild, small/unreadable files), RollupServiceTest (12, hourly statistics, watermark, progress, repeatability, retention rules)
│   │   ├── report/        # ReliabilityReportTest (13), ConnectivityAssessmentTest (8), ServiceReachabilityAssessmentTest (15), ServiceReachabilityReportTest (4), PdfReportSmokeTest (opt-in, 24 h + 12 months from hourly values)
│   │   ├── web/           # SessionManagerTest (19), AccessControlTest (10, roles against a real Javalin: user 403 / admin 200 / no auth all allowed, real login, trailing slash and method override, every writing route classified), api/ServiceReachabilityRoutesTest (2), api/SystemRoutesTest (2), api/ExportRoutesTest (7, streamed CSV, ZIP, hourly CSV against a real Javalin), api/DnsRoutesTest (5, catalog, own servers, validation, own-only run without network), api/SetupRoutesTest (5, setup only once), api/DatabaseRoutesTest (3, status, schedule/cancel, invalid body), MaintenanceServerTest (4, 503 notice page, JSON for API paths, loopback stop), view/MaintenancePageRendererTest (2)
│   │   └── i18n/          # I18nTest (10)
│   └── main/resources/
│       ├── web/                          # Static files: app.css, app.js, logos, favicons, service worker
│       ├── lang/                         # Language files (de, en, fr, it, es, pt, tr, pl, uk)
│       ├── catalog/                      # Built-in lists: dns-servers.json, services.json (updated with every release)
│       └── fonts/                        # DejaVu fonts for the PDF (Unicode/Cyrillic)
├── docs/
│   ├── diagrams/                         # PlantUML diagrams (.puml + .png)
│   ├── latex/                            # LaTeX documentation
│   │   ├── signalreport-dokumentation.tex
│   │   └── kapitel/                      # Individual chapters
│   ├── Architecture.md / Architecture_de.md       # Architecture overview (EN/DE)
│   └── ProjectStructure.md / ProjectStructure_de.md  # Project structure (EN/DE, this file)
├── deployment/
│   ├── windows/
│   │   ├── install.bat                   # Install or update the Windows service
│   │   └── uninstall.bat                 # Remove the Windows service (optionally keep config/database)
│   ├── macos-linux/
│   │   ├── install.sh                    # Install or update the Linux/macOS service
│   │   └── uninstall.sh                  # Remove the Linux/macOS service (optionally keep config/database)
│   └── docker/                           # Docker deployment
├── data/                                 # H2 twin database (gitignored)
│   ├── signalreport.mv.db                # Primary database
│   ├── signalreport-shadow.mv.db         # Shadow database (mirror of all writes)
│   ├── signalreport.REBUILD_REQUIRED     # Marker (after a corruption read error or scheduled by the admin): rebuild at next start
│   ├── signalreport.REBUILD_FAILED       # Only after a failed rebuild: reason; no further attempt until scheduled again
│   ├── signalreport_rebuild-report_<time>.txt  # Report of each rebuild
│   └── quarantine/                       # Old/corrupt DB files kept for analysis (rebuild_<time>/ after a rebuild)
├── logs/                                 # Application logs
├── config.json                           # Configuration (auto-generated)
├── pom.xml                               # Maven build configuration
├── README.md / README_de.md             # Usage guide (EN/DE)
└── LICENSE                               # MIT license
```

See also the [architecture overview](Architecture.md).
