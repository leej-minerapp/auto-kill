package com.autokill.gui;

import com.autokill.AutoKillMod;
import com.autokill.config.AutoKillConfig;
import com.autokill.i18n.I18n;
import com.autokill.pathing.BaritoneBridge;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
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
import java.util.function.DoubleConsumer;
import java.util.function.DoubleSupplier;
import java.util.function.Function;
import java.util.function.Supplier;

/**
 * Compact (70% scale) unified iOS Dark Mode GUI for Auto Kill.
 * Every control shares one clean iOS rounded-card visual language.
 * Create By LeeJ MineRapp.
 */
public class AutoKillScreen extends Screen {
    // === iOS Dark Mode Palette ===
    private static final int IOS_WINDOW_BG      = 0xEB1C1C1E;
    private static final int IOS_HEADER_BG      = 0xF2242426;
    private static final int IOS_CARD_BG        = 0xFF2C2C2E;
    private static final int IOS_CARD_HOVER     = 0xFF3A3A3C;
    private static final int IOS_SEGMENT_BG     = 0xFF262629;
    private static final int IOS_SEGMENT_ACTIVE = 0xFF48484A;
    private static final int IOS_SEPARATOR      = 0xFF38383A;
    private static final int IOS_WINDOW_BORDER  = 0x44FFFFFF;
    private static final int IOS_GREEN          = 0xFF34C759;
    private static final int IOS_BLUE           = 0xFF0A84FF;
    private static final int IOS_BLUE_HOVER     = 0xFF409CFF;
    private static final int IOS_GRAY_OFF       = 0xFF48484A;
    private static final int IOS_TEXT_PRIMARY   = 0xFFF2F2F7;
    private static final int IOS_TEXT_SECONDARY = 0xFFAEAEB2;
    private static final int IOS_TEXT_MUTED     = 0xFF8E8E93;
    private static final int IOS_RED            = 0xFFFF453A;
    private static final int IOS_YELLOW         = 0xFFFFD60A;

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

    private int panelX, panelY, panelW, panelH;
    private int segX, segY, segW, segH;
    private int listX, listY, listW, listH;
    private static final int ROW_HEIGHT = 17;
    private static final int SCROLLBAR_W = 6;
    private static final int CTRL_H = 18;

    private boolean draggingScrollbar = false;

    // Globe button & language dropdown
    private int globeX, globeY;
    private static final int GLOBE_SIZE = 18;
    private boolean langDropdownOpen = false;
    private int dropX, dropY, dropW, dropH;
    private static final int LANG_ROW_H = 15;

    // Footer keybind box + its reset icon button
    private int bindX, bindY, bindW, bindH;
    private int bindResetX, bindResetY, bindResetSize;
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

        panelW = Math.min(378, this.width - 16);
        panelH = Math.min(248, this.height - 16);
        panelX = (this.width - panelW) / 2;
        panelY = (this.height - panelH) / 2;

        // Top header right: Globe button + Master iOS Pill button
        int masterW = 86;
        int masterX = panelX + panelW - masterW - 8;
        int masterY = panelY + 4;
        globeX = masterX - GLOBE_SIZE - 5;
        globeY = panelY + 4;

        dropW = 132;
        dropH = I18n.LANGUAGES.size() * LANG_ROW_H + 18;
        dropX = Math.min(globeX, panelX + panelW - dropW - 6);
        dropY = globeY + GLOBE_SIZE + 3;

        // Footer keybind box + reset button on bottom-right
        bindResetSize = 15;
        bindH = 15;
        bindW = 96;
        bindResetX = panelX + panelW - bindResetSize - 8;
        bindResetY = panelY + panelH - 18;
        bindX = bindResetX - bindW - 3;
        bindY = bindResetY;

        AutoKillConfig cfg = AutoKillConfig.get();

        // Master ON/OFF iOS pill button (normal button, no toggle switch)
        addRenderableWidget(new IOSMasterButton(masterX, masterY, masterW, 18, () -> cfg.enabled, () -> {
            cfg.enabled = !cfg.enabled;
            AutoKillConfig.save();
            if (!cfg.enabled) {
                AutoKillMod.stopAll(Minecraft.getInstance());
            }
        }));

        // iOS Segmented Control Tab Bar
        segX = panelX + 8;
        segY = panelY + 29;
        segW = panelW - 16;
        segH = 18;
        Tab[] tabs = Tab.values();
        int segItemW = (segW - 4) / tabs.length;
        for (int i = 0; i < tabs.length; i++) {
            final Tab tab = tabs[i];
            int bx = segX + 2 + i * segItemW;
            int bw = (i == tabs.length - 1) ? (segX + segW - 2 - bx) : segItemW;
            String title = tab == Tab.ENTITIES
                    ? tab.label() + " (" + cfg.selectedEntities.size() + ")"
                    : tab.label();
            addRenderableWidget(new IOSSegmentButton(bx, segY + 2, bw, segH - 4, title, () -> currentTab == tab, () -> {
                currentTab = tab;
                langDropdownOpen = false;
                listeningForBind = false;
                init();
            }));
        }

        int contentY = panelY + 52;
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

