package org.icarus.kittysnap.message;

import net.kyori.adventure.text.Component;

import java.util.HashMap;
import java.util.Map;
import java.util.regex.Pattern;

public final class Placeholders {

    private static final Pattern TOKEN = Pattern.compile("%([a-zA-Z0-9_]+)%");

    private Placeholders() {
    }

    public static Map<String, Object> of(Object... keyValues) {
        if (keyValues == null || keyValues.length == 0) return Map.of();
        Map<String, Object> map = new HashMap<>(keyValues.length / 2 + 1);
        for (int i = 0; i + 1 < keyValues.length; i += 2) {
            if (keyValues[i] != null) {
                map.put(String.valueOf(keyValues[i]), keyValues[i + 1]);
            }
        }
        return map;
    }

    public static Component apply(Component template, Map<String, Object> values) {
        if (values.isEmpty()) return template;
        return template.replaceText(builder -> builder.match(TOKEN).replacement((match, text) -> {
            Object value = values.get(match.group(1));
            return value == null ? text : text.content(String.valueOf(value));
        }));
    }
}
