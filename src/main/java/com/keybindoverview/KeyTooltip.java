package com.keybindoverview;

/** Text model shared by every physical keyboard/mouse key, including unbound keys. */
final class KeyTooltip {
    private KeyTooltip() {}

    static String forKey(String fullKeyName, String bindingDetails,
                         String unboundText, String boundClickHint) {
        StringBuilder out = new StringBuilder(fullKeyName == null ? "" : fullKeyName.strip());
        if (bindingDetails == null || bindingDetails.isBlank()) {
            if (!unboundText.isBlank()) out.append('\n').append(unboundText);
        } else {
            if (!boundClickHint.isBlank()) out.append('\n').append(boundClickHint);
            out.append('\n').append(bindingDetails);
        }
        return out.toString();
    }
}
