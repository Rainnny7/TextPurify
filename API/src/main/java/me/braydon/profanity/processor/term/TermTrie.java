package me.braydon.profanity.processor.term;

import lombok.NonNull;
import me.braydon.profanity.common.ContentTag;
import me.braydon.profanity.processor.text.FoldedText;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * All terms in one tree, so a text is compared with every term at the same time.
 *
 * @author Braydon
 */
final class TermTrie {
    static final int ROOT = 0;

    /**
     * The code for the space between the words of a phrase, and for nodes without a letter of their own.
     */
    static final int SEPARATOR = 36;
    private static final int CODES = 37;

    /**
     * The next node per node and code, or 0 if there is none.
     */
    private int[] children = new int[CODES * 256];
    private final List<Node> nodes = new ArrayList<>(List.of(new Node(SEPARATOR)));

    /**
     * Add a term to this trie.
     *
     * @param term the term, with only letters, digits and single spaces
     * @param tag the category of the term
     * @param strict whether to also find it inside longer words
     */
    void add(@NonNull String term, @NonNull ContentTag tag, boolean strict) {
        int node = ROOT;
        for (int i = 0; i < term.length(); i++) {
            int code = codeOf(term.charAt(i));
            int child = child(node, code);
            if (child == 0) {
                child = nodes.size();
                nodes.add(new Node(code));
                if ((child + 1) * CODES > children.length) {
                    children = Arrays.copyOf(children, children.length * 2);
                }
                children[node * CODES + code] = child;
            }
            node = child;
            nodes.get(node).leadsToStrict |= strict;
        }
        String letters = term.replace(" ", "");
        nodes.get(node).terms.add(new Term(tag, strict, letters.length(), letters.chars().distinct().count() == 1));
    }

    int child(int node, int code) {
        return children[node * CODES + code];
    }

    /**
     * Get the code of the letter that leads to a node.
     */
    int code(int node) {
        return nodes.get(node).code;
    }

    /**
     * Whether a term that is also found inside longer words can be reached from a node.
     */
    boolean leadsToStrict(int node) {
        return nodes.get(node).leadsToStrict;
    }

    /**
     * Get the terms that end at a node.
     */
    @NonNull
    List<Term> terms(int node) {
        return nodes.get(node).terms;
    }

    static int codeOf(char symbol) {
        if (FoldedText.isLetter(symbol)) {
            return symbol - 'a';
        }
        return FoldedText.isDigit(symbol) ? symbol - '0' + 26 : SEPARATOR;
    }

    /**
     * @param length the amount of letters
     * @param uniform whether it is one letter repeated, such as "kkk"
     */
    record Term(@NonNull ContentTag tag, boolean strict, int length, boolean uniform) { }

    private static final class Node {
        private final int code;
        private final List<Term> terms = new ArrayList<>(1);
        private boolean leadsToStrict;

        private Node(int code) {
            this.code = code;
        }
    }
}
