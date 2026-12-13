package com.autokill.gui;

import com.autokill.AutoKillMod;
import com.autokill.config.AutoKillConfig;
import com.autokill.i18n.I18n;
import com.autokill.pathing.BaritoneBridge;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import org.lwjgl.glfw.GLFW;

import java.util.*;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Function;

/**
 * Compact (70% scale) Insert-key mod menu GUI for Auto Kill.
 * Features:
 * - 12-language Globe picker
 * - Pill toggle switches (gray OFF / green ON) for boolean settings
 * - Per-setting Reset-to-Default (↺) buttons for numeric & enum settings
 * - Clickable & draggable scrollbar in Entities tab
 * - Meteor-style Toggle Keybind box (default: None)
 * Create By LeeJ MineRapp.
 */
public class AutoKillScreen extends Screen {
    private enum Tab {
        ENTITIES("tab.entities"),
        PATHFINDING("tab.pathfinding"),
        KILLAURA("tab.killaura"),
        CRITICALS("tab.criticals");

        final String langKey;
        Tab(String langKey) { this.langKey = langKey; }
        String label() { return I18n.tr(langKey); }
    }

    private enum EntityFilter {
        ALL("entities.filter.all"),
        HOSTILE("entities.filter.hostile"),
        PASSIVE("entities.filter.passive"),
        SELECTED("entities.filter.selected");

        final String langKey;
        EntityFilter(String langKey) { this.langKey = langKey; }
        String label() { return I18n.tr(langKey); }
    }

    private static Tab currentTab = Tab.ENTITIES;
    private static EntityFilter entityFilter = EntityFilter.ALL;
    private static String lastSearch = "";

    // Compact 70% panel dimensions (was 520x336 -> now 376x244)
    private int panelX, panelY, panelW, panelH;
    private int listX, listY, listW, listH;
    private static final int ROW_HEIGHT = 17;
    private static final int SCROLLBAR_W = 7;

    // Scrollbar drag state
    private boolean draggingScrollbar = false;

    // Globe button & language dropdown
    private int globeX, globeY;
    private static final int GLOBE_SIZE = 18;
    private boolean langDropdownOpen = false;
    private int dropX, dropY, dropW, dropH;
    private static final int LANG_ROW_H = 15;

    // Meteor-style Keybind box in footer
    private int bindX, bindY, bindW, bindH;
    private boolean listeningForBind = false;

    private EditBox searchBox;
    private final List<EntityType<?>> allLivingTypes = new ArrayList<>();
    private final List<EntityType<?>> filteredTypes = new ArrayList<>();
    private final Map<EntityType<?>, Integer> nearbyCounts = new HashMap<>();
    private double scrollOffset = 0.0;

    public AutoKillScreen() {
        super(Component.literal("Auto Kill"));
        I18n.reload();
        collectAllLivingEntityTypes();
    }

    private void collectAllLivingEntityTypes() {
        allLivingTypes.clear();
        for (EntityType<?> type : BuiltInRegistries.ENTITY_TYPE) {
            MobCategory cat = type.getCategory();
            if (cat != MobCategory.MISC || type == EntityType.PLAYER || type == EntityType.IRON_GOLEM
                    || type == EntityType.SNOW_GOLEM || type == EntityType.VILLAGER) {
                allLivingTypes.add(type);
            }
        }
        allLivingTypes.sort(Comparator.comparing(t -> t.getDescription().getString().toLowerCase(Locale.ROOT)));
    }

