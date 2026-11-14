package skpc9.ysmqm;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraftforge.fml.loading.FMLPaths;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Client config: {@code config/ysm-quick-menu.json}.
 *
 * <p>The file is a plain JSON document (Gson is bundled with Minecraft), so the
 * exact same parser can be used on Forge and NeoForge. On first launch a
 * commented template is copied from {@code /ysm_quick_menu/config_template.json};
 * an existing file is never overwritten.
 *
 * <p>The only platform-specific part is {@link FMLPaths}, which resolves the
 * {@code config/} directory for the current loader.
 */
final class QuickMenuConfig {
    static final int CURRENT_VERSION = 1;
    static final String FILE_NAME = "ysm-quick-menu.json";

    private static final String TEMPLATE_PATH = "/ysm_quick_menu/config_template.json";
    private static final Logger LOGGER = LoggerFactory.getLogger("skpc9_ysm_quick_menu");

    private static final int DEFAULT_WIDTH = 120;
    private static final int DEFAULT_HEIGHT = 20;
    private static final int MIN_WIDTH = 20;
    private static final int MAX_WIDTH = 400;
    private static final int MIN_HEIGHT = 10;
    private static final int MAX_HEIGHT = 60;

    private final Path path;
    private final Map<String, List<String>> screens;
    private final Map<String, ButtonSpec> buttons;

    private QuickMenuConfig(Path path, Map<String, List<String>> screens, Map<String, ButtonSpec> buttons) {
        this.path = path;
        this.screens = screens;
        this.buttons = buttons;
    }

    /** Loads the config (creating the template on first launch) and never throws. */
    static QuickMenuConfig load() {
        Path directory = FMLPaths.CONFIGDIR.get();
        Path file = directory.resolve(FILE_NAME);
        ensureTemplate(directory, file);

        if (!Files.isRegularFile(file)) {
            LOGGER.warn("YSM Quick Menu: config {} is missing and no template could be written; "
                    + "falling back to the bundled candidate lists.", file);
            return new QuickMenuConfig(file, Map.of(), Map.of());
        }

        try {
            String text = Files.readString(file, StandardCharsets.UTF_8);
            return parse(file, text);
        } catch (Exception e) {
            LOGGER.error("YSM Quick Menu: failed to load {}. Falling back to the bundled candidate lists; "
                    + "fix or delete the file to remove this error.", file, e);
            return new QuickMenuConfig(file, Map.of(), Map.of());
        }
    }

    /** Fallback used only when the loader config directory cannot even be resolved. */
    static QuickMenuConfig empty() {
        return new QuickMenuConfig(Path.of(FILE_NAME), Map.of(), Map.of());
    }

    private static void ensureTemplate(Path directory, Path file) {
        if (Files.exists(file)) {
            return;
        }
        try (InputStream in = QuickMenuConfig.class.getResourceAsStream(TEMPLATE_PATH)) {
            if (in == null) {
                LOGGER.warn("YSM Quick Menu: bundled config template {} is missing.", TEMPLATE_PATH);
                return;
            }
            Files.createDirectories(directory);
            Files.writeString(file, new String(in.readAllBytes(), StandardCharsets.UTF_8), StandardCharsets.UTF_8);
            LOGGER.info("YSM Quick Menu: created default config at {}", file);
        } catch (IOException e) {
            LOGGER.warn("YSM Quick Menu: could not create the default config at {}", file, e);
        }
    }

    private static QuickMenuConfig parse(Path file, String raw) {
        String text = raw.startsWith("\uFEFF") ? raw.substring(1) : raw;
        JsonElement rootElement;
        try {
            rootElement = JsonParser.parseString(text);
        } catch (RuntimeException e) {
            throw new IllegalArgumentException("invalid JSON: " + e.getMessage(), e);
        }
        if (!rootElement.isJsonObject()) {
            throw new IllegalArgumentException("the top-level JSON value must be an object");
        }
        JsonObject root = rootElement.getAsJsonObject();

        int version = intOr(root, "config", "configVersion", 0);
        if (version < CURRENT_VERSION) {
            LOGGER.warn("YSM Quick Menu: config {} has configVersion {} but this build expects {}. "
                    + "Missing options use their defaults; delete the file to regenerate it.", file, version, CURRENT_VERSION);
        } else if (version > CURRENT_VERSION) {
            LOGGER.warn("YSM Quick Menu: config {} has configVersion {}, which is newer than this build ({}). "
                    + "Unknown options are ignored.", file, version, CURRENT_VERSION);
        }

        return new QuickMenuConfig(file, parseScreens(root), parseButtons(root));
    }

    private static Map<String, List<String>> parseScreens(JsonObject root) {
        Map<String, List<String>> result = new LinkedHashMap<>();
        JsonObject screens = objectOrNull(root, "screens", "config");

        for (String key : YsmScreens.KEYS) {
            List<String> candidates = new ArrayList<>();
            JsonElement element = screens == null ? null : screens.get(key);
            if (element != null && element.isJsonArray()) {
                for (JsonElement item : element.getAsJsonArray()) {
                    if (item.isJsonPrimitive() && item.getAsJsonPrimitive().isString()) {
                        String candidate = item.getAsString().trim();
                        if (!candidate.isEmpty()) {
                            candidates.add(candidate);
                        }
                    } else {
                        LOGGER.warn("YSM Quick Menu: config field 'screens.{}' contains a non-string entry; ignored.", key);
                    }
                }
            } else if (element != null && !element.isJsonNull()) {
                LOGGER.warn("YSM Quick Menu: config field 'screens.{}' should be an array of class names; ignored.", key);
            }
            result.put(key, List.copyOf(candidates));
        }
        return result;
    }

