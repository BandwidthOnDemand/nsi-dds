package net.es.nsi.dds.server;

import java.net.ConnectException;
import java.net.Socket;

import net.es.nsi.dds.config.ConfigurationManager;
import net.es.nsi.dds.test.TestConfig;
import org.junit.After;
import org.junit.Test;
import org.springframework.context.ConfigurableApplicationContext;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

/**
 * Runs the work of the shutdown hook against a started DDS.
 */
public class MainShutdownTest {
    private TestConfig testConfig;

    @After
    public void tearDown() {
        Main.setKeepRunning(true);
        if (testConfig != null) {
            testConfig.getClient().close();
        }
    }

    @Test
    public void shutdownStopsTheService() throws Exception {
        testConfig = new TestConfig();
        ConfigurableApplicationContext context =
                (ConfigurableApplicationContext) ConfigurationManager.INSTANCE.getApplicationContext();
        int port = testConfig.getTarget().getUri().getPort();
        assertTrue(Main.isKeepRunning());
        assertTrue(context.isActive());

        Main.shutdown();

        assertFalse(Main.isKeepRunning());
        assertFalse(ConfigurationManager.INSTANCE.isInitialized());
        assertFalse(context.isActive());
        // A connection is only refused once the HTTP server has stopped listening.
        assertThrows(ConnectException.class, () -> new Socket("localhost", port).close());
    }
}
