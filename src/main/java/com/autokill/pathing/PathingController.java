package com.autokill.pathing;

import com.autokill.combat.TargetSelector;
import com.autokill.config.AutoKillConfig;
import com.autokill.i18n.I18n;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.Entity;
import org.jspecify.annotations.Nullable;

import java.util.function.Predicate;

/**
 * Coordinates entity pathfinding between Baritone (when available/selected) and the built-in 3D A* pathfinder.
 */
public class PathingController {
    private final SimplePathfinder simplePathfinder = new SimplePathfinder();
    private boolean baritoneActive = false;
    private @Nullable Entity currentFollowTarget = null;

    public boolean isUsingBaritone() {
        AutoKillConfig cfg = AutoKillConfig.get();
        if (cfg.pathfinderMode == AutoKillConfig.PathfinderMode.BUILTIN) return false;
        if (cfg.pathfinderMode == AutoKillConfig.PathfinderMode.BARITONE) return BaritoneBridge.isAvailable();
        return BaritoneBridge.isAvailable();
    }

    public String getActiveEngineName() {
        return isUsingBaritone() ? I18n.tr("path.engine.baritone") : I18n.tr("path.engine.builtin");
    }

    public @Nullable Entity getCurrentFollowTarget() {
        return currentFollowTarget;
    }

    public void tick(Minecraft mc, boolean combatActive) {
        AutoKillConfig cfg = AutoKillConfig.get();
        LocalPlayer player = mc.player;

        if (!cfg.enabled || !cfg.autoFollow || player == null || mc.level == null) {
            stop(mc);
            return;
        }

        // Find nearest valid target within followRange for HUD display and built-in pathfinder
        Entity target = TargetSelector.findNearestFollowTarget(mc);
        currentFollowTarget = target;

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
                Predicate<Entity> filter = entity -> TargetSelector.isValidFollowEntity(mc, entity);
                BaritoneBridge.startFollowing(filter);
                baritoneActive = true;
            }

            boolean closeEnough = target != null && player.distanceTo(target) <= cfg.stopDistance;
            BaritoneBridge.setPaused(shouldPause || closeEnough);
        } else {
            if (baritoneActive) {
                BaritoneBridge.stopFollowing();
                baritoneActive = false;
            }
            simplePathfinder.tick(mc, target, shouldPause);
        }
    }

    public void stop(@Nullable Minecraft mc) {
        if (baritoneActive) {
            BaritoneBridge.stopFollowing();
            baritoneActive = false;
        }
        simplePathfinder.stop(mc);
        currentFollowTarget = null;
    }
}
