package com.keybindoverview;

import java.util.ArrayDeque;
import java.util.Deque;

/** Bounded LIFO history with explicit availability, shared by bindings and catalog edits. */
public final class UndoHistory<T> {
    private final int limit;
    private final Deque<T> entries = new ArrayDeque<>();

    public UndoHistory(int limit) {
        if (limit < 1) throw new IllegalArgumentException("limit must be positive");
        this.limit = limit;
    }

    public boolean canUndo() { return !entries.isEmpty(); }
    public int size() { return entries.size(); }
    public T peek() { return entries.peek(); }

    public void push(T entry) {
        if (entry == null) throw new IllegalArgumentException("entry");
        entries.push(entry);
        while (entries.size() > limit) entries.removeLast();
    }

    public T pop() { return entries.isEmpty() ? null : entries.pop(); }
    public void clear() { entries.clear(); }
}
