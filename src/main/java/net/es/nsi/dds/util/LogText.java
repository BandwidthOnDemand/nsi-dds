package net.es.nsi.dds.util;

import java.util.regex.Pattern;

/**
 * Makes values received from peers and subscribers safe to write to a log
 * line, so they cannot start a line of their own.
 */
public final class LogText {
    private static final Pattern CONTROL = Pattern.compile("[\\p{Cc}\\u2028\\u2029]");

    private LogText() {
    }

    /**
     * Replace control and line separator characters with a question mark.
     *
     * @param text The value to log, possibly null.
     * @return The cleaned text, or null when text is null.
     */
    public static String clean(String text) {
        return text == null ? null : CONTROL.matcher(text).replaceAll("?");
    }
}
