package com.autokill.gui;

import com.autokill.AutoKillMod;
import com.autokill.config.AutoKillConfig;
import com.autokill.i18n.I18n;
import com.autokill.pathing.BaritoneBridge;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import org.jspecify.annotations.Nullable;
import org.lwjgl.glfw.GLFW;

import java.util.*;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.DoubleConsumer;
import java.util.function.DoubleSupplier;
import java.util.function.Function;
import java.util.function.Supplier;

/**
 * Sodium-inspired 2-pane translucent dark glass GUI for Auto Kill.
 * - Left sidebar navigation + keybind & reset
 * - Right single-column unified flat rows with scrollable content & draggable scrollbar
 * - Zero clutter / zero note boxes
 * Create By LeeJ MineRapp.
 */
public class AutoKillScreen extends Screen {
    // === Sodium-Inspired Translucent Dark Palette ===
    private static final int BG_TOPBAR       = 0xCC0D1118;
    private static final int BG_SIDEBAR      = 0xBF0B0E14;
    private static final int BG_HEADER       = 0xD8111621;
    private static final int BG_ROW          = 0xB80E131C;
    private static final int BG_ROW_HOVER    = 0xD81B2332;
    private static final int BG_ROW_ACTIVE   = 0xD8182636;
    private static final int BG_BTN          = 0xCC161C27;
    private static final int BG_BTN_HOVER    = 0xE6222B3B;
    private static final int ACCENT_MINT     = 0xFF64E8C6;
    private static final int ACCENT_GREEN    = 0xFF34C759;
    private static final int ACCENT_GRAY_OFF = 0xFF4A5160;
    private static final int ACCENT_RED      = 0xFFFF5E5E;
    private static final int ACCENT_YELLOW   = 0xFFFFD866;
    private static final int TEXT_PRIMARY    = 0xFFF2F5FA;
    private static final int TEXT_SECONDARY  = 0xFFB0B8C8;
    private static final int TEXT_MUTED      = 0xFF7B8496;
    private static final int HAIRLINE        = 0x33FFFFFF;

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

    // Unified single-column setting row abstraction (supports scrolling & dragging cleanly!)
    private sealed interface SettingItem permits ToggleItem, ModeItem, SliderItem {}
    private record ToggleItem(String label, BooleanSupplier getter, Consumer<Boolean> setter) implements SettingItem {}
    private record ModeItem(Supplier<String> labelSupplier, Runnable onCycle, Runnable onReset) implements SettingItem {}
    private record SliderItem(double min, double max, double defaultVal, DoubleSupplier getter,
                              Function<Double, String> formatter, DoubleConsumer setter) implements SettingItem {}

    private static Tab currentTab = Tab.ENTITIES;
    private static EntityFilter entityFilter = EntityFilter.ALL;
    private static String lastSearch = "";

    // Compact ~70% layout geometry
    private int panelX, panelY, panelW, panelH;
    private int topBarH = 20;
    private int sideX, sideY, sideW, sideH;
    private int rightX, rightY, rightW, rightH;
    private int contentX, contentY, contentW, contentH;

    // Top bar controls: Keybind + Reset | Master ON/OFF | Close X
    private int bindX, bindY, bindW = 98, bindH = 20;
    private int bindResetX, bindResetY, bindResetSize = 20;
    private int masterX, masterY, masterW = 86, masterH = 20;
    private int closeX, closeY, closeSize = 20;
    private boolean listeningForBind = false;

    // Sidebar bottom: Globe language picker button
    private int globeX, globeY, globeW, globeH = 18;

    // Language dropdown
    private boolean langDropdownOpen = false;
    private int dropX, dropY, dropW = 132, dropH;
    private static final int LANG_ROW_H = 15;

    // Entities tab controls
    private @Nullable EditBox searchBox;
    private int searchBgX, searchBgY, searchBgW, searchBgH = 16;
    private int selectAllX, selectAllY, selectAllW = 64, selectAllH = 16;
    private int clearBtnX, clearBtnY, clearBtnW = 48, clearBtnH = 16;
    private int filterRowY, filterRowH = 16;

    // Scrollable list (shared for both Entities and Settings tabs!)
    private int listX, listY, listW, listH;
    private static final int ENTITY_ROW_H = 17;
    private static final int SETTING_ROW_H = 21;
    private static final int SCROLLBAR_W = 6;
    private double scrollOffset = 0.0;
    private boolean draggingScrollbar = false;
    private @Nullable SliderItem draggingSlider = null;
    private int draggingSliderX = 0, draggingSliderW = 1;

