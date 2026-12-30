package com.keybindoverview.compat;

import com.keybindoverview.KeybindOverviewScreen;
import com.terraformersmc.modmenu.api.ConfigScreenFactory;
import com.terraformersmc.modmenu.api.ModMenuApi;

public class ModMenuEntry implements ModMenuApi {

    @Override
    public ConfigScreenFactory<?> getModConfigScreenFactory() {
        return parent -> new KeybindOverviewScreen(parent);
    }
}
