package me.braydon.profanity.processor.text;

import lombok.NonNull;
import lombok.experimental.UtilityClass;

import java.text.Normalizer;
import java.util.HashMap;
import java.util.Map;

/**
 * Folds any character to the plain symbol a reader sees, so that accents, fullwidth and
 * styled letters, lookalikes from other alphabets and invisible characters can't hide a word.
 * <p>
 * The result only holds lowercase ASCII, {@code ' '} for any whitespace,
 * {@link #GAP} for other symbols and {@link #BREAK} for letters without a Latin lookalike.
 * </p>
 *
 * @author Braydon
 */
@UtilityClass
public final class CharacterFolder {
    /**
     * A symbol or emoji, which can be used to split up a word.
     */
    public static final char GAP = '\u0001';

    /**
     * A letter from another alphabet, which ends a word.
     */
    public static final char BREAK = '\u0002';

    /**
     * Marks a character that folds to nothing.
     */
    private static final char IGNORED = '\u0000';

    /**
     * Marks a character that folds to several, found in {@link #EXPANSIONS}.
     */
    private static final char EXPANDED = '\u0003';

    /**
     * Lookalikes that Unicode normalization doesn't resolve, as pairs of a character and what it reads as.
     */
    private static final String LOOKALIKES =
            // Cyrillic
            "аaвbсcԁdеeһhіiјjкkӏlмmоoрpԛqѕsтtхxуyүyѵvѡwгrпnиnяrнhАaВbСcЕeНhІiЈjКkМmОoРpЅsТtХxУy"
            // Greek
            + "αaβbεeιiκkνvηnοoρpτtυuχxγyωwΑaΒbΕeΗhΙiΚkΜmΝnΟoΡpΤtΥyΧxΖz"
            // Armenian
            + "ոnսuօoհhցg"
            // Small capitals
            + "ᴀaʙbᴄcᴅdᴇeꜰfɢgʜhɪiᴊjᴋkʟlᴍmɴnᴏoᴘpǫqʀrꜱsᴛtᴜuᴠvᴡwʏyᴢz"
            // Latin letters with strokes, hooks and tails
            + "ıiłlŁløoØođdĐdħhŧtɡgɑaɩiəeɐaƒfðdÐdþpÞpŋnɲnƙkɠgɓbɗdʞkɨiʉuɛeɔoßb"
            // Symbols used as letters
            + "€e£l¥y¢c©c®r†tⱤr₦n₭k₮t₳a₲g₵cʎy"
            // Dots and slashes used in links
            + "。.｡.․.‧.∙.⁄/∕/";

    private static final Map<Integer, String> EXPANSIONS = new HashMap<>();
    private static final char[] TABLE = new char[Character.MAX_VALUE + 1];

    static {
        for (int i = 0; i < TABLE.length; i++) {
            String folded = Character.isSurrogate((char) i) ? "" : foldSlowly(i);
            if (folded.isEmpty()) {
                TABLE[i] = IGNORED;
            } else if (folded.length() == 1) {
                TABLE[i] = folded.charAt(0);
            } else {
                TABLE[i] = EXPANDED;
                EXPANSIONS.put(i, folded);
            }
        }
        for (int i = 0; i < LOOKALIKES.length(); i += 2) {
            TABLE[LOOKALIKES.charAt(i)] = LOOKALIKES.charAt(i + 1);
        }
        EXPANSIONS.put((int) 'æ', "ae");
        EXPANSIONS.put((int) 'Æ', "ae");
        EXPANSIONS.put((int) 'œ', "oe");
        EXPANSIONS.put((int) 'Œ', "oe");
        for (char ligature : "æÆœŒ".toCharArray()) {
            TABLE[ligature] = EXPANDED;
        }
        // Accented lookalikes, such as a Cyrillic letter with a diaeresis, fold through their base letter
        for (int i = 0x80; i < TABLE.length; i++) {
            if (TABLE[i] != BREAK) {
                continue;
            }
            String decomposed = Normalizer.normalize(Character.toString(i), Normalizer.Form.NFKD);
            if (decomposed.charAt(0) != i && !Character.isSurrogate(decomposed.charAt(0))) {
                TABLE[i] = TABLE[decomposed.charAt(0)];
            }
        }
    }

    /**
     * Fold a single character.
     *
     * @param codePoint the character to fold
     * @param target where to write the symbols it folds to
     * @param offset the position to write at
     * @return how many symbols were written, at most the length returned by {@link #getMaximumExpansion()}
     */
    static int fold(int codePoint, char @NonNull [] target, int offset) {
        String expansion;
        if (codePoint <= Character.MAX_VALUE) {
            char folded = TABLE[codePoint];
            if (folded == IGNORED) {
                return 0;
            }
            if (folded != EXPANDED) {
                target[offset] = folded;
                return 1;
            }
            expansion = EXPANSIONS.get(codePoint);
        } else {
            expansion = foldSlowly(codePoint);
        }
        expansion.getChars(0, expansion.length(), target, offset);
        return expansion.length();
    }

    /**
     * Get the most symbols one character can fold to.
     */
    static int getMaximumExpansion() {
        return 18; // U+FDFA decomposes into the longest sequence in Unicode
    }

    @NonNull
    private static String foldSlowly(int codePoint) {
        if (codePoint >= 0x1F1E6 && codePoint <= 0x1F1FF) { // Regional indicators, shown as letters or flags
            return Character.toString('a' + codePoint - 0x1F1E6);
        }
        for (int base : new int[] { 0x1F130, 0x1F150, 0x1F170 }) { // Letters in squares and circles
            if (codePoint >= base && codePoint < base + 26) {
                return Character.toString('a' + codePoint - base);
            }
        }
        if (codePoint < 0x80) {
            return foldPlain(codePoint);
        }
        String decomposed = Normalizer.normalize(Character.toString(codePoint), Normalizer.Form.NFKD);
        StringBuilder folded = new StringBuilder(decomposed.length());
        decomposed.codePoints().forEach(part -> folded.append(foldPlain(part)));
        return folded.toString();
    }

    @NonNull
    private static String foldPlain(int codePoint) {
        if (Character.isWhitespace(codePoint) || Character.isSpaceChar(codePoint)) {
            return " ";
        }
        if (codePoint == 0x115F || codePoint == 0x1160 || codePoint == 0x3164 || codePoint == 0xFFA0 || codePoint == 0x2800) {
            return ""; // Blank characters that Unicode counts as letters or symbols
        }
        switch (Character.getType(codePoint)) {
            case Character.CONTROL, Character.FORMAT, Character.NON_SPACING_MARK, Character.ENCLOSING_MARK,
                 Character.COMBINING_SPACING_MARK, Character.UNASSIGNED, Character.SURROGATE -> {
                return "";
            }
            default -> {
                if (codePoint < 0x80) {
                    return Character.toString(Character.toLowerCase(codePoint));
                }
                return String.valueOf(Character.isLetterOrDigit(codePoint) ? BREAK : GAP);
            }
        }
    }
}
