package org.icarus.kittysnap.utils;

import net.kyori.adventure.text.Component;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * 单个 OB11 段处理结果。
 * @param text            MiniMessage 展示文本
 * @param clickComponents 可点击组件列表
 */
public record HandleResult(String text, @Nullable List<Component> clickComponents) {

    public HandleResult(String text) {
        this(text, null);
    }
}
