package com.keybindoverview;

import java.util.List;

/** Pure keyboard-key conflict status and tooltip assembly (shares CoexistenceFilter levels). */
public final class KeyboardConflictSupport {
    public record Item(String groupName, String display, String keyText, CoexistenceFilter.Level level) {}
    public record Labels(String hard, String potential, String soft, String coexistOrNone, String more) {}

    private KeyboardConflictSupport() {}

    public static boolean isHardConflict(CoexistenceFilter.Level level) {
        return level == CoexistenceFilter.Level.HARD;
    }

    public static CoexistenceFilter.Level toLevel(KeybindGroups.ConflictLevel level) {
        return level == null ? CoexistenceFilter.Level.NONE : CoexistenceFilter.Level.valueOf(level.name());
    }

    public static String buildBody(List<Item> items, Labels labels, int maxItems) {
        if (items == null || items.isEmpty()) return "";
        int limit = Math.max(1, maxItems);
        StringBuilder sb = new StringBuilder();
        int shown = Math.min(items.size(), limit);
        for (int i = 0; i < shown; i++) {
            Item it = items.get(i);
            String tag = tagFor(it.level(), items.size() > 1, labels);
            if (i > 0) sb.append('\n');
            if (!tag.isEmpty()) sb.append('[').append(tag).append("] ");
            else sb.append("  ");
            sb.append('[').append(it.groupName()).append("] ").append(it.display())
                    .append(" : ").append(it.keyText());
        }
        if (items.size() > limit) {
            sb.append("\n+").append(items.size() - limit).append(' ').append(labels.more());
        }
        return sb.toString();
    }

    private static String tagFor(CoexistenceFilter.Level level, boolean sharedKey, Labels labels) {
        if (level == null) return "";
        return switch (level) {
            case HARD -> clean(labels.hard());
            case POTENTIAL -> clean(labels.potential());
            case SOFT -> clean(labels.soft());
            case NONE -> sharedKey ? clean(labels.coexistOrNone()) : "";
        };
    }

    private static String clean(String s) {
        if (s == null) return "";
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == 167 && i + 1 < s.length()) { i++; continue; }
            b.append(c);
        }
        return b.toString().trim();
    }
}