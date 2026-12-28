package me.braydon.profanity.model.response;

import com.fasterxml.jackson.annotation.JsonInclude;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NonNull;
import me.braydon.profanity.common.ContentTag;
import me.braydon.profanity.model.FilterContext;
import org.springframework.lang.Nullable;

import java.util.List;

/**
 * @author Braydon
 */
@AllArgsConstructor @Getter
public final class ContentProcessResponse {
    /**
     * Does the content contain profanity?
     */
    private final boolean containsProfanity;

    /**
     * The original content.
     */
    @NonNull private final String content;

    /**
     * The replacement for the content, which always has the same length.
     */
    @NonNull private final String replacement;

    /**
     * The parts of the content that were replaced, as they were written.
     */
    @NonNull private final List<String> matched;

    /**
     * The tags obtained from the content.
     */
    @NonNull private final List<ContentTag> tags;

    /**
     * The score of the content.
     * <p>
     * This is a value from 0-1 representing how
     * severe the worst match is, raised by further matches.
     * </p>
     */
    private final double score;

    /**
     * Caller metadata echoed from the request.
     * Omitted from JSON when not provided.
     */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    @Nullable private final FilterContext context;
}