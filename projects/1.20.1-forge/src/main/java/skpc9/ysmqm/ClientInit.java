package skpc9.ysmqm;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.client.event.ScreenEvent;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Client-only glue. Never loaded on a dedicated server because
 * {@link YsmQuickMenu} checks for the client Minecraft class first.
 */
final class ClientInit {
    private static final Logger LOGGER = LoggerFactory.getLogger("skpc9_ysm_quick_menu");

    private static final int GAP = 4;
    private static final int MARGIN = 8;
    private static final int BOTTOM_MARGIN = 10;

    private ClientInit() {
    }

    static void register() {
        if (!YsmScreens.ysmInstalled()) {
            // YSM is optional; without it this mod is a no-op.
            return;
        }

        QuickMenuConfig config;
        try {
            config = QuickMenuConfig.get();
        } catch (Throwable t) {
            LOGGER.error("YSM Quick Menu: failed to load the config; using built-in defaults.", t);
            config = QuickMenuConfig.empty();
        }
        YsmScreens.init(config);
        LOGGER.info("YSM Quick Menu: config {}", config.path());

        int enabled = 0;
        int usable = 0;
        for (String key : YsmScreens.KEYS) {
            QuickMenuConfig.ButtonSpec spec = config.button(key);
            if (!spec.enabled) {
                LOGGER.info("YSM Quick Menu: button '{}' is disabled by config.", key);
                continue;
            }
            enabled++;
            if (YsmScreens.available(key)) {
                usable++;
                LOGGER.info("YSM Quick Menu: button '{}' -> {}", key, YsmScreens.resolvedName(key));
            } else {
                LOGGER.error(
                        "YSM Quick Menu: Yes Steve Model is installed, but none of the known classes for screen '{}' "
                                + "exists in this build. YSM re-obfuscates class names on almost every release; add the "
                                + "new name under \"screens\".\"{}\" in {} (or update {} in the mod jar). Tried: {}",
                        key, key, config.path(), "/ysm_quick_menu/screens.json", YsmScreens.candidateList(key));
            }
        }

        if (enabled == 0) {
            LOGGER.info("YSM Quick Menu: all buttons are disabled by config; nothing will be added to the pause menu.");
            return;
        }

        if (usable == 0) {
            // Do not block the game: log an error and disable this mod for the session.
            // The config screen stays reachable from the loader's mods screen, so the
            // candidate lists can still be fixed from there (applies after a restart).
            LOGGER.error("YSM Quick Menu disabled: none of the enabled YSM screens could be resolved.");
            return;
        }

        MinecraftForge.EVENT_BUS.register(new Handler(config));
    }

    public static final class Handler {
        private final QuickMenuConfig config;

        private Handler(QuickMenuConfig config) {
            this.config = config;
        }

        @SubscribeEvent
        public void onScreenInit(ScreenEvent.Init.Post event) {
            Screen screen = event.getScreen();
            if (!(screen instanceof PauseScreen)) {
                return;
            }
            List<Button> buttons = layout(screen, config);
            for (Button button : buttons) {
                event.addListener(button);
            }
            if (!buttons.isEmpty()) {
                LOGGER.debug("YSM Quick Menu: added {} button(s) to {}", buttons.size(), screen.getClass().getName());
            }
        }
    }

    private record Slot(String key, QuickMenuConfig.ButtonSpec spec) {
    }

    private static List<Button> layout(Screen screen, QuickMenuConfig config) {
        Map<QuickMenuConfig.Anchor, List<Slot>> groups = new LinkedHashMap<>();
        for (String key : YsmScreens.KEYS) {
            QuickMenuConfig.ButtonSpec spec = config.button(key);
            if (!spec.enabled) {
                continue;
            }
            if (!YsmScreens.available(key)) {
                continue;
            }
            groups.computeIfAbsent(spec.anchor, ignored -> new ArrayList<>()).add(new Slot(key, spec));
        }

        List<Button> result = new ArrayList<>();
        for (Map.Entry<QuickMenuConfig.Anchor, List<Slot>> entry : groups.entrySet()) {
            place(screen, entry.getKey(), entry.getValue(), result);
        }
        return result;
    }

