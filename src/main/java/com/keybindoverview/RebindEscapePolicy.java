package com.keybindoverview;

/** Escape is owned by an open rebind capture, even while its old close transition exists. */
public final class RebindEscapePolicy {
    public enum Action { NONE, CANCEL_CAPTURE, CLOSE_SCREEN }

    private RebindEscapePolicy() {}

    public static Action onEscape(boolean captureOpen) {
        return captureOpen ? Action.CANCEL_CAPTURE : Action.CLOSE_SCREEN;
    }
}
