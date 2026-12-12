package com.autokill.pathing;

import com.autokill.config.AutoKillConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

import java.util.*;

/**
 * Standalone lightweight 3D A* pathfinder and movement controller.
 * Used when Baritone is not installed or when the user chooses "Built-in A*".
 */
public class SimplePathfinder {
    private static final int MAX_NODES = 1200;
    private static final int REPATH_INTERVAL_TICKS = 10;

    private List<BlockPos> currentPath = Collections.emptyList();
    private int pathIndex = 0;
    private int repathTimer = 0;
    private boolean controllingKeys = false;

    private static final int[][] CARDINAL_AND_DIAG = {
            {1, 0}, {-1, 0}, {0, 1}, {0, -1},
            {1, 1}, {1, -1}, {-1, 1}, {-1, -1}
    };

    public void tick(Minecraft mc, Entity target, boolean paused) {
        LocalPlayer player = mc.player;
        Level level = mc.level;
        if (player == null || level == null || target == null || paused) {
            releaseControls(mc);
            return;
        }

        AutoKillConfig cfg = AutoKillConfig.get();
        double dist = player.distanceTo(target);
        if (dist <= cfg.stopDistance) {
            releaseControls(mc);
            return;
        }

        repathTimer--;
        if (repathTimer <= 0 || currentPath.isEmpty() || pathIndex >= currentPath.size()) {
            repathTimer = REPATH_INTERVAL_TICKS;
            BlockPos start = player.blockPosition();
            BlockPos goal = target.blockPosition();
            List<BlockPos> computed = computePath(level, start, goal);
            if (!computed.isEmpty()) {
                currentPath = computed;
                pathIndex = 0;
            }
        }

        Vec3 waypoint;
        if (!currentPath.isEmpty() && pathIndex < currentPath.size()) {
            // Advance waypoint if close
            while (pathIndex < currentPath.size() - 1) {
                BlockPos wp = currentPath.get(pathIndex);
                double dx = (wp.getX() + 0.5) - player.getX();
                double dz = (wp.getZ() + 0.5) - player.getZ();
                double dy = Math.abs(wp.getY() - player.getY());
                if (dx * dx + dz * dz < 0.45 && dy < 1.5) {
                    pathIndex++;
                } else {
                    break;
                }
            }
            BlockPos wp = currentPath.get(pathIndex);
            waypoint = new Vec3(wp.getX() + 0.5, wp.getY(), wp.getZ() + 0.5);
        } else {
            // Direct fallback steering toward entity
            waypoint = target.position();
        }

        steerToward(mc, player, waypoint, cfg.sprint);
    }

    private void steerToward(Minecraft mc, LocalPlayer player, Vec3 waypoint, boolean sprint) {
        double dx = waypoint.x - player.getX();
        double dz = waypoint.z - player.getZ();
        float targetYaw = (float) (Mth.atan2(dz, dx) * (180.0 / Math.PI)) - 90.0f;

        // Smooth yaw turn
        float currentYaw = player.getYRot();
        float delta = Mth.wrapDegrees(targetYaw - currentYaw);
        float maxTurn = 22.0f;
        float clamped = Mth.clamp(delta, -maxTurn, maxTurn);
        player.setYRot(currentYaw + clamped);

        controllingKeys = true;
        mc.options.keyUp.setDown(true);
        mc.options.keySprint.setDown(sprint && Math.abs(delta) < 45.0f && !player.isShiftKeyDown());

        boolean shouldJump = false;
        if (player.isInWater()) {
            shouldJump = true;
        } else if (waypoint.y > player.getY() + 0.45 && player.onGround()) {
            shouldJump = true;
        } else if (player.horizontalCollision && player.onGround()) {
            shouldJump = true;
        }
        mc.options.keyJump.setDown(shouldJump);
    }

    public void stop(Minecraft mc) {
        currentPath = Collections.emptyList();
        pathIndex = 0;
        repathTimer = 0;
        releaseControls(mc);
    }

    private void releaseControls(Minecraft mc) {
        if (controllingKeys && mc != null && mc.options != null) {
            mc.options.keyUp.setDown(false);
            mc.options.keyJump.setDown(false);
            mc.options.keySprint.setDown(false);
            controllingKeys = false;
        }
    }

