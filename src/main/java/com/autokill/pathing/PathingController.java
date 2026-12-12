package com.autokill.pathing;

import com.autokill.combat.TargetSelector;
import com.autokill.config.AutoKillConfig;
import com.autokill.i18n.I18n;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;

import java.util.function.Predicate;

/**
 * Coordinates entity pathfinding between Baritone (when available/selected) and the built-in 3D A* pathfinder.
 */
public class PathingController {
    private final SmoothRotator smoothRotator = new SmoothRotator();
    private final SimplePathfinder simplePathfinder = new SimplePathfinder(smoothRotator);
    private boolean baritoneActive = false;
    private Entity currentFollowTarget = null;

    public SmoothRotator getSmoothRotator() {
        return smoothRotator;
    }

    public boolean isUsingBaritone() {
        AutoKillConfig cfg = AutoKillConfig.get();
        if (cfg.pathfinderMode == AutoKillConfig.PathfinderMode.BUILTIN) return false;
        if (cfg.pathfinderMode == AutoKillConfig.PathfinderMode.BARITONE) return BaritoneBridge.isAvailable();
        return BaritoneBridge.isAvailable();
    }

    public String getActiveEngineName() {
        return isUsingBaritone() ? I18n.tr("path.engine.baritone") : I18n.tr("path.engine.builtin");
    }

    public Entity getCurrentFollowTarget() {
        return currentFollowTarget;
    }

    public void tick(Minecraft mc, boolean combatActive) {
        AutoKillConfig cfg = AutoKillConfig.get();

        if (!cfg.enabled || !cfg.autoFollow || mc.player == null || mc.level == null) {
            stop(mc);
            return;
        }

        // Find nearest valid target within followRange for HUD display and built-in pathfinder
        currentFollowTarget = TargetSelector.findNearestFollowTarget(mc);

        boolean shouldPause = cfg.pauseOnCombat && combatActive;

        if (isUsingBaritone()) {
            simplePathfinder.stop(mc);

            if (cfg.selectedEntities.isEmpty()) {
                if (baritoneActive) {
                    BaritoneBridge.stopFollowing();
                    baritoneActive = false;
                }
                return;
            }

            if (!baritoneActive || !BaritoneBridge.isFollowing()) {
                // Live predicate: automatically reflects entity selection changes in the menu!
                Predicate<Entity> filter = entity -> TargetSelector.isValidFollowEntity(mc, entity);
                BaritoneBridge.startFollowing(filter);
                baritoneActive = true;
            }

            // Pause Baritone if within stopDistance or actively in combat
            boolean closeEnough = currentFollowTarget != null
                    && mc.player.distanceTo(currentFollowTarget) <= cfg.stopDistance;
            BaritoneBridge.setPaused(shouldPause || closeEnough);
        } else {
            if (baritoneActive) {
                BaritoneBridge.stopFollowing();
                baritoneActive = false;
            }
            simplePathfinder.tick(mc, currentFollowTarget, shouldPause);
        }
    }

    public void stop(Minecraft mc) {
        if (baritoneActive) {
            BaritoneBridge.stopFollowing();
            baritoneActive = false;
        }
        simplePathfinder.stop(mc);
        currentFollowTarget = null;
    }
}
