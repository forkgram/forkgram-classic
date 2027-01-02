package org.telegram.messenger.forkgram;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.Set;
import java.util.List;
import java.util.Locale;

/** Local presentation-only keyword matching. The original message remains untouched. */
public final class KeywordFilter {
    public static final String WORDS = "classicKeywordFilterWords";
    public static final String GROUPS = "classicKeywordFilterGroups";
    public static final String CHANNELS = "classicKeywordFilterChannels";
    public static final String PRIVATE = "classicKeywordFilterPrivate";

    private final List<String> terms;
    private final boolean groups, channels, privateChats;

    public KeywordFilter(String text, boolean groups, boolean channels, boolean privateChats) {
        this.groups = groups;
        this.channels = channels;
        this.privateChats = privateChats;
        LinkedHashSet<String> unique = new LinkedHashSet<>();
        if (text != null) {
            for (String line : text.split("[,\\r\\n]+")) {
                String term = normalize(line.trim());
                if (!term.isEmpty()) unique.add(term);
            }
        }
        terms = Collections.unmodifiableList(new ArrayList<>(unique));
    }

    private static String normalize(String value) {
        return Normalizer.normalize(value.toLowerCase(Locale.ROOT), Normalizer.Form.NFC);
    }

    public boolean isEnabled() {
        return !terms.isEmpty() && (groups || channels || privateChats);
    }

    public boolean matches(String text, boolean group, boolean channel, boolean privateChat) {
        if (!(group && groups || channel && channels || privateChat && privateChats)
                || terms.isEmpty() || text == null || text.isEmpty()) {
            return false;
        }
        String normalized = normalize(text);
        for (String term : terms) {
            if (normalized.contains(term)) return true;
        }
        return false;
    }

    public interface Entry<T> {
        boolean matches(T value);
        boolean eligible(T value);
        long dialogId(T value);
        long groupId(T value);
    }

    /** Return input itself when unchanged, otherwise a render-only snapshot. */
    public <T> ArrayList<T> project(ArrayList<T> input, Entry<T> entry) {
        if (!isEnabled()) return input;
        HashMap<Long, Set<Long>> hiddenAlbums = new HashMap<>();
        Set<T> hidden = Collections.newSetFromMap(new IdentityHashMap<>());
        for (T item : input) {
            if (!entry.matches(item)) continue;
            hidden.add(item);
            if (entry.groupId(item) != 0) {
                hiddenAlbums.computeIfAbsent(entry.dialogId(item), key -> new HashSet<>()).add(entry.groupId(item));
            }
        }
        if (hidden.isEmpty()) return input;
        ArrayList<T> visible = new ArrayList<>(input.size());
        for (T item : input) {
            Set<Long> albums = hiddenAlbums.get(entry.dialogId(item));
            if (hidden.contains(item) || albums != null && albums.contains(entry.groupId(item))
                    && entry.eligible(item)) continue;
            visible.add(item);
        }
        return visible;
    }

    public static <T> boolean shouldAlert(boolean requested, ArrayList<T> original, ArrayList<T> visible,
                                          List<T> delayed, boolean newerStory) {
        if (!requested || original == visible || original.isEmpty() || visible.contains(original.get(0))) {
            return requested;
        }
        if (newerStory) return true;
        for (T item : delayed) {
            if (visible.contains(item)) return true;
        }
        return false;
    }

    public boolean sameAs(KeywordFilter other) {
        return other != null && groups == other.groups && channels == other.channels
                && privateChats == other.privateChats && terms.equals(other.terms);
    }
}
