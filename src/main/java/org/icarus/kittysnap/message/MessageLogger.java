package org.icarus.kittysnap.message;

import java.util.Map;
import java.util.function.Supplier;
import java.util.logging.Level;
import java.util.logging.Logger;

public record MessageLogger(Logger logger, Supplier<MessageFormatter> formatter) {
    public void info(String key) {
        info(key, Map.of());
    }

    public void info(String key, Map<String, Object> values) {
        logger.info(() -> formatter.get().raw(key, values));
    }

    public void fine(String key) {
        fine(key, Map.of());
    }

    public void fine(String key, Map<String, Object> values) {
        logger.fine(() -> formatter.get().raw(key, values));
    }

    public void warning(String key) {
        warning(key, Map.of());
    }

    public void warning(String key, Map<String, Object> values) {
        logger.warning(() -> formatter.get().raw(key, values));
    }

    public void warning(String key, Throwable error, Map<String, Object> values) {
        logger.log(Level.WARNING, error, () -> formatter.get().raw(key, values));
    }

    public void severe(String key, Throwable error) {
        logger.log(Level.SEVERE, error, () -> formatter.get().raw(key));
    }

    public void severe(String key, Map<String, Object> values) {
        logger.severe(() -> formatter.get().raw(key, values));
    }
}