    private static void place(Screen screen, QuickMenuConfig.Anchor anchor, List<Slot> slots, List<Button> out) {
        int count = slots.size();
        int maxHeight = 0;
        int totalWidth = GAP * (count - 1);
        for (Slot slot : slots) {
            maxHeight = Math.max(maxHeight, slot.spec.height);
            totalWidth += slot.spec.width;
        }
        int availableWidth = screen.width - 2 * MARGIN;

        if (anchor == QuickMenuConfig.Anchor.CUSTOM) {
            for (Slot slot : slots) {
                int x = slot.spec.x != null ? slot.spec.x : (screen.width - slot.spec.width) / 2;
                int y = slot.spec.y != null ? slot.spec.y : screen.height - BOTTOM_MARGIN - slot.spec.height;
                out.add(create(slot, x, y, screen));
            }
            return;
        }

        boolean top = anchor == QuickMenuConfig.Anchor.TOP_LEFT || anchor == QuickMenuConfig.Anchor.TOP_RIGHT;

        if (count == 1 || totalWidth <= availableWidth) {
            int y = top ? MARGIN : screen.height - BOTTOM_MARGIN - maxHeight;
            int cursor = switch (anchor) {
                case BOTTOM_CENTER -> (screen.width - totalWidth) / 2;
                case BOTTOM_LEFT, TOP_LEFT -> MARGIN;
                case BOTTOM_RIGHT, TOP_RIGHT -> screen.width - MARGIN - totalWidth;
                default -> (screen.width - totalWidth) / 2;
            };
            for (Slot slot : slots) {
                out.add(create(slot, cursor, y, screen));
                cursor += slot.spec.width + GAP;
            }
            return;
        }

        // Not enough horizontal room: stack vertically, keeping reading order
        // top-to-bottom for the top anchors and bottom-to-top for the bottom ones.
        int cursorY = top ? MARGIN : screen.height - BOTTOM_MARGIN;
        for (int i = 0; i < count; i++) {
            Slot slot = top ? slots.get(i) : slots.get(count - 1 - i);
            if (top) {
                out.add(create(slot, alignedX(screen, anchor, slot.spec.width), cursorY, screen));
                cursorY += slot.spec.height + GAP;
            } else {
                cursorY -= slot.spec.height;
                out.add(create(slot, alignedX(screen, anchor, slot.spec.width), cursorY, screen));
                cursorY -= GAP;
            }
        }
    }

    private static int alignedX(Screen screen, QuickMenuConfig.Anchor anchor, int width) {
        return switch (anchor) {
            case BOTTOM_LEFT, TOP_LEFT -> MARGIN;
            case BOTTOM_RIGHT, TOP_RIGHT -> screen.width - MARGIN - width;
            default -> (screen.width - width) / 2;
        };
    }

    private static Button create(Slot slot, int x, int y, Screen screen) {
        int buttonX = clamp(x + slot.spec.offsetX, 0, Math.max(0, screen.width - slot.spec.width));
        int buttonY = clamp(y + slot.spec.offsetY, 0, Math.max(0, screen.height - slot.spec.height));
        Component label = slot.spec.text.isBlank()
                ? Component.translatable("skpc9_ysm_quick_menu.button." + slot.key)
                : Component.literal(slot.spec.text);
        return Button.builder(label, pressed -> open(slot.key))
                .bounds(buttonX, buttonY, slot.spec.width, slot.spec.height)
                .build();
    }

    private static int clamp(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
    }

    private static void open(String key) {
        try {
            YsmScreens.open(key);
        } catch (RuntimeException e) {
            LOGGER.error("YSM Quick Menu: failed to open the YSM screen '{}'.", key, e);
            Player player = Minecraft.getInstance().player;
            if (player != null) {
                player.displayClientMessage(Component.translatable("skpc9_ysm_quick_menu.message.open_failed"), false);
            }
        }
    }
}