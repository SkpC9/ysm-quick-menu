package skpc9.ysmqm;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * In-game settings screen for {@link QuickMenuConfig}. Reachable through the
 * loader's built-in mods-screen entry (Forge: {@code MinecraftForge.registerConfigScreen},
 * NeoForge: {@code IConfigScreenFactory}); the {@code parent} screen is the mods
 * screen. Saving writes the current values back to the config file, re-resolves
 * the YSM screen candidates and returns to the mods screen; the pause menu picks
 * the changes up the next time it is opened.
 *
 * <p>Layout: every field has a persistent text label drawn here (labels never
 * disappear, unlike EditBox hints), and each button gets a titled panel with a
 * colored bar. See the ASCII mock in the commit description / docs.
 *
 * <p>Identical on Forge and NeoForge except for the {@code mouseScrolled}
 * signature (three parameters on 1.20.1, four on 1.21.1).
 */
final class ConfigScreen extends Screen {
    private static final Logger LOGGER = LoggerFactory.getLogger("skpc9_ysmqm_config_screen");

    private static final int TITLE_H = 24;
    private static final int HEADER_H = 18;
    private static final int ROW_H = 20;
    private static final int FIELD_H = 18;
    private static final int SECTION_GAP = 8;
    private static final int FOOTER_H = 48;

    private static final int BAR_X = 10;
    private static final int HEADER_TEXT_X = 16;
    private static final int LABEL_X = 10;
    private static final int LABEL_COLOR = 0xFFA0A0A0;
    private static final int HEADER_COLOR = 0xFFFFFFFF;
    private static final int BAR_COLOR = 0xFFFFAA00;

    private static final QuickMenuConfig.Anchor[] ANCHOR_CYCLE = {
            QuickMenuConfig.Anchor.BOTTOM_CENTER,
            QuickMenuConfig.Anchor.BOTTOM_LEFT,
            QuickMenuConfig.Anchor.BOTTOM_RIGHT,
            QuickMenuConfig.Anchor.TOP_LEFT,
            QuickMenuConfig.Anchor.TOP_RIGHT,
            QuickMenuConfig.Anchor.CUSTOM};

    private final Screen parent;
    private final QuickMenuConfig config;

    /** Scrollable widgets and their unscrolled y coordinate. */
    private final Map<AbstractWidget, Integer> scrollWidgets = new IdentityHashMap<>();
    private final List<Panel> panels = new ArrayList<>();
    private final List<EditBox> candidateBoxes = new ArrayList<>();
    private final List<LabelDraw> labels = new ArrayList<>();

    private int scrollOffset;
    private int contentBottom;
    private Component status;

    private static final class Panel {
        private QuickMenuConfig.ButtonSpec spec;
        private EditBox text;
        private Button enabledButton;
        private Button anchorButton;
        private EditBox width;
        private EditBox height;
        private EditBox offsetX;
        private EditBox offsetY;
        private EditBox x;
        private EditBox y;
    }

    private record LabelDraw(int x, int baseY, Component text, boolean header) {
    }

    ConfigScreen(Screen parent, QuickMenuConfig config) {
        super(Component.translatable("skpc9_ysm_quick_menu.config.title"));
        this.parent = parent;
        this.config = config;
    }

    @Override
    protected void init() {
        int y = TITLE_H + 4;
        for (String key : YsmScreens.KEYS) {
            y = buildPanel(key, y);
        }

        labels.add(new LabelDraw(HEADER_TEXT_X, y + 2,
                Component.translatable("skpc9_ysm_quick_menu.config.candidates_label"), true));
        y += HEADER_H;
        for (String key : YsmScreens.KEYS) {
            labels.add(new LabelDraw(LABEL_X, y + 3,
                    Component.translatable("skpc9_ysm_quick_menu.config.candidates." + key), false));
            candidateBoxes.add(addEditBox(86, y, this.width - 96,
                    String.join(", ", config.extraCandidates(key))));
            y += ROW_H;
        }
        contentBottom = y;

        int buttonY = this.height - 30;
        addButton(this.width / 2 - 94, buttonY, 90,
                Component.translatable("skpc9_ysm_quick_menu.config.save"), this::applyAndSave, false);
        addButton(this.width / 2 + 4, buttonY, 90,
                Component.translatable("skpc9_ysm_quick_menu.config.back"), this::onClose, false);
        applyScroll();
    }

