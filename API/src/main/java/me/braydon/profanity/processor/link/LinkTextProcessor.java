package me.braydon.profanity.processor.link;

import lombok.NonNull;
import lombok.SneakyThrows;
import me.braydon.profanity.common.ContentTag;
import me.braydon.profanity.processor.ContentMatch;
import me.braydon.profanity.processor.TextProcessor;
import me.braydon.profanity.processor.text.FoldedText;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/**
 * Finds links and server addresses, including ones with a disguised dot such as "example dot com".
 *
 * @author Braydon
 */
public final class LinkTextProcessor implements TextProcessor {
    /**
     * Endings that make any name in front of them a link.
     */
    private static final Set<String> CLEAR_ENDINGS = new HashSet<>();

    /**
     * Endings that are also ordinary words, which need another sign of a link.
     */
    private static final Set<String> UNCLEAR_ENDINGS = new HashSet<>();

    /**
     * Endings that are common enough to look for behind a disguised dot.
     */
    private static final Set<String> DISGUISED_ENDINGS = Set.of("com", "net", "org", "gg", "io", "xyz");

    /**
     * Words in front of "dot com" that are part of a sentence.
     */
    private static final Set<String> SENTENCE_WORDS = Set.of("the", "a", "that", "this", "with", "and", "or", "in", "of", "is", "it", "no");

    /**
     * First parts of an address that are typical for a server or website.
     */
    private static final Set<String> SERVER_NAMES = Set.of("www", "play", "mc", "join", "hub", "server", "pvp", "store", "shop",
            "buy", "eu", "na", "smp", "survival", "skyblock", "prison", "bedrock", "discord");

    /**
     * Words that announce an address.
     */
    private static final Set<String> ANNOUNCING_WORDS = Set.of("join", "visit", "ip", "ip:", "server", "website", "site", "address");

    /**
     * Punctuation after a link that belongs to the sentence around it.
     */
    private static final String CLOSING_PUNCTUATION = ".,!?;:)]}>\"'";

    /**
     * The longest a single part of an address can be, as set by the DNS standard.
     */
    private static final int MAXIMUM_LABEL_LENGTH = 63;

    /**
     * The most parts of an address to read at once, which bounds the work done per position.
     */
    private static final int MAXIMUM_LABELS = 32;

    /**
     * The fewest symbols spaced apart that are read as one address, so that short runs of letters are left alone.
     */
    private static final int MINIMUM_SPACED_SYMBOLS = 8;

    /**
     * How far into a path the whitelist looks, which bounds the work done per link.
     */
    private static final int MAXIMUM_PATH_LENGTH = 200;

    static {
        loadEndings();
    }

    @NonNull private final LinkWhitelist whitelist;

    public LinkTextProcessor(@NonNull List<String> whitelistedLinks) {
        whitelist = new LinkWhitelist(whitelistedLinks);
    }

    @Override
    public void process(@NonNull FoldedText text, @NonNull Set<ContentTag> ignoredTags, @NonNull List<ContentMatch> matches) {
        if (ignoredTags.contains(ContentTag.ADVERTISEMENT)) {
            return;
        }
        for (Range link : findLinks(text)) {
            matches.add(new ContentMatch(text.originalStart(link.start), text.originalEnd(link.end - 1), ContentTag.ADVERTISEMENT));
        }
        findSpacedLinks(text, matches);
    }

    /**
     * Find addresses written one symbol at a time, such as "e x a m p l e . c o m", by reading each such run without its
     * spaces.
     */
    private void findSpacedLinks(@NonNull FoldedText text, @NonNull List<ContentMatch> matches) {
        StringBuilder joined = new StringBuilder();
        List<Integer> positions = new ArrayList<>();
        for (int i = 0; i <= text.length();) {
            char symbol = text.symbolAt(i);
            if ((isLabelSymbol(symbol) || symbol == '.') && text.symbolAt(i - 1) == ' ' | i == 0 && text.symbolAt(i + 1) == ' ') {
                joined.append(symbol);
                positions.add(i);
                i = skipSpaces(text, i + 1);
                continue;
            }
            if (positions.size() >= MINIMUM_SPACED_SYMBOLS && joined.indexOf(".") >= 0) {
                for (Range link : findLinks(new FoldedText(joined.toString()))) {
                    matches.add(new ContentMatch(text.originalStart(positions.get(link.start)),
                            text.originalEnd(positions.get(link.end - 1)), ContentTag.ADVERTISEMENT));
                }
            }
            joined.setLength(0);
            positions.clear();
            i++;
        }
    }

