package at.mafue.signalreport;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Paths;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

/**
 * Fuehrt den Datenbank-Neuaufbau als eigenen Java-Prozess aus:
 * {@code java -XX:TieredStopAtLevel=1 -cp <Klassenpfad> at.mafue.signalreport.SignalReportApp rebuild-db}
 * im Arbeitsverzeichnis des laufenden Programms (dort liegt config.json).
 * <p>
 * Warum ein eigener Prozess: Auf dem Referenzsystem stuerzte der JIT-Compiler von JDK 26 beim
 * Neuaufbau ab; {@code -XX:TieredStopAtLevel=1} (nur der C1-Compiler) umgeht das, laesst sich
 * aber nur beim Start einer JVM setzen. Ausserdem bleibt der Dienst selbst am Leben, falls der
 * Neuaufbau-Prozess abstuerzt: Er startet dann mit den alten Dateien. Bis 2.4.0 erledigten das
 * die Skripte dbrebuild.bat/dbrebuild.sh von aussen.
 */
public final class RebuildProcess implements StartupRebuild.Runner
{
    /** Nur der C1-Compiler: umgeht den JIT-Absturz, die geringere Spitzenleistung ist hier egal. */
    static final String JIT_OPTION = "-XX:TieredStopAtLevel=1";

    @Override
    public StartupRebuild.Run start(Consumer<String> lines) throws IOException
    {
        List<String> command = command(javaExecutable(), System.getProperty("java.class.path", ""));
        ProcessBuilder builder = new ProcessBuilder(command);
        builder.redirectErrorStream(true);
        Process process = builder.start();

        Thread reader = new Thread(() ->
        {
        try (BufferedReader in = new BufferedReader(new InputStreamReader(process.getInputStream(), StandardCharsets.UTF_8)))
            {
            String line;
            while ((line = in.readLine()) != null)
                {
                lines.accept(line);
                }
            } catch (IOException e)
            {
            // Der Strom endet, wenn der Prozess endet oder abgebrochen wird.
            }
        }, "signalreport-rebuild-output");
        reader.setDaemon(true);
        reader.start();

        return new StartupRebuild.Run()
        {
            @Override
            public int waitFor() throws InterruptedException
            {
                int exit = process.waitFor();
                reader.join(5000);
                return exit;
            }

            @Override
            public boolean abortable()
            {
                return true;
            }

            @Override
            public void abort()
            {
                process.destroy();
                try
                    {
                    if (!process.waitFor(10, TimeUnit.SECONDS))
                        {
                        process.destroyForcibly();
                        }
                    } catch (InterruptedException e)
                    {
                    Thread.currentThread().interrupt();
                    process.destroyForcibly();
                    }
            }
        };
    }

    /** Kommandozeile des Neuaufbau-Prozesses. */
    static List<String> command(String javaExecutable, String classPath)
    {
        return List.of(javaExecutable, JIT_OPTION,
                "-Dfile.encoding=UTF-8", "-Dstdout.encoding=UTF-8", "-Dstderr.encoding=UTF-8",
                "-cp", classPath, SignalReportApp.class.getName(), "rebuild-db");
    }

    /**
     * Die java-Programmdatei des laufenden Prozesses, damit der Neuaufbau mit demselben JDK laeuft.
     * Ist sie nicht ermittelbar oder kein java (z. B. bei einem in ein anderes Programm
     * eingebetteten JVM), gilt {@code java.home}.
     */
    static String javaExecutable()
    {
        String fromProcess = ProcessHandle.current().info().command().orElse("");
        if (looksLikeJava(fromProcess))
            {
            return fromProcess;
            }
        boolean windows = System.getProperty("os.name", "").toLowerCase(Locale.ROOT).contains("win");
        return Paths.get(System.getProperty("java.home"), "bin", windows ? "java.exe" : "java").toString();
    }

    static boolean looksLikeJava(String command)
    {
        if (command == null || command.isBlank())
            {
            return false;
            }
        String name = Paths.get(command).getFileName().toString().toLowerCase(Locale.ROOT);
        return name.equals("java") || name.equals("java.exe") || name.equals("javaw.exe");
    }
}
