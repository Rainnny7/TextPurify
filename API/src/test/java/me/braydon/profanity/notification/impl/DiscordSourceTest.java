package me.braydon.profanity.notification.impl;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.sun.net.httpserver.HttpServer;
import me.braydon.profanity.common.ContentTag;
import me.braydon.profanity.model.response.ContentProcessResponse;
import me.braydon.profanity.notification.NotificationContent;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * @author Braydon
 */
class DiscordSourceTest {
    @Test
    void sendsValidJsonForAnyContentAndRetriesOnce() throws Exception {
        BlockingQueue<String> bodies = new LinkedBlockingQueue<>();
        HttpServer server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.createContext("/", exchange -> {
            bodies.add(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            exchange.getResponseHeaders().add("Retry-After", "0");
            exchange.sendResponseHeaders(bodies.size() == 1 ? 429 : 204, -1);
            exchange.close();
        });
        server.start();
        try {
            DiscordSource source = new DiscordSource();
            ReflectionTestUtils.setField(source, "webhookUrl", "http://127.0.0.1:" + server.getAddress().getPort() + "/");
            ReflectionTestUtils.setField(source, "username", "TextPurify");
            ReflectionTestUtils.setField(source, "avatarUrl", "https://example.com/avatar.png");
            String content = "\"}],\"content\":\"@everyone\\\n`" + "x".repeat(5000);
            source.alert(new ContentProcessResponse(true, content, content, List.of("a`b"), List.of(ContentTag.SEXUAL), 0.7D, null),
                    new NotificationContent(true, true, true, true, true));
        } finally {
            server.stop(0);
        }
        assertEquals(2, bodies.size());
        JsonObject body = JsonParser.parseString(bodies.take()).getAsJsonObject();
        assertEquals(0, body.getAsJsonObject("allowed_mentions").getAsJsonArray("parse").size());
        String shown = body.getAsJsonArray("embeds").get(0).getAsJsonObject().getAsJsonArray("fields").get(0).getAsJsonObject().get("value").getAsString();
        assertEquals(1024, shown.length());
        assertTrue(shown.startsWith("`\"}],\"content\":\"@everyone\\\n'"));
    }
}
