package com.autokill.pathing;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;

/**
 * High-FPS exponential smooth rotator.
 * Runs every rendered frame (60-240+ FPS) using real delta-time and player.turn(...)
 * so camera yaw/pitch interpolation is completely silky-smooth like real mouse movement,
 * with zero 20Hz tick stutter and zero -180/+180 wrap glitches.
 */
public class SmoothRotator {
    private boolean active = false;
    private float targetYaw = 0.0f;
    private float targetPitch = 0.0f;
    private boolean controlPitch = false;
    private float speed = 10.0f; // Higher = faster turn (8-14 feels very natural & responsive)

    private long lastFrameNanos = 0L;

    public void setTarget(float yaw, float pitch, boolean controlPitch, float speed) {
        this.targetYaw = yaw;
        this.targetPitch = Mth.clamp(pitch, -89.0f, 89.0f);
        this.controlPitch = controlPitch;
        this.speed = speed;
        this.active = true;
    }

    public void setYawOnly(float yaw, float speed) {
        this.targetYaw = yaw;
        this.controlPitch = false;
        this.speed = speed;
        this.active = true;
    }

    public void clear() {
        this.active = false;
        this.lastFrameNanos = 0L;
    }

    public boolean isActive() {
        return active;
    }

    /**
     * Called once per rendered frame to smoothly ease player view toward target yaw/pitch.
     */
    public void onRenderFrame(Minecraft mc) {
        long now = System.nanoTime();
        if (!active || mc == null || mc.player == null || mc.isPaused() || mc.screen != null) {
            lastFrameNanos = now;
            return;
        }

        if (lastFrameNanos == 0L) {
            lastFrameNanos = now;
            return;
        }

        double dt = (now - lastFrameNanos) / 1_000_000_000.0;
        lastFrameNanos = now;
        if (dt <= 0.0 || dt > 0.25) {
            dt = 0.016;
        }

        LocalPlayer player = mc.player;

        // Exponential ease-out factor: smooth regardless of FPS (60Hz, 144Hz, 240Hz, etc.)
        double alpha = 1.0 - Math.exp(-speed * dt);

        float yawDelta = Mth.wrapDegrees(targetYaw - player.getYRot());
        float pitchDelta = controlPitch ? (targetPitch - player.getXRot()) : 0.0f;

        // Deadzone to eliminate micro-jitter when already aligned
        if (Math.abs(yawDelta) < 0.15f) yawDelta = 0.0f;
        if (Math.abs(pitchDelta) < 0.15f) pitchDelta = 0.0f;

        if (yawDelta == 0.0f && pitchDelta == 0.0f) return;

        // Cap max angular velocity per frame (in degrees/sec) so turns stay fluid even on 180° reversals
        double maxDegThisFrame = 420.0 * dt;
        double stepYaw = Mth.clamp(yawDelta * alpha, -maxDegThisFrame, maxDegThisFrame);
        double stepPitch = Mth.clamp(pitchDelta * alpha, -maxDegThisFrame * 0.75, maxDegThisFrame * 0.75);

        // LocalPlayer.turn(dx, dy) applies dx * 0.15 deg to yaw and dy * 0.15 deg to pitch,
        // keeping yRot, yRotO, xRot, xRotO, and head bobbing 100% consistent!
        player.turn(stepYaw / 0.15, stepPitch / 0.15);
    }
}
