package com.autokill.pathing;

import net.minecraft.world.entity.Entity;

import java.lang.reflect.Constructor;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.Collections;
import java.util.List;
import java.util.function.Predicate;

/**
 * Safe reflection bridge to Baritone (baritone-meteor) API.
 * Mirrors how Baritone's #follow entity <...> works via IFollowProcess.follow(Predicate<Entity>)
 * and how Meteor Client pauses Baritone during combat via a high-priority IBaritoneProcess.
 */
public class BaritoneBridge {
    private static boolean checked = false;
    private static boolean available = false;

    private static Method getProviderMethod;
    private static Method getPrimaryBaritoneMethod;
    private static Method getFollowProcessMethod;
    private static Method getPathingControlManagerMethod;
    private static Method registerProcessMethod;

    private static Method followMethod;
    private static Method cancelMethod;
    private static Method isActiveMethod;
    private static Method followingMethod;

    private static Object pauseCommand;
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
                followingMethod = followClass.getMethod("following");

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

    private static Object getPrimaryBaritone() throws Exception {
        Object provider = getProviderMethod.invoke(null);
        return provider == null ? null : getPrimaryBaritoneMethod.invoke(provider);
    }

    private static void ensurePauseProcessRegistered() {
        if (pauseProcessRegistered || !isAvailable()) return;
        try {
            Object baritone = getPrimaryBaritone();
            if (baritone == null) return;
            Object controlManager = getPathingControlManagerMethod.invoke(baritone);
            Class<?> processClass = Class.forName("baritone.api.process.IBaritoneProcess");

            InvocationHandler handler = (proxy, method, args) -> {
                switch (method.getName()) {
                    case "isActive":
                        return paused;
                    case "onTick":
                        return pauseCommand;
                    case "isTemporary":
                        return true;
                    case "onLostControl":
                        return null;
                    case "priority":
                        return 1000.0;
                    case "displayName0":
                    case "displayName":
                        return "AutoKill Combat Pause";
                    default:
                        return null;
                }
            };

            Object proxy = Proxy.newProxyInstance(
                    processClass.getClassLoader(),
                    new Class<?>[]{processClass},
                    handler
            );
            registerProcessMethod.invoke(controlManager, proxy);
            pauseProcessRegistered = true;
        } catch (Throwable ignored) {
        }
    }

    public static void startFollowing(Predicate<Entity> filter) {
        if (!isAvailable()) return;
        try {
            ensurePauseProcessRegistered();
            Object baritone = getPrimaryBaritone();
            if (baritone == null) return;
            Object followProcess = getFollowProcessMethod.invoke(baritone);
            if (followProcess != null) {
                followMethod.invoke(followProcess, filter);
            }
        } catch (Throwable ignored) {
        }
    }

    public static void stopFollowing() {
        paused = false;
        if (!isAvailable()) return;
        try {
            Object baritone = getPrimaryBaritone();
            if (baritone == null) return;
            Object followProcess = getFollowProcessMethod.invoke(baritone);
            if (followProcess != null) {
                cancelMethod.invoke(followProcess);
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
        try {
            Object baritone = getPrimaryBaritone();
            if (baritone == null) return false;
            Object followProcess = getFollowProcessMethod.invoke(baritone);
            if (followProcess != null) {
                return Boolean.TRUE.equals(isActiveMethod.invoke(followProcess));
            }
        } catch (Throwable ignored) {
        }
        return false;
    }

    @SuppressWarnings("unchecked")
    public static List<Entity> getFollowingEntities() {
        if (!isAvailable()) return Collections.emptyList();
        try {
            Object baritone = getPrimaryBaritone();
            if (baritone == null) return Collections.emptyList();
            Object followProcess = getFollowProcessMethod.invoke(baritone);
            if (followProcess != null) {
                List<Entity> list = (List<Entity>) followingMethod.invoke(followProcess);
                return list != null ? list : Collections.emptyList();
            }
        } catch (Throwable ignored) {
        }
        return Collections.emptyList();
    }
}
