package net.es.nsi.dds.server;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.CountDownLatch;

import net.es.nsi.dds.config.Properties;
import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

/**
 * Tests for the command line handling and the main loop flag of {@link Main}.
 */
public class MainTest {
    private static final String BASE = "-" + Main.DDS_ARGNAME_BASEDIR;
    private static final String PID_FILE = "-" + Main.DDS_ARGNAME_PIDFILE;
    private static final List<String> PROPERTIES = List.of(
            Properties.SYSTEM_PROPERTY_BASEDIR,
            Properties.SYSTEM_PROPERTY_CONFIGDIR,
            Properties.SYSTEM_PROPERTY_CONFIGFILE,
            Properties.SYSTEM_PROPERTY_PIDFILE);

    @Rule
    public TemporaryFolder folder = new TemporaryFolder();

    private final ByteArrayOutputStream err = new ByteArrayOutputStream();
    private java.util.Properties savedProperties;
    private PrintStream savedErr;

    /**
     * Processing the options sets system properties, and other tests in the same JVM set them too.
     * Clear them so each test starts from the defaults, and restore everything afterwards.
     */
    @Before
    public void setUp() {
        savedProperties = (java.util.Properties) System.getProperties().clone();
        PROPERTIES.forEach(System::clearProperty);
        savedErr = System.err;
        System.setErr(new PrintStream(err, true, StandardCharsets.UTF_8));
    }

    @After
    public void tearDown() {
        System.setErr(savedErr);
        System.setProperties(savedProperties);
        Main.setKeepRunning(true);
    }

    private Path newBaseDir() throws IOException {
        return folder.newFolder("base").toPath().toRealPath();
    }

    /** A base directory holding config/dds.xml, the least processOptions accepts. */
    private Path baseWithConfig() throws IOException {
        Path base = newBaseDir();
        Files.createFile(Files.createDirectory(base.resolve("config")).resolve("dds.xml"));
        return base;
    }

    private void assertStartupFails(Path base, String expectedError) {
        assertThrows(IOException.class, () -> Main.processOptions(new String[] {BASE, base.toString()}));

        String output = err.toString(StandardCharsets.UTF_8);
        assertTrue(output, output.contains(expectedError));
    }

    @Test
    public void pidFileContainsProcessId() throws Exception {
        Path base = baseWithConfig();
        Path pidFile = base.resolve("dds.pid");

        Main.processOptions(new String[] {BASE, base.toString(), PID_FILE, pidFile.toString()});

        assertEquals(String.valueOf(ProcessHandle.current().pid()), Files.readString(pidFile));
    }

    @Test
    public void unwritablePidFileFailsStartup() throws Exception {
        Path base = baseWithConfig();
        Path pidFile = base.resolve("missing").resolve("dds.pid");

        assertThrows(IOException.class, () ->
                Main.processOptions(new String[] {BASE, base.toString(), PID_FILE, pidFile.toString()}));
    }

    @Test
    public void missingConfigDirectoryErrorNamesTheDirectory() throws Exception {
        Path base = newBaseDir();

        assertStartupFails(base, "Configuration directory not found " + base.resolve("config"));
    }

    @Test
    public void missingConfigFileErrorNamesTheFile() throws Exception {
        Path base = newBaseDir();
        Path configDir = Files.createDirectory(base.resolve("config"));

        assertStartupFails(base, "DDS configuration file not found " + configDir.resolve("dds.xml"));
    }

    /**
     * Without volatile the JIT may hoist the read out of the loop, so the reader never sees the write. The
     * test cannot fail spuriously, and it fails with the plain field once the loop has been compiled.
     */
    @Test(timeout = 20000)
    public void keepRunningWriteIsVisibleToOtherThreads() throws Exception {
        CountDownLatch started = new CountDownLatch(1);
        Thread reader = new Thread(() -> {
            started.countDown();
            while (Main.isKeepRunning()) {
                // Spin until the flag is cleared.
            }
        });
        reader.setDaemon(true);
        reader.start();
        started.await();
        Thread.sleep(200);

        Main.setKeepRunning(false);
        reader.join(5000);

        assertFalse("reader did not see keepRunning change", reader.isAlive());
    }
}
