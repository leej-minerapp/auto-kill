package com.autokill.combat;

import com.autokill.config.AutoKillConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.multiplayer.MultiPlayerGameMode;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.AxeItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.MaceItem;
import net.minecraft.world.item.TridentItem;
import net.minecraft.world.item.component.ItemAttributeModifiers;
import org.jspecify.annotations.Nullable;

import java.util.Collections;
import java.util.List;

/**
 * KillAura implementation referencing Meteor Client's KillAura module.
 */
public class KillAuraHandler {
    private final CriticalsHandler criticals;

    private List<LivingEntity> targets = Collections.emptyList();
    private int hitTimer = 0;
    private int previousSlot = -1;
    private boolean swapped = false;
    private boolean attacking = false;

    public KillAuraHandler(CriticalsHandler criticals) {
        this.criticals = criticals;
    }

    public boolean isAttacking() {
        return attacking;
    }

    public @Nullable LivingEntity getPrimaryTarget() {
        return targets.isEmpty() ? null : targets.get(0);
    }

    public void tick(Minecraft mc) {
        AutoKillConfig cfg = AutoKillConfig.get();
        LocalPlayer player = mc.player;
        MultiPlayerGameMode gameMode = mc.gameMode;
        if (!cfg.enabled || !cfg.killAuraEnabled || player == null || mc.level == null || gameMode == null) {
            stopAttacking(player);
            return;
        }

        if (cfg.pauseOnUse && player.isUsingItem()) {
            attacking = false;
            return;
        }

        targets = TargetSelector.collectKillAuraTargets(mc);
        if (targets.isEmpty()) {
            stopAttacking(player);
            return;
        }

        LivingEntity primary = targets.get(0);
        attacking = true;

        // Auto-switch weapon (or Axe for shield breaking)
        if (cfg.autoSwitch) {
            boolean needShieldBreak = cfg.shieldMode == AutoKillConfig.ShieldMode.BREAK && primary.isBlocking();
            int bestSlot = findBestWeaponSlot(player.getInventory(), needShieldBreak);
            if (bestSlot != -1 && bestSlot != player.getInventory().getSelectedSlot()) {
                if (!swapped) {
                    previousSlot = player.getInventory().getSelectedSlot();
                    swapped = true;
                }
                player.getInventory().setSelectedSlot(bestSlot);
            }
        }

        // Rotation: Always mode (silent server packet only, never locks camera)
        if (cfg.rotationMode == AutoKillConfig.RotationMode.ALWAYS) {
            applyRotation(mc, player, primary);
        }

        // Delay check
        if (!delayCheck(player, cfg)) {
            return;
        }

        // Attack each target up to maxTargets
        for (LivingEntity target : targets) {
            if (cfg.shieldMode == AutoKillConfig.ShieldMode.NONE && target.isBlocking()) {
                continue;
            }

            if (cfg.rotationMode == AutoKillConfig.RotationMode.ON_HIT) {
                applyRotation(mc, player, target);
            }

            boolean deferred = criticals.prepareKillAuraCrit(mc, target);
            if (!deferred) {
                gameMode.attack(player, target);
                player.swing(InteractionHand.MAIN_HAND);
                criticals.restoreSprintAfterCrit(mc);
            }
        }

        hitTimer = 0;
    }

    /**
     * Never locks or moves the player's client camera.
     * When rotation is enabled, only sends a silent server-side rotation packet.
     */
    private void applyRotation(Minecraft mc, LocalPlayer player, LivingEntity target) {
        ClientPacketListener conn = mc.getConnection();
        if (conn == null) return;
        float[] rot = TargetSelector.getRotationsTo(player, target);
        conn.send(new ServerboundMovePlayerPacket.Rot(
                rot[0], rot[1], player.onGround(), player.horizontalCollision
        ));
    }

    private boolean delayCheck(LocalPlayer player, AutoKillConfig cfg) {
        if (cfg.smartCooldown) {
            return player.getAttackStrengthScale(0.5f) >= 0.99f;
        } else {
            hitTimer++;
            return hitTimer >= cfg.customDelayTicks;
        }
    }

    private int findBestWeaponSlot(Inventory inv, boolean preferAxe) {
        int bestSlot = -1;
        double bestScore = -1.0;

        for (int i = 0; i < 9; i++) {
            ItemStack stack = inv.getItem(i);
            if (stack.isEmpty()) continue;

            double score = scoreWeapon(stack, preferAxe);
            if (score > bestScore) {
                bestScore = score;
                bestSlot = i;
            }
        }
        return bestScore > 0 ? bestSlot : -1;
    }

    private double scoreWeapon(ItemStack stack, boolean preferAxe) {
        boolean isAxe = stack.getItem() instanceof AxeItem;
        boolean isSword = stack.is(ItemTags.SWORDS);
        boolean isMace = stack.getItem() instanceof MaceItem;
        boolean isTrident = stack.getItem() instanceof TridentItem;

        double dmg = getAttackDamage(stack);

        if (preferAxe) {
            return isAxe ? (100.0 + dmg) : -1.0;
        }

        if (isSword) return 80.0 + dmg;
        if (isMace) return 70.0 + dmg;
        if (isAxe) return 60.0 + dmg;
        if (isTrident) return 50.0 + dmg;
        return -1.0;
    }

    private double getAttackDamage(ItemStack stack) {
        ItemAttributeModifiers mods = stack.get(DataComponents.ATTRIBUTE_MODIFIERS);
        if (mods == null) return 0.0;
        double bonus = 0.0;
        for (ItemAttributeModifiers.Entry entry : mods.modifiers()) {
            if (entry.attribute().equals(Attributes.ATTACK_DAMAGE)
                    && entry.slot().test(EquipmentSlot.MAINHAND)) {
                bonus += entry.modifier().amount();
            }
        }
        return bonus;
    }

    public void stopAttacking(@Nullable LocalPlayer player) {
        attacking = false;
        targets = Collections.emptyList();
        if (swapped && AutoKillConfig.get().swapBack && player != null && previousSlot >= 0 && previousSlot < 9) {
            player.getInventory().setSelectedSlot(previousSlot);
        }
        swapped = false;
        previousSlot = -1;
    }
}
