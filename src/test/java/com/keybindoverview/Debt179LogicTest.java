package com.keybindoverview;

import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;

class Debt179LogicTest {
    private static final CatalogGroupLayout.Rect BOX = new CatalogGroupLayout.Rect(140, 110, 260, 96);

    private static CatalogGroupLayout.Rect closeR() { return CatalogGroupLayout.tipCloseRect(BOX); }
    private static CatalogGroupLayout.Rect checkR() { return CatalogGroupLayout.tipCheckRect(BOX, 140); }

    private static CatalogGroupLayout.TipMouseRoute route(double x, double y, boolean left) {
        return CatalogGroupLayout.tipMouseRoute(true, BOX, closeR(), checkR(), x, y, left);
    }

    @Test void toastCloseButtonRoutesToTipClose() {
        assertEquals(CatalogGroupLayout.TipMouseRoute.TIP_CLOSE,
                route(closeR().x() + closeR().width() / 2.0, closeR().y() + closeR().height() / 2.0, true));
    }

    @Test void toastCheckRoutesToToggleAndSharesRenderGeometry() {
        var r = checkR();
        assertEquals(BOX.x() + 10, r.x());
        assertEquals(18, r.height());
        assertEquals(BOX.bottom() - 5, r.bottom());
        assertEquals(CatalogGroupLayout.TipMouseRoute.TIP_TOGGLE_CHECK,
                route(r.x() + 5, r.y() + 5, true));
        assertEquals(CatalogGroupLayout.TipMouseRoute.TIP_CONSUME, route(r.x() + 5, r.y() + 5, false));
    }

    @Test void toastInnerNonButtonAreaIsConsumedNotPassedThrough() {
        assertEquals(CatalogGroupLayout.TipMouseRoute.TIP_CONSUME, route(BOX.x() + 40, BOX.y() + 40, true));
        assertEquals(CatalogGroupLayout.TipMouseRoute.TIP_CONSUME, route(BOX.x() + 40, BOX.y() + 40, false));
    }

    @Test void toastOutsideOnePixelLeftTopRightBottomPassesThrough() {
        double cy = BOX.y() + 40;
        double cx = BOX.x() + 40;
        assertEquals(CatalogGroupLayout.TipMouseRoute.PASSTHROUGH, route(BOX.x() - 1, cy, true));
        assertEquals(CatalogGroupLayout.TipMouseRoute.PASSTHROUGH, route(cx, BOX.y() - 1, true));
        assertEquals(CatalogGroupLayout.TipMouseRoute.PASSTHROUGH, route(BOX.right(), cy, true));
        assertEquals(CatalogGroupLayout.TipMouseRoute.PASSTHROUGH, route(cx, BOX.bottom(), true));
        assertEquals(CatalogGroupLayout.TipMouseRoute.PASSTHROUGH,
                CatalogGroupLayout.tipMouseRoute(false, BOX, closeR(), checkR(), cx, cy, true));
    }

    @Test void toastTooltipSuppressionOnlyInsideTipBox() {
        assertTrue(CatalogGroupLayout.tipSuppressesHover(true, BOX, BOX.x(), BOX.y()));
        assertTrue(CatalogGroupLayout.tipSuppressesHover(true, BOX, BOX.right() - 0.5, BOX.bottom() - 0.5));
        assertFalse(CatalogGroupLayout.tipSuppressesHover(true, BOX, BOX.x() - 1, BOX.y() + 20));
        assertFalse(CatalogGroupLayout.tipSuppressesHover(true, BOX, BOX.x() + 20, BOX.bottom()));
        assertFalse(CatalogGroupLayout.tipSuppressesHover(false, BOX, BOX.x() + 20, BOX.y() + 20));
        assertFalse(CatalogGroupLayout.tipSuppressesHover(true, null, BOX.x() + 20, BOX.y() + 20));
    }

    @Test void toastEightSecondLifetimeUnchanged() {
        assertTrue(CatalogGroupLayout.tipActive(1000L, 1000L + CatalogGroupLayout.TIP_DURATION_MS - 1, false));
        assertFalse(CatalogGroupLayout.tipActive(1000L, 1000L + CatalogGroupLayout.TIP_DURATION_MS, false));
    }

    @Test void slideOffsetRoundTripsAt0_25_50_99_100Percent() {
        float[] ts = {0f, 0.25f, 0.5f, 0.99f, 1f};
        for (float t : ts) {
            float eased = Anim.easeOutCubic(t);
            int offset = (int) AnimHitMath.slideOffset(eased, 28f);
            assertEquals(28, (int) AnimHitMath.slideOffset(Anim.easeOutCubic(0f), 28f));
            double baseX = 300.0, drawn = AnimHitMath.toDrawnX(baseX, offset);
            assertEquals(baseX, AnimHitMath.toLocalX(drawn, offset), 1e-9);
        }
        assertEquals(0f, AnimHitMath.slideOffset(1f, 28f), 1e-6f);
        assertEquals(28f, AnimHitMath.slideOffset(0f, 28f), 1e-6f);
    }

    @Test void slideOffsetClampsOutOfRangeProgress() {
        assertEquals(28f, AnimHitMath.slideOffset(-0.5f, 28f), 1e-6f);
        assertEquals(0f, AnimHitMath.slideOffset(1.5f, 28f), 1e-6f);
    }

    @Test void mousePartLocalHitRestoredBySharedInverseOffset() {
        int baseMx = 420;
        float[] ts = {0f, 0.25f, 0.5f, 0.99f, 1f};
        for (float t : ts) {
            int off = (int) AnimHitMath.slideOffset(Anim.easeOutCubic(t), 28f);
            int localPartLeft = baseMx + 12, localPartRight = baseMx + 48;
            int cursorDrawn = (int) AnimHitMath.toDrawnX(baseMx + 30, off);
            int localCursor = (int) Math.round(AnimHitMath.toLocalX(cursorDrawn, off));
            assertTrue(localCursor >= localPartLeft && localCursor < localPartRight);
        }
    }
}
