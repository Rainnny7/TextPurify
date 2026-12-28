package me.braydon.profanity.model;

import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NonNull;
import me.braydon.profanity.common.ContentTag;
import me.braydon.profanity.common.Language;
import org.springframework.data.annotation.Id;

import java.util.List;
import java.util.Map;

/**
 * A list of profane words and
 * phrases for each language.
 *
 * @author Braydon
 */
@AllArgsConstructor @Getter
public final class ProfanityList {
    @Id @NonNull private final String id;

    /**
     * The links that are whitelisted from the filter.
     */
    @NonNull private final List<String> whitelistedLinks;

    /**
     * Profane words per tag and language.
     */
    @NonNull private final Map<ContentTag, Map<Language, List<String>>> profaneWords;

    /**
     * Profane phrases per tag and language.
     */
    @NonNull private final Map<ContentTag, Map<Language, List<String>>> profanePhrases;

    /**
     * Get this list with the words and phrases of another one, keeping the whitelisted links.
     */
    @NonNull
    public ProfanityList withTermsOf(@NonNull ProfanityList other) {
        return new ProfanityList(id, whitelistedLinks, other.getProfaneWords(), other.getProfanePhrases());
    }
}
