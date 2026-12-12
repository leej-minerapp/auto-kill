package com.autokill.gui;

import com.autokill.AutoKillMod;
import com.autokill.config.AutoKillConfig;
import com.autokill.i18n.I18n;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;

import java.util.ArrayList;
import java.util.List;

/**
 * Compact top-left HUD overlay showing Auto Kill status, active pathfinder, and target info.
 */
public class HudOverlay {
    public static void render(GuiGraphics g, DeltaTracker deltaTracker) {
        Minecraft mc = Minecraft.getInstance();

        // Update high-FPS smooth camera rotation every rendered frame (60-240+ FPS)
        AutoKillMod.getPathingController().getSmoothRotator().onRenderFrame(mc);

        AutoKillConfig cfg = AutoKillConfig.get();
        if (!cfg.showHud || !cfg.enabled) return;

        if (mc.player == null || mc.options.hideGui) return;

        List<String> lines = new ArrayList<>();
        lines.add(I18n.trf("hud.header", AutoKillMod.getPathingController().getActiveEngineName()));

        StringBuilder modules = new StringBuilder();
        if (cfg.autoFollow) modules.append(I18n.tr("hud.follow")).append(" ");
        if (cfg.killAuraEnabled) modules.append(I18n.tr("hud.killaura")).append(" ");
        if (cfg.criticalsEnabled) modules.append(I18n.trf("hud.crit", cfg.criticalsMode.getDisplayName()));
        lines.add(modules.toString().trim());

        LivingEntity combatTarget = AutoKillMod.getKillAuraHandler().getPrimaryTarget();
        Entity followTarget = AutoKillMod.getPathingController().getCurrentFollowTarget();
        Entity displayTarget = combatTarget != null ? combatTarget : followTarget;

        if (displayTarget != null) {
            double dist = mc.player.distanceTo(displayTarget);
            String hp = displayTarget instanceof LivingEntity le
                    ? I18n.trf("hud.hp", le.getHealth())
                    : "";
            lines.add(I18n.trf("hud.target", displayTarget.getDisplayName().getString(), dist, hp));
        } else {
            lines.add(I18n.trf("hud.searching", cfg.selectedEntities.size()));
        }

        int maxW = 0;
        for (String line : lines) {
            maxW = Math.max(maxW, mc.font.width(line));
        }

        int x = 8;
        int y = 8;
        int boxW = maxW + 12;
        int boxH = lines.size() * 11 + 8;

        g.fill(x - 1, y - 1, x + boxW + 1, y + boxH + 1, 0xAA7B3FE4);
        g.fill(x, y, x + boxW, y + boxH, 0xBB14141C);

        int ty = y + 4;
        for (int i = 0; i < lines.size(); i++) {
            int color = switch (i) {
                case 0 -> 0xFF55FF55;
                case 1 -> 0xFFAA88FF;
                default -> 0xFFFFFFFF;
            };
            g.drawString(mc.font, lines.get(i), x + 6, ty, color, true);
            ty += 11;
        }
    }
}
