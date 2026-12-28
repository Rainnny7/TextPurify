package me.braydon.profanity.processor;

import lombok.NonNull;
import me.braydon.profanity.common.ContentTag;
import me.braydon.profanity.processor.text.FoldedText;

import java.util.List;
import java.util.Set;

/**
 * Finds one kind of unwanted content. Processors are immutable and
 * shared by all requests, and are built again when the lists change.
 *
 * @author Braydon
 */
public interface TextProcessor {
    /**
     * Find unwanted content in the given text.
     *
     * @param text the text to search
     * @param ignoredTags the tags to skip
     * @param matches the matches to add to, which must not overlap within one processor
     */
    void process(@NonNull FoldedText text, @NonNull Set<ContentTag> ignoredTags, @NonNull List<ContentMatch> matches);
}