    private void refreshNearbyCounts() {
        nearbyCounts.clear();
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) return;
        for (Entity e : mc.level.entitiesForRendering()) {
            if (e == mc.player || !e.isAlive()) continue;
            nearbyCounts.merge(e.getType(), 1, Integer::sum);
        }
    }

    private void refreshFilteredEntities() {
        AutoKillConfig cfg = AutoKillConfig.get();
        String query = (searchBox != null ? searchBox.getValue() : lastSearch).trim().toLowerCase(Locale.ROOT);
        lastSearch = query;
        filteredTypes.clear();

        for (EntityType<?> type : allLivingTypes) {
            if (entityFilter == EntityFilter.HOSTILE && type.getCategory() != MobCategory.MONSTER) continue;
            if (entityFilter == EntityFilter.PASSIVE && (type.getCategory() == MobCategory.MONSTER || type == EntityType.PLAYER)) continue;
            if (entityFilter == EntityFilter.SELECTED && !cfg.isEntitySelected(type)) continue;

            if (!query.isEmpty()) {
                String name = type.getDescription().getString().toLowerCase(Locale.ROOT);
                String id = BuiltInRegistries.ENTITY_TYPE.getKey(type).toString().toLowerCase(Locale.ROOT);
                if (!name.contains(query) && !id.contains(query)) continue;
            }
            filteredTypes.add(type);
        }

        filteredTypes.sort((a, b) -> {
            boolean selA = cfg.isEntitySelected(a);
            boolean selB = cfg.isEntitySelected(b);
            if (selA != selB) return selA ? -1 : 1;
            int cntA = nearbyCounts.getOrDefault(a, 0);
            int cntB = nearbyCounts.getOrDefault(b, 0);
            if (cntA != cntB) return Integer.compare(cntB, cntA);
            return a.getDescription().getString().compareToIgnoreCase(b.getDescription().getString());
        });

        clampScroll();
    }

    private void clampScroll() {
        int maxScroll = Math.max(0, filteredTypes.size() * ROW_HEIGHT - listH);
        scrollOffset = Mth.clamp(scrollOffset, 0, maxScroll);
    }

    @Override
    protected void init() {
        super.init();
        clearWidgets();

        panelW = Math.min(376, this.width - 16);
        panelH = Math.min(244, this.height - 16);
        panelX = (this.width - panelW) / 2;
        panelY = (this.height - panelH) / 2;

        // Globe button to the left of Master ON/OFF button
        int masterW = 92;
        globeX = panelX + panelW - masterW - GLOBE_SIZE - 12;
        globeY = panelY + 3;

        dropW = 132;
        dropH = I18n.LANGUAGES.size() * LANG_ROW_H + 18;
        dropX = Math.min(globeX, panelX + panelW - dropW - 4);
        dropY = globeY + GLOBE_SIZE + 2;

        // Keybind box in footer right
        bindW = 112;
        bindH = 14;
        bindX = panelX + panelW - bindW - 8;
        bindY = panelY + panelH - 17;

        AutoKillConfig cfg = AutoKillConfig.get();

        // Master ON/OFF button (normal button, no toggle switch as requested)
        addRenderableWidget(Button.builder(
                Component.literal(cfg.enabled ? I18n.tr("menu.master.on") : I18n.tr("menu.master.off")),
                btn -> {
                    cfg.enabled = !cfg.enabled;
                    AutoKillConfig.save();
                    if (!cfg.enabled) {
                        AutoKillMod.stopAll(Minecraft.getInstance());
                    }
                    btn.setMessage(Component.literal(cfg.enabled ? I18n.tr("menu.master.on") : I18n.tr("menu.master.off")));
                }
        ).bounds(panelX + panelW - masterW - 8, panelY + 3, masterW, 18).build());

        // Tab bar
        int tabY = panelY + 26;
        int tabW = (panelW - 16 - 9) / 4;
        Tab[] tabs = Tab.values();
        for (int i = 0; i < tabs.length; i++) {
            final Tab tab = tabs[i];
            String title = tab == Tab.ENTITIES
                    ? tab.label() + " (" + cfg.selectedEntities.size() + ")"
                    : tab.label();
            Button tabBtn = Button.builder(Component.literal(title), btn -> {
                currentTab = tab;
                langDropdownOpen = false;
                listeningForBind = false;
                init();
            }).bounds(panelX + 8 + i * (tabW + 3), tabY, tabW, 16).build();
            tabBtn.active = (currentTab != tab);
            addRenderableWidget(tabBtn);
        }

        int contentY = panelY + 46;
        switch (currentTab) {
            case ENTITIES -> initEntitiesTab(contentY);
            case PATHFINDING -> initPathfindingTab(contentY);
            case KILLAURA -> initKillAuraTab(contentY);
            case CRITICALS -> initCriticalsTab(contentY);
        }
    }

    private void initEntitiesTab(int startY) {
        refreshNearbyCounts();
        AutoKillConfig cfg = AutoKillConfig.get();

        searchBox = new EditBox(this.font, panelX + 8, startY, panelW - 16, 15, Component.literal(I18n.tr("entities.search.hint")));
        searchBox.setHint(Component.literal(I18n.tr("entities.search.hint")));
        searchBox.setValue(lastSearch);
        searchBox.setResponder(s -> {
            scrollOffset = 0;
            refreshFilteredEntities();
        });
        addRenderableWidget(searchBox);

        int rowY = startY + 18;
        int x = panelX + 8;
        for (EntityFilter f : EntityFilter.values()) {
            Button btn = Button.builder(Component.literal(f.label()), b -> {
                entityFilter = f;
                scrollOffset = 0;
                init();
            }).bounds(x, rowY, 50, 15).build();
            btn.active = (entityFilter != f);
            addRenderableWidget(btn);
            x += 52;
        }

        addRenderableWidget(Button.builder(Component.literal(I18n.tr("entities.action.add_hostile")), b -> {
            for (EntityType<?> t : allLivingTypes) {
                if (t.getCategory() == MobCategory.MONSTER) {
                    cfg.setEntitySelected(t, true);
                }
            }
            AutoKillConfig.save();
            init();
        }).bounds(panelX + panelW - 102, rowY, 50, 15).build());

        addRenderableWidget(Button.builder(Component.literal(I18n.tr("entities.action.clear")), b -> {
            cfg.selectedEntities.clear();
            AutoKillConfig.save();
            init();
        }).bounds(panelX + panelW - 50, rowY, 42, 15).build());

        listX = panelX + 8;
        listY = rowY + 18;
        listW = panelW - 16;
        listH = (panelY + panelH - 21) - listY;

        refreshFilteredEntities();
    }

    private void initPathfindingTab(int startY) {
        AutoKillConfig cfg = AutoKillConfig.get();
        int col1 = panelX + 8;
        int w = (panelW - 16 - 6) / 2;
        int col2 = col1 + w + 6;
        int y = startY;

        addToggleSwitch(col1, y, w, I18n.tr("path.auto_follow"), () -> cfg.autoFollow, v -> cfg.autoFollow = v);
        addCycleWithReset(col2, y, w,
                () -> I18n.trf("path.engine", cfg.pathfinderMode.getDisplayName()),
                () -> cfg.pathfinderMode = cfg.pathfinderMode.next(),
                () -> cfg.pathfinderMode = AutoKillConfig.PathfinderMode.AUTO);
        y += 22;

        addSliderWithReset(col1, y, w, 16.0, 128.0, 64.0, cfg.followRange,
                v -> I18n.trf("path.follow_range", v),
                v -> cfg.followRange = Math.round(v));
        addSliderWithReset(col2, y, w, 1.5, 5.0, 2.8, cfg.stopDistance,
                v -> I18n.trf("path.stop_distance", v),
                v -> cfg.stopDistance = Math.round(v * 10.0) / 10.0);
        y += 22;

        addToggleSwitch(col1, y, w, I18n.tr("path.pause_combat"), () -> cfg.pauseOnCombat, v -> cfg.pauseOnCombat = v);
        addToggleSwitch(col2, y, w, I18n.tr("path.sprint"), () -> cfg.sprint, v -> cfg.sprint = v);
        y += 22;

        addToggleSwitch(col1, y, w, I18n.tr("path.show_hud"), () -> cfg.showHud, v -> cfg.showHud = v);
    }

    private void initKillAuraTab(int startY) {
        AutoKillConfig cfg = AutoKillConfig.get();
        int col1 = panelX + 8;
        int w = (panelW - 16 - 6) / 2;
        int col2 = col1 + w + 6;
        int y = startY;

        addToggleSwitch(col1, y, w, I18n.tr("ka.enable"), () -> cfg.killAuraEnabled, v -> cfg.killAuraEnabled = v);
        addCycleWithReset(col2, y, w,
                () -> I18n.trf("ka.rotation", cfg.rotationMode.getDisplayName()),
                () -> cfg.rotationMode = cfg.rotationMode.next(),
                () -> cfg.rotationMode = AutoKillConfig.RotationMode.NONE);
        y += 20;

        addSliderWithReset(col1, y, w, 1.0, 6.0, 4.2, cfg.range,
                v -> I18n.trf("ka.range", v),
                v -> cfg.range = Math.round(v * 100.0) / 100.0);
        addSliderWithReset(col2, y, w, 0.0, 6.0, 3.0, cfg.wallsRange,
                v -> I18n.trf("ka.walls_range", v),
                v -> cfg.wallsRange = Math.round(v * 100.0) / 100.0);
        y += 20;

        addCycleWithReset(col1, y, w,
                () -> I18n.trf("ka.priority", cfg.sortPriority.getDisplayName()),
                () -> cfg.sortPriority = cfg.sortPriority.next(),
                () -> cfg.sortPriority = AutoKillConfig.SortPriority.LOWEST_DISTANCE);
        addSliderWithReset(col2, y, w, 1.0, 10.0, 1.0, cfg.maxTargets,
                v -> I18n.trf("ka.max_targets", (int) Math.round(v)),
                v -> cfg.maxTargets = (int) Math.round(v));
        y += 20;

        addToggleSwitch(col1, y, w, I18n.tr("ka.smart_cooldown"), () -> cfg.smartCooldown, v -> cfg.smartCooldown = v);
        addSliderWithReset(col2, y, w, 0.0, 40.0, 10.0, cfg.customDelayTicks,
                v -> I18n.trf("ka.custom_delay", (int) Math.round(v)),
                v -> cfg.customDelayTicks = (int) Math.round(v));
        y += 20;

        addToggleSwitch(col1, y, w, I18n.tr("ka.auto_switch"), () -> cfg.autoSwitch, v -> cfg.autoSwitch = v);
        addToggleSwitch(col2, y, w, I18n.tr("ka.swap_back"), () -> cfg.swapBack, v -> cfg.swapBack = v);
        y += 20;

        addCycleWithReset(col1, y, w,
                () -> I18n.trf("ka.shield", cfg.shieldMode.getDisplayName()),
                () -> cfg.shieldMode = cfg.shieldMode.next(),
                () -> cfg.shieldMode = AutoKillConfig.ShieldMode.BREAK);
        addToggleSwitch(col2, y, w, I18n.tr("ka.pause_use"), () -> cfg.pauseOnUse, v -> cfg.pauseOnUse = v);
        y += 20;

        addToggleSwitch(col1, y, w, I18n.tr("ka.ignore_tamed"), () -> cfg.ignoreTamed, v -> cfg.ignoreTamed = v);
        addToggleSwitch(col2, y, w, I18n.tr("ka.ignore_named"), () -> cfg.ignoreNamed, v -> cfg.ignoreNamed = v);
        y += 20;

        addToggleSwitch(col1, y, w, I18n.tr("ka.ignore_babies"), () -> cfg.ignoreBabies, v -> cfg.ignoreBabies = v);
    }

    private void initCriticalsTab(int startY) {
        AutoKillConfig cfg = AutoKillConfig.get();
        int col1 = panelX + 8;
        int w = (panelW - 16 - 6) / 2;
        int col2 = col1 + w + 6;
        int y = startY;

        addToggleSwitch(col1, y, w, I18n.tr("crit.enable"), () -> cfg.criticalsEnabled, v -> cfg.criticalsEnabled = v);
        addCycleWithReset(col2, y, w,
                () -> I18n.trf("crit.mode", cfg.criticalsMode.getDisplayName()),
                () -> cfg.criticalsMode = cfg.criticalsMode.next(),
                () -> cfg.criticalsMode = AutoKillConfig.CriticalsMode.PACKET);
        y += 22;

        addToggleSwitch(col1, y, w, I18n.tr("crit.only_ka"), () -> cfg.criticalsOnlyWithKillAura,
                v -> cfg.criticalsOnlyWithKillAura = v);
    }

    /**
     * Renders a setting row with a pill toggle switch on the right end:
     * Gray background when OFF, Green background when ON. No reset button.
     */
    private void addToggleSwitch(int x, int y, int w, String label, BooleanSupplier getter, Consumer<Boolean> setter) {
        addRenderableWidget(new ToggleSwitchWidget(x, y, w, 17, label, getter, setter));
    }

    /**
     * Cycle enum button + compact Reset-to-Default (↺) button on the right.
     */
    private void addCycleWithReset(int x, int y, int w, java.util.function.Supplier<String> labelSupplier,
                                   Runnable onCycle, Runnable onReset) {
        int resetW = 16;
        int btnW = w - resetW - 2;
        Button mainBtn = Button.builder(Component.literal(labelSupplier.get()), btn -> {
            onCycle.run();
            AutoKillConfig.save();
            btn.setMessage(Component.literal(labelSupplier.get()));
        }).bounds(x, y, btnW, 17).build();
        addRenderableWidget(mainBtn);

        addRenderableWidget(Button.builder(Component.literal("↺"), btn -> {
            onReset.run();
            AutoKillConfig.save();
            mainBtn.setMessage(Component.literal(labelSupplier.get()));
        }).bounds(x + btnW + 2, y, resetW, 17).build());
    }

    /**
     * Slider + compact Reset-to-Default (↺) button on the right.
     */
    private void addSliderWithReset(int x, int y, int w, double min, double max, double defaultVal, double current,
                                    Function<Double, String> formatter, Consumer<Double> setter) {
        int resetW = 16;
        int sliderW = w - resetW - 2;
        double norm = Mth.clamp((current - min) / (max - min), 0.0, 1.0);
        ResettableSlider slider = new ResettableSlider(x, y, sliderW, 17, min, max, norm, formatter, setter);
        addRenderableWidget(slider);

        addRenderableWidget(Button.builder(Component.literal("↺"), btn -> {
            setter.accept(defaultVal);
            AutoKillConfig.save();
            slider.setToValue(defaultVal);
        }).bounds(x + sliderW + 2, y, resetW, 17).build());
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        // Dark cyberpunk panel & neon border
        g.fill(panelX - 1, panelY - 1, panelX + panelW + 1, panelY + panelH + 1, 0xFF7B3FE4);
        g.fill(panelX, panelY, panelX + panelW, panelY + panelH, 0xE614141C);
        g.fill(panelX, panelY, panelX + panelW, panelY + 24, 0xFF1E1E2E);

        // Header title & Baritone status badge
        String title = I18n.tr("menu.title");
        g.drawString(this.font, title, panelX + 8, panelY + 8, 0xFFFFFFFF, true);
        boolean baritoneReady = BaritoneBridge.isAvailable();
        String status = baritoneReady ? I18n.tr("menu.baritone.ready") : I18n.tr("menu.baritone.builtin");
        int statusColor = baritoneReady ? 0xFF55FF55 : 0xFF55DDFF;
        g.drawString(this.font, status, panelX + 12 + this.font.width(title), panelY + 8, statusColor, false);

        // Globe icon button (language switcher)
        renderGlobeButton(g, mouseX, mouseY);

        super.render(g, mouseX, mouseY, partialTick);

        if (currentTab == Tab.ENTITIES) {
            renderEntityList(g, mouseX, mouseY);
        } else if (currentTab == Tab.PATHFINDING) {
            renderPathfindingInfo(g);
        } else if (currentTab == Tab.CRITICALS) {
            renderCriticalsInfo(g);
        }

        // Footer bar: Credit on left + Meteor-style Keybind box on right
        g.fill(panelX, panelY + panelH - 19, panelX + panelW, panelY + panelH, 0xFF1A1A28);
        String credit = I18n.tr("menu.credit") + " | 1.21.11";
        g.drawString(this.font, credit, panelX + 8, panelY + panelH - 13, 0xFF8888AA, false);
        renderKeybindBox(g, mouseX, mouseY);

        // Render language dropdown on top of everything when open
        if (langDropdownOpen) {
            renderLanguageDropdown(g, mouseX, mouseY);
        }
    }

    private void renderKeybindBox(GuiGraphics g, int mouseX, int mouseY) {
        boolean hovered = !langDropdownOpen && isInside(mouseX, mouseY, bindX, bindY, bindW, bindH);
        int border = listeningForBind ? 0xFF00E5FF : (hovered ? 0xFFAA77FF : 0xFF444460);
        int bg = listeningForBind ? 0xFF28284A : 0xFF12121D;

        g.fill(bindX, bindY, bindX + bindW, bindY + bindH, border);
        g.fill(bindX + 1, bindY + 1, bindX + bindW - 1, bindY + bindH - 1, bg);

        String keyText;
        if (listeningForBind) {
            keyText = I18n.tr("menu.bind.listening");
        } else {
            int code = AutoKillConfig.get().toggleKeyCode;
            keyText = code > 0 ? getKeyDisplayName(code) : I18n.tr("menu.bind.none");
        }
        String fullText = I18n.tr("menu.bind") + ": " + keyText;
        int color = listeningForBind ? 0xFF00E5FF : (AutoKillConfig.get().toggleKeyCode > 0 ? 0xFF55FF55 : 0xFFCCCCCC);
        int tx = bindX + (bindW - this.font.width(fullText)) / 2;
        g.drawString(this.font, fullText, tx, bindY + 3, color, false);
    }

    private String getKeyDisplayName(int keyCode) {
        try {
            String name = InputConstants.Type.KEYSYM.getOrCreate(keyCode).getDisplayName().getString();
            if (name != null && !name.isBlank()) return name;
        } catch (Exception ignored) {
        }
        String glfw = GLFW.glfwGetKeyName(keyCode, 0);
        return glfw != null ? glfw.toUpperCase(Locale.ROOT) : ("Key " + keyCode);
    }

    private void renderGlobeButton(GuiGraphics g, int mouseX, int mouseY) {
        boolean hovered = isInside(mouseX, mouseY, globeX, globeY, GLOBE_SIZE, GLOBE_SIZE);
        int border = (langDropdownOpen || hovered) ? 0xFF00E5FF : 0xFF7B3FE4;
        int bg = (langDropdownOpen || hovered) ? 0xFF2B2B44 : 0xFF1A1A28;

        g.fill(globeX, globeY, globeX + GLOBE_SIZE, globeY + GLOBE_SIZE, border);
        g.fill(globeX + 1, globeY + 1, globeX + GLOBE_SIZE - 1, globeY + GLOBE_SIZE - 1, bg);

        int ox = globeX + 3;
        int oy = globeY + 3;
        int ocean = 0xFF1E88E5;
        int land = 0xFF43D166;
        int grid = 0xFF80D8FF;

        g.fill(ox + 3, oy + 0, ox + 9, oy + 12, ocean);
        g.fill(ox + 1, oy + 1, ox + 11, oy + 11, ocean);
        g.fill(ox + 0, oy + 3, ox + 12, oy + 9, ocean);

        g.fill(ox + 2, oy + 2, ox + 5, oy + 5, land);
        g.fill(ox + 3, oy + 5, ox + 5, oy + 8, land);
        g.fill(ox + 7, oy + 3, ox + 10, oy + 6, land);
        g.fill(ox + 8, oy + 6, ox + 10, oy + 9, land);
        g.fill(ox + 6, oy + 8, ox + 8, oy + 10, land);

        g.fill(ox + 1, oy + 6, ox + 11, oy + 7, grid);
        g.fill(ox + 6, oy + 1, ox + 7, oy + 11, grid);
    }

    private void renderLanguageDropdown(GuiGraphics g, int mouseX, int mouseY) {
        g.fill(dropX - 1, dropY - 1, dropX + dropW + 1, dropY + dropH + 1, 0xFF00E5FF);
        g.fill(dropX, dropY, dropX + dropW, dropY + dropH, 0xF5141422);

        g.fill(dropX, dropY, dropX + dropW, dropY + 16, 0xFF222238);
        g.drawString(this.font, I18n.tr("menu.language.title"), dropX + 6, dropY + 4, 0xFF00E5FF, true);

        String currentCode = I18n.getCurrentCode();
        int rowStart = dropY + 17;

        for (int i = 0; i < I18n.LANGUAGES.size(); i++) {
            I18n.Language lang = I18n.LANGUAGES.get(i);
            int ry = rowStart + i * LANG_ROW_H;
            boolean active = lang.code().equals(currentCode);
            boolean hovered = isInside(mouseX, mouseY, dropX, ry, dropW, LANG_ROW_H);

            int rowBg = active ? 0x993B1F6E : (hovered ? 0x55FFFFFF : 0x00000000);
            if (rowBg != 0) {
                g.fill(dropX + 1, ry, dropX + dropW - 1, ry + LANG_ROW_H, rowBg);
            }

            String prefix = active ? "✓ " : "  ";
            int textColor = active ? 0xFF55FF55 : (hovered ? 0xFFFFFFFF : 0xFFCCCCCC);
            g.drawString(this.font, prefix + lang.nativeName(), dropX + 5, ry + 3, textColor, false);
        }
    }

    private void renderEntityList(GuiGraphics g, int mouseX, int mouseY) {
        g.fill(listX, listY, listX + listW, listY + listH, 0xCC0D0D14);
        g.enableScissor(listX, listY, listX + listW - SCROLLBAR_W - 1, listY + listH);

        AutoKillConfig cfg = AutoKillConfig.get();
        int totalHeight = filteredTypes.size() * ROW_HEIGHT;
        int startIndex = Math.max(0, (int) (scrollOffset / ROW_HEIGHT));
        int endIndex = Math.min(filteredTypes.size(), startIndex + (listH / ROW_HEIGHT) + 2);

        for (int i = startIndex; i < endIndex; i++) {
            EntityType<?> type = filteredTypes.get(i);
            int ry = listY + i * ROW_HEIGHT - (int) scrollOffset;
            boolean hovered = !langDropdownOpen && !draggingScrollbar
                    && mouseX >= listX && mouseX <= listX + listW - SCROLLBAR_W - 2
                    && mouseY >= Math.max(listY, ry) && mouseY < Math.min(listY + listH, ry + ROW_HEIGHT);
            boolean selected = cfg.isEntitySelected(type);

            int bg = selected ? 0x663B1F6E : (hovered ? 0x44FFFFFF : (i % 2 == 0 ? 0x22000000 : 0x11000000));
            g.fill(listX + 1, ry, listX + listW - SCROLLBAR_W - 2, ry + ROW_HEIGHT - 1, bg);

            int cbX = listX + 5;
            int cbY = ry + 3;
            g.fill(cbX, cbY, cbX + 10, cbY + 10, selected ? 0xFF2ECC71 : 0xFF3A3A4A);
            if (selected) {
                g.drawString(this.font, "v", cbX + 2, cbY + 1, 0xFFFFFFFF, false);
            }

            String name = type.getDescription().getString();
            Identifier id = BuiltInRegistries.ENTITY_TYPE.getKey(type);
            g.drawString(this.font, name, cbX + 14, ry + 4, selected ? 0xFFFFFFFF : 0xFFCCCCCC, false);

            int idX = cbX + 14 + this.font.width(name) + 4;
            if (idX < listX + listW - 120) {
                g.drawString(this.font, "(" + id.getPath() + ")", idX, ry + 4, 0xFF777788, false);
            }

            int nearby = nearbyCounts.getOrDefault(type, 0);
            if (nearby > 0) {
                String cntStr = I18n.trf("entities.nearby", nearby);
                g.drawString(this.font, cntStr, listX + listW - 112, ry + 4, 0xFFFFDD55, false);
            }

            String catTag = getCategoryLabel(type);
            int catColor = getCategoryColor(type);
            g.drawString(this.font, catTag, listX + listW - 58, ry + 4, catColor, false);
        }

        g.disableScissor();

        // Clickable & draggable scrollbar
        if (totalHeight > listH) {
            int trackX = listX + listW - SCROLLBAR_W;
            int barH = Math.max(18, (int) ((double) listH * listH / totalHeight));
            int maxScroll = totalHeight - listH;
            int barY = listY + (int) ((scrollOffset / maxScroll) * (listH - barH));

            boolean barHovered = isInside(mouseX, mouseY, trackX, listY, SCROLLBAR_W, listH);
            g.fill(trackX, listY, trackX + SCROLLBAR_W, listY + listH, 0x77222233);
            int thumbColor = (draggingScrollbar || barHovered) ? 0xFF00E5FF : 0xFF7B3FE4;
            g.fill(trackX + 1, barY, trackX + SCROLLBAR_W - 1, barY + barH, thumbColor);
        }
    }

    private void updateScrollFromMouseY(double mouseY) {
        int totalHeight = filteredTypes.size() * ROW_HEIGHT;
        if (totalHeight <= listH) {
            scrollOffset = 0;
            return;
        }
        int barH = Math.max(18, (int) ((double) listH * listH / totalHeight));
        int trackScrollable = Math.max(1, listH - barH);
        double rel = (mouseY - listY - barH / 2.0) / trackScrollable;
        int maxScroll = totalHeight - listH;
        scrollOffset = Mth.clamp(rel * maxScroll, 0.0, maxScroll);
    }

    private void renderPathfindingInfo(GuiGraphics g) {
        int y = panelY + 140;
        int h = (panelY + panelH - 23) - y;
        if (h < 34) return;
        g.fill(panelX + 8, y, panelX + panelW - 8, y + h, 0x660D0D14);
        g.drawString(this.font, I18n.tr("path.notes.title"), panelX + 14, y + 6, 0xFFAA88FF, true);
        g.drawString(this.font, I18n.tr("path.notes.line1"), panelX + 14, y + 18, 0xFFCCCCCC, false);
        g.drawString(this.font, I18n.tr("path.notes.line3"), panelX + 14, y + 30, 0xFFCCCCCC, false);
    }

    private void renderCriticalsInfo(GuiGraphics g) {
        AutoKillConfig cfg = AutoKillConfig.get();
        int y = panelY + 98;
        g.fill(panelX + 8, y, panelX + panelW - 8, y + 54, 0x660D0D14);
        g.drawString(this.font, I18n.trf("crit.selected", cfg.criticalsMode.getDisplayName()), panelX + 14, y + 7, 0xFFAA88FF, true);
        g.drawString(this.font, cfg.criticalsMode.getDescription(), panelX + 14, y + 21, 0xFFFFFFFF, false);
        g.drawString(this.font, I18n.tr("crit.ref"), panelX + 14, y + 36, 0xFF888899, false);
    }

    private String getCategoryLabel(EntityType<?> type) {
        if (type == EntityType.PLAYER) return I18n.tr("entities.cat.player");
        return switch (type.getCategory()) {
            case MONSTER -> I18n.tr("entities.cat.hostile");
            case CREATURE, WATER_CREATURE, AXOLOTLS, UNDERGROUND_WATER_CREATURE, WATER_AMBIENT, AMBIENT -> I18n.tr("entities.cat.passive");
            default -> I18n.tr("entities.cat.neutral");
        };
    }

    private int getCategoryColor(EntityType<?> type) {
        if (type == EntityType.PLAYER) return 0xFF55FFFF;
        return switch (type.getCategory()) {
            case MONSTER -> 0xFFFF5555;
            case CREATURE, WATER_CREATURE, AXOLOTLS, UNDERGROUND_WATER_CREATURE, WATER_AMBIENT, AMBIENT -> 0xFF55FF55;
            default -> 0xFFAAAAAA;
        };
    }

    private boolean isInside(double mx, double my, int x, int y, int w, int h) {
        return mx >= x && mx < x + w && my >= y && my < y + h;
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        double mouseX = event.x();
        double mouseY = event.y();

        if (event.button() == 0) {
            // 1. Toggle globe dropdown
            if (isInside(mouseX, mouseY, globeX, globeY, GLOBE_SIZE, GLOBE_SIZE)) {
                langDropdownOpen = !langDropdownOpen;
                listeningForBind = false;
                return true;
            }

            // 2. Language dropdown interaction
            if (langDropdownOpen) {
                if (isInside(mouseX, mouseY, dropX, dropY, dropW, dropH)) {
                    int rowStart = dropY + 17;
                    int idx = (int) ((mouseY - rowStart) / LANG_ROW_H);
                    if (idx >= 0 && idx < I18n.LANGUAGES.size()) {
                        I18n.setLanguage(I18n.LANGUAGES.get(idx).code());
                        langDropdownOpen = false;
                        init();
                    }
                    return true;
                } else {
                    langDropdownOpen = false;
                    return true;
                }
            }

            // 3. Meteor-style Keybind box click
            if (isInside(mouseX, mouseY, bindX, bindY, bindW, bindH)) {
                listeningForBind = !listeningForBind;
                if (searchBox != null) searchBox.setFocused(false);
                return true;
            } else if (listeningForBind) {
                listeningForBind = false;
            }

            // 4. Entities tab: Scrollbar click/drag OR entity row click
            if (currentTab == Tab.ENTITIES) {
                int trackX = listX + listW - SCROLLBAR_W;
                if (filteredTypes.size() * ROW_HEIGHT > listH
                        && isInside(mouseX, mouseY, trackX, listY, SCROLLBAR_W, listH)) {
                    draggingScrollbar = true;
                    updateScrollFromMouseY(mouseY);
                    return true;
                }

                if (mouseX >= listX && mouseX < trackX - 1 && mouseY >= listY && mouseY <= listY + listH) {
                    int index = (int) ((mouseY - listY + scrollOffset) / ROW_HEIGHT);
                    if (index >= 0 && index < filteredTypes.size()) {
                        EntityType<?> clicked = filteredTypes.get(index);
                        AutoKillConfig.get().toggleEntity(clicked);
                        init();
                        return true;
                    }
                }
            }
        }
        return super.mouseClicked(event, doubleClick);
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent event, double dragX, double dragY) {
        if (draggingScrollbar && currentTab == Tab.ENTITIES) {
            updateScrollFromMouseY(event.y());
            return true;
        }
        return super.mouseDragged(event, dragX, dragY);
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent event) {
        if (draggingScrollbar) {
            draggingScrollbar = false;
            return true;
        }
        return super.mouseReleased(event);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (!langDropdownOpen && currentTab == Tab.ENTITIES
                && mouseX >= listX && mouseX <= listX + listW
                && mouseY >= listY && mouseY <= listY + listH) {
            scrollOffset -= scrollY * ROW_HEIGHT * 1.5;
            clampScroll();
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        if (listeningForBind) {
            int key = event.key();
            if (key == GLFW.GLFW_KEY_ESCAPE || key == GLFW.GLFW_KEY_BACKSPACE || key == GLFW.GLFW_KEY_DELETE) {
                AutoKillConfig.get().toggleKeyCode = -1;
            } else if (key != GLFW.GLFW_KEY_INSERT && key > 0) {
                AutoKillConfig.get().toggleKeyCode = key;
            }
            AutoKillConfig.save();
            listeningForBind = false;
            return true;
        }
        if (event.key() == GLFW.GLFW_KEY_ESCAPE && langDropdownOpen) {
            langDropdownOpen = false;
            return true;
        }
        if (event.key() == GLFW.GLFW_KEY_INSERT && (searchBox == null || !searchBox.isFocused())) {
            this.onClose();
            return true;
        }
        return super.keyPressed(event);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    /**
     * Custom pill toggle switch widget: label on the left, sliding toggle pill on the right.
     * Gray background when OFF, green background when ON.
     */
    private class ToggleSwitchWidget extends AbstractWidget {
        private final String label;
        private final BooleanSupplier getter;
        private final Consumer<Boolean> setter;

        ToggleSwitchWidget(int x, int y, int width, int height, String label,
                           BooleanSupplier getter, Consumer<Boolean> setter) {
            super(x, y, width, height, Component.literal(label));
            this.label = label;
            this.getter = getter;
            this.setter = setter;
        }

        @Override
        protected void renderWidget(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
            boolean on = getter.getAsBoolean();
            boolean hovered = !langDropdownOpen && this.isHovered();

            int rowBg = hovered ? 0xFF28283E : 0xFF1D1D2D;
            int border = hovered ? 0xFF7B3FE4 : 0xFF32324A;
            g.fill(getX(), getY(), getX() + width, getY() + height, border);
            g.fill(getX() + 1, getY() + 1, getX() + width - 1, getY() + height - 1, rowBg);

            // Label on left (clipped nicely before toggle pill)
            int pillW = 24;
            int pillH = 11;
            int pillX = getX() + width - pillW - 4;
            int pillY = getY() + (height - pillH) / 2;

            g.drawString(AutoKillScreen.this.font, label, getX() + 5, getY() + (height - 8) / 2, 0xFFEAEAEA, false);

            // Toggle pill track: Gray when OFF, Green when ON
            int trackColor = on ? 0xFF2ECC71 : 0xFF5A5A6E;
            g.fill(pillX + 1, pillY, pillX + pillW - 1, pillY + pillH, trackColor);
            g.fill(pillX, pillY + 1, pillX + pillW, pillY + pillH - 1, trackColor);

            // White sliding knob (right when ON, left when OFF)
            int knobSize = 9;
            int knobX = on ? (pillX + pillW - knobSize - 1) : (pillX + 1);
            int knobY = pillY + 1;
            g.fill(knobX, knobY, knobX + knobSize, knobY + knobSize, 0xFFFFFFFF);
        }

        @Override
        public void onClick(MouseButtonEvent event, boolean doubleClick) {
            if (langDropdownOpen) return;
            boolean next = !getter.getAsBoolean();
            setter.accept(next);
            AutoKillConfig.save();
        }

        @Override
        protected void updateWidgetNarration(NarrationElementOutput output) {
        }
    }

    /**
     * Slider supporting programmatic reset to default value.
     */
    private static class ResettableSlider extends AbstractSliderButton {
        private final double min;
        private final double max;
        private final Function<Double, String> formatter;
        private final Consumer<Double> setter;

        ResettableSlider(int x, int y, int width, int height, double min, double max, double norm,
                         Function<Double, String> formatter, Consumer<Double> setter) {
            super(x, y, width, height, Component.literal(formatter.apply(min + norm * (max - min))), norm);
            this.min = min;
            this.max = max;
            this.formatter = formatter;
            this.setter = setter;
        }

        void setToValue(double val) {
            this.value = Mth.clamp((val - min) / (max - min), 0.0, 1.0);
            updateMessage();
        }

        @Override
        protected void updateMessage() {
            double val = min + this.value * (max - min);
            setMessage(Component.literal(formatter.apply(val)));
        }

        @Override
        protected void applyValue() {
            double val = min + this.value * (max - min);
            setter.accept(val);
            AutoKillConfig.save();
        }
    }
}
