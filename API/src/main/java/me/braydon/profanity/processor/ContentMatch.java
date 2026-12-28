package me.braydon.profanity.processor;

import lombok.NonNull;
import me.braydon.profanity.common.ContentTag;

/**
 * A part of the original text that has to be censored.
 *
 * @param start where it starts in the original text
 * @param end where it ends in the original text, exclusive
 * @param tag the category it falls under
 * @author Braydon
 */
public record ContentMatch(int start, int end, @NonNull ContentTag tag) { }
