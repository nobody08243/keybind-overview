package com.keybindoverview;

import java.util.List;

/** Immutable evidence-backed built-in rule. User-created rules only use the pair portion. */
public record CoexistenceRule(
        String id,
        CoexistencePair pair,
        String category,
        String reasonKey,
        String contextKey,
        String sourceVersion,
        List<Evidence> evidence) {

    public CoexistenceRule {
        if (id == null || id.isBlank() || id.length() > 256) {
            throw new IllegalArgumentException("Invalid rule ID");
        }
        category = nonNull(category);
        reasonKey = nonNull(reasonKey);
        contextKey = nonNull(contextKey);
        sourceVersion = nonNull(sourceVersion);
        evidence = evidence == null ? List.of() : List.copyOf(evidence);
    }

    private static String nonNull(String value) {
        return value == null ? "" : value;
    }

    /** Fixed source location, stored as data rather than runtime logic. */
    public record Evidence(String repository, String commit, String file, String method, int line) {
        public Evidence {
            repository = nonNull(repository);
            commit = nonNull(commit);
            file = nonNull(file);
            method = nonNull(method);
        }
    }
}
