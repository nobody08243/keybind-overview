package com.keybindoverview;

import net.fabricmc.api.ClientModInitializer;

/**
 * No hotkey by design: the overview screen opens exclusively through Mod Menu
 * (see fabric.mod.json - modmenu is a required dependency).
 */
public class KeybindOverviewClient implements ClientModInitializer {

    @Override
    public void onInitializeClient() {
        KeybindColors.load();
        CoexistenceStore.load();
        CoexistenceCatalogStore.load();
    }
}