    /**
     * Builds one titled panel:
     * <pre>
     * ▎&lt;button name&gt;
     *  启用 [toggle]      按钮文字 [editbox]
     *  锚点 [cycle]       宽 [editbox] 高 [editbox]
     *  偏移 X [editbox] Y [editbox]   自定义 X [editbox] Y [editbox]
     * </pre>
     */
    private int buildPanel(String key, int y) {
        Panel panel = new Panel();
        panel.spec = config.button(key);
        panels.add(panel);

        labels.add(new LabelDraw(HEADER_TEXT_X, y + 2,
                Component.translatable("skpc9_ysm_quick_menu.button." + key), true));
        int row = y + HEADER_H;

        labels.add(new LabelDraw(LABEL_X, row + 3,
                Component.translatable("skpc9_ysm_quick_menu.config.enabled"), false));
        panel.enabledButton = addButton(64, row, 64, enabledLabel(panel.spec.enabled), () -> {
            panel.spec.enabled = !panel.spec.enabled;
            panel.enabledButton.setMessage(enabledLabel(panel.spec.enabled));
        }, true);

        labels.add(new LabelDraw(150, row + 3,
                Component.translatable("skpc9_ysm_quick_menu.config.text_label"), false));
        panel.text = addEditBox(206, row, 150, panel.spec.text);

        row += ROW_H;
        labels.add(new LabelDraw(LABEL_X, row + 3,
                Component.translatable("skpc9_ysm_quick_menu.config.anchor_label"), false));
        panel.anchorButton = addButton(64, row, 104, anchorLabel(panel.spec.anchor), () -> {
            panel.spec.anchor = nextAnchor(panel.spec.anchor);
            panel.anchorButton.setMessage(anchorLabel(panel.spec.anchor));
        }, true);

        labels.add(new LabelDraw(180, row + 3,
                Component.translatable("skpc9_ysm_quick_menu.config.width_label"), false));
        panel.width = addEditBox(200, row, 40, String.valueOf(panel.spec.width));
        labels.add(new LabelDraw(252, row + 3,
                Component.translatable("skpc9_ysm_quick_menu.config.height_label"), false));
        panel.height = addEditBox(272, row, 40, String.valueOf(panel.spec.height));

        row += ROW_H;
        labels.add(new LabelDraw(LABEL_X, row + 3,
                Component.translatable("skpc9_ysm_quick_menu.config.offset_label"), false));
        labels.add(new LabelDraw(48, row + 3,
                Component.translatable("skpc9_ysm_quick_menu.config.offset_x_label"), false));
        panel.offsetX = addEditBox(60, row, 40, String.valueOf(panel.spec.offsetX));
        labels.add(new LabelDraw(106, row + 3,
                Component.translatable("skpc9_ysm_quick_menu.config.offset_y_label"), false));
        panel.offsetY = addEditBox(118, row, 40, String.valueOf(panel.spec.offsetY));

        labels.add(new LabelDraw(170, row + 3,
                Component.translatable("skpc9_ysm_quick_menu.config.custom_label"), false));
        labels.add(new LabelDraw(212, row + 3,
                Component.translatable("skpc9_ysm_quick_menu.config.custom_x_label"), false));
        panel.x = addEditBox(224, row, 40, panel.spec.x == null ? "" : String.valueOf(panel.spec.x));
        labels.add(new LabelDraw(270, row + 3,
                Component.translatable("skpc9_ysm_quick_menu.config.custom_y_label"), false));
        panel.y = addEditBox(282, row, 40, panel.spec.y == null ? "" : String.valueOf(panel.spec.y));

        return row + FIELD_H + SECTION_GAP;
    }

    private static QuickMenuConfig.Anchor nextAnchor(QuickMenuConfig.Anchor current) {
        for (int i = 0; i < ANCHOR_CYCLE.length; i++) {
            if (ANCHOR_CYCLE[i] == current) {
                return ANCHOR_CYCLE[(i + 1) % ANCHOR_CYCLE.length];
            }
        }
        return ANCHOR_CYCLE[0];
    }

    private static Component enabledLabel(boolean enabled) {
        return Component.translatable(enabled
                ? "skpc9_ysm_quick_menu.config.enabled_on"
                : "skpc9_ysm_quick_menu.config.enabled_off");
    }

    private static Component anchorLabel(QuickMenuConfig.Anchor anchor) {
        String name = Component.translatable("skpc9_ysm_quick_menu.config.anchor_label").getString();
        return Component.literal(name + ": " + anchor.name().toLowerCase(Locale.ROOT));
    }

    private Button addButton(int x, int y, int width, Component label, Runnable action, boolean scrollable) {
        Button button = Button.builder(label, pressed -> action.run()).bounds(x, y, width, FIELD_H).build();
        addRenderableWidget(button);
        if (scrollable) {
            scrollWidgets.put(button, y);
        }
        return button;
    }

