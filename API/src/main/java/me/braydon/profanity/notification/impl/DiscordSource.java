package me.braydon.profanity.notification.impl;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import jakarta.annotation.PostConstruct;
import lombok.NonNull;
import lombok.SneakyThrows;
import lombok.extern.log4j.Log4j2;
import me.braydon.profanity.TextPurifyAPI;
import me.braydon.profanity.model.FilterContext;
import me.braydon.profanity.model.response.ContentProcessResponse;
import me.braydon.profanity.notification.INotificationSource;
import me.braydon.profanity.notification.NotificationContent;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * A notification source that
 * sends alerts to a Discord webhook.
 *
 * @author Braydon
 */
@Component @Log4j2(topic = "Discord")
public final class DiscordSource implements INotificationSource {
    /**
     * The longest value Discord accepts for an embed field.
     */
    private static final int MAXIMUM_FIELD_LENGTH = 1024;

    private static final long MAXIMUM_RETRY_SECONDS = 30L;
    private static final Duration TIMEOUT = Duration.ofSeconds(5L);
    private static final HttpClient HTTP_CLIENT = HttpClient.newBuilder().connectTimeout(TIMEOUT).build();

    @Value("${notifications.sources.Discord.url}")
    private String webhookUrl;

    @Value("${notifications.sources.Discord.username}")
    private String username;

    @Value("${notifications.sources.Discord.avatar}")
    private String avatarUrl;

    @PostConstruct
    public void onInitialize() {
        webhookUrl = webhookUrl.trim();
    }

    /**
     * Check if this source is enabled.
     *
     * @return whether this source is enabled
     */
    @Override
    public boolean isEnabled() {
        return !webhookUrl.isEmpty();
    }

    /**
     * Send an alert to this source.
     *
     * @param response the content response to alert for
     * @param content  the content to send in the alert
     */
    @Override @SneakyThrows
    public void alert(@NonNull ContentProcessResponse response, @NonNull NotificationContent content) {
        JsonArray fields = new JsonArray();
        if (content.isDisplayContent()) {
            addField(fields, "Content", formatCode(response.getContent()));
        }
        if (content.isDisplayMatched()) {
            addField(fields, "Matched", response.getMatched().stream().map(DiscordSource::formatCode).collect(Collectors.joining(", ")));
        }
        if (content.isDisplayTags()) {
            addField(fields, "Tags", response.getTags().stream().map(tag -> formatCode(tag.name())).collect(Collectors.joining(", ")));
        }
        if (content.isDisplayScore()) {
            addField(fields, "Score", formatCode(String.valueOf(response.getScore())));
        }
        FilterContext context = response.getContext();
        if (content.isDisplayContext() && context != null && !context.isEmpty()) {
            for (Map.Entry<String, String> entry : context.getValues().entrySet()) {
                addField(fields, formatContextFieldName(entry.getKey()), formatCode(entry.getValue()));
            }
        }
        JsonObject embed = new JsonObject();
        embed.addProperty("title", "Content Filtered");
        embed.addProperty("color", 0xFF0000);
        embed.add("fields", fields);
        JsonArray embeds = new JsonArray();
        embeds.add(embed);
        JsonObject mentions = new JsonObject();
        mentions.add("parse", new JsonArray()); // Never let filtered content ping anyone
        JsonObject body = new JsonObject();
        body.addProperty("username", username);
        body.addProperty("avatar_url", avatarUrl);
        body.add("embeds", embeds);
        body.add("allowed_mentions", mentions);

        HttpRequest request = HttpRequest.newBuilder(URI.create(webhookUrl))
                .timeout(TIMEOUT)
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(TextPurifyAPI.GSON.toJson(body)))
                .build();
        HttpResponse<Void> result = HTTP_CLIENT.send(request, HttpResponse.BodyHandlers.discarding());
        if (result.statusCode() == 429) { // Rate limited, wait as long as Discord asks and try once more
            Thread.sleep(Duration.ofSeconds(Math.min(result.headers().firstValueAsLong("Retry-After").orElse(1L), MAXIMUM_RETRY_SECONDS)));
            result = HTTP_CLIENT.send(request, HttpResponse.BodyHandlers.discarding());
        }
        if (result.statusCode() >= 300) {
            log.warn("Discord refused an alert (HTTP {})", result.statusCode());
        }
    }

    private static void addField(@NonNull JsonArray fields, @NonNull String name, @NonNull String value) {
        JsonObject field = new JsonObject();
        field.addProperty("name", name);
        field.addProperty("value", value.length() > MAXIMUM_FIELD_LENGTH ? value.substring(0, MAXIMUM_FIELD_LENGTH - 3) + "..." : value);
        field.addProperty("inline", false);
        fields.add(field);
    }

    @NonNull
    private static String formatCode(@NonNull String value) {
        return "`" + value.replace('`', '\'') + "`";
    }

    /**
     * Format a context key for display in an embed field title.
     */
    @NonNull
    private static String formatContextFieldName(@NonNull String key) {
        String[] parts = key.replace('-', ' ').replace('_', ' ').split("\\s+");
        StringBuilder builder = new StringBuilder();
        for (String part : parts) {
            if (part.isEmpty()) {
                continue;
            }
            if (!builder.isEmpty()) {
                builder.append(' ');
            }
            builder.append(part.substring(0, 1).toUpperCase(Locale.ROOT));
            if (part.length() > 1) {
                builder.append(part.substring(1).toLowerCase(Locale.ROOT));
            }
        }
        return builder.isEmpty() ? key : builder.toString();
    }
}