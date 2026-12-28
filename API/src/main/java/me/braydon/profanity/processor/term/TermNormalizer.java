package me.braydon.profanity.processor.term;

import lombok.NonNull;
import lombok.experimental.UtilityClass;
import me.braydon.profanity.processor.text.FoldedText;

/**
 * Brings listed terms into the form they are compared in.
 *
 * @author Braydon
 */
@UtilityClass
public final class TermNormalizer {
    /**
     * The least amount of letters and digits a term needs. Anything shorter would censor ordinary text.
     */
    public static final int MINIMUM_LENGTH = 2;

    /**
     * Reduce a term to lowercase letters and digits, with single spaces between words.
     *
     * @param term the term to normalize
     * @return the normalized term, which is empty if it is too short to be used
     */
    @NonNull
    public static String normalize(String term) {
        if (term == null) {
            return "";
        }
        FoldedText text = new FoldedText(term.replace("l<", "k").replace("|<", "k"));
        StringBuilder normalized = new StringBuilder(text.length());
        int letters = 0;
        for (int i = 0; i < text.length(); i++) {
            char symbol = text.symbolAt(i);
            if (FoldedText.isLetterOrDigit(symbol)) {
                normalized.append(symbol);
                letters++;
            } else if (symbol == ' ' && !normalized.isEmpty() && normalized.charAt(normalized.length() - 1) != ' ') {
                normalized.append(' ');
            }
        }
        return letters < MINIMUM_LENGTH ? "" : normalized.toString().strip();
    }
}
