package me.braydon.profanity.processor.text;

import lombok.Getter;
import lombok.NonNull;

import java.util.Arrays;

/**
 * A text folded to plain symbols by {@link CharacterFolder}, remembering
 * which part of the original text each symbol came from.
 *
 * @author Braydon
 */
public final class FoldedText {
    @Getter @NonNull private final String original;
    private char[] symbols;
    private int[] starts;
    private int[] ends;
    private int length;

    public FoldedText(@NonNull String original) {
        this.original = original;
        int capacity = original.length() + CharacterFolder.getMaximumExpansion();
        symbols = new char[capacity];
        starts = new int[capacity];
        ends = new int[capacity];
        for (int i = 0; i < original.length();) {
            int codePoint = original.codePointAt(i);
            int end = i + Character.charCount(codePoint);
            if (length + CharacterFolder.getMaximumExpansion() > symbols.length) {
                capacity = symbols.length * 2;
                symbols = Arrays.copyOf(symbols, capacity);
                starts = Arrays.copyOf(starts, capacity);
                ends = Arrays.copyOf(ends, capacity);
            }
            for (int added = CharacterFolder.fold(codePoint, symbols, length); added > 0; added--) {
                starts[length] = i;
                ends[length++] = end;
            }
            i = end;
        }
    }

    public int length() {
        return length;
    }

    /**
     * Get the symbol at the given position, or a space when out of bounds.
     */
    public char symbolAt(int index) {
        return index < 0 || index >= length ? ' ' : symbols[index];
    }

    /**
     * Get where a symbol starts in the original text.
     */
    public int originalStart(int index) {
        return starts[index];
    }

    /**
     * Get where a symbol ends in the original text, exclusive.
     */
    public int originalEnd(int index) {
        return ends[index];
    }

    /**
     * Get the folded symbols in the given range.
     */
    @NonNull
    public String substring(int from, int to) {
        return new String(symbols, from, to - from);
    }

    public static boolean isLetter(char symbol) {
        return symbol >= 'a' && symbol <= 'z';
    }

    public static boolean isDigit(char symbol) {
        return symbol >= '0' && symbol <= '9';
    }

    public static boolean isLetterOrDigit(char symbol) {
        return isLetter(symbol) || isDigit(symbol);
    }
}
