package com.autokill.combat;

import com.autokill.config.AutoKillConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ServerboundInteractPacket;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerCommandPacket;
import net.minecraft.network.protocol.game.ServerboundSwingPacket;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

/**
 * Criticals implementation referencing Meteor Client's Criticals module:
 * - Packet: +0.0625, +0.0
 * - UpdatedNCP: +8.0E-7, +0.0
 * - OldNCP: +0.11, +0.1100013579, +1.3579E-6
 * - Jump: jumps and delays attack until player falls past peak
 * - MiniJump: sets vy=0.25 and delays attack 4 ticks
 */
public class CriticalsHandler {
    private boolean pendingDelayedAttack = false;
    private boolean waitingForPeak = false;
    private double lastY = 0.0;
    private int sendTimer = 0;

    private Entity pendingTarget = null;
    private Packet<?> pendingAttackPacket = null;
    private Packet<?> pendingSwingPacket = null;
    private boolean bypassIntercept = false;

    public boolean isBypassIntercept() {
        return bypassIntercept;
    }

    /**
     * Called directly by KillAura before attacking an entity.
     * Returns true if the attack was deferred (Jump/MiniJump) and will be dispatched on a later tick.
     * Returns false if KillAura should proceed with the attack immediately (Packet modes already sent).
     */
    public boolean prepareKillAuraCrit(Minecraft mc, LivingEntity target) {
        AutoKillConfig cfg = AutoKillConfig.get();
        if (!cfg.enabled || !cfg.criticalsEnabled) return false;
        if (skipCrit(mc, cfg.criticalsMode)) return false;

        LocalPlayer player = mc.player;
        if (player == null || mc.getConnection() == null) return false;

        switch (cfg.criticalsMode) {
            case PACKET -> {
                stopSprintForCrit(mc, player);
                sendPosPacket(mc, 0.0625);
                sendPosPacket(mc, 0.0);
                return false;
            }
            case UPDATED_NCP -> {
                stopSprintForCrit(mc, player);
                sendPosPacket(mc, 8.0E-7);
                sendPosPacket(mc, 0.0);
                return false;
            }
            case OLD_NCP -> {
                stopSprintForCrit(mc, player);
                sendPosPacket(mc, 0.11);
                sendPosPacket(mc, 0.1100013579);
                sendPosPacket(mc, 1.3579E-6);
                return false;
            }
            case JUMP -> {
                if (!pendingDelayedAttack) {
                    pendingDelayedAttack = true;
                    pendingTarget = target;
                    pendingAttackPacket = null;
                    pendingSwingPacket = null;
                    player.jumpFromGround();
                    waitingForPeak = true;
                    lastY = player.getY();
                }
                return true;
            }
            case MINI_JUMP -> {
                if (!pendingDelayedAttack) {
                    pendingDelayedAttack = true;
                    pendingTarget = target;
                    pendingAttackPacket = null;
                    pendingSwingPacket = null;
                    Vec3 vel = player.getDeltaMovement();
                    player.setDeltaMovement(vel.x, 0.25, vel.z);
                    waitingForPeak = false;
                    sendTimer = 4;
                }
                return true;
            }
        }
        return false;
    }

    /**
     * Called from ClientConnectionMixin when outgoing packets are sent (for manual attacks when onlyWithKillAura=false).
     * Returns true if the packet should be cancelled (deferred).
     */
    public boolean onSendPacket(Packet<?> packet) {
        if (bypassIntercept) return false;
        AutoKillConfig cfg = AutoKillConfig.get();
        if (!cfg.enabled || !cfg.criticalsEnabled || cfg.criticalsOnlyWithKillAura) return false;

        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null || mc.level == null) return false;

        if (packet instanceof ServerboundInteractPacket) {
            if (skipCrit(mc, cfg.criticalsMode)) return false;

            switch (cfg.criticalsMode) {
                case PACKET -> {
                    stopSprintForCrit(mc, player);
                    sendPosPacket(mc, 0.0625);
                    sendPosPacket(mc, 0.0);
                    return false;
                }
                case UPDATED_NCP -> {
                    stopSprintForCrit(mc, player);
                    sendPosPacket(mc, 8.0E-7);
                    sendPosPacket(mc, 0.0);
                    return false;
                }
                case OLD_NCP -> {
                    stopSprintForCrit(mc, player);
                    sendPosPacket(mc, 0.11);
                    sendPosPacket(mc, 0.1100013579);
                    sendPosPacket(mc, 1.3579E-6);
                    return false;
                }
                case JUMP -> {
                    if (!pendingDelayedAttack) {
                        pendingDelayedAttack = true;
                        pendingTarget = null;
                        pendingAttackPacket = packet;
                        player.jumpFromGround();
                        waitingForPeak = true;
                        lastY = player.getY();
                        return true;
                    }
                }
                case MINI_JUMP -> {
                    if (!pendingDelayedAttack) {
                        pendingDelayedAttack = true;
                        pendingTarget = null;
                        pendingAttackPacket = packet;
                        Vec3 vel = player.getDeltaMovement();
                        player.setDeltaMovement(vel.x, 0.25, vel.z);
                        waitingForPeak = false;
                        sendTimer = 4;
                        return true;
                    }
                }
            }
        } else if (packet instanceof ServerboundSwingPacket) {
            if (pendingDelayedAttack && pendingAttackPacket != null && pendingSwingPacket == null) {
                pendingSwingPacket = packet;
                return true;
            }
        }

