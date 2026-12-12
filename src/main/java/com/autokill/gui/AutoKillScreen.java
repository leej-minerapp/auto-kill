package com.autokill.gui;

import com.autokill.AutoKillMod;
import com.autokill.config.AutoKillConfig;
import com.autokill.i18n.I18n;
import com.autokill.pathing.BaritoneBridge;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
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
import java.util.function.Consumer;
import java.util.function.Function;

/**
 * Insert-key mod menu GUI for Auto Kill with 12-language Globe picker.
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

    private int panelX, panelY, panelW, panelH;
    private int listX, listY, listW, listH;
    private static final int ROW_HEIGHT = 20;

    // Globe button & language dropdown bounds
    private int globeX, globeY;
    private static final int GLOBE_SIZE = 20;
    private boolean langDropdownOpen = false;
    private int dropX, dropY, dropW, dropH;
    private static final int LANG_ROW_H = 17;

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

        panelW = Math.min(520, this.width - 20);
        panelH = Math.min(336, this.height - 20);
        panelX = (this.width - panelW) / 2;
        panelY = (this.height - panelH) / 2;

        // Globe button positioned to the left of the Master ON/OFF button
        globeX = panelX + panelW - 144;
        globeY = panelY + 6;

        dropW = 148;
        dropH = I18n.LANGUAGES.size() * LANG_ROW_H + 22;
        dropX = Math.min(globeX, panelX + panelW - dropW - 6);
        dropY = globeY + GLOBE_SIZE + 3;

        AutoKillConfig cfg = AutoKillConfig.get();

        // Master ON/OFF button in top-right of header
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
        ).bounds(panelX + panelW - 118, panelY + 6, 108, 20).build());

        // Tab bar
        int tabY = panelY + 34;
        int tabW = (panelW - 20 - 12) / 4;
        Tab[] tabs = Tab.values();
        for (int i = 0; i < tabs.length; i++) {
            final Tab tab = tabs[i];
            String title = tab == Tab.ENTITIES
                    ? tab.label() + " (" + cfg.selectedEntities.size() + ")"
                    : tab.label();
            Button tabBtn = Button.builder(Component.literal(title), btn -> {
                currentTab = tab;
                langDropdownOpen = false;
                init();
            }).bounds(panelX + 10 + i * (tabW + 4), tabY, tabW, 20).build();
            tabBtn.active = (currentTab != tab);
            addRenderableWidget(tabBtn);
        }

        int contentY = panelY + 62;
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

        searchBox = new EditBox(this.font, panelX + 10, startY, panelW - 20, 18, Component.literal(I18n.tr("entities.search.hint")));
        searchBox.setHint(Component.literal(I18n.tr("entities.search.hint")));
        searchBox.setValue(lastSearch);
        searchBox.setResponder(s -> {
            scrollOffset = 0;
            refreshFilteredEntities();
        });
        addRenderableWidget(searchBox);

        int rowY = startY + 22;
        int x = panelX + 10;
        for (EntityFilter f : EntityFilter.values()) {
            Button btn = Button.builder(Component.literal(f.label()), b -> {
                entityFilter = f;
                scrollOffset = 0;
                init();
            }).bounds(x, rowY, 64, 18).build();
            btn.active = (entityFilter != f);
            addRenderableWidget(btn);
            x += 67;
        }

        addRenderableWidget(Button.builder(Component.literal(I18n.tr("entities.action.add_hostile")), b -> {
            for (EntityType<?> t : allLivingTypes) {
                if (t.getCategory() == MobCategory.MONSTER) {
                    cfg.setEntitySelected(t, true);
                }
            }
            AutoKillConfig.save();
            init();
        }).bounds(panelX + panelW - 134, rowY, 64, 18).build());

        addRenderableWidget(Button.builder(Component.literal(I18n.tr("entities.action.clear")), b -> {
            cfg.selectedEntities.clear();
            AutoKillConfig.save();
            init();
        }).bounds(panelX + panelW - 66, rowY, 56, 18).build());

        listX = panelX + 10;
        listY = rowY + 24;
        listW = panelW - 20;
        listH = (panelY + panelH - 22) - listY;

        refreshFilteredEntities();
    }

    private void initPathfindingTab(int startY) {
        AutoKillConfig cfg = AutoKillConfig.get();
        int col1 = panelX + 12;
        int col2 = panelX + panelW / 2 + 4;
        int w = panelW / 2 - 16;
        int y = startY;

        addToggle(col1, y, w, I18n.tr("path.auto_follow"), cfg.autoFollow, v -> cfg.autoFollow = v);
        addRenderableWidget(Button.builder(
                Component.literal(I18n.trf("path.engine", cfg.pathfinderMode.getDisplayName())),
                btn -> {
                    cfg.pathfinderMode = cfg.pathfinderMode.next();
                    AutoKillConfig.save();
                    btn.setMessage(Component.literal(I18n.trf("path.engine", cfg.pathfinderMode.getDisplayName())));
                }
        ).bounds(col2, y, w, 20).build());
        y += 26;

        addSlider(col1, y, w, 16.0, 128.0, cfg.followRange,
                v -> I18n.trf("path.follow_range", v),
                v -> cfg.followRange = Math.round(v));
        addSlider(col2, y, w, 1.5, 5.0, cfg.stopDistance,
                v -> I18n.trf("path.stop_distance", v),
                v -> cfg.stopDistance = Math.round(v * 10.0) / 10.0);
        y += 26;

        addToggle(col1, y, w, I18n.tr("path.pause_combat"), cfg.pauseOnCombat, v -> cfg.pauseOnCombat = v);
        addToggle(col2, y, w, I18n.tr("path.sprint"), cfg.sprint, v -> cfg.sprint = v);
        y += 26;

        addToggle(col1, y, w, I18n.tr("path.show_hud"), cfg.showHud, v -> cfg.showHud = v);
    }

    private void initKillAuraTab(int startY) {
        AutoKillConfig cfg = AutoKillConfig.get();
        int col1 = panelX + 12;
        int col2 = panelX + panelW / 2 + 4;
        int w = panelW / 2 - 16;
        int y = startY;

        addToggle(col1, y, w, I18n.tr("ka.enable"), cfg.killAuraEnabled, v -> cfg.killAuraEnabled = v);
        addRenderableWidget(Button.builder(
                Component.literal(I18n.trf("ka.rotation", cfg.rotationMode.getDisplayName())),
                btn -> {
                    cfg.rotationMode = cfg.rotationMode.next();
                    AutoKillConfig.save();
                    btn.setMessage(Component.literal(I18n.trf("ka.rotation", cfg.rotationMode.getDisplayName())));
                }
        ).bounds(col2, y, w, 20).build());
        y += 24;

        addSlider(col1, y, w, 1.0, 6.0, cfg.range,
                v -> I18n.trf("ka.range", v),
                v -> cfg.range = Math.round(v * 100.0) / 100.0);
        addSlider(col2, y, w, 0.0, 6.0, cfg.wallsRange,
                v -> I18n.trf("ka.walls_range", v),
                v -> cfg.wallsRange = Math.round(v * 100.0) / 100.0);
        y += 24;

        addRenderableWidget(Button.builder(
                Component.literal(I18n.trf("ka.priority", cfg.sortPriority.getDisplayName())),
                btn -> {
                    cfg.sortPriority = cfg.sortPriority.next();
                    AutoKillConfig.save();
                    btn.setMessage(Component.literal(I18n.trf("ka.priority", cfg.sortPriority.getDisplayName())));
                }
        ).bounds(col1, y, w, 20).build());
        addSlider(col2, y, w, 1.0, 10.0, cfg.maxTargets,
                v -> I18n.trf("ka.max_targets", (int) Math.round(v)),
                v -> cfg.maxTargets = (int) Math.round(v));
        y += 24;

        addToggle(col1, y, w, I18n.tr("ka.smart_cooldown"), cfg.smartCooldown, v -> cfg.smartCooldown = v);
        addSlider(col2, y, w, 0.0, 40.0, cfg.customDelayTicks,
                v -> I18n.trf("ka.custom_delay", (int) Math.round(v)),
                v -> cfg.customDelayTicks = (int) Math.round(v));
        y += 24;

        addToggle(col1, y, w, I18n.tr("ka.auto_switch"), cfg.autoSwitch, v -> cfg.autoSwitch = v);
        addToggle(col2, y, w, I18n.tr("ka.swap_back"), cfg.swapBack, v -> cfg.swapBack = v);
        y += 24;

        addRenderableWidget(Button.builder(
                Component.literal(I18n.trf("ka.shield", cfg.shieldMode.getDisplayName())),
                btn -> {
                    cfg.shieldMode = cfg.shieldMode.next();
                    AutoKillConfig.save();
                    btn.setMessage(Component.literal(I18n.trf("ka.shield", cfg.shieldMode.getDisplayName())));
                }
        ).bounds(col1, y, w, 20).build());
        addToggle(col2, y, w, I18n.tr("ka.silent_rot"), cfg.silentRotation, v -> cfg.silentRotation = v);
        y += 24;

        addToggle(col1, y, w, I18n.tr("ka.ignore_tamed"), cfg.ignoreTamed, v -> cfg.ignoreTamed = v);
        addToggle(col2, y, w, I18n.tr("ka.ignore_named"), cfg.ignoreNamed, v -> cfg.ignoreNamed = v);
        y += 24;

        addToggle(col1, y, w, I18n.tr("ka.ignore_babies"), cfg.ignoreBabies, v -> cfg.ignoreBabies = v);
        addToggle(col2, y, w, I18n.tr("ka.pause_use"), cfg.pauseOnUse, v -> cfg.pauseOnUse = v);
    }

    private void initCriticalsTab(int startY) {
        AutoKillConfig cfg = AutoKillConfig.get();
        int col1 = panelX + 12;
        int col2 = panelX + panelW / 2 + 4;
        int w = panelW / 2 - 16;
        int y = startY;

        addToggle(col1, y, w, I18n.tr("crit.enable"), cfg.criticalsEnabled, v -> cfg.criticalsEnabled = v);
        addRenderableWidget(Button.builder(
                Component.literal(I18n.trf("crit.mode", cfg.criticalsMode.getDisplayName())),
                btn -> {
                    cfg.criticalsMode = cfg.criticalsMode.next();
                    AutoKillConfig.save();
                    btn.setMessage(Component.literal(I18n.trf("crit.mode", cfg.criticalsMode.getDisplayName())));
                }
        ).bounds(col2, y, w, 20).build());
        y += 26;

        addToggle(col1, y, w, I18n.tr("crit.only_ka"), cfg.criticalsOnlyWithKillAura,
                v -> cfg.criticalsOnlyWithKillAura = v);
    }

    private void addToggle(int x, int y, int w, String label, boolean initial, Consumer<Boolean> setter) {
        final boolean[] state = {initial};
        addRenderableWidget(Button.builder(
                Component.literal(label + ": " + (state[0] ? I18n.tr("common.on") : I18n.tr("common.off"))),
                btn -> {
                    state[0] = !state[0];
                    setter.accept(state[0]);
                    AutoKillConfig.save();
                    btn.setMessage(Component.literal(label + ": " + (state[0] ? I18n.tr("common.on") : I18n.tr("common.off"))));
                }
        ).bounds(x, y, w, 20).build());
    }

    private void addSlider(int x, int y, int w, double min, double max, double current,
                           Function<Double, String> formatter, Consumer<Double> setter) {
        double norm = Mth.clamp((current - min) / (max - min), 0.0, 1.0);
        addRenderableWidget(new AbstractSliderButton(x, y, w, 20, Component.literal(formatter.apply(current)), norm) {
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
        });
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        // Dark cyberpunk panel & neon border
        g.fill(panelX - 1, panelY - 1, panelX + panelW + 1, panelY + panelH + 1, 0xFF7B3FE4);
        g.fill(panelX, panelY, panelX + panelW, panelY + panelH, 0xE614141C);
        g.fill(panelX, panelY, panelX + panelW, panelY + 30, 0xFF1E1E2E);

        // Header title & Baritone status badge
        String title = I18n.tr("menu.title");
        g.drawString(this.font, title, panelX + 12, panelY + 11, 0xFFFFFFFF, true);
        boolean baritoneReady = BaritoneBridge.isAvailable();
        String status = baritoneReady ? I18n.tr("menu.baritone.ready") : I18n.tr("menu.baritone.builtin");
        int statusColor = baritoneReady ? 0xFF55FF55 : 0xFFFFAA00;
        g.drawString(this.font, status, panelX + 18 + this.font.width(title), panelY + 11, statusColor, false);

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

        // Subtle footer credit
        String credit = I18n.tr("menu.credit") + "  |  Fabric 1.21.11";
        g.drawString(this.font, credit, panelX + 12, panelY + panelH - 13, 0xFF8888AA, false);

        // Render language dropdown on top of everything when open
        if (langDropdownOpen) {
            renderLanguageDropdown(g, mouseX, mouseY);
        }
    }

    private void renderGlobeButton(GuiGraphics g, int mouseX, int mouseY) {
        boolean hovered = isInside(mouseX, mouseY, globeX, globeY, GLOBE_SIZE, GLOBE_SIZE);
        int border = (langDropdownOpen || hovered) ? 0xFF00E5FF : 0xFF7B3FE4;
        int bg = (langDropdownOpen || hovered) ? 0xFF2B2B44 : 0xFF1A1A28;

        g.fill(globeX, globeY, globeX + GLOBE_SIZE, globeY + GLOBE_SIZE, border);
        g.fill(globeX + 1, globeY + 1, globeX + GLOBE_SIZE - 1, globeY + GLOBE_SIZE - 1, bg);

        // Crisp 12x12 pixel Earth/Globe icon centered inside the 20x20 button
        int ox = globeX + 4;
        int oy = globeY + 4;
        int ocean = 0xFF1E88E5;
        int land = 0xFF43D166;
        int grid = 0xFF80D8FF;

        // Circular ocean disc
        g.fill(ox + 3, oy + 0, ox + 9, oy + 12, ocean);
        g.fill(ox + 1, oy + 1, ox + 11, oy + 11, ocean);
        g.fill(ox + 0, oy + 3, ox + 12, oy + 9, ocean);

        // Continents (green patches)
        g.fill(ox + 2, oy + 2, ox + 5, oy + 5, land);
        g.fill(ox + 3, oy + 5, ox + 5, oy + 8, land);
        g.fill(ox + 7, oy + 3, ox + 10, oy + 6, land);
        g.fill(ox + 8, oy + 6, ox + 10, oy + 9, land);
        g.fill(ox + 6, oy + 8, ox + 8, oy + 10, land);

        // Equator & meridian highlight lines
        g.fill(ox + 1, oy + 6, ox + 11, oy + 7, grid);
        g.fill(ox + 6, oy + 1, ox + 7, oy + 11, grid);
    }

    private void renderLanguageDropdown(GuiGraphics g, int mouseX, int mouseY) {
        // Shadow & neon border
        g.fill(dropX - 1, dropY - 1, dropX + dropW + 1, dropY + dropH + 1, 0xFF00E5FF);
        g.fill(dropX, dropY, dropX + dropW, dropY + dropH, 0xF5141422);

        // Title bar
        g.fill(dropX, dropY, dropX + dropW, dropY + 18, 0xFF222238);
        g.drawString(this.font, I18n.tr("menu.language.title"), dropX + 7, dropY + 5, 0xFF00E5FF, true);

        String currentCode = I18n.getCurrentCode();
        int rowStart = dropY + 20;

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
            g.drawString(this.font, prefix + lang.nativeName(), dropX + 6, ry + 4, textColor, false);
        }
    }

    private void renderEntityList(GuiGraphics g, int mouseX, int mouseY) {
        g.fill(listX, listY, listX + listW, listY + listH, 0xCC0D0D14);
        g.enableScissor(listX, listY, listX + listW, listY + listH);

        AutoKillConfig cfg = AutoKillConfig.get();
        int totalHeight = filteredTypes.size() * ROW_HEIGHT;
        int startIndex = Math.max(0, (int) (scrollOffset / ROW_HEIGHT));
        int endIndex = Math.min(filteredTypes.size(), startIndex + (listH / ROW_HEIGHT) + 2);

        for (int i = startIndex; i < endIndex; i++) {
            EntityType<?> type = filteredTypes.get(i);
            int ry = listY + i * ROW_HEIGHT - (int) scrollOffset;
            boolean hovered = !langDropdownOpen
                    && mouseX >= listX && mouseX <= listX + listW - 6
                    && mouseY >= Math.max(listY, ry) && mouseY < Math.min(listY + listH, ry + ROW_HEIGHT);
            boolean selected = cfg.isEntitySelected(type);

            int bg = selected ? 0x663B1F6E : (hovered ? 0x44FFFFFF : (i % 2 == 0 ? 0x22000000 : 0x11000000));
            g.fill(listX + 1, ry, listX + listW - 7, ry + ROW_HEIGHT - 1, bg);

            int cbX = listX + 6;
            int cbY = ry + 4;
            g.fill(cbX, cbY, cbX + 11, cbY + 11, selected ? 0xFF7B3FE4 : 0xFF333344);
            if (selected) {
                g.drawString(this.font, "v", cbX + 3, cbY + 1, 0xFFFFFFFF, false);
            }

            String name = type.getDescription().getString();
            Identifier id = BuiltInRegistries.ENTITY_TYPE.getKey(type);
            g.drawString(this.font, name, cbX + 17, ry + 6, selected ? 0xFFFFFFFF : 0xFFCCCCCC, false);

            int idX = cbX + 17 + this.font.width(name) + 6;
            if (idX < listX + listW - 155) {
                g.drawString(this.font, "(" + id.getPath() + ")", idX, ry + 6, 0xFF777788, false);
            }

            int nearby = nearbyCounts.getOrDefault(type, 0);
            if (nearby > 0) {
                String cntStr = I18n.trf("entities.nearby", nearby);
                g.drawString(this.font, cntStr, listX + listW - 138, ry + 6, 0xFFFFDD55, false);
            }

            String catTag = getCategoryLabel(type);
            int catColor = getCategoryColor(type);
            g.drawString(this.font, catTag, listX + listW - 72, ry + 6, catColor, false);
        }

        g.disableScissor();

        if (totalHeight > listH) {
            int barH = Math.max(20, (int) ((double) listH * listH / totalHeight));
            int maxScroll = totalHeight - listH;
            int barY = listY + (int) ((scrollOffset / maxScroll) * (listH - barH));
            g.fill(listX + listW - 5, listY, listX + listW - 1, listY + listH, 0x55222233);
            g.fill(listX + listW - 5, barY, listX + listW - 1, barY + barH, 0xFF7B3FE4);
        }
    }

    private void renderPathfindingInfo(GuiGraphics g) {
        int y = panelY + 176;
        g.fill(panelX + 12, y, panelX + panelW - 12, y + 70, 0x660D0D14);
        g.drawString(this.font, I18n.tr("path.notes.title"), panelX + 20, y + 8, 0xFFAA88FF, true);
        g.drawString(this.font, I18n.tr("path.notes.line1"), panelX + 20, y + 24, 0xFFCCCCCC, false);
        g.drawString(this.font, I18n.tr("path.notes.line2"), panelX + 20, y + 37, 0xFFCCCCCC, false);
        g.drawString(this.font, I18n.tr("path.notes.line3"), panelX + 20, y + 52, 0xFFCCCCCC, false);
    }

    private void renderCriticalsInfo(GuiGraphics g) {
        AutoKillConfig cfg = AutoKillConfig.get();
        int y = panelY + 124;
        g.fill(panelX + 12, y, panelX + panelW - 12, y + 72, 0x660D0D14);
        g.drawString(this.font, I18n.trf("crit.selected", cfg.criticalsMode.getDisplayName()), panelX + 20, y + 10, 0xFFAA88FF, true);
        g.drawString(this.font, cfg.criticalsMode.getDescription(), panelX + 20, y + 28, 0xFFFFFFFF, false);
        g.drawString(this.font, I18n.tr("crit.ref"), panelX + 20, y + 48, 0xFF888899, false);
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
                return true;
            }

            // 2. If dropdown is open, handle language selection or close on outside click
            if (langDropdownOpen) {
                if (isInside(mouseX, mouseY, dropX, dropY, dropW, dropH)) {
                    int rowStart = dropY + 20;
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

            // 3. Entity list click
            if (currentTab == Tab.ENTITIES) {
                if (mouseX >= listX && mouseX <= listX + listW - 6 && mouseY >= listY && mouseY <= listY + listH) {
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
}
