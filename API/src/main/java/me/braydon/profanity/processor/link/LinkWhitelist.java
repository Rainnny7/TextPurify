package me.braydon.profanity.processor.link;

import lombok.NonNull;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * The links that players may share. A host on its own allows everything on it and its subdomains, while an entry with a
 * path, such as "discord.gg/example", only allows that path: the host is shared, so allowing all of it would allow
 * everyone else's invites too.
 *
 * @author Braydon
 */
final class LinkWhitelist {
    /**
     * The allowed paths per host, where an empty path allows everything.
     */
    private final Map<String, Set<String>> paths = new HashMap<>();

    LinkWhitelist(@NonNull List<String> links) {
        for (String link : links) {
            if (link == null) {
                continue;
            }
            String address = link.strip().toLowerCase(Locale.ROOT).replaceFirst("^https?://", "").replaceFirst("^www\\.", "");
            String host = address.replaceFirst("[/:].*$", "");
            if (!host.isEmpty()) {
                paths.computeIfAbsent(host, _ -> new HashSet<>()).add(toPath(address));
            }
        }
    }

    /**
     * Whether a link is allowed by an entry for its host or one of its parent domains.
     *
     * @param host the host of the link
     * @param path the path of the link without slashes around it, empty when it has none
     */
    boolean contains(@NonNull String host, @NonNull String path) {
        if (allows(host, path)) {
            return true;
        }
        if (Character.isDigit(host.charAt(host.length() - 1))) { // An IP has no parent domains
            return false;
        }
        for (int dot = host.indexOf('.'); dot >= 0; dot = host.indexOf('.', dot + 1)) {
            if (allows(host.substring(dot + 1), path)) {
                return true;
            }
        }
        return false;
    }

    private boolean allows(@NonNull String host, @NonNull String path) {
        Set<String> allowed = paths.get(host);
        if (allowed == null) {
            return false;
        }
        // A host without a path leads nowhere in particular
        if (path.isEmpty() || allowed.contains("")) {
            return true;
        }
        return allowed.stream().anyMatch(prefix -> path.equals(prefix) || path.startsWith(prefix + "/"));
    }

    /**
     * Get the path of an address, without its host, port, query or surrounding slashes.
     */
    @NonNull
    private static String toPath(@NonNull String address) {
        int slash = address.indexOf('/');
        return slash < 0 ? "" : address.substring(slash).replaceFirst("[?#].*$", "").replaceAll("^/+|/+$", "");
    }
}
