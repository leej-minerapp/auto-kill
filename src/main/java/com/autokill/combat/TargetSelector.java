package com.autokill.combat;

import com.autokill.config.AutoKillConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.AgeableMob;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.monster.zombie.Zombie;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Target filtering and sorting modeled after Meteor Client's KillAura and TargetUtils.
 */
public class TargetSelector {

    public static boolean isValidBaseEntity(Minecraft mc, @Nullable Entity entity) {
        LocalPlayer player = mc.player;
        if (entity == null || player == null || mc.level == null) return false;
        if (entity == player) return false;
        if (!entity.isAlive() || entity.isRemoved()) return false;
        if (!(entity instanceof LivingEntity living)) return false;
        if (living.getHealth() <= 0 || living.isDeadOrDying()) return false;

        if (entity instanceof Player p) {
            if (p.isCreative() || p.isSpectator()) return false;
        }

        AutoKillConfig cfg = AutoKillConfig.get();
        if (!cfg.isEntitySelected(entity.getType())) return false;

        if (cfg.ignoreNamed && entity.hasCustomName()) return false;

        if (cfg.ignoreTamed && entity instanceof TamableAnimal tamable && tamable.isTame()) {
            return false;
        }

        if (cfg.ignoreBabies) {
            if (entity instanceof AgeableMob ageable && ageable.isBaby()) return false;
            if (entity instanceof Zombie zombie && zombie.isBaby()) return false;
            if (living.isBaby()) return false;
        }

        return true;
    }

    public static boolean isValidFollowEntity(Minecraft mc, @Nullable Entity entity) {
        LocalPlayer player = mc.player;
        if (player == null || entity == null || !isValidBaseEntity(mc, entity)) return false;
        AutoKillConfig cfg = AutoKillConfig.get();
        return player.distanceTo(entity) <= cfg.followRange;
    }

    public static @Nullable Entity findNearestFollowTarget(Minecraft mc) {
        LocalPlayer player = mc.player;
        ClientLevel level = mc.level;
        if (player == null || level == null) return null;
        AutoKillConfig cfg = AutoKillConfig.get();
        Entity best = null;
        double bestDistSq = cfg.followRange * cfg.followRange;

        for (Entity entity : level.entitiesForRendering()) {
            if (!isValidBaseEntity(mc, entity)) continue;
            double distSq = player.distanceToSqr(entity);
            if (distSq <= bestDistSq) {
                bestDistSq = distSq;
                best = entity;
            }
        }
        return best;
    }

    public static List<LivingEntity> collectKillAuraTargets(Minecraft mc) {
        List<LivingEntity> results = new ArrayList<>();
        LocalPlayer player = mc.player;
        ClientLevel level = mc.level;
        if (player == null || level == null) return results;

        AutoKillConfig cfg = AutoKillConfig.get();
        double rangeSq = cfg.range * cfg.range;
        double wallsRangeSq = cfg.wallsRange * cfg.wallsRange;

        for (Entity entity : level.entitiesForRendering()) {
            if (!isValidBaseEntity(mc, entity)) continue;
            if (!(entity instanceof LivingEntity living)) continue;

            double distSq = distanceSqToHitbox(player, living);
            if (distSq > rangeSq) continue;

            if (!canSee(level, player, living) && distSq > wallsRangeSq) {
                continue;
            }

            results.add(living);
        }

        results.sort(getComparator(player, cfg.sortPriority));

        if (results.size() > cfg.maxTargets) {
            return new ArrayList<>(results.subList(0, cfg.maxTargets));
        }
        return results;
    }

    private static double distanceSqToHitbox(LocalPlayer player, Entity target) {
        Vec3 eye = player.getEyePosition();
        Vec3 closest = new Vec3(
                Mth.clamp(eye.x, target.getBoundingBox().minX, target.getBoundingBox().maxX),
                Mth.clamp(eye.y, target.getBoundingBox().minY, target.getBoundingBox().maxY),
                Mth.clamp(eye.z, target.getBoundingBox().minZ, target.getBoundingBox().maxZ)
        );
        return eye.distanceToSqr(closest);
    }

    public static boolean canSee(ClientLevel level, LocalPlayer player, Entity target) {
        Vec3 start = player.getEyePosition();
        Vec3 end = target.getBoundingBox().getCenter();
        ClipContext ctx = new ClipContext(start, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player);
        HitResult result = level.clip(ctx);
        return result.getType() == HitResult.Type.MISS;
    }

    private static Comparator<LivingEntity> getComparator(LocalPlayer player, AutoKillConfig.SortPriority priority) {
        return switch (priority) {
            case LOWEST_DISTANCE -> Comparator.comparingDouble(player::distanceToSqr);
            case HIGHEST_DISTANCE -> Comparator.comparingDouble((LivingEntity e) -> player.distanceToSqr(e)).reversed();
            case LOWEST_HEALTH -> Comparator.comparingDouble(e -> e.getHealth() + e.getAbsorptionAmount());
            case HIGHEST_HEALTH -> Comparator.comparingDouble((LivingEntity e) -> e.getHealth() + e.getAbsorptionAmount()).reversed();
            case CLOSEST_ANGLE -> Comparator.comparingDouble(e -> angleDelta(player, e));
        };
    }

    public static float[] getRotationsTo(LocalPlayer player, Entity target) {
        Vec3 eye = player.getEyePosition();
        Vec3 aim = target.getBoundingBox().getCenter();
        double dx = aim.x - eye.x;
        double dy = aim.y - eye.y;
        double dz = aim.z - eye.z;
        double horiz = Math.sqrt(dx * dx + dz * dz);
        float yaw = (float) (Mth.atan2(dz, dx) * (180.0 / Math.PI)) - 90.0f;
        float pitch = (float) -(Mth.atan2(dy, horiz) * (180.0 / Math.PI));
        return new float[]{yaw, Mth.clamp(pitch, -90.0f, 90.0f)};
    }

    private static double angleDelta(LocalPlayer player, Entity target) {
        float[] rot = getRotationsTo(player, target);
        float yawDiff = Math.abs(Mth.wrapDegrees(rot[0] - player.getYRot()));
        float pitchDiff = Math.abs(rot[1] - player.getXRot());
        return yawDiff + pitchDiff;
    }
}