    private EditBox addEditBox(int x, int y, int width, String value) {
        EditBox box = new EditBox(this.font, x, y, width, FIELD_H, Component.empty());
        box.setMaxLength(256);
        box.setValue(value);
        addRenderableWidget(box);
        scrollWidgets.put(box, y);
        return box;
    }

    private void applyAndSave() {
        for (Panel panel : panels) {
            QuickMenuConfig.ButtonSpec spec = panel.spec;
            spec.text = panel.text.getValue().trim();
            spec.width = QuickMenuConfig.clamp(
                    parseInt(panel.width.getValue(), spec.width), QuickMenuConfig.MIN_WIDTH, QuickMenuConfig.MAX_WIDTH);
            spec.height = QuickMenuConfig.clamp(
                    parseInt(panel.height.getValue(), spec.height), QuickMenuConfig.MIN_HEIGHT, QuickMenuConfig.MAX_HEIGHT);
            spec.offsetX = parseInt(panel.offsetX.getValue(), spec.offsetX);
            spec.offsetY = parseInt(panel.offsetY.getValue(), spec.offsetY);
            spec.x = parseCoordinate(panel.x.getValue());
            spec.y = parseCoordinate(panel.y.getValue());
        }
        for (int i = 0; i < YsmScreens.KEYS.size(); i++) {
            config.setExtraCandidates(YsmScreens.KEYS.get(i), splitCandidates(candidateBoxes.get(i).getValue()));
        }

        try {
            config.save();
            YsmScreens.init(config);
            // Return to the mods screen; the pause menu picks the changes up
            // the next time it is opened.
            Minecraft.getInstance().setScreen(this.parent);
        } catch (Exception e) {
            LOGGER.error("YSM Quick Menu: failed to save the config.", e);
            this.status = Component.translatable("skpc9_ysm_quick_menu.config.save_failed");
        }
    }

    private static int parseInt(String raw, int fallback) {
        try {
            return Integer.parseInt(raw.trim());
        } catch (NumberFormatException e) {
            return fallback;
        }
    }

    private static Integer parseCoordinate(String raw) {
        String trimmed = raw.trim();
        if (trimmed.isEmpty()) {
            return null;
        }
        try {
            return Integer.parseInt(trimmed);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private static List<String> splitCandidates(String raw) {
        List<String> result = new ArrayList<>();
        for (String part : raw.split(",")) {
            String trimmed = part.trim();
            if (!trimmed.isEmpty()) {
                result.add(trimmed);
            }
        }
        return result;
    }

    private int maxScroll() {
        return Math.max(0, contentBottom - (this.height - FOOTER_H));
    }

    private void applyScroll() {
        int top = TITLE_H - 8;
        int bottom = this.height - FOOTER_H + FIELD_H;
        for (Map.Entry<AbstractWidget, Integer> entry : scrollWidgets.entrySet()) {
            AbstractWidget widget = entry.getKey();
            int y = entry.getValue() - scrollOffset;
            widget.setY(y);
            widget.visible = y + FIELD_H > top && y < bottom;
        }
    }

    /** amount > 0 scrolls up (content moves down), matching the vanilla convention. */
    private boolean scrollBy(double amount) {
        int max = maxScroll();
        if (max <= 0) {
            return false;
        }
        int next = QuickMenuConfig.clamp(scrollOffset - (int) Math.round(amount * 24), 0, max);
        if (next != scrollOffset) {
            scrollOffset = next;
            applyScroll();
        }
        return true;
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double xAmount, double yAmount) {
        return scrollBy(yAmount);
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (keyCode == 256) { // GLFW_KEY_ESCAPE
            onClose();
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    @Override
    public void onClose() {
        this.minecraft.setScreen(this.parent);
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.render(graphics, mouseX, mouseY, partialTick);
        graphics.drawCenteredString(this.font, this.title, this.width / 2, 6, HEADER_COLOR);
        int limitBottom = this.height - FOOTER_H;
        for (LabelDraw label : labels) {
            int y = label.baseY() - scrollOffset;
            if (y < TITLE_H - 8 || y > limitBottom) {
                continue;
            }
            if (label.header()) {
                graphics.fill(BAR_X, y + 3, BAR_X + 2, y + 13, BAR_COLOR);
                graphics.drawString(this.font, label.text(), HEADER_TEXT_X, y, HEADER_COLOR);
            } else {
                graphics.drawString(this.font, label.text(), label.x(), y, LABEL_COLOR);
            }
        }
        if (status != null) {
            graphics.drawCenteredString(this.font, status, this.width / 2, this.height - 44, 0xFFFF5555);
        }
        graphics.drawString(this.font, Component.literal(this.config.path().toString()), 8, this.height - 12, 0xFF606060);
    }
}