    private final List<EntityType<?>> allLivingTypes = new ArrayList<>();
    private final List<EntityType<?>> filteredTypes = new ArrayList<>();
    private final Map<EntityType<?>, Integer> nearbyCounts = new HashMap<>();
    private final List<SettingItem> currentSettings = new ArrayList<>();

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
        ClientLevel level = mc.level;
        LocalPlayer player = mc.player;
        if (level == null || player == null) return;
        for (Entity e : level.entitiesForRendering()) {
            if (e == player || !e.isAlive()) continue;
            nearbyCounts.merge(e.getType(), 1, Integer::sum);
        }
    }

    private void refreshFilteredEntities() {
        AutoKillConfig cfg = AutoKillConfig.get();
        EditBox sb = searchBox;
        String query = (sb != null ? sb.getValue() : lastSearch).trim().toLowerCase(Locale.ROOT);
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

    private void buildSettingsForTab() {
        currentSettings.clear();
        AutoKillConfig cfg = AutoKillConfig.get();

        switch (currentTab) {
            case PATHFINDING -> {
                currentSettings.add(new ToggleItem(I18n.tr("path.auto_follow"), () -> cfg.autoFollow, v -> cfg.autoFollow = v));
                currentSettings.add(new ModeItem(
                        () -> I18n.trf("path.engine", cfg.pathfinderMode.getDisplayName()),
                        () -> cfg.pathfinderMode = cfg.pathfinderMode.next(),
                        () -> cfg.pathfinderMode = AutoKillConfig.PathfinderMode.AUTO));
                currentSettings.add(new SliderItem(16.0, 128.0, 64.0, () -> cfg.followRange,
                        v -> I18n.trf("path.follow_range", v), v -> cfg.followRange = Math.round(v)));
                currentSettings.add(new SliderItem(1.5, 5.0, 2.8, () -> cfg.stopDistance,
                        v -> I18n.trf("path.stop_distance", v), v -> cfg.stopDistance = Math.round(v * 10.0) / 10.0));
                currentSettings.add(new ToggleItem(I18n.tr("path.pause_combat"), () -> cfg.pauseOnCombat, v -> cfg.pauseOnCombat = v));
                currentSettings.add(new ToggleItem(I18n.tr("path.sprint"), () -> cfg.sprint, v -> cfg.sprint = v));
                currentSettings.add(new ToggleItem(I18n.tr("path.show_hud"), () -> cfg.showHud, v -> cfg.showHud = v));
            }
            case KILLAURA -> {
                currentSettings.add(new ToggleItem(I18n.tr("ka.enable"), () -> cfg.killAuraEnabled, v -> cfg.killAuraEnabled = v));
                currentSettings.add(new ModeItem(
                        () -> I18n.trf("ka.rotation", cfg.rotationMode.getDisplayName()),
                        () -> cfg.rotationMode = cfg.rotationMode.next(),
                        () -> cfg.rotationMode = AutoKillConfig.RotationMode.NONE));
                currentSettings.add(new SliderItem(1.0, 6.0, 4.2, () -> cfg.range,
                        v -> I18n.trf("ka.range", v), v -> cfg.range = Math.round(v * 100.0) / 100.0));
                currentSettings.add(new SliderItem(0.0, 6.0, 3.0, () -> cfg.wallsRange,
                        v -> I18n.trf("ka.walls_range", v), v -> cfg.wallsRange = Math.round(v * 100.0) / 100.0));
                currentSettings.add(new ModeItem(
                        () -> I18n.trf("ka.priority", cfg.sortPriority.getDisplayName()),
                        () -> cfg.sortPriority = cfg.sortPriority.next(),
                        () -> cfg.sortPriority = AutoKillConfig.SortPriority.LOWEST_DISTANCE));
                currentSettings.add(new SliderItem(1.0, 10.0, 1.0, () -> cfg.maxTargets,
                        v -> I18n.trf("ka.max_targets", (int) Math.round(v)), v -> cfg.maxTargets = (int) Math.round(v)));
                currentSettings.add(new ToggleItem(I18n.tr("ka.smart_cooldown"), () -> cfg.smartCooldown, v -> cfg.smartCooldown = v));
                currentSettings.add(new SliderItem(0.0, 40.0, 10.0, () -> cfg.customDelayTicks,
                        v -> I18n.trf("ka.custom_delay", (int) Math.round(v)), v -> cfg.customDelayTicks = (int) Math.round(v)));
                currentSettings.add(new ToggleItem(I18n.tr("ka.auto_switch"), () -> cfg.autoSwitch, v -> cfg.autoSwitch = v));
                currentSettings.add(new ToggleItem(I18n.tr("ka.swap_back"), () -> cfg.swapBack, v -> cfg.swapBack = v));
                currentSettings.add(new ModeItem(
                        () -> I18n.trf("ka.shield", cfg.shieldMode.getDisplayName()),
                        () -> cfg.shieldMode = cfg.shieldMode.next(),
                        () -> cfg.shieldMode = AutoKillConfig.ShieldMode.BREAK));
                currentSettings.add(new ToggleItem(I18n.tr("ka.pause_use"), () -> cfg.pauseOnUse, v -> cfg.pauseOnUse = v));
                currentSettings.add(new ToggleItem(I18n.tr("ka.ignore_tamed"), () -> cfg.ignoreTamed, v -> cfg.ignoreTamed = v));
                currentSettings.add(new ToggleItem(I18n.tr("ka.ignore_named"), () -> cfg.ignoreNamed, v -> cfg.ignoreNamed = v));
                currentSettings.add(new ToggleItem(I18n.tr("ka.ignore_babies"), () -> cfg.ignoreBabies, v -> cfg.ignoreBabies = v));
            }
            case CRITICALS -> {
                currentSettings.add(new ToggleItem(I18n.tr("crit.enable"), () -> cfg.criticalsEnabled, v -> cfg.criticalsEnabled = v));
                currentSettings.add(new ModeItem(
                        () -> I18n.trf("crit.mode", cfg.criticalsMode.getDisplayName()),
                        () -> cfg.criticalsMode = cfg.criticalsMode.next(),
                        () -> cfg.criticalsMode = AutoKillConfig.CriticalsMode.PACKET));
                currentSettings.add(new ToggleItem(I18n.tr("crit.only_ka"), () -> cfg.criticalsOnlyWithKillAura, v -> cfg.criticalsOnlyWithKillAura = v));
            }
            default -> {}
        }
        clampScroll();
    }

    private int getTotalScrollHeight() {
        return currentTab == Tab.ENTITIES
                ? filteredTypes.size() * ENTITY_ROW_H
                : currentSettings.size() * SETTING_ROW_H;
    }

    private void clampScroll() {
        int maxScroll = Math.max(0, getTotalScrollHeight() - listH);
        scrollOffset = Mth.clamp(scrollOffset, 0, maxScroll);
    }

    @Override
    protected void init() {
        super.init();
        clearWidgets();
        searchBox = null;

        panelW = Math.min(392, this.width - 16);
        panelH = Math.min(252, this.height - 16);
        panelX = (this.width - panelW) / 2;
        panelY = (this.height - panelH) / 2;

        // Top bar right controls: Keybind + Reset | Master ON/OFF | Close X
        closeX = panelX + panelW - closeSize;
        closeY = panelY;
        masterX = closeX - masterW - 4;
        masterY = panelY;
        bindResetX = masterX - bindResetSize - 4;
        bindResetY = panelY;
        bindX = bindResetX - bindW - 2;
        bindY = panelY;

        // Left Sidebar (Sodium style)
        sideX = panelX;
        sideY = panelY + topBarH + 5;
        sideW = 104;
        sideH = panelH - topBarH - 5;

        // Sidebar footer: Language button (Globe + current language)
        globeX = sideX + 4;
        globeY = sideY + sideH - globeH - 5;
        globeW = sideW - 8;

        // Language dropdown opens cleanly upward right above the sidebar language button
        dropH = I18n.LANGUAGES.size() * LANG_ROW_H + 18;
        dropX = globeX;
        dropY = Math.max(8, globeY - dropH - 3);

        // Right Content Pane
        rightX = sideX + sideW + 6;
        rightY = sideY;
        rightW = panelW - sideW - 6;
        rightH = sideH;

        contentX = rightX;
        contentY = rightY + 20; // below section header
        contentW = rightW;
        contentH = rightH - 20;

        if (currentTab == Tab.ENTITIES) {
            refreshNearbyCounts();
            // Row 1 inside Entities: Search box | Select All | Clear
            clearBtnX = contentX + contentW - clearBtnW;
            clearBtnY = contentY;
            selectAllX = clearBtnX - selectAllW - 3;
            selectAllY = contentY;
            searchBgX = contentX;
            searchBgY = contentY;
            searchBgW = selectAllX - searchBgX - 3;

            searchBox = new EditBox(this.font, searchBgX + 5, searchBgY + 4, searchBgW - 10, 12, Component.empty());
            searchBox.setBordered(false);
            searchBox.setHint(Component.empty());
            searchBox.setValue(lastSearch);
            searchBox.setResponder(s -> {
                scrollOffset = 0;
                refreshFilteredEntities();
            });
            addRenderableWidget(searchBox);

            filterRowY = contentY + searchBgH + 3;

            listX = contentX;
            listY = filterRowY + filterRowH + 3;
            listW = contentW;
            listH = (rightY + rightH) - listY;

            refreshFilteredEntities();
        } else {
            listX = contentX;
            listY = contentY;
            listW = contentW;
            listH = contentH;
            buildSettingsForTab();
        }
    }

    /**
     * Crisp 9x9 pixel circular-arrow Reset icon centered inside (x, y, w, h).
     */
    private static void drawResetIcon(GuiGraphics g, int x, int y, int w, int h, int color) {
        int ox = x + (w - 9) / 2;
        int oy = y + (h - 9) / 2;
        g.fill(ox + 3, oy + 1, ox + 7, oy + 2, color);
        g.fill(ox + 7, oy + 2, ox + 8, oy + 6, color);
        g.fill(ox + 6, oy + 6, ox + 7, oy + 7, color);
        g.fill(ox + 2, oy + 7, ox + 6, oy + 8, color);
        g.fill(ox + 1, oy + 5, ox + 2, oy + 7, color);
        g.fill(ox + 2, oy + 2, ox + 3, oy + 3, color);
        g.fill(ox + 1, oy + 1, ox + 2, oy + 4, color);
        g.fill(ox + 2, oy + 3, ox + 4, oy + 4, color);
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        renderTopBar(g, mouseX, mouseY);
        renderSidebar(g, mouseX, mouseY);
        renderRightPane(g, mouseX, mouseY);

        super.render(g, mouseX, mouseY, partialTick);

        if (langDropdownOpen) {
            renderLanguageDropdown(g, mouseX, mouseY);
        }
    }

    private void renderTopBar(GuiGraphics g, int mouseX, int mouseY) {
        // Left status bar (no "Menu Auto Kill" text, clean Baritone/A* status only)
        int statusBarW = bindX - panelX - 4;
        g.fill(panelX, panelY, panelX + statusBarW, panelY + topBarH, BG_TOPBAR);
        boolean baritoneReady = BaritoneBridge.isAvailable();
        String status = baritoneReady ? I18n.tr("menu.baritone.ready") : I18n.tr("menu.baritone.builtin");
        int statusColor = baritoneReady ? ACCENT_MINT : TEXT_SECONDARY;
        g.drawString(this.font, status, panelX + 7, panelY + 6, statusColor, false);

        // Keybind box + Reset button right next to Master ON/OFF
        AutoKillConfig cfg = AutoKillConfig.get();
        boolean bindHov = !langDropdownOpen && isInside(mouseX, mouseY, bindX, bindY, bindW, bindH);
        g.fill(bindX, bindY, bindX + bindW, bindY + bindH, listeningForBind ? BG_ROW_ACTIVE : (bindHov ? BG_BTN_HOVER : BG_TOPBAR));
        if (listeningForBind) {
            g.fill(bindX, bindY + bindH - 2, bindX + bindW, bindY + bindH, ACCENT_MINT);
        }
        String keyText;
        boolean hasBind = cfg.toggleKeyIsMouse ? (cfg.toggleKeyCode >= 0) : (cfg.toggleKeyCode > 0);
        if (listeningForBind) {
            keyText = I18n.tr("menu.bind.listening");
        } else {
            keyText = hasBind ? getBindDisplayName(cfg.toggleKeyCode, cfg.toggleKeyIsMouse) : I18n.tr("menu.bind.none");
        }
        String fullBind = I18n.tr("menu.bind") + ": " + keyText;
        int bindColor = listeningForBind ? ACCENT_MINT : (hasBind ? ACCENT_GREEN : TEXT_SECONDARY);
        int btx = bindX + (bindW - this.font.width(fullBind)) / 2;
        g.drawString(this.font, fullBind, btx, bindY + 6, bindColor, false);

        boolean resetHov = !langDropdownOpen && isInside(mouseX, mouseY, bindResetX, bindResetY, bindResetSize, bindResetSize);
        g.fill(bindResetX, bindResetY, bindResetX + bindResetSize, bindResetY + bindResetSize, resetHov ? BG_BTN_HOVER : BG_TOPBAR);
        drawResetIcon(g, bindResetX, bindResetY, bindResetSize, bindResetSize, resetHov ? ACCENT_MINT : TEXT_SECONDARY);

        // Master Auto Kill ON/OFF button (normal flat button, no toggle switch)
        boolean on = cfg.enabled;
        boolean masterHov = !langDropdownOpen && isInside(mouseX, mouseY, masterX, masterY, masterW, masterH);
        int masterBg = on ? (masterHov ? 0xE6289E4A : 0xCC248F43) : (masterHov ? BG_BTN_HOVER : BG_TOPBAR);
        g.fill(masterX, masterY, masterX + masterW, masterY + masterH, masterBg);
        String masterTxt = on ? I18n.tr("menu.master.on") : I18n.tr("menu.master.off");
        int mtx = masterX + (masterW - this.font.width(masterTxt)) / 2;
        g.drawString(this.font, masterTxt, mtx, masterY + 6, on ? 0xFFFFFFFF : TEXT_SECONDARY, true);

        // Close X button (Sodium style)
        boolean closeHov = !langDropdownOpen && isInside(mouseX, mouseY, closeX, closeY, closeSize, closeSize);
        g.fill(closeX, closeY, closeX + closeSize, closeY + closeSize, closeHov ? 0xCC992B2B : BG_TOPBAR);
        g.drawString(this.font, "x", closeX + 7, closeY + 6, TEXT_PRIMARY, false);
    }

    private void drawGlobeIcon(GuiGraphics g, int ox, int oy) {
        int ocean = 0xFF1E88E5;
        int land = 0xFF34C759;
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

    private void renderSidebar(GuiGraphics g, int mouseX, int mouseY) {
        g.fill(sideX, sideY, sideX + sideW, sideY + sideH, BG_SIDEBAR);

        // Brand block (Sodium style)
        g.drawString(this.font, "Auto Kill", sideX + 8, sideY + 8, ACCENT_MINT, true);
        g.drawString(this.font, "v" + AutoKillMod.getModVersion() + " • 1.21.11", sideX + 8, sideY + 19, TEXT_MUTED, false);
        g.fill(sideX + 6, sideY + 32, sideX + sideW - 6, sideY + 33, HAIRLINE);

        // Vertical navigation tabs
        int ty = sideY + 38;
        int tabH = 20;
        AutoKillConfig cfg = AutoKillConfig.get();
        for (Tab tab : Tab.values()) {
            boolean active = (currentTab == tab);
            boolean hov = !langDropdownOpen && isInside(mouseX, mouseY, sideX, ty, sideW, tabH);

            if (active) {
                g.fill(sideX, ty, sideX + sideW, ty + tabH, BG_ROW_ACTIVE);
                // Sodium's signature right-edge mint active indicator bar
                g.fill(sideX + sideW - 2, ty, sideX + sideW, ty + tabH, ACCENT_MINT);
            } else if (hov) {
                g.fill(sideX, ty, sideX + sideW, ty + tabH, BG_ROW_HOVER);
            }

            String label = tab == Tab.ENTITIES
                    ? tab.label() + " (" + cfg.selectedEntities.size() + ")"
                    : tab.label();
            g.drawString(this.font, label, sideX + 8, ty + 6, active ? TEXT_PRIMARY : TEXT_SECONDARY, active);
            ty += tabH + 1;
        }

        // Sidebar footer: Language button (Globe icon + current language name)
        boolean globeHov = isInside(mouseX, mouseY, globeX, globeY, globeW, globeH);
        g.fill(globeX, globeY, globeX + globeW, globeY + globeH, (langDropdownOpen || globeHov) ? BG_BTN_HOVER : BG_BTN);
        if (langDropdownOpen) {
            g.fill(globeX, globeY, globeX + globeW, globeY + 1, ACCENT_MINT);
        }
        drawGlobeIcon(g, globeX + 4, globeY + 3);
        String curLangName = getCurrentLanguageName();
        g.drawString(this.font, curLangName, globeX + 20, globeY + 5, (langDropdownOpen || globeHov) ? TEXT_PRIMARY : TEXT_SECONDARY, false);
    }

    private String getCurrentLanguageName() {
        String code = I18n.getCurrentCode();
        for (I18n.Language l : I18n.LANGUAGES) {
            if (l.code().equals(code)) return l.nativeName();
        }
        return "English";
    }

    private void renderRightPane(GuiGraphics g, int mouseX, int mouseY) {
        // Section header bar (Sodium ◆ style)
        g.fill(rightX, rightY, rightX + rightW, rightY + 18, BG_HEADER);
        g.drawString(this.font, "◆", rightX + 6, rightY + 5, ACCENT_MINT, false);
        g.drawString(this.font, currentTab.label(), rightX + 16, rightY + 5, TEXT_PRIMARY, true);

        if (currentTab == Tab.ENTITIES) {
            renderEntitiesTab(g, mouseX, mouseY);
        } else {
            renderSettingsList(g, mouseX, mouseY);
        }
    }

    private void renderEntitiesTab(GuiGraphics g, int mouseX, int mouseY) {
        // Search box background
        g.fill(searchBgX, searchBgY, searchBgX + searchBgW, searchBgY + searchBgH, BG_ROW);

        // Select All button
        boolean selHov = !langDropdownOpen && isInside(mouseX, mouseY, selectAllX, selectAllY, selectAllW, selectAllH);
        g.fill(selectAllX, selectAllY, selectAllX + selectAllW, selectAllY + selectAllH, selHov ? BG_BTN_HOVER : BG_BTN);
        String selTxt = I18n.tr("entities.action.select_all");
        g.drawString(this.font, selTxt, selectAllX + (selectAllW - this.font.width(selTxt)) / 2, selectAllY + 4, ACCENT_MINT, false);

        // Clear button
        boolean clrHov = !langDropdownOpen && isInside(mouseX, mouseY, clearBtnX, clearBtnY, clearBtnW, clearBtnH);
        g.fill(clearBtnX, clearBtnY, clearBtnX + clearBtnW, clearBtnY + clearBtnH, clrHov ? BG_BTN_HOVER : BG_BTN);
        String clrTxt = I18n.tr("entities.action.clear");
        g.drawString(this.font, clrTxt, clearBtnX + (clearBtnW - this.font.width(clrTxt)) / 2, clearBtnY + 4, TEXT_SECONDARY, false);

        // 4 Filter tabs evenly spaced (All | Hostile | Passive [Hiền lành] | Selected)
        EntityFilter[] filters = EntityFilter.values();
        int fw = (contentW - 6) / filters.length;
        for (int i = 0; i < filters.length; i++) {
            EntityFilter f = filters[i];
            int fx = contentX + i * (fw + 2);
            int w = (i == filters.length - 1) ? (contentX + contentW - fx) : fw;
            boolean active = (entityFilter == f);
            boolean hov = !langDropdownOpen && isInside(mouseX, mouseY, fx, filterRowY, w, filterRowH);
            g.fill(fx, filterRowY, fx + w, filterRowY + filterRowH, active ? BG_ROW_ACTIVE : (hov ? BG_ROW_HOVER : BG_ROW));
            if (active) {
                g.fill(fx, filterRowY + filterRowH - 2, fx + w, filterRowY + filterRowH, ACCENT_MINT);
            }
            String txt = f.label();
            g.drawString(this.font, txt, fx + (w - this.font.width(txt)) / 2, filterRowY + 4, active ? TEXT_PRIMARY : TEXT_SECONDARY, active);
        }

        // Entity scrollable list
        g.fill(listX, listY, listX + listW, listY + listH, BG_SIDEBAR);
        g.enableScissor(listX, listY, listX + listW - SCROLLBAR_W - 1, listY + listH);

        AutoKillConfig cfg = AutoKillConfig.get();
        int totalHeight = filteredTypes.size() * ENTITY_ROW_H;
        int startIdx = Math.max(0, (int) (scrollOffset / ENTITY_ROW_H));
        int endIdx = Math.min(filteredTypes.size(), startIdx + (listH / ENTITY_ROW_H) + 2);

        for (int i = startIdx; i < endIdx; i++) {
            EntityType<?> type = filteredTypes.get(i);
            int ry = listY + i * ENTITY_ROW_H - (int) scrollOffset;
            boolean hovered = !langDropdownOpen && !draggingScrollbar
                    && mouseX >= listX && mouseX < listX + listW - SCROLLBAR_W - 1
                    && mouseY >= Math.max(listY, ry) && mouseY < Math.min(listY + listH, ry + ENTITY_ROW_H);
            boolean selected = cfg.isEntitySelected(type);

            int bg = selected ? BG_ROW_ACTIVE : (hovered ? BG_ROW_HOVER : BG_ROW);
            g.fill(listX, ry, listX + listW - SCROLLBAR_W - 2, ry + ENTITY_ROW_H - 1, bg);

            // Sodium-style crisp square checkbox
            int cbX = listX + 5;
            int cbY = ry + 3;
            g.fill(cbX, cbY, cbX + 10, cbY + 10, selected ? ACCENT_MINT : TEXT_MUTED);
            g.fill(cbX + 1, cbY + 1, cbX + 9, cbY + 9, selected ? 0xFF183A35 : 0xFF0E131C);
            if (selected) {
                g.fill(cbX + 2, cbY + 2, cbX + 8, cbY + 8, ACCENT_MINT);
            }

            String name = type.getDescription().getString();
            g.drawString(this.font, name, cbX + 15, ry + 4, selected ? TEXT_PRIMARY : TEXT_SECONDARY, false);

            int nearby = nearbyCounts.getOrDefault(type, 0);
            if (nearby > 0) {
                String cntStr = I18n.trf("entities.nearby", nearby);
                g.drawString(this.font, cntStr, listX + listW - 108, ry + 4, ACCENT_YELLOW, false);
            }

            String catTag = getCategoryLabel(type);
            int catColor = getCategoryColor(type);
            int cw = this.font.width(catTag);
            g.drawString(this.font, catTag, listX + listW - SCROLLBAR_W - 6 - cw, ry + 4, catColor, false);
        }

        g.disableScissor();
        renderScrollbar(g, mouseX, mouseY, totalHeight);
    }

    private void renderSettingsList(GuiGraphics g, int mouseX, int mouseY) {
        int totalHeight = currentSettings.size() * SETTING_ROW_H;
        boolean hasScroll = totalHeight > listH;
        int rowW = hasScroll ? (listW - SCROLLBAR_W - 2) : listW;

        g.enableScissor(listX, listY, listX + rowW, listY + listH);

        for (int i = 0; i < currentSettings.size(); i++) {
            SettingItem item = currentSettings.get(i);
            int ry = listY + i * SETTING_ROW_H - (int) scrollOffset;
            if (ry + SETTING_ROW_H < listY || ry > listY + listH) continue;

            int rh = SETTING_ROW_H - 1;
            boolean rowHov = !langDropdownOpen && !draggingScrollbar
                    && mouseX >= listX && mouseX < listX + rowW
                    && mouseY >= Math.max(listY, ry) && mouseY < Math.min(listY + listH, ry + rh);

            if (item instanceof ToggleItem ti) {
                g.fill(listX, ry, listX + rowW, ry + rh, rowHov ? BG_ROW_HOVER : BG_ROW);
                g.drawString(this.font, ti.label(), listX + 7, ry + 6, TEXT_PRIMARY, false);

                // Clean pill toggle switch: Gray OFF / Green ON
                boolean on = ti.getter().getAsBoolean();
                int pillW = 24;
                int pillH = 12;
                int pillX = listX + rowW - pillW - 6;
                int pillY = ry + (rh - pillH) / 2;
                g.fill(pillX + 1, pillY, pillX + pillW - 1, pillY + pillH, on ? ACCENT_GREEN : ACCENT_GRAY_OFF);
                g.fill(pillX, pillY + 1, pillX + pillW, pillY + pillH - 1, on ? ACCENT_GREEN : ACCENT_GRAY_OFF);
                int knobX = on ? (pillX + pillW - 11) : (pillX + 1);
                g.fill(knobX, pillY + 1, knobX + 10, pillY + 11, 0xFFFFFFFF);
            } else if (item instanceof ModeItem mi) {
                int resetSize = rh;
                int mainW = rowW - resetSize - 2;
                boolean mainHov = rowHov && mouseX < listX + mainW;
                boolean resetHov = rowHov && mouseX >= listX + mainW + 2;

                g.fill(listX, ry, listX + mainW, ry + rh, mainHov ? BG_ROW_HOVER : BG_ROW);
                String full = mi.labelSupplier().get();
                int colon = full.indexOf(':');
                if (colon > 0 && colon < full.length() - 1) {
                    String left = full.substring(0, colon);
                    String right = full.substring(colon + 1).trim();
                    g.drawString(this.font, left, listX + 7, ry + 6, TEXT_PRIMARY, false);
                    int rw = this.font.width(right);
                    g.drawString(this.font, right, listX + mainW - rw - 7, ry + 6, ACCENT_MINT, false);
                } else {
                    g.drawString(this.font, full, listX + 7, ry + 6, TEXT_PRIMARY, false);
                }

                // Reset icon button
                int rx = listX + mainW + 2;
                g.fill(rx, ry, rx + resetSize, ry + rh, resetHov ? BG_BTN_HOVER : BG_ROW);
                drawResetIcon(g, rx, ry, resetSize, rh, resetHov ? ACCENT_MINT : TEXT_SECONDARY);
            } else if (item instanceof SliderItem si) {
                int resetSize = rh;
                int mainW = rowW - resetSize - 2;
                boolean mainHov = (rowHov && mouseX < listX + mainW) || draggingSlider == si;
                boolean resetHov = rowHov && mouseX >= listX + mainW + 2;

                g.fill(listX, ry, listX + mainW, ry + rh, mainHov ? BG_ROW_HOVER : BG_ROW);

                double cur = Mth.clamp(si.getter().getAsDouble(), si.min(), si.max());
                double norm = (si.max() > si.min()) ? ((cur - si.min()) / (si.max() - si.min())) : 0.0;

                // Sodium-style clean slider: label on left, sleek horizontal bar + value on right
                String full = si.formatter().apply(cur);
                int colon = full.indexOf(':');
                String leftTxt = (colon > 0) ? full.substring(0, colon) : full;
                String valTxt = (colon > 0 && colon < full.length() - 1) ? full.substring(colon + 1).trim() : "";

                g.drawString(this.font, leftTxt, listX + 7, ry + 6, TEXT_PRIMARY, false);

                // Slider bar on right portion of the row
                int barW = 72;
                int barX = listX + mainW - barW - 7;
                int barY = ry + rh - 5;
                g.fill(barX, barY, barX + barW, barY + 2, 0xFF394254);
                int fillW = (int) Math.round(barW * norm);
                g.fill(barX, barY, barX + fillW, barY + 2, ACCENT_MINT);
                int thumbX = barX + fillW - 2;
                g.fill(thumbX, barY - 2, thumbX + 4, barY + 4, 0xFFFFFFFF);

                if (!valTxt.isEmpty()) {
                    int vw = this.font.width(valTxt);
                    g.drawString(this.font, valTxt, listX + mainW - vw - 7, ry + 3, ACCENT_MINT, false);
                }

                // Reset icon button
                int rx = listX + mainW + 2;
                g.fill(rx, ry, rx + resetSize, ry + rh, resetHov ? BG_BTN_HOVER : BG_ROW);
                drawResetIcon(g, rx, ry, resetSize, rh, resetHov ? ACCENT_MINT : TEXT_SECONDARY);
            }
        }

        g.disableScissor();
        renderScrollbar(g, mouseX, mouseY, totalHeight);
    }

    private void renderScrollbar(GuiGraphics g, int mouseX, int mouseY, int totalHeight) {
        if (totalHeight <= listH) return;
        int trackX = listX + listW - SCROLLBAR_W;
        int barH = Math.max(18, (int) ((double) listH * listH / totalHeight));
        int maxScroll = totalHeight - listH;
        int barY = listY + (int) ((scrollOffset / maxScroll) * (listH - barH));

        boolean hov = isInside(mouseX, mouseY, trackX - 1, listY, SCROLLBAR_W + 2, listH);
        g.fill(trackX, listY, trackX + SCROLLBAR_W, listY + listH, 0x8810141E);
        g.fill(trackX + 1, barY, trackX + SCROLLBAR_W - 1, barY + barH, (draggingScrollbar || hov) ? ACCENT_MINT : 0xFF5A6478);
    }

    private void updateScrollFromMouseY(double mouseY) {
        int totalHeight = getTotalScrollHeight();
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

    private void renderLanguageDropdown(GuiGraphics g, int mouseX, int mouseY) {
        g.fill(dropX - 1, dropY - 1, dropX + dropW + 1, dropY + dropH + 1, ACCENT_MINT);
        g.fill(dropX, dropY, dropX + dropW, dropY + dropH, 0xF50E131D);

        g.fill(dropX, dropY, dropX + dropW, dropY + 16, BG_HEADER);
        g.drawString(this.font, I18n.tr("menu.language.title"), dropX + 6, dropY + 4, ACCENT_MINT, true);

        String currentCode = I18n.getCurrentCode();
        int rowStart = dropY + 17;

        for (int i = 0; i < I18n.LANGUAGES.size(); i++) {
            I18n.Language lang = I18n.LANGUAGES.get(i);
            int ry = rowStart + i * LANG_ROW_H;
            boolean active = lang.code().equals(currentCode);
            boolean hovered = isInside(mouseX, mouseY, dropX, ry, dropW, LANG_ROW_H);

            if (active || hovered) {
                g.fill(dropX + 1, ry, dropX + dropW - 1, ry + LANG_ROW_H, active ? BG_ROW_ACTIVE : BG_ROW_HOVER);
            }
            String prefix = active ? "✓ " : "  ";
            g.drawString(this.font, prefix + lang.nativeName(), dropX + 5, ry + 3, active ? ACCENT_MINT : TEXT_PRIMARY, false);
        }
    }

    private String getBindDisplayName(int code, boolean isMouse) {
        if (isMouse) {
            return "Mouse " + (code + 1);
        }
        try {
            String name = InputConstants.Type.KEYSYM.getOrCreate(code).getDisplayName().getString();
            if (name != null && !name.isBlank()) return name;
        } catch (Exception ignored) {
        }
        String glfw = GLFW.glfwGetKeyName(code, 0);
        return glfw != null ? glfw.toUpperCase(Locale.ROOT) : ("Key " + code);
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
        if (type == EntityType.PLAYER) return ACCENT_MINT;
        return switch (type.getCategory()) {
            case MONSTER -> ACCENT_RED;
            case CREATURE, WATER_CREATURE, AXOLOTLS, UNDERGROUND_WATER_CREATURE, WATER_AMBIENT, AMBIENT -> ACCENT_GREEN;
            default -> TEXT_MUTED;
        };
    }

    private boolean isInside(double mx, double my, int x, int y, int w, int h) {
        return mx >= x && mx < x + w && my >= y && my < y + h;
    }

    private void applySelectAllForCurrentFilter() {
        AutoKillConfig cfg = AutoKillConfig.get();
        switch (entityFilter) {
            case ALL -> {
                // Selects all Hostile + Passive mobs (excluding Players)
                for (EntityType<?> t : allLivingTypes) {
                    if (t != EntityType.PLAYER) {
                        cfg.setEntitySelected(t, true);
                    }
                }
            }
            case HOSTILE -> {
                for (EntityType<?> t : allLivingTypes) {
                    if (t.getCategory() == MobCategory.MONSTER) {
                        cfg.setEntitySelected(t, true);
                    }
                }
            }
            case PASSIVE -> {
                for (EntityType<?> t : allLivingTypes) {
                    if (t.getCategory() != MobCategory.MONSTER && t != EntityType.PLAYER) {
                        cfg.setEntitySelected(t, true);
                    }
                }
            }
            case SELECTED -> {
                for (EntityType<?> t : filteredTypes) {
                    cfg.setEntitySelected(t, true);
                }
            }
        }
        AutoKillConfig.save();
        refreshFilteredEntities();
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        double mouseX = event.x();
        double mouseY = event.y();

        // Bind Mouse 3 (Middle), Mouse 4, Mouse 5+ when listening for keybind
        if (listeningForBind && event.button() >= GLFW.GLFW_MOUSE_BUTTON_MIDDLE) {
            AutoKillConfig cfg = AutoKillConfig.get();
            cfg.toggleKeyCode = event.button();
            cfg.toggleKeyIsMouse = true;
            AutoKillConfig.save();
            listeningForBind = false;
            return true;
        }

        if (event.button() == 0) {
            // 1. Globe / Language button (sidebar bottom)
            if (isInside(mouseX, mouseY, globeX, globeY, globeW, globeH)) {
                langDropdownOpen = !langDropdownOpen;
                listeningForBind = false;
                return true;
            }

            // 2. Language dropdown
            if (langDropdownOpen) {
                if (isInside(mouseX, mouseY, dropX, dropY, dropW, dropH)) {
                    int idx = (int) ((mouseY - (dropY + 17)) / LANG_ROW_H);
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

            // 3. Top bar: Master ON/OFF & Close X
            if (isInside(mouseX, mouseY, masterX, masterY, masterW, masterH)) {
                AutoKillConfig cfg = AutoKillConfig.get();
                cfg.enabled = !cfg.enabled;
                AutoKillConfig.save();
                if (!cfg.enabled) AutoKillMod.stopAll(Minecraft.getInstance());
                return true;
            }
            if (isInside(mouseX, mouseY, closeX, closeY, closeSize, closeSize)) {
                this.onClose();
                return true;
            }

            // 4. Sidebar keybind & reset
            if (isInside(mouseX, mouseY, bindResetX, bindResetY, bindResetSize, bindResetSize)) {
                AutoKillConfig cfg = AutoKillConfig.get();
                cfg.toggleKeyCode = -1;
                cfg.toggleKeyIsMouse = false;
                AutoKillConfig.save();
                listeningForBind = false;
                return true;
            }
            if (isInside(mouseX, mouseY, bindX, bindY, bindW, bindH)) {
                listeningForBind = !listeningForBind;
                EditBox sb = searchBox;
                if (sb != null) sb.setFocused(false);
                return true;
            } else if (listeningForBind) {
                listeningForBind = false;
            }

            // 5. Sidebar tabs
            int ty = sideY + 38;
            for (Tab tab : Tab.values()) {
                if (isInside(mouseX, mouseY, sideX, ty, sideW, 20)) {
                    if (currentTab != tab) {
                        currentTab = tab;
                        scrollOffset = 0;
                        init();
                    }
                    return true;
                }
                ty += 21;
            }

            // 6. Scrollbar click/drag (works on ALL scrollable tabs!)
            int totalH = getTotalScrollHeight();
            int trackX = listX + listW - SCROLLBAR_W;
            if (totalH > listH && isInside(mouseX, mouseY, trackX - 1, listY, SCROLLBAR_W + 2, listH)) {
                draggingScrollbar = true;
                updateScrollFromMouseY(mouseY);
                return true;
            }

            // 7. Right pane interactions
            if (currentTab == Tab.ENTITIES) {
                if (isInside(mouseX, mouseY, selectAllX, selectAllY, selectAllW, selectAllH)) {
                    applySelectAllForCurrentFilter();
                    return true;
                }
                if (isInside(mouseX, mouseY, clearBtnX, clearBtnY, clearBtnW, clearBtnH)) {
                    AutoKillConfig.get().selectedEntities.clear();
                    AutoKillConfig.save();
                    refreshFilteredEntities();
                    return true;
                }

                // Filter tabs
                EntityFilter[] filters = EntityFilter.values();
                int fw = (contentW - 6) / filters.length;
                for (int i = 0; i < filters.length; i++) {
                    int fx = contentX + i * (fw + 2);
                    int w = (i == filters.length - 1) ? (contentX + contentW - fx) : fw;
                    if (isInside(mouseX, mouseY, fx, filterRowY, w, filterRowH)) {
                        entityFilter = filters[i];
                        scrollOffset = 0;
                        refreshFilteredEntities();
                        return true;
                    }
                }

                // Entity row click
                if (mouseX >= listX && mouseX < trackX - 1 && mouseY >= listY && mouseY < listY + listH) {
                    int idx = (int) ((mouseY - listY + scrollOffset) / ENTITY_ROW_H);
                    if (idx >= 0 && idx < filteredTypes.size()) {
                        AutoKillConfig.get().toggleEntity(filteredTypes.get(idx));
                        refreshFilteredEntities();
                        return true;
                    }
                }
            } else {
                // Settings single-column row click
                boolean hasScroll = totalH > listH;
                int rowW = hasScroll ? (listW - SCROLLBAR_W - 2) : listW;
                if (mouseX >= listX && mouseX < listX + rowW && mouseY >= listY && mouseY < listY + listH) {
                    int idx = (int) ((mouseY - listY + scrollOffset) / SETTING_ROW_H);
                    if (idx >= 0 && idx < currentSettings.size()) {
                        SettingItem item = currentSettings.get(idx);
                        int rh = SETTING_ROW_H - 1;
                        int mainW = rowW - rh - 2;

                        if (item instanceof ToggleItem ti) {
                            ti.setter().accept(!ti.getter().getAsBoolean());
                            AutoKillConfig.save();
                            return true;
                        } else if (item instanceof ModeItem mi) {
                            if (mouseX >= listX + mainW + 2) {
                                mi.onReset().run();
                            } else {
                                mi.onCycle().run();
                            }
                            AutoKillConfig.save();
                            return true;
                        } else if (item instanceof SliderItem si) {
                            if (mouseX >= listX + mainW + 2) {
                                si.setter().accept(si.defaultVal());
                                AutoKillConfig.save();
                            } else {
                                int barW = 72;
                                int barX = listX + mainW - barW - 7;
                                draggingSlider = si;
                                draggingSliderX = barX;
                                draggingSliderW = barW;
                                applySliderMouse(si, mouseX, barX, barW);
                            }
                            return true;
                        }
                    }
                }
            }
        }
        return super.mouseClicked(event, doubleClick);
    }

    private void applySliderMouse(SliderItem si, double mouseX, int barX, int barW) {
        double norm = Mth.clamp((mouseX - barX) / Math.max(1.0, barW), 0.0, 1.0);
        double val = si.min() + norm * (si.max() - si.min());
        si.setter().accept(val);
        AutoKillConfig.save();
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent event, double dragX, double dragY) {
        if (draggingScrollbar) {
            updateScrollFromMouseY(event.y());
            return true;
        }
        SliderItem slider = draggingSlider;
        if (slider != null) {
            applySliderMouse(slider, event.x(), draggingSliderX, draggingSliderW);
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
        if (draggingSlider != null) {
            draggingSlider = null;
            return true;
        }
        return super.mouseReleased(event);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (!langDropdownOpen && mouseX >= listX && mouseX <= listX + listW
                && mouseY >= listY && mouseY <= listY + listH) {
            int step = currentTab == Tab.ENTITIES ? ENTITY_ROW_H : SETTING_ROW_H;
            scrollOffset -= scrollY * step * 1.5;
            clampScroll();
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        if (listeningForBind) {
            int key = event.key();
            AutoKillConfig cfg = AutoKillConfig.get();
            if (key == GLFW.GLFW_KEY_ESCAPE || key == GLFW.GLFW_KEY_BACKSPACE || key == GLFW.GLFW_KEY_DELETE) {
                cfg.toggleKeyCode = -1;
                cfg.toggleKeyIsMouse = false;
            } else if (key != GLFW.GLFW_KEY_INSERT && key > 0) {
                cfg.toggleKeyCode = key;
                cfg.toggleKeyIsMouse = false;
            }
            AutoKillConfig.save();
            listeningForBind = false;
            return true;
        }
        if (event.key() == GLFW.GLFW_KEY_ESCAPE && langDropdownOpen) {
            langDropdownOpen = false;
            return true;
        }
        EditBox sb = searchBox;
        if (event.key() == GLFW.GLFW_KEY_INSERT && (sb == null || !sb.isFocused())) {
            this.onClose();
            return true;
        }
        return super.keyPressed(event);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
