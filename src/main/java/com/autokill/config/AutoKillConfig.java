package com.autokill.config;

import com.autokill.i18n.I18n;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.EntityType;
import org.jspecify.annotations.Nullable;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashSet;
import java.util.Set;

public class AutoKillConfig {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final Path CONFIG_PATH = FabricLoader.getInstance().getConfigDir().resolve("autokill.json");

    private static @Nullable AutoKillConfig instance;

    // Master switch, UI language (default: English), and Meteor-style toggle keybind (-1 = None)
    public boolean enabled = false;
    public boolean showHud = true;
    public String language = "en";
    public int toggleKeyCode = -1;
    public boolean toggleKeyIsMouse = false;

    // Selected entities (stored as registry IDs, e.g. "minecraft:zombie")
    public Set<String> selectedEntities = new LinkedHashSet<>();

    // Pathfinding (Baritone / Built-in A*)
    public boolean autoFollow = true;
    public PathfinderMode pathfinderMode = PathfinderMode.AUTO;
    public double followRange = 64.0;
    public double stopDistance = 2.8;
    public boolean pauseOnCombat = true;
    public boolean sprint = true;

    // KillAura (inspired by Meteor Client)
    public boolean killAuraEnabled = true;
    public double range = 4.2;
    public double wallsRange = 3.0;
    public RotationMode rotationMode = RotationMode.NONE;
    public SortPriority sortPriority = SortPriority.LOWEST_DISTANCE;
    public int maxTargets = 1;
    public boolean smartCooldown = true;
    public int customDelayTicks = 10;
    public boolean autoSwitch = true;
    public boolean swapBack = false;
    public ShieldMode shieldMode = ShieldMode.BREAK;
    public boolean ignoreNamed = false;
    public boolean ignoreTamed = true;
    public boolean ignoreBabies = false;
    public boolean pauseOnUse = true;

    // Criticals (inspired by Meteor Client)
    public boolean criticalsEnabled = true;
    public CriticalsMode criticalsMode = CriticalsMode.PACKET;
    public boolean criticalsOnlyWithKillAura = true;

    public enum PathfinderMode {
        AUTO("path.engine.auto"),
        BARITONE("path.engine.baritone"),
        BUILTIN("path.engine.builtin");

        private final String langKey;

        PathfinderMode(String langKey) {
            this.langKey = langKey;
        }

        public String getDisplayName() {
            return I18n.tr(langKey);
        }

        public PathfinderMode next() {
            PathfinderMode[] vals = values();
            return vals[(ordinal() + 1) % vals.length];
        }
    }

    public enum RotationMode {
        ALWAYS("ka.rot.always"),
        ON_HIT("ka.rot.on_hit"),
        NONE("ka.rot.none");

        private final String langKey;

        RotationMode(String langKey) {
            this.langKey = langKey;
        }

        public String getDisplayName() {
            return I18n.tr(langKey);
        }

        public RotationMode next() {
            RotationMode[] vals = values();
            return vals[(ordinal() + 1) % vals.length];
        }
    }

    public enum SortPriority {
        LOWEST_DISTANCE("ka.prio.lowest_dist"),
        HIGHEST_DISTANCE("ka.prio.highest_dist"),
        LOWEST_HEALTH("ka.prio.lowest_hp"),
        HIGHEST_HEALTH("ka.prio.highest_hp"),
        CLOSEST_ANGLE("ka.prio.closest_angle");

        private final String langKey;

        SortPriority(String langKey) {
            this.langKey = langKey;
        }

        public String getDisplayName() {
            return I18n.tr(langKey);
        }

        public SortPriority next() {
            SortPriority[] vals = values();
            return vals[(ordinal() + 1) % vals.length];
        }
    }

    public enum ShieldMode {
        BREAK("ka.shield.break"),
        IGNORE("ka.shield.ignore"),
        NONE("ka.shield.none");

        private final String langKey;

        ShieldMode(String langKey) {
            this.langKey = langKey;
        }

        public String getDisplayName() {
            return I18n.tr(langKey);
        }

        public ShieldMode next() {
            ShieldMode[] vals = values();
            return vals[(ordinal() + 1) % vals.length];
        }
    }

    public enum CriticalsMode {
        PACKET("crit.mode.packet", "crit.desc.packet"),
        UPDATED_NCP("crit.mode.updated_ncp", "crit.desc.updated_ncp"),
        OLD_NCP("crit.mode.old_ncp", "crit.desc.old_ncp"),
        JUMP("crit.mode.jump", "crit.desc.jump"),
        MINI_JUMP("crit.mode.mini_jump", "crit.desc.mini_jump");

        private final String nameKey;
        private final String descKey;

        CriticalsMode(String nameKey, String descKey) {
            this.nameKey = nameKey;
            this.descKey = descKey;
        }

        public String getDisplayName() {
            return I18n.tr(nameKey);
        }

        public String getDescription() {
            return I18n.tr(descKey);
        }

        public CriticalsMode next() {
            CriticalsMode[] vals = values();
            return vals[(ordinal() + 1) % vals.length];
        }
    }

    public static AutoKillConfig get() {
        AutoKillConfig cfg = instance;
        if (cfg == null) {
            load();
            cfg = instance;
        }
        return cfg != null ? cfg : new AutoKillConfig();
    }

    public static void load() {
        if (Files.exists(CONFIG_PATH)) {
            try {
                String json = Files.readString(CONFIG_PATH);
                AutoKillConfig loaded = GSON.fromJson(json, AutoKillConfig.class);
                if (loaded != null) {
                    if (loaded.selectedEntities == null) {
                        loaded.selectedEntities = new LinkedHashSet<>();
                    }
                    if (loaded.language == null || loaded.language.isBlank()) loaded.language = "en";
                    if (loaded.pathfinderMode == null) loaded.pathfinderMode = PathfinderMode.AUTO;
                    if (loaded.rotationMode == null) loaded.rotationMode = RotationMode.ON_HIT;
                    if (loaded.sortPriority == null) loaded.sortPriority = SortPriority.LOWEST_DISTANCE;
                    if (loaded.shieldMode == null) loaded.shieldMode = ShieldMode.BREAK;
                    if (loaded.criticalsMode == null) loaded.criticalsMode = CriticalsMode.PACKET;
                    instance = loaded;
                    return;
                }
            } catch (Exception ignored) {
            }
        }
        instance = new AutoKillConfig();
        // Default target: zombie so user can test immediately
        instance.selectedEntities.add("minecraft:zombie");
        save();
    }

    public static void save() {
        AutoKillConfig cfg = instance;
        if (cfg == null) return;
        try {
            Path parent = CONFIG_PATH.getParent();
            if (parent != null) {
                Files.createDirectories(parent);
            }
            Files.writeString(CONFIG_PATH, GSON.toJson(cfg));
        } catch (IOException ignored) {
        }
    }

    public boolean isEntitySelected(EntityType<?> type) {
        Identifier id = BuiltInRegistries.ENTITY_TYPE.getKey(type);
        return selectedEntities.contains(id.toString());
    }

    public void toggleEntity(EntityType<?> type) {
        Identifier id = BuiltInRegistries.ENTITY_TYPE.getKey(type);
        String key = id.toString();
        if (!selectedEntities.remove(key)) {
            selectedEntities.add(key);
        }
        save();
    }

    public void setEntitySelected(EntityType<?> type, boolean selected) {
        Identifier id = BuiltInRegistries.ENTITY_TYPE.getKey(type);
        if (selected) {
            selectedEntities.add(id.toString());
        } else {
            selectedEntities.remove(id.toString());
        }
    }
}
