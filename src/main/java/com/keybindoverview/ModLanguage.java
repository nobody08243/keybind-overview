package com.keybindoverview;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.logging.LogUtils;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.network.chat.Component;
import org.slf4j.Logger;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** This mod's UI language, deliberately independent of Minecraft's global language. */
public final class ModLanguage {
    public static final String ENGLISH = "en_us";
    public static final String ZH_CN = "zh_cn";
    public static final String ZH_TW = "zh_tw";
    public static final List<String> SUPPORTED = List.of(ENGLISH, ZH_CN, ZH_TW);
    private static final String FILE_NAME = "keybind-overview-language.json";
    private static final Logger LOGGER = LogUtils.getLogger();

    private static String selected = ENGLISH;
    private static Map<String, String> english = Map.of();
    private static Map<String, String> translations = Map.of();
    private static Path testConfig;
    private static boolean loaded;

    private ModLanguage() {}

    public static synchronized String current() {
        ensureLoaded();
        return selected;
    }

    /** Missing or invalid preferences deliberately fall back to English. */
    public static synchronized String get(String key, Object... args) {
        ensureLoaded();
        String pattern = translations.get(key);
        if (pattern == null) pattern = english.get(key);
        if (pattern == null) return I18n.get(key, args);
        if (args == null || args.length == 0) return pattern;
        try {
            return String.format(Locale.ROOT, pattern, args);
        } catch (RuntimeException malformedFormat) {
            LOGGER.warn("Invalid language format for {}", key, malformedFormat);
            return pattern;
        }
    }

    /** Literal text prevents Minecraft's global locale from retranslating this mod's UI. */
    public static Component text(String key, Object... args) {
        return Component.literal(get(key, args));
    }

    /** Cycles English -> Simplified Chinese -> Traditional Chinese -> English. */
    public static synchronized boolean cycle() {
        ensureLoaded();
        selected = SUPPORTED.get((SUPPORTED.indexOf(selected) + 1) % SUPPORTED.size());
        translations = readTranslations(selected);
        return save(configFile());
    }

    public static String switchLabel() {
        return get("gui.keybindoverview.language_switch");
    }

    public static Button switchButton(int x, int y, int width, int height) {
        Button button = Button.builder(Component.literal(switchLabel()), b -> {
            boolean persisted = cycle();
            Minecraft minecraft = Minecraft.getInstance();
            Screen screen = minecraft.screen;
            if (screen != null) {
                screen.resize(screen.width, screen.height);
                if (!persisted && screen instanceof KeybindOverviewScreen overview) {
                    overview.showMessage(get("gui.keybindoverview.language_save_failed"), Ui.WARN);
                }
            }
        }).bounds(x, y, width, height).build();
        button.setTooltip(Tooltip.create(text("gui.keybindoverview.language_tooltip",
                get("gui.keybindoverview.language_name"))));
        return button;
    }

    private static Path configFile() {
        return testConfig != null ? testConfig
                : FabricLoader.getInstance().getConfigDir().resolve(FILE_NAME);
    }

    private static void ensureLoaded() {
        if (!loaded) load(configFile());
    }

    private static void load(Path file) {
        selected = ENGLISH;
        english = readTranslations(ENGLISH);
        translations = english;
        if (file != null && Files.isRegularFile(file)) {
            try {
                JsonObject root = JsonParser.parseString(Files.readString(file, StandardCharsets.UTF_8))
                        .getAsJsonObject();
                JsonElement version = root.get("schemaVersion");
                JsonElement language = root.get("language");
                if (version != null && version.isJsonPrimitive() && version.getAsInt() == 1
                        && language != null && language.isJsonPrimitive()) {
                    String candidate = language.getAsString();
                    if (SUPPORTED.contains(candidate)) selected = candidate;
                }
            } catch (Exception malformedOrUnreadable) {
                LOGGER.warn("Ignoring invalid mod language preference; using English", malformedOrUnreadable);
            }
        }
        translations = selected.equals(ENGLISH) ? english : readTranslations(selected);
        loaded = true;
    }

    private static boolean save(Path file) {
        if (file == null) return false;
        Path tmp = file.resolveSibling(file.getFileName() + ".tmp");
        try {
            Files.createDirectories(file.getParent());
            JsonObject root = new JsonObject();
            root.addProperty("schemaVersion", 1);
            root.addProperty("language", selected);
            Files.writeString(tmp, root.toString() + "\n", StandardCharsets.UTF_8);
            try {
                Files.move(tmp, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } catch (AtomicMoveNotSupportedException ignored) {
                Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING);
            }
            return true;
        } catch (IOException | RuntimeException e) {
            LOGGER.warn("Unable to persist mod language preference", e);
            return false;
        }
    }

    private static Map<String, String> readTranslations(String language) {
        String resource = "/assets/keybindoverview/lang/" + language + ".json";
        try (InputStream stream = ModLanguage.class.getResourceAsStream(resource)) {
            if (stream == null) return Map.of();
            JsonObject root = JsonParser.parseReader(new InputStreamReader(stream, StandardCharsets.UTF_8))
                    .getAsJsonObject();
            Map<String, String> result = new HashMap<>();
            for (Map.Entry<String, JsonElement> entry : root.entrySet()) {
                if (entry.getValue().isJsonPrimitive()) result.put(entry.getKey(), entry.getValue().getAsString());
            }
            return Map.copyOf(result);
        } catch (Exception e) {
            LOGGER.warn("Unable to load mod language {}", language, e);
            return Map.of();
        }
    }

    /** Test hook: no production path or Minecraft global language is changed. */
    static synchronized void useConfigFileForTests(Path file) {
        testConfig = file;
        loaded = false;
        ensureLoaded();
    }

    static synchronized void resetAfterTests() {
        testConfig = null;
        selected = ENGLISH;
        translations = Map.of();
        english = Map.of();
        loaded = false;
    }
}
