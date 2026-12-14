package com.autokill;

import com.autokill.combat.CriticalsHandler;
import com.autokill.combat.KillAuraHandler;
import com.autokill.config.AutoKillConfig;
import com.autokill.gui.AutoKillScreen;
import com.autokill.gui.HudOverlay;
import com.autokill.i18n.I18n;
import com.autokill.pathing.PathingController;
import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import org.jspecify.annotations.Nullable;
import org.lwjgl.glfw.GLFW;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class AutoKillMod implements ClientModInitializer {
    public static final String MOD_ID = "autokill";
    public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

    private static @Nullable KeyMapping openMenuKey;
    private static @Nullable KeyMapping toggleKey;
    private static boolean customToggleKeyDown = false;

    private static final CriticalsHandler criticalsHandler = new CriticalsHandler();
    private static final KillAuraHandler killAuraHandler = new KillAuraHandler(criticalsHandler);
    private static final PathingController pathingController = new PathingController();

    public static CriticalsHandler getCriticalsHandler() {
        return criticalsHandler;
    }

    public static KillAuraHandler getKillAuraHandler() {
        return killAuraHandler;
    }

    public static PathingController getPathingController() {
        return pathingController;
    }

    public static String getModVersion() {
        return FabricLoader.getInstance()
                .getModContainer(MOD_ID)
                .map(c -> c.getMetadata().getVersion().getFriendlyString())
                .orElse("1.0.9");
    }

    @Override
    public void onInitializeClient() {
        AutoKillConfig.load();
        I18n.init();

        KeyMapping.Category category = KeyMapping.Category.register(Identifier.fromNamespaceAndPath(MOD_ID, "main"));

        openMenuKey = KeyBindingHelper.registerKeyBinding(new KeyMapping(
                "key.autokill.open_menu",
                InputConstants.Type.KEYSYM,
                GLFW.GLFW_KEY_INSERT,
                category
        ));

        toggleKey = KeyBindingHelper.registerKeyBinding(new KeyMapping(
                "key.autokill.toggle",
                InputConstants.Type.KEYSYM,
                InputConstants.UNKNOWN.getValue(),
                category
        ));

        ClientTickEvents.END_CLIENT_TICK.register(this::onClientTick);

        HudElementRegistry.attachElementAfter(
                VanillaHudElements.CHAT,
                Identifier.fromNamespaceAndPath(MOD_ID, "hud"),
                HudOverlay::render
        );

        LOGGER.info("Auto Kill v{} initialized for Minecraft 1.21.11", getModVersion());
    }

    private void onClientTick(Minecraft mc) {
        KeyMapping menuKey = openMenuKey;
        if (menuKey != null) {
            while (menuKey.consumeClick()) {
                if (mc.screen instanceof AutoKillScreen) {
                    mc.setScreen(null);
                } else {
                    mc.setScreen(new AutoKillScreen());
                }
            }
        }

        KeyMapping bindKey = toggleKey;
        if (bindKey != null) {
            while (bindKey.consumeClick()) {
                toggleMod(mc);
            }
        }

        LocalPlayer player = mc.player;

        // Meteor-style custom toggle keybind (supports both keyboard keys & mouse buttons 3/4/5+)
        AutoKillConfig cfg = AutoKillConfig.get();
        boolean hasBind = cfg.toggleKeyIsMouse ? (cfg.toggleKeyCode >= 0) : (cfg.toggleKeyCode > 0);
        if (hasBind && mc.screen == null && player != null) {
            boolean down = cfg.toggleKeyIsMouse
                    ? (GLFW.glfwGetMouseButton(mc.getWindow().handle(), cfg.toggleKeyCode) == GLFW.GLFW_PRESS)
                    : (GLFW.glfwGetKey(mc.getWindow().handle(), cfg.toggleKeyCode) == GLFW.GLFW_PRESS);
            if (down && !customToggleKeyDown) {
                toggleMod(mc);
            }
            customToggleKeyDown = down;
        } else {
            customToggleKeyDown = false;
        }

        if (player == null || mc.level == null) {
            stopAll(mc);
            return;
        }

        criticalsHandler.tick(mc);
        killAuraHandler.tick(mc);
        pathingController.tick(mc, killAuraHandler.isAttacking());
    }

    private void toggleMod(Minecraft mc) {
        AutoKillConfig cfg = AutoKillConfig.get();
        cfg.enabled = !cfg.enabled;
        AutoKillConfig.save();
        if (!cfg.enabled) {
            stopAll(mc);
        }
        LocalPlayer player = mc.player;
        if (player != null) {
            player.displayClientMessage(
                    Component.literal(cfg.enabled ? I18n.tr("chat.toggle.on") : I18n.tr("chat.toggle.off")),
                    true
            );
        }
    }

    public static void stopAll(@Nullable Minecraft mc) {
        criticalsHandler.reset();
        killAuraHandler.stopAttacking(mc != null ? mc.player : null);
        pathingController.stop(mc);
    }
}
