package com.keybindoverview;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AnimTest {
    @Test
    void dampingIsFrameRateIndependent() {
        float oneFrame = Anim.damp(0f, 1f, 20f, 0.1f);
        float twoFrames = Anim.damp(Anim.damp(0f, 1f, 20f, 0.05f), 1f, 20f, 0.05f);
        assertEquals(oneFrame, twoFrames, 0.00001f);
        assertEquals(1f, Anim.damp(0f, 1f, 0f, 0.1f));
        assertEquals(0f, Anim.damp(0f, 1f, 20f, 0f));
    }

    @Test
    void channelSupportsRetargetingAndSettledFrames() {
        Anim.Channel channel = new Anim.Channel(0f, 1000L);
        float half = channel.update(1f, 1050L, 20f);
        assertTrue(half > 0f && half < 1f);
        assertEquals(half, channel.update(1f, 1050L, 20f));
        float reversed = channel.update(0f, 1100L, 20f);
        assertTrue(reversed < half);
        channel.snap(0.25f, 1200L);
        assertEquals(0.25f, channel.update(0.25f, 1300L, 20f));
    }

    @Test
    void pulseAndMessageWindowUseRealTime() {
        assertEquals(0f, Anim.pulse(0L, 1400L), 0.00001f);
        assertEquals(1f, Anim.pulse(700L, 1400L), 0.00001f);
        assertEquals(0f, Anim.pulse(1400L, 1400L), 0.00001f);
        assertEquals(0f, Anim.window(99L, 100L, 500L, 100L, 100L));
        assertEquals(1f, Anim.window(300L, 100L, 500L, 100L, 100L));
        assertEquals(0f, Anim.window(500L, 100L, 500L, 100L, 100L));
        assertEquals(0f, Anim.window(100L, 100L, 100L, 100L, 100L));
    }

    @Test
    void matricesNeverBecomeDegenerate() {
        assertEquals(0.01f, Anim.safeScale(0f));
        assertEquals(0.01f, Anim.safeScale(-1f));
        assertEquals(1f, Anim.safeScale(1f));
    }
}
