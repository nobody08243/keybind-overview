package com.keybindoverview;

import java.util.ArrayDeque;
import java.util.Deque;

/** Bounded in-memory LIFO undo stack for session-scoped coexistence snapshots. */
public final class CoexistenceUndoStack<T> {
    private final int limit;
    private final Deque<T> stack = new ArrayDeque<>();

    public CoexistenceUndoStack(int limit) {
        this.limit = Math.max(1, limit);
    }

    public void push(T snapshot) {
        if (snapshot == null) return;
        stack.push(snapshot);
        while (stack.size() > limit) stack.removeLast();
    }

    public T pop() {
        return stack.pollFirst();
    }

    public boolean canUndo() {
        return !stack.isEmpty();
    }

    public int size() {
        return stack.size();
    }

    public void clear() {
        stack.clear();
    }
}
