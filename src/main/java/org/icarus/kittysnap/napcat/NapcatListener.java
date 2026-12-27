package org.icarus.kittysnap.napcat;

import com.alibaba.fastjson2.JSON;
import org.icarus.kittysnap.config.ConfigurationManager;

import java.net.http.WebSocket;
import java.util.concurrent.CompletionStage;

import static org.icarus.kittysnap.message.Placeholders.of;

final class NapcatListener implements WebSocket.Listener {
    private final StringBuilder buffer = new StringBuilder();
    private final NapcatWebSocketClient client;
    private final ConfigurationManager cfg;

    NapcatListener(NapcatWebSocketClient client, ConfigurationManager cfg) {
        this.client = client;
        this.cfg = cfg;
    }

    @Override
    public void onOpen(WebSocket ws) {
        client.opened(this, ws);
    }

    @Override
    public CompletionStage<?> onText(WebSocket ws, CharSequence data, boolean last) {
        buffer.append(data);
        if (last) {
            String raw = buffer.toString();
            buffer.setLength(0);
            try {
                var event = JSON.parseObject(raw);
                if (event != null) client.received(this, event, raw);
            } catch (RuntimeException error) {
                cfg.log().warning("dispatch.parse-error", error, of());
            }
        }
        ws.request(1);
        return null;
    }

    @Override
    public CompletionStage<?> onClose(WebSocket ws, int code, String reason) {
        cfg.log().fine("websocket.closed", of("code", code, "reason", reason));
        client.closed(this, null);
        return null;
    }

    @Override
    public void onError(WebSocket ws, Throwable error) {
        client.closed(this, error);
    }
}