    /**
     * Find every address that isn't whitelisted.
     */
    @NonNull
    private List<Range> findLinks(@NonNull FoldedText text) {
        List<Range> links = new ArrayList<>();
        for (int i = 0; i < text.length();) {
            if (!isLabelSymbol(text.symbolAt(i))) {
                i++;
                continue;
            }
            Address address = readAddress(text, i);
            if (address.labels < 2 || !isLink(text, address)) {
                i = address.firstLabelEnd;
                // A plain address can't start halfway, but "check example . com" can
                if (address.labels >= 2 && !address.disguised) {
                    i = address.hostEnd;
                }
                continue;
            }
            if (whitelist.contains(address.host.toString(), getPath(text, address))) {
                i = address.hostEnd; // Still look for other links in the path
                continue;
            }
            int end = address.hostEnd;
            if (address.port || address.path) {
                end = address.inviteStart;
                while (text.symbolAt(end) != ' ') {
                    end++;
                }
                while (CLOSING_PUNCTUATION.indexOf(text.symbolAt(end - 1)) >= 0) {
                    end--;
                }
            }
            links.add(new Range(address.start, end));
            i = end;
        }
        return links;
    }

    private static boolean isLink(@NonNull FoldedText text, @NonNull Address address) {
        String host = address.host.toString();
        String ending = host.substring(host.lastIndexOf('.') + 1);
        if (isNumber(ending)) {
            return isServerIp(text, address, host);
        }
        if (address.scheme || host.startsWith("www.") && address.labels > 2) {
            return ending.length() >= 2 && ending.chars().allMatch(symbol -> FoldedText.isLetter((char) symbol)) || ending.startsWith("xn--");
        }
        if (CLEAR_ENDINGS.contains(ending)) {
            return true;
        }
        if (!UNCLEAR_ENDINGS.contains(ending)) {
            return false;
        }
        return address.path || address.port || address.disguised || address.labels > 2 && SERVER_NAMES.contains(host.substring(0, host.indexOf('.')))
                || host.startsWith("discord.") || ANNOUNCING_WORDS.contains(getPreviousWord(text, address.start));
    }

    /**
     * Whether four numbers are a public server address and not a version such as 1.21.4.1.
     */
    private static boolean isServerIp(@NonNull FoldedText text, @NonNull Address address, @NonNull String host) {
        String[] parts = host.split("\\.");
        if (parts.length != 4) {
            return false;
        }
        int[] numbers = new int[4];
        int large = 0;
        for (int i = 0; i < 4; i++) {
            if (!isNumber(parts[i]) || parts[i].length() > 3 || (numbers[i] = Integer.parseInt(parts[i])) > 255) {
                return false;
            }
            if (numbers[i] >= 30) {
                large++;
            }
        }
        boolean local = numbers[0] == 0 || numbers[0] == 10 || numbers[0] == 127 || numbers[0] == 192 && numbers[1] == 168
                || numbers[0] == 172 && numbers[1] >= 16 && numbers[1] < 32;
        return !local && (large >= 2 || address.port || address.scheme || ANNOUNCING_WORDS.contains(getPreviousWord(text, address.start)));
    }

