package org.icarus.kittysnap.integration;

import io.wdsj.imagepreviewer.api.ImagePreviewerAPI;
import io.wdsj.imagepreviewer.image.ImageLoader;
import lombok.Getter;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;


public final class ImagePreviewerIntegration {
    private ImagePreviewerIntegration() {}

    @Getter
    private static boolean available;

    public static void init() {
        available = Bukkit.getPluginManager().isPluginEnabled("ImagePreviewer");
    }

    /**
     * 为单个玩家异步加载图片 URL 并显示预览
     */
    public static void previewForPlayer(String url, Player player) {
        if (!available || url == null || url.isEmpty() || player == null) return;
        if (!player.isOnline()) return;
        ImageLoader.imageAsData(url)
                .thenAcceptOnMain(imageData -> {
                    if (!player.isOnline()) return;
                    if (ImagePreviewerAPI.getApi().isPreviewRunning(player)) return;
                    ImagePreviewerAPI.getApi().spawnPreview(player, imageData);
                });
    }
}
