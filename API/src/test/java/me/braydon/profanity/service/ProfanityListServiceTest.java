package me.braydon.profanity.service;

import com.google.gson.Gson;
import me.braydon.profanity.common.ContentTag;
import me.braydon.profanity.common.Language;
import me.braydon.profanity.exception.impl.BadRequestException;
import me.braydon.profanity.model.ProfanityList;
import me.braydon.profanity.model.input.admin.AddWordsInput;
import me.braydon.profanity.model.input.admin.ProfanityListInput;
import me.braydon.profanity.model.input.admin.RemoveWordInput;
import me.braydon.profanity.repository.ProfanityListRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * @author Braydon
 */
class ProfanityListServiceTest {
    private ProfanityListRepository repository;
    private ProfanityListService service;

    @BeforeEach
    void setUp() {
        repository = new InMemoryListRepository().asRepository();
        FiltrationService filtrationService = new FiltrationService(repository);
        filtrationService.reloadList(new ProfanityList("primary", List.of("wildnetwork.net"), new HashMap<>(), new HashMap<>()));
        service = new ProfanityListService(repository, filtrationService);
    }

    @Test
    void keepsEveryChangeMadeAtTheSameTime() {
        IntStream.range(0, 200).parallel().forEach(i -> service.addWords(addInput("word" + i)));
        assertEquals(200, service.getWords(ContentTag.VULGAR, Language.ENGLISH, null).size());
        assertEquals(200, repository.getProfanityList().getProfaneWords().get(ContentTag.VULGAR).get(Language.ENGLISH).size());
    }

    @Test
    void refusesTermsThatCantBeUsed() {
        for (String term : List.of("", " ", "a", "!!!", "\u200B")) {
            assertThrows(BadRequestException.class, () -> service.addWords(addInput(term)), term);
        }
        assertThrows(BadRequestException.class, () -> service.replaceList(replaceInput("{profaneWords:{VULGAR:{ENGLISH:[null]}},profanePhrases:{}}")));
        assertThrows(BadRequestException.class, () -> service.replaceList(replaceInput("{profaneWords:{VULGAR:null},profanePhrases:{}}")));
    }

    @Test
    void removesPhrasesAndTermsStoredWithACommaOrCapitals() {
        service.addWords(addInput("two  words,"));
        assertEquals(List.of("two words"), service.getWords(ContentTag.VULGAR, Language.ENGLISH, AddWordsInput.EntryType.PHRASE));
        service.removeWord(removeInput("Two Words"));
        repository.save(new ProfanityList("primary", List.of(), new HashMap<>(Map.of(ContentTag.VULGAR,
                new HashMap<>(Map.of(Language.ENGLISH, List.of("Old,"))))), new HashMap<>()));
        service.reloadFromDatabase();
        service.removeWord(removeInput("old"));
        assertEquals(List.of(), service.getWords(ContentTag.VULGAR, Language.ENGLISH, null));
        assertThrows(BadRequestException.class, () -> service.removeWord(removeInput("old")));
    }

    @Test
    void replacingTheListKeepsLinksThatAreNotGiven() {
        service.replaceList(replaceInput("{profaneWords:{},profanePhrases:{}}"));
        assertEquals(List.of("wildnetwork.net"), service.getWhitelistedLinks());
        service.replaceList(replaceInput("{whitelistedLinks:[],profaneWords:{},profanePhrases:{}}"));
        assertEquals(List.of(), service.getWhitelistedLinks());
    }

    private static AddWordsInput addInput(String term) {
        return new Gson().fromJson("{tag:VULGAR,language:ENGLISH,terms:[\"" + term + "\"]}", AddWordsInput.class);
    }

    private static RemoveWordInput removeInput(String term) {
        return new Gson().fromJson("{tag:VULGAR,language:ENGLISH,term:\"" + term + "\"}", RemoveWordInput.class);
    }

    private static ProfanityListInput replaceInput(String json) {
        return new Gson().fromJson(json, ProfanityListInput.class);
    }
}
