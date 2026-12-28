package org.icarus.kittysnap.message;

import net.kyori.adventure.text.Component;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class Placeholders {

    private static final Pattern TOKEN = Pattern.compile("%([a-zA-Z0-9_]+)%");
    private static final Pattern FORMAT = Pattern.compile(
            "%(?:([a-zA-Z_][a-zA-Z0-9_]+)%|%|(?:([1-9][0-9]{0,3})\\$)?[sd])");

    private Placeholders() {
    }

    /** 按内置模板的参数顺序转换旧版占位符，避免依赖 Map 的遍历顺序。 */
    public static String normalize(String template, String defaults) {
        return convert(template, defaults, false);
    }

    /** 文件中保留 %% 转义，避免再次加载时把字面量 %%s 误当成参数。 */
    public static String migrate(String template, String defaults) {
        return convert(template, defaults, true);
    }

    private static String convert(String template, String defaults, boolean persist) {
        if (!template.contains("%") || template.equals(defaults)) return template;
        boolean rich = defaults.contains("<sender>") && defaults.contains("<content>");
        var slots = rich ? List.of("%sender%", "%content%")
                : TOKEN.matcher(defaults).results().map(match -> match.group()).distinct().toList();
        if (slots.isEmpty()) return template;

        String named = rich ? template.replace("<sender>", "%sender%").replace("<content>", "%content%") : template;
        var matcher = FORMAT.matcher(template);
        var result = new StringBuilder();
        int next = 0;
        while (matcher.find()) {
            if (matcher.group(1) != null) continue; // 保留 %sender% 等完整名称
            if (matcher.group().equals("%%")) {
                if (!persist) matcher.appendReplacement(result, "%");
                continue;
            }
            int index;
            if (matcher.group(2) != null) {
                index = Integer.parseInt(matcher.group(2)) - 1;
            } else {
                // 混用两种语法时，按顺序填补尚未写出名称的位置。
                while (next < slots.size() && named.contains(slots.get(next))) next++;
                index = next++;
            }
            if (index < slots.size()) {
                String slot = slots.get(index);
                if (rich) slot = index == 0 ? "<sender>" : "<content>";
                matcher.appendReplacement(result, Matcher.quoteReplacement(slot));
            }
        }
        return matcher.appendTail(result).toString();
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
