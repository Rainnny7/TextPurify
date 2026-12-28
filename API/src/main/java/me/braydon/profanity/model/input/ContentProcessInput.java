package me.braydon.profanity.model.input;

import lombok.Getter;
import lombok.NonNull;
import lombok.Setter;
import me.braydon.profanity.common.ContentTag;
import me.braydon.profanity.model.FilterContext;

import java.util.List;
import java.util.Map;

/**
 * The input to use for processing content.
 *
 * @author Braydon
 */
@Setter @Getter
public final class ContentProcessInput {
    /**
     * The longest content to process, which fits a full Minecraft book.
     */
    private static final int MAXIMUM_CONTENT_LENGTH = 150_000;

    /**
     * The content to process.
     */
    private String content;

    /**
     * The char to use for matched
     * replacement operations.
     */
    private Character replaceChar = '*';

    /**
     * An optional list of tags to ignore.
     * <p>
     * E.g: If {@link ContentTag#ADVERTISEMENT}
     * is ignored, advertisements will not be
     * filtered.
     * </p>
     */
    private List<ContentTag> ignoredTags;

    /**
     * Optional caller metadata (e.g. player, server).
     */
    private Map<String, String> context;

    /**
     * Return the sanitized context for this input.
     */
    @NonNull
    public FilterContext getFilterContext() {
        return FilterContext.sanitize(this.context);
    }

    /**
     * Check if this input is malformed.
     *
     * @return whether the input is malformed
     */
    public boolean isMalformed() {
        return content == null || content.isEmpty() || content.length() > MAXIMUM_CONTENT_LENGTH
                || replaceChar == null || replaceChar == '\0';
    }
}