package me.braydon.profanity.processor.term;

import lombok.NonNull;
import lombok.SneakyThrows;
import me.braydon.profanity.common.ContentTag;
import me.braydon.profanity.common.Language;
import me.braydon.profanity.model.ProfanityList;
import me.braydon.profanity.processor.ContentMatch;
import me.braydon.profanity.processor.TextProcessor;
import me.braydon.profanity.processor.text.CharacterFolder;
import me.braydon.profanity.processor.text.FoldedText;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Finds the listed words and phrases, including when they are disguised with stretched
 * letters, digits and symbols used as letters, punctuation, or spaces between the letters.
 * <p>
 * The text is walked once through a {@link TermTrie}. The time this takes grows with the length
 * of the text and hardly with the size of the list, and no input can make it blow up.
 * </p>
 *
 * @author Braydon
 */
public final class TermTextProcessor implements TextProcessor {
    /**
     * Ordinary words that look like a disguised term, such as "faq" and "rapper".
     */
    private static final Set<String> SAFE_WORDS = loadLines("safe-words.txt");

    /**
     * The worst terms, which are also found inside longer words.
     */
    private static final Set<String> STRICT_TERMS = loadLines("strict-terms.txt");

    /**
     * The codes each symbol can be read as.
     */
    private static final int[][] READINGS = new int[128][];

    /**
     * Symbols that aren't read as the last letter of a term.
     */
    private static final String UNCLEAR_ENDINGS = "1!|+";

    /**
     * The most runs a single match can span, which bounds the work done per position.
     */
    private static final int MAXIMUM_RUNS = 96;

    /**
     * The longest word to look up as a safe word, so a text without spaces isn't read over and over.
     */
    private static final int LONGEST_SAFE_WORD = 24;

    // What was needed to read the text as a term, stored in the lowest bits of a state
    private static final int GAP_FLAG = 1; // Punctuation between letters
    private static final int DIGIT_FLAG = 2; // A digit read as a letter
    private static final int SPACED_FLAG = 4; // Spaces between letters
    private static final int LETTER_FLAG = 8; // At least one actual letter
    private static final int SKIPPED_FLAG = 16; // The last run was skipped, not read
    private static final int FLAG_BITS = 5;

    static {
        for (char symbol = '0'; symbol <= 'z'; symbol++) {
            if (FoldedText.isLetterOrDigit(symbol)) {
                READINGS[symbol] = new int[] { TermTrie.codeOf(symbol) };
            }
        }
        for (String reading : List.of("0o", "1il", "3e", "4a", "5s", "6g", "7t", "8b", "9g", "li", "qg", "vu")) {
            READINGS[reading.charAt(0)] = reading.chars().map(symbol -> TermTrie.codeOf((char) symbol)).toArray();
        }
        for (String reading : List.of("!il", "|il", "@a", "$s", "+t")) {
            READINGS[reading.charAt(0)] = reading.substring(1).chars().map(symbol -> TermTrie.codeOf((char) symbol)).toArray();
        }
    }

    @NonNull private final TermTrie trie = new TermTrie();

    public TermTextProcessor(@NonNull ProfanityList list) {
        addTerms(list.getProfaneWords());
        addTerms(list.getProfanePhrases());
    }

    @Override
    public void process(@NonNull FoldedText text, @NonNull Set<ContentTag> ignoredTags, @NonNull List<ContentMatch> matches) {
        Search search = new Search(text, ignoredTags);
        for (int run = 0; run < search.runs;) {
            int end = search.findFrom(run);
            if (end < 0) {
                run++;
                continue;
            }
            matches.add(new ContentMatch(text.originalStart(search.from[run]), text.originalEnd(search.from[end + 1] - 1), search.foundTag));
            run = end + 1;
        }
    }

    private void addTerms(@NonNull Map<ContentTag, Map<Language, List<String>>> terms) {
        for (Map.Entry<ContentTag, Map<Language, List<String>>> entry : terms.entrySet()) {
            for (List<String> tagTerms : entry.getValue().values()) {
                for (String term : tagTerms) {
                    String normalized = TermNormalizer.normalize(term);
                    if (!normalized.isEmpty()) {
                        trie.add(normalized, entry.getKey(), STRICT_TERMS.contains(normalized));
                    }
                }
            }
        }
    }