    /**
     * Read as much of an address as there is from the given position.
     */
    @NonNull
    private static Address readAddress(@NonNull FoldedText text, int start) {
        Address address = new Address();
        address.start = start;
        int position = start;
        for (String scheme : List.of("http://", "https://")) {
            if (matches(text, start, scheme) && isLabelSymbol(text.symbolAt(start + scheme.length()))) {
                address.scheme = true;
                position += scheme.length();
            }
        }
        int labelEnd = readLabel(text, position);
        address.firstLabelEnd = labelEnd;
        address.hostEnd = labelEnd;
        address.host.append(text.substring(position, labelEnd));
        address.labels = labelEnd - position > MAXIMUM_LABEL_LENGTH ? 0 : 1;
        while (address.labels > 0 && address.labels < MAXIMUM_LABELS) {
            int next = labelEnd + 1;
            if (text.symbolAt(labelEnd) != '.' || !isLabelSymbol(text.symbolAt(next))) {
                next = skipDisguisedDot(text, address, labelEnd);
                if (next < 0) {
                    break;
                }
                address.disguised = true;
            }
            labelEnd = readLabel(text, next);
            if (labelEnd - next > MAXIMUM_LABEL_LENGTH) {
                break;
            }
            address.host.append('.').append(text.substring(next, labelEnd));
            address.labels++;
            address.hostEnd = labelEnd;
        }
        readPortAndPath(text, address);
        return address;
    }

    private static void readPortAndPath(@NonNull FoldedText text, @NonNull Address address) {
        int position = address.hostEnd;
        address.inviteStart = position;
        if (address.spacedInvite && text.symbolAt(position) == ' ') {
            address.inviteStart = position + 1;
            address.path = true;
        } else if (text.symbolAt(position) == ':' && FoldedText.isDigit(text.symbolAt(position + 1))) {
            address.port = true;
        } else if (text.symbolAt(position) == '/' && text.symbolAt(position + 1) != ' ') {
            address.path = true;
        }
    }

    /**
     * Skip a dot that is disguised, such as in "example (dot) com", as long as a common ending follows.
     *
     * @return where the ending starts, or -1 if there is no disguised dot
     */
    private static int skipDisguisedDot(@NonNull FoldedText text, @NonNull Address address, int labelEnd) {
        int position = skipSpaces(text, labelEnd);
        boolean spaced = position > labelEnd;
        char symbol = text.symbolAt(position);
        boolean bracket = symbol == '(' || symbol == '[' || symbol == '{' || symbol == '<';
        if (bracket) {
            position = skipSpaces(text, position + 1);
        }
        String label = address.host.toString();
        boolean discord = address.labels == 1 && label.equals("discord");
        boolean word = false;
        boolean comma = false;
        if (text.symbolAt(position) == '.') {
            position++;
        } else if (matches(text, position, "dot") && !isLabelSymbol(text.symbolAt(position + 3)) && (bracket || spaced)) {
            position += 3;
            word = true;
        } else if (text.symbolAt(position) == ',' && !spaced && !bracket && isLabelSymbol(text.symbolAt(position + 1))) {
            position++;
            comma = true;
        } else if (!discord || !spaced || bracket) {
            return -1;
        } else {
            if (matches(text, position, "gg/")) {
                return position;
            }
            address.spacedInvite = isSpacedInvite(text, address, position);
            return address.spacedInvite ? position : -1;
        }
        int ending = skipSpaces(text, position);
        if (bracket) {
            symbol = text.symbolAt(ending);
            if (symbol != ')' && symbol != ']' && symbol != '}' && symbol != '>') {
                return -1;
            }
            ending = skipSpaces(text, ending + 1);
        } else if (!spaced && ending > position && (!matches(text, ending, "com") || isLabelSymbol(text.symbolAt(ending + 3)))) {
            return -1; // Only a space after the dot, which is how sentences end, though none start with "com"
        }
        if (!isLabelSymbol(text.symbolAt(ending)) || !bracket && word && SENTENCE_WORDS.contains(label)) {
            return -1;
        }
        int end = readLabel(text, ending);
        String name = end - ending > MAXIMUM_LABEL_LENGTH ? "" : text.substring(ending, end);
        if (DISGUISED_ENDINGS.contains(name) && (!name.equals("gg") || discord || bracket || text.symbolAt(end) == '/')) {
            return ending;
        }
        if (!comma && isNumber(name) && isNumber(label.substring(label.lastIndexOf('.') + 1))) {
            return ending; // Part of an IP
        }
        // Part of a longer address, as in "play dot example dot com"
        return bracket && !name.isEmpty() || word && SERVER_NAMES.contains(label) ? ending : -1;
    }

