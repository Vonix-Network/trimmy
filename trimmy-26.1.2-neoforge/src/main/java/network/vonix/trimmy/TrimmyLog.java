package network.vonix.trimmy;

import java.lang.reflect.Method;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Small logging facade so the shared core runs on every loader/version without a
 * compile-time slf4j dependency. Uses slf4j when the platform provides it (Fabric
 * 1.17+, Forge 1.17+, Paper) and falls back to java.util.logging otherwise
 * (Forge/Fabric 1.16.5).
 */
public final class TrimmyLog {
    private static final Logger JUL = Logger.getLogger("trimmy");
    private static final Object SLF4J;
    private static final Method INFO;
    private static final Method WARN;

    static {
        Object logger = null;
        Method info = null;
        Method warn = null;
        try {
            final Class<?> factory = Class.forName("org.slf4j.LoggerFactory");
            final Method getLogger = factory.getMethod("getLogger", String.class);
            logger = getLogger.invoke(null, "trimmy");
            final Class<?> loggerClass = Class.forName("org.slf4j.Logger");
            info = loggerClass.getMethod("info", String.class, Object[].class);
            warn = loggerClass.getMethod("warn", String.class, Object[].class);
        } catch (final Throwable ignored) {
            logger = null;
            info = null;
            warn = null;
        }
        SLF4J = logger;
        INFO = info;
        WARN = warn;
    }

    private TrimmyLog() {
    }

    public static void info(final String pattern, final Object... args) {
        if (SLF4J != null && INFO != null) {
            try {
                INFO.invoke(SLF4J, pattern, args);
                return;
            } catch (final Throwable ignored) {
            }
        }
        JUL.log(Level.INFO, format(pattern, args));
    }

    public static void warn(final String pattern, final Object... args) {
        if (SLF4J != null && WARN != null) {
            try {
                WARN.invoke(SLF4J, pattern, args);
                return;
            } catch (final Throwable ignored) {
            }
        }
        JUL.log(Level.WARNING, format(pattern, args));
    }

    private static String format(final String pattern, final Object... args) {
        final StringBuilder builder = new StringBuilder();
        int argIndex = 0;
        int cursor = 0;
        while (argIndex < args.length) {
            final int placeholder = pattern.indexOf("{}", cursor);
            if (placeholder < 0) {
                break;
            }
            builder.append(pattern, cursor, placeholder).append(args[argIndex++]);
            cursor = placeholder + 2;
        }
        builder.append(pattern.substring(cursor));
        return builder.toString();
    }
}
