package net.es.nsi.dds.util;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import org.junit.Test;

public class LogTextTest {
  private static final String LINE_SEPARATOR = Character.toString(0x2028);
  private static final String PARAGRAPH_SEPARATOR = Character.toString(0x2029);

  @Test
  public void textWithoutControlCharactersIsUnchanged() {
    String text = "urn:ogf:network:example.net:2024:nsa:pce, ünïcode";
    assertEquals(text, LogText.clean(text));
  }

  @Test
  public void lineBreaksAndOtherControlCharactersAreReplaced() {
    // CR, LF, tab, NUL, DEL, NEL and the line separator.
    assertEquals("a?b?c?d?e?f?g?h", LogText.clean("a\rb\nc\td\0e\u007ff\u0085g" + LINE_SEPARATOR + "h"));
    assertEquals("?", LogText.clean(PARAGRAPH_SEPARATOR));
  }

  @Test
  public void nullStaysNull() {
    assertNull(LogText.clean(null));
  }
}
