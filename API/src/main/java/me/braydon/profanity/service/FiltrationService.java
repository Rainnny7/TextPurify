package me.braydon.profanity.service;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import jakarta.annotation.PostConstruct;
import lombok.NonNull;
import lombok.SneakyThrows;
import lombok.extern.log4j.Log4j2;
import me.braydon.profanity.TextPurifyAPI;
import me.braydon.profanity.common.ContentTag;
import me.braydon.profanity.common.Language;
import me.braydon.profanity.model.FilterContext;
import me.braydon.profanity.model.ProfanityList;
import me.braydon.profanity.model.input.ContentProcessInput;
import me.braydon.profanity.model.response.ContentProcessResponse;
import me.braydon.profanity.processor.ContentMatch;
import me.braydon.profanity.processor.TextProcessor;
import me.braydon.profanity.processor.link.LinkTextProcessor;
import me.braydon.profanity.processor.term.TermTextProcessor;
import me.braydon.profanity.processor.text.FoldedText;
import me.braydon.profanity.repository.ProfanityListRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.io.InputStreamReader;
import java.io.Reader;
import java.net.URI;
import java.net.URLConnection;
import java.nio.charset.StandardCharsets;
import java.util.*;

/**
 * This service is responsible
 * for filtering text content.
 *
 * @author Braydon
 */
@Service @Log4j2(topic = "Filtration Service")
public final class FiltrationService {
    /**
     * How much each match after the first adds to the score.
     */
    private static final double SCORE_PER_EXTRA_MATCH = 0.05D;

    private static final int DOWNLOAD_TIMEOUT_MILLIS = 10_000;

    /**
     * The profanity list repository to use.
     */
    @NonNull private final ProfanityListRepository profanityListRepository;

    /**
     * The profanity list in use and the processors built from it, replaced as one.
     */
    private volatile ActiveList activeList;

    @Autowired
    public FiltrationService(@NonNull ProfanityListRepository profanityListRepository) {
        this.profanityListRepository = profanityListRepository;
    }

    /**
     * Populate the database with
     * default lists if empty.
     */
    @PostConstruct
    public void populateDefaults() {
        long before = System.currentTimeMillis();

        if (reloadFromDatabase() != null) {
            log.info("Loaded lists in {}ms", System.currentTimeMillis() - before);
            return;
        }
        reloadList(profanityListRepository.save(new ProfanityList("primary", new ArrayList<>(), new HashMap<>(), new HashMap<>())
                .withTermsOf(downloadDefaults())));
        log.info("Downloaded lists in {}ms", System.currentTimeMillis() - before);
    }

    /**
     * Download the default words and phrases from GitHub, without saving them.
     *
     * @return the default list, without whitelisted links
     */
    @NonNull @SneakyThrows
    public ProfanityList downloadDefaults() {
        log.info("Downloading pre-made lists...");

        Map<ContentTag, Map<Language, List<String>>> profaneWords = new HashMap<>();
        Map<ContentTag, Map<Language, List<String>>> profanePhrases = new HashMap<>();
        for (Language lang : Language.values()) {
            URLConnection connection = URI.create("https://raw.githubusercontent.com/Rainnny7/TextPurify/master/lists/"
                    + lang.name().toLowerCase(Locale.ROOT) + ".json").toURL().openConnection();
            connection.setConnectTimeout(DOWNLOAD_TIMEOUT_MILLIS);
            connection.setReadTimeout(DOWNLOAD_TIMEOUT_MILLIS);
            JsonObject content;
            try (Reader reader = new InputStreamReader(connection.getInputStream(), StandardCharsets.UTF_8)) {
                content = TextPurifyAPI.GSON.fromJson(reader, JsonObject.class);
            }
            for (String key : content.keySet()) {
                ContentTag tag = ContentTag.valueOf(key.toUpperCase(Locale.ROOT));
                for (JsonElement item : content.getAsJsonArray(key)) {
                    String element = item.getAsString();
                    Map<ContentTag, Map<Language, List<String>>> target = element.contains(" ")
                            ? profanePhrases : profaneWords;
                    target.computeIfAbsent(tag, $ -> new HashMap<>())
                            .computeIfAbsent(lang, $ -> new ArrayList<>())
                            .add(element);
                }
            }
        }
        return new ProfanityList("primary", new ArrayList<>(), profaneWords, profanePhrases);
    }