        // Clean borderless EditBox drawn inside an iOS rounded search pill
        searchBox = new EditBox(this.font, panelX + 14, startY + 4, panelW - 28, 12, Component.literal(I18n.tr("entities.search.hint")));
        searchBox.setBordered(false);
        searchBox.setHint(Component.literal(I18n.tr("entities.search.hint")));
        searchBox.setValue(lastSearch);
        searchBox.setResponder(s -> {
            scrollOffset = 0;
            refreshFilteredEntities();
        });
        addRenderableWidget(searchBox);

        int rowY = startY + 20;
        int x = panelX + 8;
        for (EntityFilter f : EntityFilter.values()) {
            addRenderableWidget(new IOSPillActionButton(x, rowY, 50, 15, f.label(),
                    () -> entityFilter == f, IOS_BLUE, () -> {
                entityFilter = f;
                scrollOffset = 0;
                init();
            }));
            x += 52;
        }

        addRenderableWidget(new IOSPillActionButton(panelX + panelW - 102, rowY, 50, 15,
                I18n.tr("entities.action.add_hostile"), () -> false, IOS_CARD_HOVER, () -> {
            for (EntityType<?> t : allLivingTypes) {
                if (t.getCategory() == MobCategory.MONSTER) {
                    cfg.setEntitySelected(t, true);
                }
            }
            AutoKillConfig.save();
            init();
        }));

        addRenderableWidget(new IOSPillActionButton(panelX + panelW - 50, rowY, 42, 15,
                I18n.tr("entities.action.clear"), () -> false, IOS_CARD_HOVER, () -> {
            cfg.selectedEntities.clear();
            AutoKillConfig.save();
            init();
        }));

        listX = panelX + 8;
        listY = rowY + 19;
        listW = panelW - 16;
        listH = (panelY + panelH - 24) - listY;

