package at.mafue.signalreport;

import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Kommandozeile des Neuaufbau-Prozesses und Wahl der java-Programmdatei. Der Prozess selbst wird
 * hier nicht gestartet (unter Maven steht der Klassenpfad des Programms nicht in
 * {@code java.class.path}); das prueft der End-to-End-Lauf mit der gebauten JAR.
 */
class RebuildProcessTest
{
    @Test
    void testCommandLine()
    {
        List<String> command = RebuildProcess.command("C:\\jdk\\bin\\java.exe", "signalreport.jar");

        assertEquals("C:\\jdk\\bin\\java.exe", command.get(0));
        assertTrue(command.contains("-XX:TieredStopAtLevel=1"), "der JIT-Schalter muss gesetzt sein: " + command);
        assertTrue(command.indexOf("-XX:TieredStopAtLevel=1") < command.indexOf("-cp"), "JVM-Optionen vor dem Klassenpfad");
        assertEquals("signalreport.jar", command.get(command.indexOf("-cp") + 1));
        assertEquals("at.mafue.signalreport.SignalReportApp", command.get(command.size() - 2));
        assertEquals("rebuild-db", command.get(command.size() - 1));
    }

    @Test
    void testJavaExecutableDetection()
    {
        assertTrue(RebuildProcess.looksLikeJava("C:\\Program Files\\Java\\jdk-26.0.1\\bin\\java.exe"));
        assertTrue(RebuildProcess.looksLikeJava("/usr/lib/jvm/java-21/bin/java"));
        assertTrue(RebuildProcess.looksLikeJava("C:\\jdk\\bin\\javaw.exe"));
        assertFalse(RebuildProcess.looksLikeJava("C:\\Program Files\\SignalReport\\prunsrv.exe"),
                "ein eingebettetes JVM darf nicht als java gestartet werden");
        assertFalse(RebuildProcess.looksLikeJava(""));
        assertFalse(RebuildProcess.looksLikeJava(null));
    }

    @Test
    void testJavaExecutableOfRunningProcessExists()
    {
        String java = RebuildProcess.javaExecutable();
        assertTrue(RebuildProcess.looksLikeJava(java), java);
        assertTrue(Files.isRegularFile(Path.of(java)), "java-Programmdatei nicht gefunden: " + java);
    }
}
