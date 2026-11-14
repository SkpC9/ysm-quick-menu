package skpc9.ysmqm;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;

/**
 * Reflection bridge to Yes Steve Model. YSM has no public API, so the only
 * reliable way to open one of its screens without a keybind is to construct the
 * screen class directly and hand it to Minecraft#setScreen.
 *
 * <p>YSM obfuscates class names and changes them on almost every release, so the
 * names live outside the code: {@code /ysm_quick_menu/screens.json} ships the
 * known-good names, and {@code config/ysm-quick-menu.json} may add more. Config
 * entries are tried first and bundled entries afterwards, so an outdated config
 * never masks a refreshed default list.
 */
final class YsmScreens {
    static final String MODEL = "model";
    static final String EXTRA_PLAYER_RENDER = "extra_player_render";
    static final List<String> KEYS = List.of(MODEL, EXTRA_PLAYER_RENDER);

    /** Stable, non-obfuscated entry point of YSM; used only to detect installation. */
    private static final String YSM_MAIN_CLASS = "com.elfmcys.yesstevemodel.YesSteveModel";
    private static final String BUNDLED_RESOURCE = "/ysm_quick_menu/screens.json";
    private static final Logger LOGGER = LoggerFactory.getLogger("skpc9_ysm_quick_menu");

    private static final Map<String, List<String>> CANDIDATES = new LinkedHashMap<>();
    private static final Map<String, Class<?>> RESOLVED = new HashMap<>();
    private static String configPath = "<config not loaded>";

    private YsmScreens() {
    }

    /** Merges the config candidates (first) with the bundled candidates. */
    static void init(QuickMenuConfig config) {
        CANDIDATES.clear();
        RESOLVED.clear();
        configPath = config.path().toString();

        Map<String, List<String>> bundled = loadBundledCandidates();
        for (String key : KEYS) {
            LinkedHashSet<String> merged = new LinkedHashSet<>(config.extraCandidates(key));
            merged.addAll(bundled.getOrDefault(key, List.of()));
            CANDIDATES.put(key, List.copyOf(merged));
            LOGGER.debug("YSM Quick Menu: screen '{}' candidates: {}", key, candidateList(key));
        }
    }

    private static Map<String, List<String>> loadBundledCandidates() {
        Map<String, List<String>> result = new LinkedHashMap<>();
        try (InputStream in = YsmScreens.class.getResourceAsStream(BUNDLED_RESOURCE)) {
            if (in == null) {
                LOGGER.error("YSM Quick Menu: bundled candidate file {} is missing from the jar.", BUNDLED_RESOURCE);
                return result;
            }
            String text = new String(in.readAllBytes(), StandardCharsets.UTF_8);
            JsonElement root = JsonParser.parseString(text.startsWith("\uFEFF") ? text.substring(1) : text);
            if (!root.isJsonObject()) {
                LOGGER.error("YSM Quick Menu: {} must contain a JSON object.", BUNDLED_RESOURCE);
                return result;
            }
            JsonObject object = root.getAsJsonObject();
            for (String key : KEYS) {
                List<String> list = new ArrayList<>();
                JsonElement element = object.get(key);
                if (element != null && element.isJsonArray()) {
                    for (JsonElement item : element.getAsJsonArray()) {
                        if (item.isJsonPrimitive() && item.getAsJsonPrimitive().isString()) {
                            String name = item.getAsString().trim();
                            if (!name.isEmpty()) {
                                list.add(name);
                            }
                        }
                    }
                }
                result.put(key, List.copyOf(list));
            }
        } catch (Exception e) {
            LOGGER.error("YSM Quick Menu: failed to read {}.", BUNDLED_RESOURCE, e);
        }
        return result;
    }

    /** True when the YSM mod itself is on the classpath (regardless of version). */
    static boolean ysmInstalled() {
        try {
            Class.forName(YSM_MAIN_CLASS, false, YsmScreens.class.getClassLoader());
            return true;
        } catch (Throwable ignored) {
            return false;
        }
    }

    /** True when one candidate for {@code key} resolves to a Screen subclass. */
    static boolean available(String key) {
        if (RESOLVED.containsKey(key)) {
            return true;
        }
        for (String name : CANDIDATES.getOrDefault(key, List.of())) {
            try {
                Class<?> candidate = Class.forName(name, false, YsmScreens.class.getClassLoader());
                if (Screen.class.isAssignableFrom(candidate)) {
                    RESOLVED.put(key, candidate);
                    LOGGER.info("YSM Quick Menu: screen '{}' resolved to {}", key, candidate.getName());
                    return true;
                }
                LOGGER.debug("YSM Quick Menu: class {} exists but is not a Screen; skipped.", name);
            } catch (Throwable ignored) {
                // Not in this YSM build; try the next candidate.
            }
        }
        return false;
    }

    static String candidateList(String key) {
        List<String> candidates = CANDIDATES.getOrDefault(key, List.of());
        return candidates.isEmpty() ? "<none>" : String.join(", ", candidates);
    }

    static String resolvedName(String key) {
        Class<?> type = RESOLVED.get(key);
        return type == null ? "<none>" : type.getName();
    }

    static void open(String key) {
        Class<?> type = available(key) ? RESOLVED.get(key) : null;
        if (type == null) {
            throw new IllegalStateException(
                    "YSM Quick Menu: none of the known YSM screen classes for '" + key + "' exists in this YSM build. "
                            + "YSM re-obfuscates class names on almost every release, so the candidate list needs updating. "
                            + "Edit " + configPath + " (add the new class name under \"screens\".\"" + key + "\") or update "
                            + BUNDLED_RESOURCE + " in the mod jar. Tried: " + candidateList(key));
        }
        try {
            Screen screen = (Screen) type.getConstructor().newInstance();
            Minecraft.getInstance().setScreen(screen);
        } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
            throw new IllegalStateException(
                    "YSM Quick Menu: failed to open YSM screen '" + key + "' (" + type.getName()
                            + ") - YSM may have changed its constructor. Config: " + configPath
                            + "; bundled: " + BUNDLED_RESOURCE + "; tried: " + candidateList(key), e);
        }
    }
}