    /**
     * Whether "discord gg" is followed by an invite code rather than more of a sentence, as in "discord gg ez": either it
     * is announced with "join", or the code mixes letters and digits.
     */
    private static boolean isSpacedInvite(@NonNull FoldedText text, @NonNull Address address, int position) {
        if (!matches(text, position, "gg ")) {
            return false;
        }
        String code = text.substring(position + 3, readLabel(text, position + 3));
        if (getPreviousWord(text, address.start).equals("join")) {
            return code.length() >= 4;
        }
        return code.length() >= 5 && code.chars().anyMatch(symbol -> FoldedText.isDigit((char) symbol))
                && code.chars().anyMatch(symbol -> FoldedText.isLetter((char) symbol));
    }

    private static int skipSpaces(@NonNull FoldedText text, int position) {
        // Nobody reads an address with more spaces than this as one
        for (int i = 0; i < 3 && position < text.length() && text.symbolAt(position) == ' '; i++) {
            position++;
        }
        return position;
    }

    private static int readLabel(@NonNull FoldedText text, int position) {
        while (isLabelSymbol(text.symbolAt(position))) {
            position++;
        }
        return position;
    }

    private static boolean isLabelSymbol(char symbol) {
        return FoldedText.isLetterOrDigit(symbol) || symbol == '-' || symbol == '_';
    }

    private static boolean matches(@NonNull FoldedText text, int position, @NonNull String expected) {
        for (int i = 0; i < expected.length(); i++) {
            if (text.symbolAt(position + i) != expected.charAt(i)) {
                return false;
            }
        }
        return true;
    }

    /**
     * Get the path of an address without surrounding slashes, reading no further than a whitelisted path could reach.
     */
    @NonNull
    private static String getPath(@NonNull FoldedText text, @NonNull Address address) {
        if (!address.path && !address.port) {
            return "";
        }
        int end = address.inviteStart;
        while (end - address.inviteStart < MAXIMUM_PATH_LENGTH && text.symbolAt(end) != ' ') {
            end++;
        }
        while (end > address.inviteStart && CLOSING_PUNCTUATION.indexOf(text.symbolAt(end - 1)) >= 0) {
            end--;
        }
        String rest = text.substring(address.inviteStart, end);
        if (!address.spacedInvite) {
            int slash = rest.indexOf('/');
            rest = slash < 0 ? "" : rest.substring(slash);
        }
        return rest.replaceFirst("[?#].*$", "").replaceAll("^/+|/+$", "");
    }

    @NonNull
    private static String getPreviousWord(@NonNull FoldedText text, int position) {
        int end = position;
        while (end > 0 && text.symbolAt(end - 1) == ' ') {
            end--;
        }
        int start = end;
        while (start > 0 && end - start < 10 && text.symbolAt(start - 1) != ' ') {
            start--;
        }
        return text.substring(start, end);
    }

    private static boolean isNumber(@NonNull String value) {
        return !value.isEmpty() && value.chars().allMatch(symbol -> FoldedText.isDigit((char) symbol));
    }

    @SneakyThrows
    private static void loadEndings() {
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(Objects.requireNonNull(
                LinkTextProcessor.class.getResourceAsStream("/filter/domains.txt")), StandardCharsets.UTF_8))) {
            reader.lines().filter(line -> !line.startsWith("#")).flatMap(line -> List.of(line.strip().split("\\s+")).stream()).forEach(ending -> {
                if (ending.endsWith("?")) {
                    UNCLEAR_ENDINGS.add(ending.substring(0, ending.length() - 1));
                } else {
                    CLEAR_ENDINGS.add(ending);
                }
            });
        }
    }

    /**
     * Where a link starts and ends in a folded text, the end being exclusive.
     */
    private record Range(int start, int end) { }

    /**
     * An address as it is being read.
     */
    private static final class Address {
        private final StringBuilder host = new StringBuilder();
        private int start;
        private int firstLabelEnd;
        private int hostEnd;
        private int labels;
        private boolean scheme;
        private boolean port;
        private boolean path;
        private boolean disguised;
        private boolean spacedInvite;
        private int inviteStart;
    }
}
