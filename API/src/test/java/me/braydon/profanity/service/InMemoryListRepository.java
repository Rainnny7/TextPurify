package me.braydon.profanity.service;

import me.braydon.profanity.model.ProfanityList;
import me.braydon.profanity.repository.ProfanityListRepository;

import java.lang.reflect.Proxy;

/**
 * Stands in for the database, holding only the latest saved list.
 *
 * @author Braydon
 */
final class InMemoryListRepository {
    private volatile ProfanityList saved;

    ProfanityListRepository asRepository() {
        return (ProfanityListRepository) Proxy.newProxyInstance(InMemoryListRepository.class.getClassLoader(),
                new Class[] { ProfanityListRepository.class }, (proxy, method, arguments) -> switch (method.getName()) {
                    case "getProfanityList" -> saved;
                    case "save" -> saved = (ProfanityList) arguments[0];
                    default -> throw new UnsupportedOperationException(method.getName());
                });
    }
}