        return false;
    }

    public void tick(Minecraft mc) {
        if (!pendingDelayedAttack) return;
        LocalPlayer player = mc.player;
        if (player == null || mc.getConnection() == null || mc.gameMode == null) {
            reset();
            return;
        }

        AutoKillConfig cfg = AutoKillConfig.get();
        if (cfg.criticalsMode == AutoKillConfig.CriticalsMode.JUMP && waitingForPeak) {
            double y = player.getY();
            if (y <= lastY) {
                waitingForPeak = false;
                sendTimer = 0;
            }
            lastY = y;
            return;
        }

        if (sendTimer > 0) {
            sendTimer--;
            return;
        }

        // Dispatch the delayed critical hit
        bypassIntercept = true;
        try {
            if (pendingTarget != null && pendingTarget.isAlive() && !pendingTarget.isRemoved()) {
                mc.gameMode.attack(player, pendingTarget);
                player.swing(InteractionHand.MAIN_HAND);
            } else if (pendingAttackPacket != null) {
                mc.getConnection().send(pendingAttackPacket);
                if (pendingSwingPacket != null) {
                    mc.getConnection().send(pendingSwingPacket);
                }
            }
        } finally {
            bypassIntercept = false;
            reset();
        }
    }

    public void reset() {
        pendingDelayedAttack = false;
        waitingForPeak = false;
        sendTimer = 0;
        pendingTarget = null;
        pendingAttackPacket = null;
        pendingSwingPacket = null;
    }

    private boolean stoppedSprintForHit = false;

    /**
     * Minecraft cancels critical hits if player.isSprinting() is true on the server.
     * Sending STOP_SPRINTING right before the position packets guarantees packet crits without jumping,
     * and restoreSprintAfterCrit() resumes sprinting immediately after the hit so movement never slows down.
     */
    private void stopSprintForCrit(Minecraft mc, LocalPlayer player) {
        if (player.isSprinting() && mc.getConnection() != null) {
            bypassIntercept = true;
            try {
                mc.getConnection().send(new ServerboundPlayerCommandPacket(
                        player, ServerboundPlayerCommandPacket.Action.STOP_SPRINTING
                ));
                stoppedSprintForHit = true;
            } finally {
                bypassIntercept = false;
            }
        }
    }

    public void restoreSprintAfterCrit(Minecraft mc) {
        if (!stoppedSprintForHit) return;
        stoppedSprintForHit = false;
        LocalPlayer player = mc.player;
        if (player != null && player.isSprinting() && mc.getConnection() != null) {
            bypassIntercept = true;
            try {
                mc.getConnection().send(new ServerboundPlayerCommandPacket(
                        player, ServerboundPlayerCommandPacket.Action.START_SPRINTING
                ));
            } finally {
                bypassIntercept = false;
            }
        }
    }

    private void sendPosPacket(Minecraft mc, double yOffset) {
        LocalPlayer player = mc.player;
        if (player == null || mc.getConnection() == null) return;
        bypassIntercept = true;
        try {
            ServerboundMovePlayerPacket packet = new ServerboundMovePlayerPacket.Pos(
                    player.getX(),
                    player.getY() + yOffset,
                    player.getZ(),
                    false,
                    false
            );
            mc.getConnection().send(packet);
        } finally {
            bypassIntercept = false;
        }
    }

    private boolean skipCrit(Minecraft mc, AutoKillConfig.CriticalsMode mode) {
        LocalPlayer player = mc.player;
        if (player == null || mc.level == null) return true;

        boolean inCobweb = mc.level.getBlockState(player.blockPosition()).is(Blocks.COBWEB);
        if (inCobweb && (mode == AutoKillConfig.CriticalsMode.JUMP || mode == AutoKillConfig.CriticalsMode.MINI_JUMP)) {
            return true;
        }

        return !player.onGround()
                || player.isUnderWater()
                || player.isInLava()
                || player.onClimbable();
    }
}
