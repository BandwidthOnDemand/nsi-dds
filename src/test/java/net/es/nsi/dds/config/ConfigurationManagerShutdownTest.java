package net.es.nsi.dds.config;

import net.es.nsi.dds.test.TestConfig;
import org.junit.After;
import org.junit.Test;
import org.springframework.context.ConfigurableApplicationContext;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertThrows;

/**
 * Tests that {@link ConfigurationManager#shutdown()} completes all its steps when one of them fails.
 */
public class ConfigurationManagerShutdownTest {
    private TestConfig testConfig;

    @After
    public void tearDown() {
        if (testConfig != null) {
            testConfig.getClient().close();
        }
    }

    @Test
    public void shutdownFinishesWhenServerIsAlreadyStopped() throws Exception {
        testConfig = new TestConfig();
        ConfigurableApplicationContext context =
                (ConfigurableApplicationContext) ConfigurationManager.INSTANCE.getApplicationContext();
        // Stopping the server twice makes the second stop throw IllegalStateException.
        ConfigurationManager.INSTANCE.getDdsServer().shutdown();

        assertThrows(IllegalStateException.class, ConfigurationManager.INSTANCE::shutdown);

        assertFalse(ConfigurationManager.INSTANCE.isInitialized());
        assertFalse(context.isActive());
    }
}