        refreshFilteredEntities();
    }

    private void initPathfindingTab(int startY) {
        AutoKillConfig cfg = AutoKillConfig.get();
        int col1 = panelX + 8;
        int w = (panelW - 16 - 6) / 2;
        int col2 = col1 + w + 6;
        int y = startY;

        addToggleRow(col1, y, w, I18n.tr("path.auto_follow"), () -> cfg.autoFollow, v -> cfg.autoFollow = v);
        addModeRowWithReset(col2, y, w,
                () -> I18n.trf("path.engine", cfg.pathfinderMode.getDisplayName()),
                () -> cfg.pathfinderMode = cfg.pathfinderMode.next(),
                () -> cfg.pathfinderMode = AutoKillConfig.PathfinderMode.AUTO);
        y += 22;

        addSliderRowWithReset(col1, y, w, 16.0, 128.0, 64.0, () -> cfg.followRange,
                v -> I18n.trf("path.follow_range", v),
                v -> cfg.followRange = Math.round(v));
        addSliderRowWithReset(col2, y, w, 1.5, 5.0, 2.8, () -> cfg.stopDistance,
                v -> I18n.trf("path.stop_distance", v),
                v -> cfg.stopDistance = Math.round(v * 10.0) / 10.0);
        y += 22;

        addToggleRow(col1, y, w, I18n.tr("path.pause_combat"), () -> cfg.pauseOnCombat, v -> cfg.pauseOnCombat = v);
        addToggleRow(col2, y, w, I18n.tr("path.sprint"), () -> cfg.sprint, v -> cfg.sprint = v);
        y += 22;

        addToggleRow(col1, y, w, I18n.tr("path.show_hud"), () -> cfg.showHud, v -> cfg.showHud = v);
    }

    private void initKillAuraTab(int startY) {
        AutoKillConfig cfg = AutoKillConfig.get();
        int col1 = panelX + 8;
        int w = (panelW - 16 - 6) / 2;
        int col2 = col1 + w + 6;
        int y = startY;

        addToggleRow(col1, y, w, I18n.tr("ka.enable"), () -> cfg.killAuraEnabled, v -> cfg.killAuraEnabled = v);
        addModeRowWithReset(col2, y, w,
                () -> I18n.trf("ka.rotation", cfg.rotationMode.getDisplayName()),
                () -> cfg.rotationMode = cfg.rotationMode.next(),
                () -> cfg.rotationMode = AutoKillConfig.RotationMode.NONE);
        y += 21;

        addSliderRowWithReset(col1, y, w, 1.0, 6.0, 4.2, () -> cfg.range,
                v -> I18n.trf("ka.range", v),
                v -> cfg.range = Math.round(v * 100.0) / 100.0);
        addSliderRowWithReset(col2, y, w, 0.0, 6.0, 3.0, () -> cfg.wallsRange,
                v -> I18n.trf("ka.walls_range", v),
                v -> cfg.wallsRange = Math.round(v * 100.0) / 100.0);
        y += 21;

        addModeRowWithReset(col1, y, w,
                () -> I18n.trf("ka.priority", cfg.sortPriority.getDisplayName()),
                () -> cfg.sortPriority = cfg.sortPriority.next(),
                () -> cfg.sortPriority = AutoKillConfig.SortPriority.LOWEST_DISTANCE);
        addSliderRowWithReset(col2, y, w, 1.0, 10.0, 1.0, () -> cfg.maxTargets,
                v -> I18n.trf("ka.max_targets", (int) Math.round(v)),
                v -> cfg.maxTargets = (int) Math.round(v));
        y += 21;

        addToggleRow(col1, y, w, I18n.tr("ka.smart_cooldown"), () -> cfg.smartCooldown, v -> cfg.smartCooldown = v);
        addSliderRowWithReset(col2, y, w, 0.0, 40.0, 10.0, () -> cfg.customDelayTicks,
                v -> I18n.trf("ka.custom_delay", (int) Math.round(v)),
                v -> cfg.customDelayTicks = (int) Math.round(v));
        y += 21;

        addToggleRow(col1, y, w, I18n.tr("ka.auto_switch"), () -> cfg.autoSwitch, v -> cfg.autoSwitch = v);
        addToggleRow(col2, y, w, I18n.tr("ka.swap_back"), () -> cfg.swapBack, v -> cfg.swapBack = v);
        y += 21;

        addModeRowWithReset(col1, y, w,
                () -> I18n.trf("ka.shield", cfg.shieldMode.getDisplayName()),
                () -> cfg.shieldMode = cfg.shieldMode.next(),
                () -> cfg.shieldMode = AutoKillConfig.ShieldMode.BREAK);
        addToggleRow(col2, y, w, I18n.tr("ka.pause_use"), () -> cfg.pauseOnUse, v -> cfg.pauseOnUse = v);
        y += 21;

        addToggleRow(col1, y, w, I18n.tr("ka.ignore_tamed"), () -> cfg.ignoreTamed, v -> cfg.ignoreTamed = v);
        addToggleRow(col2, y, w, I18n.tr("ka.ignore_named"), () -> cfg.ignoreNamed, v -> cfg.ignoreNamed = v);
        y += 21;

        addToggleRow(col1, y, w, I18n.tr("ka.ignore_babies"), () -> cfg.ignoreBabies, v -> cfg.ignoreBabies = v);
    }

    private void initCriticalsTab(int startY) {
        AutoKillConfig cfg = AutoKillConfig.get();
        int col1 = panelX + 8;
        int w = (panelW - 16 - 6) / 2;
        int col2 = col1 + w + 6;
        int y = startY;

        addToggleRow(col1, y, w, I18n.tr("crit.enable"), () -> cfg.criticalsEnabled, v -> cfg.criticalsEnabled = v);
        addModeRowWithReset(col2, y, w,
                () -> I18n.trf("crit.mode", cfg.criticalsMode.getDisplayName()),
                () -> cfg.criticalsMode = cfg.criticalsMode.next(),
                () -> cfg.criticalsMode = AutoKillConfig.CriticalsMode.PACKET);
        y += 22;

        addToggleRow(col1, y, w, I18n.tr("crit.only_ka"), () -> cfg.criticalsOnlyWithKillAura,
                v -> cfg.criticalsOnlyWithKillAura = v);
    }

    private void addToggleRow(int x, int y, int w, String label, BooleanSupplier getter, Consumer<Boolean> setter) {
        addRenderableWidget(new IOSToggleCard(x, y, w, CTRL_H, label, getter, setter));
    }

    private void addModeRowWithReset(int x, int y, int w, Supplier<String> labelSupplier,
                                     Runnable onCycle, Runnable onReset) {
        int resetW = CTRL_H;
        int cardW = w - resetW - 3;
        addRenderableWidget(new IOSModeCard(x, y, cardW, CTRL_H, labelSupplier, () -> {
            onCycle.run();
            AutoKillConfig.save();
        }));
        addRenderableWidget(new IOSResetButton(x + cardW + 3, y, resetW, CTRL_H, () -> {
            onReset.run();
            AutoKillConfig.save();
        }));
    }

    private void addSliderRowWithReset(int x, int y, int w, double min, double max, double defaultVal,
                                       DoubleSupplier getter, Function<Double, String> formatter, DoubleConsumer setter) {
        int resetW = CTRL_H;
        int sliderW = w - resetW - 3;
        IOSSliderCard slider = new IOSSliderCard(x, y, sliderW, CTRL_H, min, max, getter, formatter, setter);
        addRenderableWidget(slider);
        addRenderableWidget(new IOSResetButton(x + sliderW + 3, y, resetW, CTRL_H, () -> {
            setter.accept(defaultVal);
            AutoKillConfig.save();
        }));
    }

    // === Rounded iOS Drawing Helpers ===
    private static void fillRounded(GuiGraphics g, int x, int y, int w, int h, int color) {
        if (w <= 2 || h <= 2) {
            g.fill(x, y, x + w, y + h, color);
            return;
        }
        g.fill(x + 2, y, x + w - 2, y + h, color);
        g.fill(x + 1, y + 1, x + w - 1, y + h - 1, color);
        g.fill(x, y + 2, x + w, y + h - 2, color);
    }

    private static void fillRoundedSmall(GuiGraphics g, int x, int y, int w, int h, int color) {
        if (w <= 2 || h <= 2) {
            g.fill(x, y, x + w, y + h, color);
            return;
        }
        g.fill(x + 1, y, x + w - 1, y + h, color);
        g.fill(x, y + 1, x + w, y + h - 1, color);
    }

    /**
     * Draws a crisp 9x9 pixel circular-arrow Reset icon centered inside (x, y, w, h).
     */
    private static void drawResetIcon(GuiGraphics g, int x, int y, int w, int h, int color) {
        int ox = x + (w - 9) / 2;
        int oy = y + (h - 9) / 2;
        // Circular arc (top, right, bottom, bottom-left)
        g.fill(ox + 3, oy + 1, ox + 7, oy + 2, color);
        g.fill(ox + 7, oy + 2, ox + 8, oy + 6, color);
        g.fill(ox + 6, oy + 6, ox + 7, oy + 7, color);
        g.fill(ox + 2, oy + 7, ox + 6, oy + 8, color);
        g.fill(ox + 1, oy + 5, ox + 2, oy + 7, color);
        // Arrowhead pointing counter-clockwise at top-left
        g.fill(ox + 2, oy + 2, ox + 3, oy + 3, color);
        g.fill(ox + 1, oy + 1, ox + 2, oy + 4, color);
        g.fill(ox + 2, oy + 3, ox + 4, oy + 4, color);
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        // Soft drop shadow behind iOS card
        fillRounded(g, panelX - 2, panelY - 1, panelW + 4, panelH + 5, 0x44000000);
        // Subtle 1px translucent iOS outer border + frosted dark background
        fillRounded(g, panelX - 1, panelY - 1, panelW + 2, panelH + 2, IOS_WINDOW_BORDER);
        fillRounded(g, panelX, panelY, panelW, panelH, IOS_WINDOW_BG);

        // Top iOS Navigation Bar
        fillRoundedSmall(g, panelX, panelY, panelW, 25, IOS_HEADER_BG);
        g.fill(panelX, panelY + 25, panelX + panelW, panelY + 26, IOS_SEPARATOR);

        // Header Title & Status Pill
        String title = I18n.tr("menu.title");
        g.drawString(this.font, title, panelX + 10, panelY + 9, IOS_TEXT_PRIMARY, false);
        boolean baritoneReady = BaritoneBridge.isAvailable();
        String status = baritoneReady ? I18n.tr("menu.baritone.ready") : I18n.tr("menu.baritone.builtin");
        int statusColor = baritoneReady ? IOS_GREEN : IOS_BLUE_HOVER;
        g.drawString(this.font, status, panelX + 15 + this.font.width(title), panelY + 9, statusColor, false);

        // Globe icon button (iOS rounded square)
        renderGlobeButton(g, mouseX, mouseY);

        // iOS Segmented Control container background
        fillRoundedSmall(g, segX, segY, segW, segH, IOS_SEGMENT_BG);

        // Entities search pill background (behind borderless EditBox)
        if (currentTab == Tab.ENTITIES && searchBox != null) {
            int sx = panelX + 8;
            int sy = panelY + 52;
            fillRoundedSmall(g, sx, sy, panelW - 16, 16, IOS_CARD_BG);
        }

        super.render(g, mouseX, mouseY, partialTick);

        if (currentTab == Tab.ENTITIES) {
            renderEntityList(g, mouseX, mouseY);
        } else if (currentTab == Tab.PATHFINDING) {
            renderPathfindingInfo(g);
        } else if (currentTab == Tab.CRITICALS) {
            renderCriticalsInfo(g);
        }

        // Bottom iOS Footer bar
        g.fill(panelX, panelY + panelH - 22, panelX + panelW, panelY + panelH - 21, IOS_SEPARATOR);
        String credit = I18n.tr("menu.credit") + "  •  1.21.11";
        g.drawString(this.font, credit, panelX + 10, panelY + panelH - 14, IOS_TEXT_MUTED, false);
        renderKeybindFooter(g, mouseX, mouseY);

        // Language dropdown rendered on top of everything
        if (langDropdownOpen) {
            renderLanguageDropdown(g, mouseX, mouseY);
        }
    }

    private void renderKeybindFooter(GuiGraphics g, int mouseX, int mouseY) {
        boolean hovered = !langDropdownOpen && isInside(mouseX, mouseY, bindX, bindY, bindW, bindH);
        int bg = listeningForBind ? 0xFF1C3A5E : (hovered ? IOS_CARD_HOVER : IOS_CARD_BG);
        if (listeningForBind) {
            fillRoundedSmall(g, bindX - 1, bindY - 1, bindW + 2, bindH + 2, IOS_BLUE);
        }
        fillRoundedSmall(g, bindX, bindY, bindW, bindH, bg);

        String keyText;
        if (listeningForBind) {
            keyText = I18n.tr("menu.bind.listening");
        } else {
            int code = AutoKillConfig.get().toggleKeyCode;
            keyText = code > 0 ? getKeyDisplayName(code) : I18n.tr("menu.bind.none");
        }
        String fullText = I18n.tr("menu.bind") + ": " + keyText;
        int color = listeningForBind ? IOS_BLUE_HOVER
                : (AutoKillConfig.get().toggleKeyCode > 0 ? IOS_GREEN : IOS_TEXT_SECONDARY);
        int tx = bindX + (bindW - this.font.width(fullText)) / 2;
        g.drawString(this.font, fullText, tx, bindY + 4, color, false);

        // Matching Reset button right next to Keybind box
        boolean resetHovered = !langDropdownOpen && isInside(mouseX, mouseY, bindResetX, bindResetY, bindResetSize, bindResetSize);
        fillRoundedSmall(g, bindResetX, bindResetY, bindResetSize, bindResetSize, resetHovered ? IOS_CARD_HOVER : IOS_CARD_BG);
        drawResetIcon(g, bindResetX, bindResetY, bindResetSize, bindResetSize, resetHovered ? IOS_BLUE_HOVER : IOS_TEXT_SECONDARY);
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
        int bg = (langDropdownOpen || hovered) ? IOS_CARD_HOVER : IOS_CARD_BG;
        if (langDropdownOpen) {
            fillRoundedSmall(g, globeX - 1, globeY - 1, GLOBE_SIZE + 2, GLOBE_SIZE + 2, IOS_BLUE);
        }
        fillRoundedSmall(g, globeX, globeY, GLOBE_SIZE, GLOBE_SIZE, bg);

        int ox = globeX + 3;
        int oy = globeY + 3;
        int ocean = 0xFF0A84FF;
        int land = 0xFF34C759;
        int grid = 0xFF64D2FF;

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
        fillRounded(g, dropX - 2, dropY - 1, dropW + 4, dropH + 4, 0x55000000);
        fillRounded(g, dropX - 1, dropY - 1, dropW + 2, dropH + 2, IOS_WINDOW_BORDER);
        fillRounded(g, dropX, dropY, dropW, dropH, 0xF5242426);

        g.drawString(this.font, I18n.tr("menu.language.title"), dropX + 7, dropY + 4, IOS_TEXT_SECONDARY, false);
        g.fill(dropX + 4, dropY + 15, dropX + dropW - 4, dropY + 16, IOS_SEPARATOR);

        String currentCode = I18n.getCurrentCode();
        int rowStart = dropY + 17;

        for (int i = 0; i < I18n.LANGUAGES.size(); i++) {
            I18n.Language lang = I18n.LANGUAGES.get(i);
            int ry = rowStart + i * LANG_ROW_H;
            boolean active = lang.code().equals(currentCode);
            boolean hovered = isInside(mouseX, mouseY, dropX, ry, dropW, LANG_ROW_H);

            if (active || hovered) {
                fillRoundedSmall(g, dropX + 3, ry, dropW - 6, LANG_ROW_H, active ? 0xFF1C3A5E : IOS_CARD_HOVER);
            }

            String prefix = active ? "✓ " : "  ";
            int textColor = active ? IOS_BLUE_HOVER : (hovered ? IOS_TEXT_PRIMARY : IOS_TEXT_SECONDARY);
            g.drawString(this.font, prefix + lang.nativeName(), dropX + 6, ry + 3, textColor, false);
        }
    }

    private void renderEntityList(GuiGraphics g, int mouseX, int mouseY) {
        fillRoundedSmall(g, listX, listY, listW, listH, 0xCC161618);
        g.enableScissor(listX + 1, listY + 1, listX + listW - SCROLLBAR_W - 2, listY + listH - 1);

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

            int bg = selected ? 0xFF233044 : (hovered ? IOS_CARD_BG : 0x00000000);
            if (bg != 0) {
                fillRoundedSmall(g, listX + 2, ry + 1, listW - SCROLLBAR_W - 5, ROW_HEIGHT - 2, bg);
            }

            // iOS circular checkmark indicator
            int cbX = listX + 6;
            int cbY = ry + 3;
            fillRoundedSmall(g, cbX, cbY, 10, 10, selected ? IOS_GREEN : IOS_GRAY_OFF);
            if (selected) {
                g.drawString(this.font, "v", cbX + 2, cbY + 1, 0xFFFFFFFF, false);
            }

            String name = type.getDescription().getString();
            Identifier id = BuiltInRegistries.ENTITY_TYPE.getKey(type);
            g.drawString(this.font, name, cbX + 14, ry + 4, selected ? IOS_TEXT_PRIMARY : IOS_TEXT_SECONDARY, false);

            int idX = cbX + 14 + this.font.width(name) + 4;
            if (idX < listX + listW - 122) {
                g.drawString(this.font, "(" + id.getPath() + ")", idX, ry + 4, IOS_TEXT_MUTED, false);
            }

            int nearby = nearbyCounts.getOrDefault(type, 0);
            if (nearby > 0) {
                String cntStr = I18n.trf("entities.nearby", nearby);
                g.drawString(this.font, cntStr, listX + listW - 112, ry + 4, IOS_YELLOW, false);
            }

            String catTag = getCategoryLabel(type);
            int catColor = getCategoryColor(type);
            g.drawString(this.font, catTag, listX + listW - 58, ry + 4, catColor, false);
        }

        g.disableScissor();

        // Sleek iOS clickable & draggable scrollbar
        if (totalHeight > listH) {
            int trackX = listX + listW - SCROLLBAR_W - 1;
            int barH = Math.max(18, (int) ((double) listH * listH / totalHeight));
            int maxScroll = totalHeight - listH;
            int barY = listY + 1 + (int) ((scrollOffset / maxScroll) * (listH - barH - 2));

            boolean barHovered = isInside(mouseX, mouseY, trackX - 1, listY, SCROLLBAR_W + 2, listH);
            fillRoundedSmall(g, trackX, listY + 1, SCROLLBAR_W, listH - 2, 0x552C2C2E);
            int thumbColor = (draggingScrollbar || barHovered) ? IOS_BLUE_HOVER : 0xFF636366;
            fillRoundedSmall(g, trackX + 1, barY, SCROLLBAR_W - 2, barH, thumbColor);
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
        int y = panelY + 144;
        int h = (panelY + panelH - 26) - y;
        if (h < 34) return;
        fillRoundedSmall(g, panelX + 8, y, panelW - 16, h, IOS_CARD_BG);
        g.drawString(this.font, I18n.tr("path.notes.title"), panelX + 14, y + 6, IOS_BLUE_HOVER, false);
        g.drawString(this.font, I18n.tr("path.notes.line1"), panelX + 14, y + 18, IOS_TEXT_SECONDARY, false);
        g.drawString(this.font, I18n.tr("path.notes.line3"), panelX + 14, y + 30, IOS_TEXT_SECONDARY, false);
    }

    private void renderCriticalsInfo(GuiGraphics g) {
        AutoKillConfig cfg = AutoKillConfig.get();
        int y = panelY + 102;
        fillRoundedSmall(g, panelX + 8, y, panelW - 16, 52, IOS_CARD_BG);
        g.drawString(this.font, I18n.trf("crit.selected", cfg.criticalsMode.getDisplayName()), panelX + 14, y + 7, IOS_BLUE_HOVER, false);
        g.drawString(this.font, cfg.criticalsMode.getDescription(), panelX + 14, y + 20, IOS_TEXT_PRIMARY, false);
        g.drawString(this.font, I18n.tr("crit.ref"), panelX + 14, y + 35, IOS_TEXT_MUTED, false);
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
        if (type == EntityType.PLAYER) return IOS_BLUE_HOVER;
        return switch (type.getCategory()) {
            case MONSTER -> IOS_RED;
            case CREATURE, WATER_CREATURE, AXOLOTLS, UNDERGROUND_WATER_CREATURE, WATER_AMBIENT, AMBIENT -> IOS_GREEN;
            default -> IOS_TEXT_MUTED;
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
            // 1. Globe dropdown toggle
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

            // 3. Keybind Reset button
            if (isInside(mouseX, mouseY, bindResetX, bindResetY, bindResetSize, bindResetSize)) {
                AutoKillConfig.get().toggleKeyCode = -1;
                AutoKillConfig.save();
                listeningForBind = false;
                return true;
            }

            // 4. Keybind box click
            if (isInside(mouseX, mouseY, bindX, bindY, bindW, bindH)) {
                listeningForBind = !listeningForBind;
                if (searchBox != null) searchBox.setFocused(false);
                return true;
            } else if (listeningForBind) {
                listeningForBind = false;
            }

            // 5. Entities tab: scrollbar click/drag OR entity selection
            if (currentTab == Tab.ENTITIES) {
                int trackX = listX + listW - SCROLLBAR_W - 2;
                if (filteredTypes.size() * ROW_HEIGHT > listH
                        && isInside(mouseX, mouseY, trackX, listY, SCROLLBAR_W + 3, listH)) {
                    draggingScrollbar = true;
                    updateScrollFromMouseY(mouseY);
                    return true;
                }

                if (mouseX >= listX && mouseX < trackX && mouseY >= listY && mouseY <= listY + listH) {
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

    // =========================================================================
    // Unified iOS Dark Mode Custom Widgets (zero vanilla stone button textures!)
    // =========================================================================

    /** Master ON/OFF pill button in header (no toggle switch, pure iOS pill style). */
    private class IOSMasterButton extends AbstractWidget {
        private final BooleanSupplier enabledSupplier;
        private final Runnable onPress;

        IOSMasterButton(int x, int y, int w, int h, BooleanSupplier enabledSupplier, Runnable onPress) {
            super(x, y, w, h, Component.empty());
            this.enabledSupplier = enabledSupplier;
            this.onPress = onPress;
        }

        @Override
        protected void renderWidget(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
            boolean on = enabledSupplier.getAsBoolean();
            boolean hovered = !langDropdownOpen && this.isHovered();
            int bg = on ? (hovered ? 0xFF3FD665 : IOS_GREEN) : (hovered ? IOS_CARD_HOVER : IOS_CARD_BG);
            fillRoundedSmall(g, getX(), getY(), width, height, bg);

            String text = on ? I18n.tr("menu.master.on") : I18n.tr("menu.master.off");
            int textColor = on ? 0xFFFFFFFF : IOS_TEXT_SECONDARY;
            int tx = getX() + (width - AutoKillScreen.this.font.width(text)) / 2;
            g.drawString(AutoKillScreen.this.font, text, tx, getY() + (height - 8) / 2, textColor, false);
        }

        @Override
        public void onClick(MouseButtonEvent event, boolean doubleClick) {
            if (langDropdownOpen) return;
            onPress.run();
        }

        @Override
        protected void updateWidgetNarration(NarrationElementOutput output) {}
    }

    /** iOS Segmented Control tab item. */
    private class IOSSegmentButton extends AbstractWidget {
        private final String label;
        private final BooleanSupplier selectedSupplier;
        private final Runnable onPress;

        IOSSegmentButton(int x, int y, int w, int h, String label, BooleanSupplier selectedSupplier, Runnable onPress) {
            super(x, y, w, h, Component.literal(label));
            this.label = label;
            this.selectedSupplier = selectedSupplier;
            this.onPress = onPress;
        }

        @Override
        protected void renderWidget(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
            boolean selected = selectedSupplier.getAsBoolean();
            boolean hovered = !langDropdownOpen && this.isHovered();
            if (selected) {
                fillRoundedSmall(g, getX(), getY(), width, height, IOS_SEGMENT_ACTIVE);
            } else if (hovered) {
                fillRoundedSmall(g, getX(), getY(), width, height, 0xFF323236);
            }
            int color = selected ? IOS_TEXT_PRIMARY : IOS_TEXT_SECONDARY;
            int tx = getX() + (width - AutoKillScreen.this.font.width(label)) / 2;
            g.drawString(AutoKillScreen.this.font, label, tx, getY() + (height - 8) / 2, color, false);
        }

        @Override
        public void onClick(MouseButtonEvent event, boolean doubleClick) {
            if (langDropdownOpen) return;
            onPress.run();
        }

        @Override
        protected void updateWidgetNarration(NarrationElementOutput output) {}
    }

    /** iOS Pill filter/action button used in Entities tab. */
    private class IOSPillActionButton extends AbstractWidget {
        private final String label;
        private final BooleanSupplier activeSupplier;
        private final int activeColor;
        private final Runnable onPress;

        IOSPillActionButton(int x, int y, int w, int h, String label,
                            BooleanSupplier activeSupplier, int activeColor, Runnable onPress) {
            super(x, y, w, h, Component.literal(label));
            this.label = label;
            this.activeSupplier = activeSupplier;
            this.activeColor = activeColor;
            this.onPress = onPress;
        }

        @Override
        protected void renderWidget(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
            boolean active = activeSupplier.getAsBoolean();
            boolean hovered = !langDropdownOpen && this.isHovered();
            int bg = active ? activeColor : (hovered ? IOS_CARD_HOVER : IOS_CARD_BG);
            fillRoundedSmall(g, getX(), getY(), width, height, bg);
            int color = active ? 0xFFFFFFFF : IOS_TEXT_SECONDARY;
            int tx = getX() + (width - AutoKillScreen.this.font.width(label)) / 2;
            g.drawString(AutoKillScreen.this.font, label, tx, getY() + (height - 8) / 2, color, false);
        }

        @Override
        public void onClick(MouseButtonEvent event, boolean doubleClick) {
            if (langDropdownOpen) return;
            onPress.run();
        }

        @Override
        protected void updateWidgetNarration(NarrationElementOutput output) {}
    }

    /** Unified iOS Toggle Row: rounded card + gray/green iOS pill switch on the right. */
    private class IOSToggleCard extends AbstractWidget {
        private final String label;
        private final BooleanSupplier getter;
        private final Consumer<Boolean> setter;

        IOSToggleCard(int x, int y, int w, int h, String label, BooleanSupplier getter, Consumer<Boolean> setter) {
            super(x, y, w, h, Component.literal(label));
            this.label = label;
            this.getter = getter;
            this.setter = setter;
        }

        @Override
        protected void renderWidget(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
            boolean on = getter.getAsBoolean();
            boolean hovered = !langDropdownOpen && this.isHovered();

            fillRoundedSmall(g, getX(), getY(), width, height, hovered ? IOS_CARD_HOVER : IOS_CARD_BG);
            g.drawString(AutoKillScreen.this.font, label, getX() + 6, getY() + (height - 8) / 2, IOS_TEXT_PRIMARY, false);

            // iOS pill switch (24x12)
            int pillW = 24;
            int pillH = 12;
            int pillX = getX() + width - pillW - 5;
            int pillY = getY() + (height - pillH) / 2;
            fillRounded(g, pillX, pillY, pillW, pillH, on ? IOS_GREEN : IOS_GRAY_OFF);

            // Rounded white knob (10x10)
            int knobSize = 10;
            int knobX = on ? (pillX + pillW - knobSize - 1) : (pillX + 1);
            int knobY = pillY + 1;
            fillRoundedSmall(g, knobX, knobY, knobSize, knobSize, 0xFFFFFFFF);
        }

        @Override
        public void onClick(MouseButtonEvent event, boolean doubleClick) {
            if (langDropdownOpen) return;
            setter.accept(!getter.getAsBoolean());
            AutoKillConfig.save();
        }

        @Override
        protected void updateWidgetNarration(NarrationElementOutput output) {}
    }

    /** Unified iOS Mode Selector Card: same rounded card style with iOS Blue value text. */
    private class IOSModeCard extends AbstractWidget {
        private final Supplier<String> labelSupplier;
        private final Runnable onCycle;

        IOSModeCard(int x, int y, int w, int h, Supplier<String> labelSupplier, Runnable onCycle) {
            super(x, y, w, h, Component.empty());
            this.labelSupplier = labelSupplier;
            this.onCycle = onCycle;
        }

        @Override
        protected void renderWidget(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
            boolean hovered = !langDropdownOpen && this.isHovered();
            fillRoundedSmall(g, getX(), getY(), width, height, hovered ? IOS_CARD_HOVER : IOS_CARD_BG);

            String full = labelSupplier.get();
            int colon = full.indexOf(':');
            if (colon > 0 && colon < full.length() - 1) {
                String left = full.substring(0, colon);
                String right = full.substring(colon + 1).trim();
                g.drawString(AutoKillScreen.this.font, left, getX() + 6, getY() + (height - 8) / 2, IOS_TEXT_PRIMARY, false);
                int rw = AutoKillScreen.this.font.width(right);
                g.drawString(AutoKillScreen.this.font, right, getX() + width - rw - 6, getY() + (height - 8) / 2, IOS_BLUE_HOVER, false);
            } else {
                g.drawString(AutoKillScreen.this.font, full, getX() + 6, getY() + (height - 8) / 2, IOS_TEXT_PRIMARY, false);
            }
        }

        @Override
        public void onClick(MouseButtonEvent event, boolean doubleClick) {
            if (langDropdownOpen) return;
            onCycle.run();
        }

        @Override
        protected void updateWidgetNarration(NarrationElementOutput output) {}
    }

    /** Unified iOS Slider Card: same rounded card style + smooth iOS Blue fill track. */
    private class IOSSliderCard extends AbstractWidget {
        private final double min;
        private final double max;
        private final DoubleSupplier getter;
        private final Function<Double, String> formatter;
        private final DoubleConsumer setter;
        private boolean dragging = false;

        IOSSliderCard(int x, int y, int w, int h, double min, double max,
                      DoubleSupplier getter, Function<Double, String> formatter, DoubleConsumer setter) {
            super(x, y, w, h, Component.empty());
            this.min = min;
            this.max = max;
            this.getter = getter;
            this.formatter = formatter;
            this.setter = setter;
        }

        @Override
        protected void renderWidget(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
            boolean hovered = !langDropdownOpen && (this.isHovered() || dragging);
            fillRoundedSmall(g, getX(), getY(), width, height, hovered ? IOS_CARD_HOVER : IOS_CARD_BG);

            double cur = Mth.clamp(getter.getAsDouble(), min, max);
            double norm = (max > min) ? ((cur - min) / (max - min)) : 0.0;

            // Subtle iOS Blue translucent progress fill + crisp bottom track bar
            int fillW = Math.max(0, (int) Math.round((width - 2) * norm));
            if (fillW > 2) {
                fillRoundedSmall(g, getX() + 1, getY() + 1, fillW, height - 2, 0x330A84FF);
            }
            int trackY = getY() + height - 3;
            g.fill(getX() + 4, trackY, getX() + width - 4, trackY + 2, 0xFF48484A);
            int barW = Math.max(0, (int) Math.round((width - 8) * norm));
            if (barW > 0) {
                g.fill(getX() + 4, trackY, getX() + 4 + barW, trackY + 2, IOS_BLUE);
            }
            // Small white knob on track
            int knobX = getX() + 4 + barW - 2;
            g.fill(knobX, trackY - 1, knobX + 4, trackY + 3, 0xFFFFFFFF);

            String text = formatter.apply(cur);
            g.drawString(AutoKillScreen.this.font, text, getX() + 6, getY() + 4, IOS_TEXT_PRIMARY, false);
        }

        private void applyMouseX(double mouseX) {
            double norm = Mth.clamp((mouseX - (getX() + 4)) / Math.max(1.0, width - 8), 0.0, 1.0);
            double val = min + norm * (max - min);
            setter.accept(val);
            AutoKillConfig.save();
        }

        @Override
        public void onClick(MouseButtonEvent event, boolean doubleClick) {
            if (langDropdownOpen) return;
            dragging = true;
            applyMouseX(event.x());
        }

        @Override
        protected void onDrag(MouseButtonEvent event, double dragX, double dragY) {
            if (langDropdownOpen) return;
            dragging = true;
            applyMouseX(event.x());
        }

        @Override
        public void onRelease(MouseButtonEvent event) {
            dragging = false;
        }

        @Override
        protected void updateWidgetNarration(NarrationElementOutput output) {}
    }

    /** Unified iOS Reset Button with crisp custom 9x9 circular-arrow icon. */
    private class IOSResetButton extends AbstractWidget {
        private final Runnable onReset;

        IOSResetButton(int x, int y, int w, int h, Runnable onReset) {
            super(x, y, w, h, Component.empty());
            this.onReset = onReset;
        }

        @Override
        protected void renderWidget(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
            boolean hovered = !langDropdownOpen && this.isHovered();
            fillRoundedSmall(g, getX(), getY(), width, height, hovered ? IOS_CARD_HOVER : IOS_CARD_BG);
            drawResetIcon(g, getX(), getY(), width, height, hovered ? IOS_BLUE_HOVER : IOS_TEXT_SECONDARY);
        }

        @Override
        public void onClick(MouseButtonEvent event, boolean doubleClick) {
            if (langDropdownOpen) return;
            onReset.run();
        }

        @Override
        protected void updateWidgetNarration(NarrationElementOutput output) {}
    }
}