    /**
     * Use the given profanity list from now on. Requests in progress finish with the old one.
     *
     * @param list the list to load
     */
    public void reloadList(@NonNull ProfanityList list) {
        activeList = new ActiveList(list, List.of(new TermTextProcessor(list), new LinkTextProcessor(list.getWhitelistedLinks())));
    }

    /**
     * Reload the in-memory profanity list from MongoDB.
     *
     * @return the loaded list, or null if missing
     */
    public ProfanityList reloadFromDatabase() {
        ProfanityList list = profanityListRepository.getProfanityList();
        if (list != null) {
            reloadList(list);
        }
        return list;
    }

    /**
     * Get the current in-memory profanity list.
     *
     * @return the profanity list
     */
    public ProfanityList getProfanityList() {
        ActiveList current = activeList;
        return current == null ? null : current.list();
    }

    /**
     * Filter the content in the given input.
     *
     * @param input the input to filter
     * @return the response from filtering the content
     */
    @NonNull
    public ContentProcessResponse process(@NonNull ContentProcessInput input) {
        String content = input.getContent();
        List<ContentMatch> matches = new ArrayList<>();
        ActiveList current = activeList;
        if (current != null) {
            FoldedText text = new FoldedText(content);
            Set<ContentTag> ignoredTags = EnumSet.noneOf(ContentTag.class);
            if (input.getIgnoredTags() != null) {
                input.getIgnoredTags().stream().filter(Objects::nonNull).forEach(ignoredTags::add);
            }
            for (TextProcessor textProcessor : current.processors()) {
                textProcessor.process(text, ignoredTags, matches);
            }
            matches.sort(Comparator.comparingInt(ContentMatch::start));
        }

        // Censor in place, so the replacement always lines up with the content
        String replacement = content;
        List<String> matched = new ArrayList<>(matches.size());
        Set<ContentTag> tags = EnumSet.noneOf(ContentTag.class);
        if (!matches.isEmpty()) {
            char[] censored = content.toCharArray();
            for (ContentMatch match : matches) {
                matched.add(content.substring(match.start(), match.end()));
                tags.add(match.tag());
                Arrays.fill(censored, match.start(), match.end(), input.getReplaceChar());
            }
            replacement = new String(censored);
        }

        FilterContext context = input.getFilterContext();
        return new ContentProcessResponse(!matched.isEmpty(), content, replacement, matched,
                new ArrayList<>(tags), calculateScore(tags, matched.size()), context.isEmpty() ? null : context);
    }

    /**
     * Calculate a 0-1 score representing how severe the content is.
     * <p>
     * This starts at the severity of the worst tag and rises with
     * each further match. The length of the content doesn't matter,
     * so a slur can't be hidden in a long message.
     * </p>
     *
     * @param tags the tags of the matches
     * @param matches the amount of matches
     */
    static double calculateScore(@NonNull Set<ContentTag> tags, int matches) {
        double severity = 0D;
        for (ContentTag tag : tags) {
            severity = Math.max(severity, tag.getSeverity());
        }
        return severity == 0D ? 0D : Math.min(Math.round((severity + (matches - 1) * SCORE_PER_EXTRA_MATCH) * 1000D) / 1000D, 1D);
    }

    /**
     * A profanity list with the processors built from it.
     */
    private record ActiveList(@NonNull ProfanityList list, @NonNull List<TextProcessor> processors) { }
}
