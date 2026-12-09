package net.es.nsi.dds.config;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.LoggerContext;
import ch.qos.logback.classic.joran.JoranConfigurator;
import ch.qos.logback.core.ConsoleAppender;
import ch.qos.logback.core.joran.spi.JoranException;
import java.net.URL;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

/**
 * The logback.xml in the jar is what logback falls back to when logback.configurationFile points
 * to a file that does not exist, as it does in the chart without a logback.xml.  Without it
 * logback uses its built-in DEBUG configuration.
 */
public class DefaultLoggingTest {
  private LoggerContext context;

  @Before
  public void loadJarDefault() throws JoranException {
    URL url = getClass().getResource("/logback.xml");
    assertNotNull("logback.xml is missing from the jar", url);

    context = new LoggerContext();
    JoranConfigurator configurator = new JoranConfigurator();
    configurator.setContext(context);
    configurator.doConfigure(url);
  }

  @After
  public void stopContext() {
    context.stop();
  }

  @Test
  public void rootLogsAtInfo() {
    assertEquals(Level.INFO, context.getLogger(Logger.ROOT_LOGGER_NAME).getLevel());
  }

  @Test
  public void applicationLoggersDoNotLogDebug() {
    Logger logger = context.getLogger("net.es.nsi.dds.provider.DdsProvider");
    assertTrue(logger.isInfoEnabled());
    assertFalse(logger.isDebugEnabled());
  }

  @Test
  public void logsToTheConsole() {
    Logger root = context.getLogger(Logger.ROOT_LOGGER_NAME);
    assertTrue(root.getAppender("CONSOLE") instanceof ConsoleAppender);
  }
}
