package com.keybindoverview;

import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import static org.junit.jupiter.api.Assertions.*;

class UiStructureTest {
    private static final Path MAIN = Path.of("src/main/java/com/keybindoverview");

    @Test void everyNativeButtonUsesTheMandatoryTooltipFactory() throws Exception {
        try (var files = Files.list(MAIN)) {
            for (Path file : files.filter(p -> p.toString().endsWith(".java")).toList()) {
                String source = Files.readString(file);
                if (!file.getFileName().toString().equals("Ui.java")) {
                    assertFalse(source.contains("Button.builder"), file + " bypasses tooltip factory");
                }
            }
        }
    }

    @Test void keyboardModSearchIsGoneButIndependentFindAndListSearchRemain() throws Exception {
        String keyboard = Files.readString(MAIN.resolve("KeybindKeyboardScreen.java"));
        assertFalse(keyboard.contains("searchBox"));
        assertFalse(keyboard.contains("searchQ"));
        assertFalse(keyboard.contains("new EditBox"));
        assertTrue(keyboard.contains("enableFindKeyMode"));
        String list = Files.readString(MAIN.resolve("KeybindOverviewScreen.java"));
        assertTrue(list.contains("searchBox"));
        assertTrue(list.contains("SearchUtil.matchesGroup"));
    }

    @Test void literalAndDynamicTooltipKeysExistInAllThreeLanguages() throws Exception {
        Set<String> keys = new HashSet<>();
        Pattern pattern = Pattern.compile("gui\\.keybindoverview\\.tooltip\\.([a-z0-9_]+)");
        try (var files = Files.list(MAIN)) {
            for (Path file : files.filter(p -> p.toString().endsWith(".java")).toList()) {
                Matcher matcher = pattern.matcher(Files.readString(file));
                while (matcher.find()) keys.add(matcher.group(1));
            }
        }
        keys.addAll(List.of("catalog_new", "catalog_open", "catalog_reload", "catalog_toggle",
                "catalog_archive", "catalog_save", "catalog_group_add", "catalog_group_edit",
                "catalog_group_delete", "catalog_mod_remove", "catalog_import", "import_btn",
                "export_short", "new", "open_folder", "reload", "catalog_enable", "save", "cancel",
                "catalog_field_id", "catalog_field_name", "catalog_field_author", "catalog_field_description",
                "catalog_group_name", "catalog_group_description", "catalog_mod_field",
                "undo_empty", "undo_ready", "catalog_migrate", "catalog_function_search",
                "catalog_function_done", "catalog_function_row", "catalog_function_select",
                "catalog_function_remove", "catalog_function_selected_row"));
        Path lang = Path.of("src/main/resources/assets/keybindoverview/lang");
        for (String locale : List.of("en_us", "zh_cn", "zh_tw")) {
            var json = JsonParser.parseString(Files.readString(lang.resolve(locale + ".json"), StandardCharsets.UTF_8))
                    .getAsJsonObject();
            for (String key : keys) {
                String full = "gui.keybindoverview.tooltip." + key;
                assertTrue(json.has(full), locale + " missing " + full);
                assertFalse(json.get(full).getAsString().isBlank(), locale + " blank " + full);
            }
        }
    }

    @Test void customClickableSurfacesHaveHoverHelp() throws Exception {
        for (String file : List.of("KeybindKeyboardScreen.java", "ProfileScreen.java", "GroupPickerScreen.java",
                "ColorPickerScreen.java", "CatalogScreen.java", "CatalogEditScreen.java", "CatalogGroupScreen.java")) {
            String source = Files.readString(MAIN.resolve(file));
            assertTrue(source.contains("hoverTooltip"), file + " has custom hit areas without hover help");
        }
    }

    @Test void packagedExampleIsDisabledPlaceholderData() throws Exception {
        Path example = Path.of("src/main/resources/assets/keybindoverview/coexistence-catalog-example.json");
        var catalog = CoexistenceCatalogs.parse(Files.readString(example));
        assertFalse(catalog.enabled());
        assertEquals("example-disabled", catalog.id());
        assertTrue(catalog.groups().stream().flatMap(g -> g.functions().stream()).allMatch(f -> f.modId().startsWith("example.")));
        assertTrue(Files.isRegularFile(Path.of("docs/coexistence-catalogs.md")));
        assertTrue(Files.isRegularFile(Path.of("docs/coexistence-catalog-example.json")));
    }

    @Test void functionNamesAreAlwaysNormalWhiteRegardlessOfState() throws Exception {
        String list = Files.readString(MAIN.resolve("KeybindListWidget.java"));
        String screen = Files.readString(MAIN.resolve("KeybindOverviewScreen.java"));
        assertTrue(list.contains("Anim.alpha(Ui.functionNameColor(), a)"));
        assertFalse(list.contains("mix(nameColor"));
        assertFalse(screen.contains("freshly regrouped entry"));
        assertTrue(Files.readString(MAIN.resolve("Ui.java")).contains("functionNameColor() { return TEXT; }"));
    }

    @Test void undoButtonIsRefreshedAndHasStateSpecificTooltip() throws Exception {
        String screen = Files.readString(MAIN.resolve("KeybindOverviewScreen.java"));
        assertTrue(screen.contains("void updateUndoButton()"));
        assertTrue(screen.contains("tooltip.undo_empty"));
        assertTrue(screen.contains("tooltip.undo_ready"));
        assertTrue(screen.contains("recordCatalogUndo"));
        assertTrue(screen.contains("restoreBoundModifiers"));
    }

    @Test void catalogRuntimeHasNoNetworkOrAiDependency() throws Exception {
        for (String file : List.of("CoexistenceCatalogs.java", "CoexistenceCatalogRepository.java",
                "CoexistenceCatalogStore.java")) {
            String source = Files.readString(MAIN.resolve(file)).toLowerCase();
            assertFalse(source.contains("java.net"));
            assertFalse(source.contains("httpclient"));
            assertFalse(source.contains("openai"));
            assertFalse(source.contains("kimik"));
        }
    }
}