    private static Map<String, ButtonSpec> parseButtons(JsonObject root) {
        Map<String, ButtonSpec> result = new LinkedHashMap<>();
        JsonObject buttons = objectOrNull(root, "buttons", "config");

        for (String key : YsmScreens.KEYS) {
            ButtonSpec spec = ButtonSpec.defaults();
            JsonElement element = buttons == null ? null : buttons.get(key);
            if (element != null && element.isJsonObject()) {
                spec = parseButton("buttons." + key, element.getAsJsonObject());
            } else if (element != null && !element.isJsonNull()) {
                LOGGER.warn("YSM Quick Menu: config field 'buttons.{}' should be an object; using defaults.", key);
            }
            result.put(key, spec);
        }
        return result;
    }

    private static ButtonSpec parseButton(String path, JsonObject object) {
        return new ButtonSpec(
                boolOr(object, path, "enabled", true),
                stringOr(object, path, "text", ""),
                Anchor.parse(stringOr(object, path, "anchor", "bottom_center"), path),
                nullableInt(object, path, "x"),
                nullableInt(object, path, "y"),
                intOr(object, path, "offsetX", 0),
                intOr(object, path, "offsetY", 0),
                clamp(intOr(object, path, "width", DEFAULT_WIDTH), MIN_WIDTH, MAX_WIDTH),
                clamp(intOr(object, path, "height", DEFAULT_HEIGHT), MIN_HEIGHT, MAX_HEIGHT));
    }

    List<String> extraCandidates(String key) {
        return screens.getOrDefault(key, List.of());
    }

    ButtonSpec button(String key) {
        return buttons.getOrDefault(key, ButtonSpec.defaults());
    }

    Path path() {
        return path;
    }

    private static JsonObject objectOrNull(JsonObject parent, String key, String path) {
        JsonElement element = parent.get(key);
        if (element == null || element.isJsonNull()) {
            return null;
        }
        if (element.isJsonObject()) {
            return element.getAsJsonObject();
        }
        LOGGER.warn("YSM Quick Menu: config field '{}.{}' should be an object; ignored.", path, key);
        return null;
    }

    private static String stringOr(JsonObject object, String path, String key, String fallback) {
        JsonElement element = object.get(key);
        if (element == null || element.isJsonNull()) {
            return fallback;
        }
        if (element.isJsonPrimitive() && element.getAsJsonPrimitive().isString()) {
            return element.getAsString();
        }
        LOGGER.warn("YSM Quick Menu: config field '{}.{}' should be a string; using '{}'.", path, key, fallback);
        return fallback;
    }

    private static boolean boolOr(JsonObject object, String path, String key, boolean fallback) {
        JsonElement element = object.get(key);
        if (element == null || element.isJsonNull()) {
            return fallback;
        }
        if (element.isJsonPrimitive() && element.getAsJsonPrimitive().isBoolean()) {
            return element.getAsBoolean();
        }
        LOGGER.warn("YSM Quick Menu: config field '{}.{}' should be true/false; using {}.", path, key, fallback);
        return fallback;
    }

    private static int intOr(JsonObject object, String path, String key, int fallback) {
        JsonElement element = object.get(key);
        if (element == null || element.isJsonNull()) {
            return fallback;
        }
        if (element.isJsonPrimitive() && element.getAsJsonPrimitive().isNumber()) {
            try {
                return element.getAsInt();
            } catch (RuntimeException ignored) {
                // Falls through to the warning below.
            }
        }
        LOGGER.warn("YSM Quick Menu: config field '{}.{}' should be a number; using {}.", path, key, fallback);
        return fallback;
    }

    private static Integer nullableInt(JsonObject object, String path, String key) {
        JsonElement element = object.get(key);
        if (element == null || element.isJsonNull()) {
            return null;
        }
        if (element.isJsonPrimitive() && element.getAsJsonPrimitive().isNumber()) {
            try {
                return element.getAsInt();
            } catch (RuntimeException ignored) {
                // Falls through to the warning below.
            }
        }
        LOGGER.warn("YSM Quick Menu: config field '{}.{}' should be a number or null; ignored.", path, key);
        return null;
    }

    private static int clamp(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
    }

    /** Where a group of buttons is anchored on the screen. */
    enum Anchor {
        BOTTOM_CENTER, BOTTOM_LEFT, BOTTOM_RIGHT, TOP_LEFT, TOP_RIGHT, CUSTOM;

        static Anchor parse(String raw, String path) {
            if (raw == null || raw.isBlank()) {
                return BOTTOM_CENTER;
            }
            try {
                return Anchor.valueOf(raw.trim().toUpperCase(Locale.ROOT));
            } catch (IllegalArgumentException e) {
                LOGGER.warn("YSM Quick Menu: config field '{}.anchor' = '{}' is invalid; using 'bottom_center'. "
                        + "Valid values: bottom_center, bottom_left, bottom_right, top_left, top_right, custom.", path, raw);
                return BOTTOM_CENTER;
            }
        }
    }

    /** Per-button settings, already validated. */
    static final class ButtonSpec {
        final boolean enabled;
        final String text;
        final Anchor anchor;
        final Integer x;
        final Integer y;
        final int offsetX;
        final int offsetY;
        final int width;
        final int height;

        private ButtonSpec(boolean enabled, String text, Anchor anchor, Integer x, Integer y,
                           int offsetX, int offsetY, int width, int height) {
            this.enabled = enabled;
            this.text = text;
            this.anchor = anchor;
            this.x = x;
            this.y = y;
            this.offsetX = offsetX;
            this.offsetY = offsetY;
            this.width = width;
            this.height = height;
        }

        static ButtonSpec defaults() {
            return new ButtonSpec(true, "", Anchor.BOTTOM_CENTER, null, null, 0, 0,
                    DEFAULT_WIDTH, DEFAULT_HEIGHT);
        }
    }
}
