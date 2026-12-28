package me.braydon.profanity.common;

import lombok.AllArgsConstructor;
import lombok.Getter;

/**
 * Tags to obtain from content.
 *
 * @author Braydon
 */
@AllArgsConstructor @Getter
public enum ContentTag {
    SEXUAL(0.7D), VULGAR(0.5D), HATE_SPEECH(0.9D), SELF_HARM(0.9D), SHOCK(0.6D), ADVERTISEMENT(0.5D);

    /**
     * The score of content with one match of this tag, from 0-1.
     */
    private final double severity;
}
