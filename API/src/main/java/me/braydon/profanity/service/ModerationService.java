package me.braydon.profanity.service;

import jakarta.annotation.PostConstruct;
import lombok.NonNull;
import lombok.extern.log4j.Log4j2;
import me.braydon.profanity.model.response.ContentProcessResponse;
import me.braydon.profanity.notification.INotificationSource;
import me.braydon.profanity.notification.NotificationContent;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;

import java.util.List;

/**
 * This service is responsible for moderating text
 * content and reporting it to the appropriate parties.
 *
 * @author Braydon
 */
@Service @Log4j2(topic = "Moderation")
public class ModerationService {
    /**
     * The lowest score to alert for.
     */
    private static final double ALERT_SCORE = 0.6D;

    @Value("${notifications.enabled}")
    private boolean enabled;

    @Value("${notifications.content.content}")
    private boolean displayContent;

    @Value("${notifications.content.matched}")
    private boolean displayMatched;

    @Value("${notifications.content.tags}")
    private boolean displayTags;

    @Value("${notifications.content.score}")
    private boolean displayScore;

    @Value("${notifications.content.context}")
    private boolean displayContext;

    /**
     * The content to display within notifications.
     */
    private NotificationContent notificationContent;

    /**
     * The registered notification sources to alert.
     */
    @NonNull private final List<INotificationSource> notificationSources;

    @Autowired
    public ModerationService(@NonNull List<INotificationSource> notificationSources) {
        this.notificationSources = notificationSources;
    }

    @PostConstruct
    public void onInitialize() {
        notificationContent = new NotificationContent(displayContent, displayMatched, displayTags, displayScore, displayContext);
    }

    /**
     * Whether the given response is severe enough to alert someone.
     */
    public boolean shouldAlert(@NonNull ContentProcessResponse response) {
        return enabled && response.getScore() >= ALERT_SCORE;
    }

    /**
     * Notify all notification sources of the given response, in the background.
     *
     * @param response the response to notify for
     */
    @Async("alertExecutor")
    public void handleAlerts(@NonNull ContentProcessResponse response) {
        // Notify sources
        int notified = 0;
        for (INotificationSource source : notificationSources) {
            if (!source.isEnabled()) {
                continue;
            }
            notified++;
            source.alert(response, notificationContent);
        }
        if (notified > 0) {
            log.info("Notified {} sources of filtered content", notified);
        }
    }
}