    private List<BlockPos> computePath(Level level, BlockPos start, BlockPos goal) {
        PriorityQueue<Node> open = new PriorityQueue<>(Comparator.comparingDouble(n -> n.f));
        Map<BlockPos, Double> gScores = new HashMap<>();
        Set<BlockPos> closed = new HashSet<>();

        Node startNode = new Node(start, null, 0, heuristic(start, goal));
        open.add(startNode);
        gScores.put(start, 0.0);

        Node bestNode = startNode;
        double bestHeuristic = startNode.h;
        int explored = 0;

        while (!open.isEmpty() && explored < MAX_NODES) {
            Node current = open.poll();
            if (!closed.add(current.pos)) continue;
            explored++;

            if (current.h < bestHeuristic) {
                bestHeuristic = current.h;
                bestNode = current;
            }

            if (current.pos.distSqr(goal) <= 4.0) {
                return reconstruct(current);
            }

            for (int[] dir : CARDINAL_AND_DIAG) {
                int nx = current.pos.getX() + dir[0];
                int nz = current.pos.getZ() + dir[1];
                boolean diagonal = dir[0] != 0 && dir[1] != 0;

                // Avoid corner clipping on diagonals
                if (diagonal) {
                    if (!isPassable(level, new BlockPos(current.pos.getX() + dir[0], current.pos.getY(), current.pos.getZ()))
                            || !isPassable(level, new BlockPos(current.pos.getX(), current.pos.getY(), current.pos.getZ() + dir[1]))) {
                        continue;
                    }
                }

                BlockPos candidate = findStandableY(level, nx, current.pos.getY(), nz);
                if (candidate == null || closed.contains(candidate)) continue;

                double stepCost = diagonal ? 1.414 : 1.0;
                int dy = candidate.getY() - current.pos.getY();
                if (dy > 0) stepCost += 0.6;
                if (dy < 0) stepCost += 0.2 * (-dy);
                if (level.getFluidState(candidate).is(FluidTags.WATER)) stepCost += 0.8;

                double tentativeG = current.g + stepCost;
                if (tentativeG < gScores.getOrDefault(candidate, Double.MAX_VALUE)) {
                    gScores.put(candidate, tentativeG);
                    double h = heuristic(candidate, goal);
                    open.add(new Node(candidate, current, tentativeG, h));
                }
            }
        }

        return bestNode != startNode ? reconstruct(bestNode) : Collections.emptyList();
    }

    private BlockPos findStandableY(Level level, int x, int baseY, int z) {
        // Same level
        BlockPos same = new BlockPos(x, baseY, z);
        if (canStandAt(level, same)) return same;

        // Step up 1 block
        BlockPos up = new BlockPos(x, baseY + 1, z);
        if (canStandAt(level, up) && isPassable(level, new BlockPos(x, baseY + 2, z))) {
            return up;
        }

        // Drop down up to 3 blocks
        for (int drop = 1; drop <= 3; drop++) {
            BlockPos down = new BlockPos(x, baseY - drop, z);
            if (!isPassable(level, new BlockPos(x, baseY - drop + 1, z))) break;
            if (canStandAt(level, down)) return down;
        }
        return null;
    }

    private boolean canStandAt(Level level, BlockPos pos) {
        if (!isPassable(level, pos) || !isPassable(level, pos.above())) return false;
        if (isDangerous(level, pos) || isDangerous(level, pos.above())) return false;
        BlockPos below = pos.below();
        if (isDangerous(level, below)) return false;

        // Allow swimming in water
        if (level.getFluidState(pos).is(FluidTags.WATER)) return true;

        BlockState belowState = level.getBlockState(below);
        return !belowState.getCollisionShape(level, below).isEmpty();
    }

    private boolean isPassable(Level level, BlockPos pos) {
        BlockState state = level.getBlockState(pos);
        return state.getCollisionShape(level, pos).isEmpty();
    }

    private boolean isDangerous(Level level, BlockPos pos) {
        if (level.getFluidState(pos).is(FluidTags.LAVA)) return true;
        BlockState state = level.getBlockState(pos);
        return state.is(Blocks.FIRE)
                || state.is(Blocks.SOUL_FIRE)
                || state.is(Blocks.CACTUS)
                || state.is(Blocks.MAGMA_BLOCK)
                || state.is(Blocks.SWEET_BERRY_BUSH)
                || state.is(Blocks.WITHER_ROSE);
    }

    private double heuristic(BlockPos a, BlockPos b) {
        int dx = a.getX() - b.getX();
        int dy = a.getY() - b.getY();
        int dz = a.getZ() - b.getZ();
        return Math.sqrt(dx * dx + dy * dy + dz * dz);
    }

    private List<BlockPos> reconstruct(Node end) {
        LinkedList<BlockPos> path = new LinkedList<>();
        Node cur = end;
        while (cur != null && cur.parent != null) {
            path.addFirst(cur.pos);
            cur = cur.parent;
        }
        return path;
    }

    private static class Node {
        final BlockPos pos;
        final Node parent;
        final double g;
        final double h;
        final double f;

        Node(BlockPos pos, Node parent, double g, double h) {
            this.pos = pos;
            this.parent = parent;
            this.g = g;
            this.h = h;
            this.f = g + h;
        }
    }
}
