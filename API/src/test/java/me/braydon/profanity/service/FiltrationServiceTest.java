package me.braydon.profanity.service;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import lombok.SneakyThrows;
import me.braydon.profanity.common.ContentTag;
import me.braydon.profanity.common.Language;
import me.braydon.profanity.model.ProfanityList;
import me.braydon.profanity.model.input.ContentProcessInput;
import me.braydon.profanity.model.response.ContentProcessResponse;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTimeout;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Filters text with the default word list, as a client would.
 *
 * @author Braydon
 */
class FiltrationServiceTest {
    private static final FiltrationService SERVICE = new FiltrationService(new InMemoryListRepository().asRepository());

    @BeforeAll @SneakyThrows
    static void loadDefaultList() {
        Map<ContentTag, Map<Language, List<String>>> words = new HashMap<>();
        JsonObject content = JsonParser.parseString(Files.readString(Path.of("../lists/english.json"))).getAsJsonObject();
        for (String key : content.keySet()) {
            words.put(ContentTag.valueOf(key.toUpperCase()), Map.of(Language.ENGLISH,
                    content.getAsJsonArray(key).asList().stream().map(JsonElement::getAsString).toList()));
        }
        SERVICE.reloadList(new ProfanityList("primary", List.of("https://www.wildnetwork.net/", "https://discord.gg/WildPrison"), words, new HashMap<>()));
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "fag", "KYS!!!", "k.y.s", "k y s", "k . y . s", "k•y•s", "kkys", "kyyys", "ky5", "l<ys", "|<ys", "_kys_", "(kys)",
            "n i g g e r", "ngger", "ngga", "fggot", "n.i.g.g.e.r", "nnigger", "niggerrr", "NiGgEr", "ni99er", "n1663r", "n|gger", "nlgger", "f@g", "$exslave", "@nalsex",
            "n\u200Bigger", "nig\u200Dger", "nig\u00ADger", "n\u0456gger", "nigg\u0435r", "ｎｉｇｇｅｒ", "n\u00EDgger", "ni\u0301gger", "ⓝⓘⓖⓖⓔⓡ",
            "\uD835\uDC27\uD835\uDC22\uD835\uDC20\uD835\uDC20\uD835\uDC1E\uD835\uDC2B", "\uD83C\uDD5A\uD83C\uDD68\uD83C\uDD62",
            "xniggerx", "nigger123", "niggerlover", "r a p e", "2 girls 1 cup",
            "kill yourself", "killyourself", "kill_yourself", "k1ll y0urs3lf", "kill   yourself", "kill y o u r s e l f", "kill ur self", "go kill your self",
            "\u0130 kys", "\u0130\u0130\u0130\u0130 go kill yourself"
    })
    void findsDisguisedTerms(String text) {
        assertTrue(filter(text).isContainsProfanity(), text);
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "read the faq", "check the FAQs page", "raccoon assassin skin", "my raccoon assets", "dont blow just yet", "blow jungle leaves away",
            "guitar baby shark", "white powered rail", "white powerful beacon", "upskill yourself", "that jerk offered 5 diamonds", "kkkkk",
            "he is from Niger", "the therapist", "a grape on the drapes", "pakistan", "maine coon", "night knight", "snigger", "sniggering", "niggardly",
            "retardant", "spices", "download pack1", "nice pack!", "the best rapper", "play a b c d e f g", "press w a s d", "f a g e d", "#fa6055", "u.s.a",
            "wait...what", "p.s. hi", "$5.00", "a/b and/or", "3.5k", "50% off", "-----", "!!!!!", "...", "\uD83D\uDE00\uD83D\uDE00"
    })
    void leavesOrdinaryTextAlone(String text) {
        assertFalse(filter(text).isContainsProfanity(), () -> text + " " + filter(text).getMatched());
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "example.com", "http://example.zz", "https://example.com/some/path?query=1", "www.example.org", "example . com", "example .com", "example. com",
            "example(dot)com", "example [.] com", "example dot com", "play dot example dot com", "example,com", "example\u3002com", "example\u2024com",
            "discord.gg/abc", "discord gg/abc", "discord .gg/abc", "dsc.gg/x", "play.example.me", "mc.example.xyz:25565", "join example.fun",
            "51.81.20.5", "51 . 81 . 20 . 5", "1.2.3.4:25565", "http://1.2.3.4", "xn--abc.com", "foo_bar.com", "ex\u0430mple.com", "\u0435xample.\u0441om",
            "e\u200Bxample.com", "\u0130\u0130 join example.com", "evil.com/wildnetwork.net", "wildnetwork.net.evil.com", "http://wildnetwork.net:x@evil.com",
            "wildnetwork.net evil.com", "evilwildnetwork.net", "discord.gg/abc123", "discord (dot) gg/abc123", "discord.gg/wildprisonfake",
            "discord gg abc123", "join discord gg abcdef", "p l a y . c o o l s e r v e r . n e t", "join m c . e x a m p l e . c o m now"
    })
    void findsLinks(String text) {
        assertEquals(List.of(ContentTag.ADVERTISEMENT), filter(text).getTags(), text);
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "ok.thanks", "yes.but why", "hello.how are you", "lol.i know", "edit config.yml", "run minecraft.exe", "gg.wp", "brb.food", "use node.js",
            "1.21.4 is out", "version 1.20.10.1", "e.g. this", "i.e. that", "mr.smith", "cool?yes", "look at the dot com", "100,200,30,40", "at 127.0.0.1",
            "wildnetwork.net", "https://store.wildnetwork.net/ranks", "WWW.WildNetwork.net", "discord.gg/WildPrison",
            "appeal at https://discord.gg/wildprison.", "discord gg ez", "my discord gg wp guys", "a b c . d e f g h", "i . a m . h e r e"
    })
    void leavesTextThatIsNoLinkAlone(String text) {
        assertFalse(filter(text).isContainsProfanity(), () -> text + " " + filter(text).getMatched());
    }

    @Test
    void censorsInPlace() {
        ContentProcessResponse response = filter("\n\n KYS!! \uD83D\uDE00 n\u200Bigger, see http://spam.com. \n");
        assertEquals("\n\n ***!! \uD83D\uDE00 *******, see ***************. \n", response.getReplacement());
        assertEquals(List.of("KYS", "n\u200Bigger", "http://spam.com"), response.getMatched());
    }

    @Test
    void onlyIgnoresGivenTags() {
        ContentProcessInput input = input("kys at example.com, nazi");
        input.setIgnoredTags(Arrays.asList(ContentTag.ADVERTISEMENT, ContentTag.SELF_HARM, null));
        assertEquals(List.of("nazi"), SERVICE.process(input).getMatched());
    }

    @Test
    void scoresBySeverity() {
        assertEquals(0D, filter("hello").getScore());
        assertEquals(0.5D, filter("example.com").getScore());
        assertEquals(0.9D, filter("kys").getScore());
        assertEquals(0.9D, filter("a slur can't hide in a long message, nigger, " + "no matter how long ".repeat(50)).getScore());
        assertEquals(0.95D, filter("kys at example.com").getScore());
        assertEquals(1D, filter("kys kys kys kys").getScore());
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "a", "!", "a.", "a!", "a ", "nigger", "n!", "ni", "gg", "g.", "l<", "https://", "http://a.b/", "wildnetwork.net/", "a.b.zz/", "a dot ", "( . ) ",
            "kill your ", "a . ", "discord gg ", "1.2.3.4.", "\u0130", "\uFDFA", "\uD835\uDC27", "\uD83D", "\u0301", "k y s ", "one guy one ", "faq", "www."
    })
    void staysFastForAnyInput(String part) {
        String text = part.repeat(150_000 / part.length());
        ContentProcessResponse[] response = new ContentProcessResponse[1];
        assertTimeout(Duration.ofSeconds(2L), () -> response[0] = filter(text));
        assertEquals(text.length(), response[0].getReplacement().length());
    }

    @Test
    void filtersWhileTheListChanges() {
        ProfanityList list = SERVICE.getProfanityList();
        IntStream.range(0, 2000).parallel().forEach(i -> {
            if (i % 50 == 0) {
                SERVICE.reloadList(list);
            }
            assertEquals(List.of("kys"), filter("kys " + i).getMatched());
        });
    }

    private static ContentProcessResponse filter(String text) {
        return SERVICE.process(input(text));
    }

    private static ContentProcessInput input(String text) {
        ContentProcessInput input = new ContentProcessInput();
        input.setContent(text);
        input.setIgnoredTags(new ArrayList<>());
        return input;
    }
}