    @NonNull @SneakyThrows
    private static Set<String> loadLines(@NonNull String name) {
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(Objects.requireNonNull(
                TermTextProcessor.class.getResourceAsStream("/filter/" + name)), StandardCharsets.UTF_8))) {
            return reader.lines().map(String::strip).filter(line -> !line.isEmpty() && !line.startsWith("#"))
                    .collect(Collectors.toUnmodifiableSet());
        }
    }

    /**
     * The state for searching one text. The text is first split into runs of
     * the same symbol, so stretching a letter doesn't add any work.
     */
    private final class Search {
        /**
         * Stands for spaces inside a word that is spelled with a space between each letter.
         */
        private static final char SPACED = '\u0004';

        private final FoldedText text;
        private final Set<ContentTag> ignoredTags;

        private final char[] symbols; // The symbol of each run
        private final int[] from; // Where each run starts in the text, plus the end of the last run
        private int runs;

        private int[] active = new int[32];
        private int[] next = new int[32];
        private int nextSize;
        private boolean strictOnly;
        private ContentTag foundTag;

        private Search(@NonNull FoldedText text, @NonNull Set<ContentTag> ignoredTags) {
            this.text = text;
            this.ignoredTags = ignoredTags;
            symbols = new char[text.length()];
            from = new int[text.length() + 1];
            splitRuns();
            joinSpacedLetters();
        }

        private void splitRuns() {
            for (int i = 0; i < text.length();) {
                char symbol = simplify(text.symbolAt(i));
                int end = i + 1;
                if ((symbol == 'l' || symbol == '|') && text.symbolAt(end) == '<') { // Drawn as a "k"
                    symbol = 'k';
                    end++;
                } else {
                    while (end < text.length() && simplify(text.symbolAt(end)) == symbol) {
                        end++;
                    }
                    // Leave the last letter of a stretched run to be drawn as a "k"
                    if (end - i > 1 && (symbol == 'l' || symbol == '|') && text.symbolAt(end) == '<') {
                        end--;
                    }
                }
                symbols[runs] = symbol;
                from[runs++] = i;
                i = end;
            }
            from[runs] = text.length();
        }

        /**
         * Treat the spaces in "k y s" as part of a word.
         */
        private void joinSpacedLetters() {
            int firstSpace = 0; // The spaces of the current row of single letters
            int lastSpace = 0;
            int letters = 0;
            for (int run = 0; run < runs;) {
                int end = run;
                int readable = 0;
                while (end < runs && symbols[end] != ' ') {
                    if (READINGS[symbols[end]] != null) {
                        readable += from[end + 1] - from[end] > 2 ? 2 : 1;
                    }
                    end++;
                }
                if (readable == 1) {
                    lastSpace = end;
                    if (++letters == 1) {
                        firstSpace = end;
                    }
                }
                if (readable > 1 || end >= runs) {
                    for (int i = firstSpace; letters >= 3 && i < lastSpace; i++) {
                        if (symbols[i] == ' ') {
                            symbols[i] = SPACED;
                        }
                    }
                    letters = 0;
                }
                run = end + 1;
            }
        }

        /**
         * Find the longest term that starts at the given run.
         *
         * @return the last run of the term, or -1 if there is none
         */
        private int findFrom(int start) {
            if (READINGS[symbols[start]] == null) {
                return -1;
            }
            strictOnly = start > 0 && FoldedText.isLetter(symbols[start - 1]);
            nextSize = 0;
            int found = -1;
            for (int run = start; run < runs && run - start < MAXIMUM_RUNS; run++) {
                int[] previous = active;
                active = next;
                next = previous;
                int activeSize = nextSize;
                nextSize = 0;
                if (run == start) {
                    read(TermTrie.ROOT, 0, run);
                } else {
                    for (int i = 0; i < activeSize; i++) {
                        advance(active[i] >>> FLAG_BITS, active[i] & (1 << FLAG_BITS) - 1, run);
                    }
                }
                if (nextSize == 0) {
                    break;
                }
                // A word that ends like "pack1" or "pack!" is numbered or shouted, not disguised
                if (UNCLEAR_ENDINGS.indexOf(symbols[run]) < 0 && findTerm(start, run)) {
                    found = run;
                }
            }
            return found;
        }

        /**
         * Move on from a node with the given run.
         */
        private void advance(int node, int flags, int run) {
            char symbol = symbols[run];
            if (!FoldedText.isLetterOrDigit(symbol) && symbol != CharacterFolder.BREAK) {
                boolean betweenWords = node != TermTrie.ROOT && trie.code(node) == TermTrie.SEPARATOR;
                if (betweenWords) {
                    add(node, flags);
                } else if (symbol != ' ') {
                    add(node, flags | SKIPPED_FLAG | (symbol == SPACED ? SPACED_FLAG : GAP_FLAG));
                }
            }
            read(node, flags, run);
        }

        /**
         * Read the given run as letters.
         */
        private void read(int node, int flags, int run) {
            char symbol = symbols[run];
            int[] readings = READINGS[symbol];
            if (readings == null) {
                return;
            }
            int count = from[run + 1] - from[run];
            for (int code : readings) {
                int newFlags = flags & ~SKIPPED_FLAG;
                if (FoldedText.isLetter(symbol)) {
                    newFlags |= LETTER_FLAG;
                } else if (FoldedText.isDigit(symbol) && code < 26) {
                    newFlags |= DIGIT_FLAG;
                }
                if (node != TermTrie.ROOT && trie.code(node) == code) { // The previous letter is stretched
                    add(node, newFlags);
                }
                int child = trie.child(node, code);
                for (int i = 0; i < count && child != 0; i++) {
                    add(child, newFlags);
                    child = trie.child(child, code);
                }
            }
        }

        private void add(int node, int flags) {
            if (strictOnly && !trie.leadsToStrict(node)) {
                return;
            }
            int state = node << FLAG_BITS | flags;
            for (int i = 0; i < nextSize; i++) {
                if (next[i] == state) {
                    return;
                }
            }
            if (nextSize == next.length) {
                next = Arrays.copyOf(next, nextSize * 2);
            }
            next[nextSize++] = state;
            int separator = trie.child(node, TermTrie.SEPARATOR);
            if (separator != 0) { // The words of a phrase can also be written together
                add(separator, flags);
            }
        }

        private boolean findTerm(int start, int end) {
            for (int i = 0; i < nextSize; i++) {
                int flags = next[i] & (1 << FLAG_BITS) - 1;
                if ((flags & LETTER_FLAG) == 0 || (flags & SKIPPED_FLAG) != 0) {
                    continue;
                }
                for (TermTrie.Term term : trie.terms(next[i] >>> FLAG_BITS)) {
                    if (!ignoredTags.contains(term.tag()) && isAccepted(term, flags, start, end)) {
                        foundTag = term.tag();
                        return true;
                    }
                }
            }
            return false;
        }

        private boolean isAccepted(@NonNull TermTrie.Term term, int flags, int start, int end) {
            char before = start == 0 ? ' ' : symbols[start - 1];
            char after = end + 1 == runs ? ' ' : symbols[end + 1];
            boolean insideWord = FoldedText.isLetter(before) || FoldedText.isLetter(after)
                    // Digits can follow a word, but not if digits are part of it, as in a colour code
                    || (flags & DIGIT_FLAG) != 0 && (FoldedText.isDigit(before) || FoldedText.isDigit(after));
            if (insideWord && (!term.strict() || (flags & (GAP_FLAG | SPACED_FLAG)) != 0)) {
                return false;
            }
            // Laughing with "kkkkk" is fine
            if (term.uniform() && from[end + 1] - from[start] != term.length()) {
                return false;
            }
            // Three single letters in a longer row are more likely to be musical notes or an alphabet
            if ((flags & SPACED_FLAG) != 0 && term.length() <= 3 && (before == SPACED || after == SPACED)) {
                return false;
            }
            return !isSafeWord(start, end);
        }

        /**
         * Whether the whole word around the given runs is an ordinary word.
         */
        private boolean isSafeWord(int start, int end) {
            int first = from[start];
            int last = from[end + 1];
            while (last - first <= LONGEST_SAFE_WORD && FoldedText.isLetter(text.symbolAt(first - 1))) {
                first--;
            }
            while (last - first <= LONGEST_SAFE_WORD && FoldedText.isLetter(text.symbolAt(last))) {
                last++;
            }
            if (last - first > LONGEST_SAFE_WORD) {
                return false;
            }
            StringBuilder word = new StringBuilder(last - first);
            for (int i = first; i < last; i++) {
                if (FoldedText.isLetterOrDigit(text.symbolAt(i))) {
                    word.append(text.symbolAt(i));
                }
            }
            return SAFE_WORDS.contains(word.toString());
        }

        /**
         * Merge all symbols that have no other meaning, so a row of mixed punctuation is one run.
         */
        private static char simplify(char symbol) {
            return symbol == ' ' || symbol == CharacterFolder.BREAK || READINGS[symbol] != null ? symbol : CharacterFolder.GAP;
        }
    }
}
