package com.keybindoverview;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

class EscNavigationTest {
    private static final Path SRC = Path.of("src/main/java/com/keybindoverview");

    @Test
    void toolbarMenuEscOnlyClosesMenu() {
        assertEquals(EscNavigation.Step.CLOSE_MENU,
                EscNavigation.resolve(true, true, true, true, false));
    }

    @Test
    void tipOverlayEscOnlyClosesTip() {
        assertEquals(EscNavigation.Step.CLOSE_TIP,
                EscNavigation.resolve(false, true, true, true, false));
    }

    @Test
    void keyCaptureEscOnlyCancelsCapture() {
        assertEquals(EscNavigation.Step.CANCEL_CAPTURE,
                EscNavigation.resolve(false, false, true, true, false));
    }

    @Test
    void findModeEscExitsFilterBeforeLeavingScreen() {
        assertEquals(EscNavigation.Step.EXIT_FIND,
                EscNavigation.resolve(false, false, false, true, false));
        assertEquals(EscNavigation.Step.CLOSE_SCREEN,
                EscNavigation.resolve(false, false, false, false, false));
    }

    @Test
    void focusedSearchBoxEscLeavesFindModeBranch() {
        assertEquals(EscNavigation.Step.CLOSE_SCREEN,
                EscNavigation.resolve(false, false, false, true, true));
    }

    @Test
    void wizardOverridesOnCloseBackToRealParent() throws IOException {
        String src = Files.readString(SRC.resolve("CoexistenceGroupWizardScreen.java"));
        Matcher m = Pattern.compile("public void onClose\\(\\) \\{([^}]*)\\}").matcher(src);
        assertTrue(m.find(), "wizard must override onClose");
        assertTrue(m.group(1).contains("setScreen(parent)"));
        assertFalse(m.group(1).contains("setScreen(null)"));
    }

    @Test
    void everyScreenOverridesOnCloseAndNoneHardClosesToNull() throws IOException {
        try (Stream<Path> s = Files.list(SRC)) {
            for (Path p : s.filter(f -> f.getFileName().toString().endsWith("Screen.java")).toList()) {
                String src = Files.readString(p);
                if (src.contains("extends Screen")) {
                    assertTrue(src.contains("void onClose()"), p.getFileName() + " lacks onClose override");
                }
                assertFalse(src.contains("setScreen(null)"), p.getFileName() + " closes straight to game");
            }
        }
    }
}