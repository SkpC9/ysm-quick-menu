package skpc9.ysmqm;

import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.fml.common.Mod;

/**
 * YSM Quick Menu — adds pause-menu buttons that open Yes Steve Model's screens,
 * without touching any keybind. Also registers the loader's built-in config
 * screen entry, so the settings screen is reachable from the mod list
 * (Mods screen → this mod → settings button).
 *
 * <p>The class itself deliberately references no client-only types so it can be
 * loaded on a dedicated server (where it simply does nothing).
 */
@Mod("skpc9_ysm_quick_menu")
public final class YsmQuickMenu {
    public YsmQuickMenu() {
        if (clientPresent()) {
            MinecraftForge.registerConfigScreen(
                    modsScreen -> new ConfigScreen(modsScreen, QuickMenuConfig.get()));
            ClientInit.register();
        }
    }

    private static boolean clientPresent() {
        try {
            Class.forName("net.minecraft.client.Minecraft");
            return true;
        } catch (Throwable ignored) {
            return false;
        }
    }
}