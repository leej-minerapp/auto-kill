package com.autokill.pathing;

import net.minecraft.world.entity.Entity;
import org.jspecify.annotations.Nullable;

import java.lang.reflect.Constructor;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.function.Predicate;

/**
 * Safe reflection bridge to Baritone (baritone-meteor) API.
 * Mirrors how Baritone's #follow entity <...> works via IFollowProcess.follow(Predicate<Entity>)
 * and how Meteor Client pauses Baritone during combat via a high-priority IBaritoneProcess.
 */
public class BaritoneBridge {
    private static boolean checked = false;
    private static boolean available = false;

    private static @Nullable Method getProviderMethod;
    private static @Nullable Method getPrimaryBaritoneMethod;
    private static @Nullable Method getFollowProcessMethod;
    private static @Nullable Method getPathingControlManagerMethod;
    private static @Nullable Method registerProcessMethod;

    private static @Nullable Method followMethod;
    private static @Nullable Method cancelMethod;
    private static @Nullable Method isActiveMethod;

    private static @Nullable Object pauseCommand;
    private static boolean pauseProcessRegistered = false;
    private static volatile boolean paused = false;

    public static boolean isAvailable() {
        if (!checked) {
            checked = true;
            try {
                Class<?> apiClass = Class.forName("baritone.api.BaritoneAPI");
                getProviderMethod = apiClass.getMethod("getProvider");

                Class<?> providerClass = Class.forName("baritone.api.IBaritoneProvider");
                getPrimaryBaritoneMethod = providerClass.getMethod("getPrimaryBaritone");

                Class<?> baritoneClass = Class.forName("baritone.api.IBaritone");
                getFollowProcessMethod = baritoneClass.getMethod("getFollowProcess");
                getPathingControlManagerMethod = baritoneClass.getMethod("getPathingControlManager");

                Class<?> controlManagerClass = Class.forName("baritone.api.pathing.calc.IPathingControlManager");
                Class<?> processClass = Class.forName("baritone.api.process.IBaritoneProcess");
                registerProcessMethod = controlManagerClass.getMethod("registerProcess", processClass);

                Class<?> followClass = Class.forName("baritone.api.process.IFollowProcess");
                followMethod = followClass.getMethod("follow", Predicate.class);
                cancelMethod = followClass.getMethod("cancel");
                isActiveMethod = followClass.getMethod("isActive");

                Class<?> goalClass = Class.forName("baritone.api.pathing.goals.Goal");
                Class<?> cmdTypeClass = Class.forName("baritone.api.process.PathingCommandType");
                Class<?> cmdClass = Class.forName("baritone.api.process.PathingCommand");
                @SuppressWarnings({"unchecked", "rawtypes"})
                Object requestPauseEnum = Enum.valueOf((Class<Enum>) cmdTypeClass, "REQUEST_PAUSE");
                Constructor<?> cmdCtor = cmdClass.getConstructor(goalClass, cmdTypeClass);
                pauseCommand = cmdCtor.newInstance(null, requestPauseEnum);

                available = true;
            } catch (Throwable t) {
                available = false;
            }
        }
        return available;
    }

    private static @Nullable Object getPrimaryBaritone() throws Exception {
        Method providerM = getProviderMethod;
        Method primaryM = getPrimaryBaritoneMethod;
        if (providerM == null || primaryM == null) return null;
        Object provider = providerM.invoke(null);
        return provider == null ? null : primaryM.invoke(provider);
    }

    private static void ensurePauseProcessRegistered() {
        if (pauseProcessRegistered || !isAvailable()) return;
        Method ctrlMgrM = getPathingControlManagerMethod;
        Method regProcM = registerProcessMethod;
        if (ctrlMgrM == null || regProcM == null) return;
        try {
            Object baritone = getPrimaryBaritone();
            if (baritone == null) return;
            Object controlManager = ctrlMgrM.invoke(baritone);
            if (controlManager == null) return;
            Class<?> processClass = Class.forName("baritone.api.process.IBaritoneProcess");

            InvocationHandler handler = (proxy, method, args) -> switch (method.getName()) {
                case "isActive" -> paused;
                case "onTick" -> pauseCommand;
                case "isTemporary" -> true;
                case "onLostControl" -> null;
                case "priority" -> 1000.0;
                case "displayName0", "displayName" -> "AutoKill Combat Pause";
                default -> null;
            };

            Object proxy = Proxy.newProxyInstance(
                    processClass.getClassLoader(),
                    new Class<?>[]{processClass},
                    handler
            );
            regProcM.invoke(controlManager, proxy);
            pauseProcessRegistered = true;
        } catch (Throwable ignored) {
        }
    }

    public static void startFollowing(Predicate<Entity> filter) {
        if (!isAvailable()) return;
        Method getFollowM = getFollowProcessMethod;
        Method followM = followMethod;
        if (getFollowM == null || followM == null) return;
        try {
            ensurePauseProcessRegistered();
            Object baritone = getPrimaryBaritone();
            if (baritone == null) return;
            Object followProcess = getFollowM.invoke(baritone);
            if (followProcess != null) {
                followM.invoke(followProcess, filter);
            }
        } catch (Throwable ignored) {
        }
    }

    public static void stopFollowing() {
        paused = false;
        if (!isAvailable()) return;
        Method getFollowM = getFollowProcessMethod;
        Method cancelM = cancelMethod;
        if (getFollowM == null || cancelM == null) return;
        try {
            Object baritone = getPrimaryBaritone();
            if (baritone == null) return;
            Object followProcess = getFollowM.invoke(baritone);
            if (followProcess != null) {
                cancelM.invoke(followProcess);
            }
        } catch (Throwable ignored) {
        }
    }

    public static void setPaused(boolean shouldPause) {
        if (!isAvailable()) {
            paused = false;
            return;
        }
        ensurePauseProcessRegistered();
        paused = shouldPause;
    }

    public static boolean isFollowing() {
        if (!isAvailable()) return false;
        Method getFollowM = getFollowProcessMethod;
        Method activeM = isActiveMethod;
        if (getFollowM == null || activeM == null) return false;
        try {
            Object baritone = getPrimaryBaritone();
            if (baritone == null) return false;
            Object followProcess = getFollowM.invoke(baritone);
            if (followProcess != null) {
                return Boolean.TRUE.equals(activeM.invoke(followProcess));
            }
        } catch (Throwable ignored) {
        }
        return false;
    }
}
