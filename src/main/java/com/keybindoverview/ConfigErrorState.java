package com.keybindoverview;

/**
 * Pure state holder for the keybindoverview.json parse/type error banner (1.6.12 #4).
 * Any successful save clears the error and stamps lastSavedAtMs so a late/stale error
 * notification from before that save cannot resurrect it on screen.
 */
public final class ConfigErrorState {
    public static final long DEFAULT_TTL_MS = 10L * 60L * 1000L;

    private String code;
    private String detail;
    private long atMs;
    private long lastSavedAtMs;

    public synchronized void record(String code, String detail, long nowMs) {
        if (code == null) return;
        if (lastSavedAtMs > 0L && nowMs < lastSavedAtMs) return; // stale event from before a clean save
        this.code = code;
        this.detail = detail;
        this.atMs = nowMs;
    }

    public synchronized void clearCurrent() {
        this.code = null;
        this.detail = null;
        this.atMs = 0L;
    }

    public synchronized void markSaved(long nowMs) {
        this.code = null;
        this.detail = null;
        this.atMs = 0L;
        this.lastSavedAtMs = Math.max(this.lastSavedAtMs, nowMs);
    }

    public synchronized String codeAt(long nowMs, long ttlMs) {
        if (code != null && atMs > 0L && ttlMs >= 0L && nowMs - atMs > ttlMs) {
            clearCurrent();
        }
        return code;
    }

    public synchronized String detail() { return detail; }
    public synchronized long lastSavedAtMs() { return lastSavedAtMs; }
}