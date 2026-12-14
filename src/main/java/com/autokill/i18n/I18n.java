package com.autokill.i18n;

import com.autokill.config.AutoKillConfig;
import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.lang.reflect.Type;
import java.nio.charset.StandardCharsets;
import java.util.*;

/**
 * Lightweight runtime internationalization (i18n) manager for Auto Kill.
 * Supports 12 languages with English ("en") as default and fallback.
 */
public class I18n {
    public record Language(String code, String nativeName) {}

    public static final List<Language> LANGUAGES = List.of(
            new Language("en", "English"),
            new Language("vi", "Tiếng Việt"),
            new Language("zh", "中文 (简体)"),
            new Language("es", "Español"),
            new Language("fr", "Français"),
            new Language("de", "Deutsch"),
            new Language("ja", "日本語"),
            new Language("ko", "한국어"),
            new Language("ru", "Русский"),
            new Language("pt", "Português"),
            new Language("id", "Bahasa Indonesia"),
            new Language("th", "ไทย")
    );

    private static final Gson GSON = new Gson();
    private static final Type MAP_TYPE = new TypeToken<Map<String, String>>() {}.getType();

    private static Map<String, String> fallbackEn = Collections.emptyMap();
    private static Map<String, String> activeMap = Collections.emptyMap();
    private static String loadedCode = "";

    public static void init() {
        fallbackEn = loadMap("en");
        reload();
    }

    public static void reload() {
        if (fallbackEn.isEmpty()) {
            fallbackEn = loadMap("en");
        }
        String code = AutoKillConfig.get().language;
        if (code == null || code.isBlank()) {
            code = "en";
        }
        if (!code.equals(loadedCode)) {
            activeMap = "en".equals(code) ? fallbackEn : loadMap(code);
            loadedCode = code;
        }
    }

    public static void setLanguage(String code) {
        AutoKillConfig cfg = AutoKillConfig.get();
        cfg.language = code;
        AutoKillConfig.save();
        loadedCode = "";
        reload();
    }

    public static String getCurrentCode() {
        String code = AutoKillConfig.get().language;
        return (code == null || code.isBlank()) ? "en" : code;
    }

    public static String tr(String key) {
        if (fallbackEn.isEmpty()) {
            init();
        }
        String val = activeMap.get(key);
        if (val != null) return val;
        String fb = fallbackEn.get(key);
        return fb != null ? fb : key;
    }

    public static String trf(String key, Object... args) {
        String pattern = tr(key);
        try {
            return String.format(pattern, args);
        } catch (Exception e) {
            return pattern;
        }
    }

    private static Map<String, String> loadMap(String code) {
        String path = "/assets/autokill/i18n/" + code + ".json";
        try (InputStream is = I18n.class.getResourceAsStream(path)) {
            if (is == null) return Collections.emptyMap();
            try (InputStreamReader reader = new InputStreamReader(is, StandardCharsets.UTF_8)) {
                Map<String, String> parsed = GSON.fromJson(reader, MAP_TYPE);
                return parsed != null ? parsed : Collections.emptyMap();
            }
        } catch (Exception e) {
            return Collections.emptyMap();
        }
    }
}
