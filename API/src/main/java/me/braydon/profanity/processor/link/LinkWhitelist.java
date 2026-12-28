package me.braydon.profanity.processor.link;

import lombok.NonNull;

import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * The hosts that players may link to. An entry also covers its subdomains.
 *
 * @author Braydon
 */
final class LinkWhitelist {
    private final Set<String> hosts = new HashSet<>();

    LinkWhitelist(@NonNull List<String> links) {
        for (String link : links) {
            String host = link == null ? "" : toHost(link);
            if (!host.isEmpty()) {
                hosts.add(host);
            }
        }
    }

    /**
     * Whether a host or one of its parent domains is whitelisted.
     */
    boolean contains(@NonNull String host) {
        if (hosts.contains(host)) {
            return true;
        }
        if (Character.isDigit(host.charAt(host.length() - 1))) { // An IP has no parent domains
            return false;
        }
        for (int dot = host.indexOf('.'); dot >= 0; dot = host.indexOf('.', dot + 1)) {
            if (hosts.contains(host.substring(dot + 1))) {
                return true;
            }
        }
        return false;
    }

    /**
     * Reduce a link to its host.
     */
    @NonNull
    private static String toHost(@NonNull String link) {
        return link.strip().toLowerCase(Locale.ROOT).replaceFirst("^https?://", "").replaceFirst("[/:].*$", "").replaceFirst("^www\\.", "");
    }
}
