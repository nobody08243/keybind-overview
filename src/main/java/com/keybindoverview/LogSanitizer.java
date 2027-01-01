package com.keybindoverview;

import org.slf4j.Logger;

import java.util.Arrays;
import java.util.regex.Pattern;

/**
 * Pure log-sanitization helpers that strip OS user directories, absolute paths,
 * and control characters before logging exception summaries. Full stack traces
 * are emitted only when DEBUG logging is enabled.
 */
public final class LogSanitizer {
    private static final int MAX_MESSAGE_LEN = 160;
    private static final Pattern WIN_USER_HOME = Pattern.compile("(?i)[A-Za-z]:[\\\\/]Users[\\\\/][^\\\\/\\s\"':;,]+");
    private static final Pattern MAC_USER_HOME = Pattern.compile("/Users/[^/\\s\"':;,]+");
    private static final Pattern LINUX_USER_HOME = Pattern.compile("/home/[^/\\s\"':;,]+");
    private static final Pattern WIN_ABS_PATH = Pattern.compile("[A-Za-z]:[\\\\/][^\\s\"',;]+");
    private static final Pattern POSIX_ABS_PATH = Pattern.compile("(?<![\\w.:])/(?:[\\w.-]+/)+[\\w.-]*");
    private static final Pattern CONTROL_CHARS = Pattern.compile("[\\r\\n\\t]+");

    private LogSanitizer() {}

    /** Removes user home prefixes and absolute file paths from a message string. */
    public static String sanitizeMessage(String raw) {
        if (raw == null) return "";
        String s = CONTROL_CHARS.matcher(raw).replaceAll(" ").trim();
        if (s.isEmpty()) return "";
        s = WIN_USER_HOME.matcher(s).replaceAll("<user>");
        s = MAC_USER_HOME.matcher(s).replaceAll("<user>");
        s = LINUX_USER_HOME.matcher(s).replaceAll("<user>");
        s = WIN_ABS_PATH.matcher(s).replaceAll("<path>");
        s = POSIX_ABS_PATH.matcher(s).replaceAll("<path>");
        s = s.replaceAll("\\s{2,}", " ").trim();
        if (s.length() > MAX_MESSAGE_LEN) {
            s = s.substring(0, MAX_MESSAGE_LEN).trim() + "...";
        }
        return s;
    }

    /** Formats an exception as its simple class name plus a sanitized message (no stack trace). */
    public static String describe(Throwable t) {
        if (t == null) return "unknown";
        String type = t.getClass().getSimpleName();
        if (type == null || type.isEmpty()) type = t.getClass().getName();
        String msg = sanitizeMessage(t.getMessage());
        return msg.isEmpty() ? type : type + ": " + msg;
    }

    /**
     * Logs a warning with the sanitized exception summary appended as {@code ({})}.
     * Full stack traces are emitted exclusively at DEBUG level.
     */
    public static void warn(Logger logger, String template, Throwable t, Object... args) {
        if (logger == null) return;
        String detail = describe(t);
        logger.warn(template + " ({})", appendArg(args, detail));
        if (t != null && logger.isDebugEnabled()) {
            logger.debug("Debug trace for {}", detail, t);
        }
    }

    /** Logs a debug message with the sanitized exception summary appended as {@code ({})}. */
    public static void debug(Logger logger, String template, Throwable t, Object... args) {
        if (logger == null || !logger.isDebugEnabled()) return;
        String detail = describe(t);
        logger.debug(template + " ({})", appendArg(args, detail));
        if (t != null) {
            logger.debug("Debug trace for {}", detail, t);
        }
    }

    private static Object[] appendArg(Object[] args, Object tail) {
        if (args == null || args.length == 0) return new Object[]{tail};
        Object[] out = Arrays.copyOf(args, args.length + 1);
        out[args.length] = tail;
        return out;
    }
}
