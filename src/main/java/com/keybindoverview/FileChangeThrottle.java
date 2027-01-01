package com.keybindoverview;

/**
 * Pure-Java throttled file-signature watcher (no Minecraft classes, unit-test friendly).
 * Checks are rate-limited to at least {@code intervalMs} apart so screen ticks never
 * poll the filesystem every frame; clock rollbacks safely re-arm the check window.
 */
public final class FileChangeThrottle {
    public static final long DEFAULT_INTERVAL_MS = 750L;

    private final long intervalMs;
    private long lastCheckMs = Long.MIN_VALUE;
    private boolean initialized = false;
    private boolean lastExists = false;
    private long lastMtime = Long.MIN_VALUE;
    private long lastSize = -1L;

    public FileChangeThrottle(long intervalMs) {
        this.intervalMs = Math.max(100L, intervalMs);
    }

    /** Returns true when enough time has passed to perform a lightweight stat check. */
    public synchronized boolean shouldCheck(long nowMs) {
        if (lastCheckMs == Long.MIN_VALUE || nowMs < lastCheckMs || nowMs - lastCheckMs >= intervalMs) {
            lastCheckMs = nowMs;
            return true;
        }
        return false;
    }

    /** Records the currently observed signature without signalling a change event. */
    public synchronized void sync(boolean exists, long mtime, long size, long nowMs) {
        this.initialized = true;
        this.lastExists = exists;
        this.lastMtime = mtime;
        this.lastSize = size;
        this.lastCheckMs = nowMs;
    }

    /**
     * Updates the observed file signature and returns true only when it differs
     * from the previously recorded state.
     */
    public synchronized boolean updateSignature(boolean exists, long mtime, long size) {
        if (!initialized) {
            initialized = true;
            lastExists = exists;
            lastMtime = mtime;
            lastSize = size;
            return false;
        }
        boolean changed = exists != lastExists || mtime != lastMtime || size != lastSize;
        if (changed) {
            lastExists = exists;
            lastMtime = mtime;
            lastSize = size;
        }
        return changed;
    }

    public synchronized void reset() {
        lastCheckMs = Long.MIN_VALUE;
        initialized = false;
        lastExists = false;
        lastMtime = Long.MIN_VALUE;
        lastSize = -1L;
    }

    public long intervalMs() {
        return intervalMs;
    }
}
