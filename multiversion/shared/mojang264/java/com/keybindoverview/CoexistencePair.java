package com.keybindoverview;

import java.util.Objects;

/** A stable, unordered pair of binding rule IDs. */
public record CoexistencePair(String firstId, String secondId) implements Comparable<CoexistencePair> {
    public CoexistencePair {
        firstId = validId(firstId);
        secondId = validId(secondId);
        if (firstId.equals(secondId)) throw new IllegalArgumentException("A rule needs two different IDs");
        if (secondId.compareTo(firstId) < 0) {
            String swap = firstId;
            firstId = secondId;
            secondId = swap;
        }
    }

    public static CoexistencePair of(String firstId, String secondId) {
        return new CoexistencePair(firstId, secondId);
    }

    /** Null instead of an exception for IDs read from untrusted JSON. */
    public static CoexistencePair safe(String firstId, String secondId) {
        try {
            return new CoexistencePair(firstId, secondId);
        } catch (RuntimeException e) {
            return null;
        }
    }

    public static CoexistencePair parse(String key) {
        Objects.requireNonNull(key, "key");
        int split = key.indexOf('\u0000');
        if (split <= 0 || split != key.lastIndexOf('\u0000') || split == key.length() - 1) {
            throw new IllegalArgumentException("Invalid coexistence pair key");
        }
        return new CoexistencePair(key.substring(0, split), key.substring(split + 1));
    }

    private static String validId(String id) {
        Objects.requireNonNull(id, "id");
        if (id.isBlank() || id.length() > 512 || !id.equals(id.trim())) {
            throw new IllegalArgumentException("Invalid binding rule ID");
        }
        for (int i = 0; i < id.length(); i++) {
            if (Character.isISOControl(id.charAt(i))) {
                throw new IllegalArgumentException("Control character in binding rule ID");
            }
        }
        return id;
    }

    /** Unambiguous because IDs cannot contain control characters. */
    public String key() {
        return firstId + "\u0000" + secondId;
    }

    public boolean contains(String id) {
        return firstId.equals(id) || secondId.equals(id);
    }

    public String other(String id) {
        return firstId.equals(id) ? secondId : secondId.equals(id) ? firstId : null;
    }

    @Override
    public int compareTo(CoexistencePair other) {
        int a = firstId.compareTo(other.firstId);
        return a != 0 ? a : secondId.compareTo(other.secondId);
    }
}
