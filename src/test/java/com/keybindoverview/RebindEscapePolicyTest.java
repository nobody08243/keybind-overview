package com.keybindoverview;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class RebindEscapePolicyTest {
    @Test
    void openCaptureOwnsEscapeBeforeAnyTransitionOrParentClose() {
        assertEquals(RebindEscapePolicy.Action.CANCEL_CAPTURE, RebindEscapePolicy.onEscape(true));
        assertEquals(RebindEscapePolicy.Action.CLOSE_SCREEN, RebindEscapePolicy.onEscape(false));
    }
}
