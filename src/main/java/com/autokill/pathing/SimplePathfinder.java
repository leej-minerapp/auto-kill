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
 * Upgraded standalone 3D A* pathfinder & smooth movement controller.
 * Features:
 * - Line-of-sight string-pulling / lookahead (eliminates grid zigzagging)
 * - High-FPS exponential SmoothRotator integration (silky smooth head movement)
 * - Predictive ledge jumping (jumps cleanly before bumping into 1-block steps)
 * - Stuck detection & recovery
 * Works 100% standalone without Baritone or Meteor Client.
 */
public class SimplePathfinder {
    private static final int MAX_NODES = 2400;
    private static final int REPATH_INTERVAL_TICKS = 15;

    private final SmoothRotator rotator;

    private List<BlockPos> currentPath = Collections.emptyList();
    private int pathIndex = 0;
    private int repathTimer = 0;
    private BlockPos lastGoalPos = null;
    private boolean controllingKeys = false;

    // Stuck detection
    private Vec3 lastPlayerPos = null;
    private int stuckTicks = 0;
    private int unstuckStrafeTicks = 0;
    private boolean unstuckStrafeLeft = true;

    private static final int[][] CARDINAL_AND_DIAG = {
            {1, 0}, {-1, 0}, {0, 1}, {0, -1},
            {1, 1}, {1, -1}, {-1, 1}, {-1, -1}
    };

    public SimplePathfinder(SmoothRotator rotator) {
        this.rotator = rotator;
    }

    public void tick(Minecraft mc, Entity target, boolean paused) {
        LocalPlayer player = mc.player;
        Level level = mc.level;
        if (player == null || level == null || target == null) {
            releaseControls(mc, true);
            return;
        }

        AutoKillConfig cfg = AutoKillConfig.get();
        double dist = player.distanceTo(target);

        if (paused || dist <= cfg.stopDistance) {
            releaseControls(mc, false);
            // When within stop distance and not paused by combat, gently keep facing the target smoothly
            if (dist <= cfg.stopDistance && !paused) {
                float[] aim = computeAimToEntity(player, target);
                rotator.setTarget(aim[0], aim[1], true, 12.0f);
            } else if (!paused) {
                rotator.clear();
            }
            return;
        }

        // Stuck detection
        Vec3 curPos = player.position();
        if (lastPlayerPos != null && curPos.distanceToSqr(lastPlayerPos) < 0.015) {
            stuckTicks++;
            if (stuckTicks >= 15) {
                stuckTicks = 0;
                unstuckStrafeTicks = 8;
                unstuckStrafeLeft = !unstuckStrafeLeft;
                repathTimer = 0; // Force immediate repath
            }
        } else {
            stuckTicks = 0;
        }
        lastPlayerPos = curPos;

        // Fast direct-line shortcut if target is close and straight path is safely walkable
        Vec3 aimPoint;
        if (dist <= 14.0 && hasWalkableLine(level, curPos, target.position())) {
            currentPath = Collections.emptyList();
            pathIndex = 0;
            aimPoint = target.position();
        } else {
            BlockPos goal = target.blockPosition();
            boolean goalMoved = lastGoalPos == null || lastGoalPos.distSqr(goal) >= 4.0;
            repathTimer--;
            if (repathTimer <= 0 || currentPath.isEmpty() || pathIndex >= currentPath.size() || goalMoved) {
                repathTimer = REPATH_INTERVAL_TICKS;
                lastGoalPos = goal;
                List<BlockPos> computed = computePath(level, player.blockPosition(), goal);
                if (!computed.isEmpty()) {
                    currentPath = computed;
                    pathIndex = 0;
                }
            }

            if (!currentPath.isEmpty() && pathIndex < currentPath.size()) {
                // Advance past reached waypoints
                while (pathIndex < currentPath.size() - 1) {
                    BlockPos wp = currentPath.get(pathIndex);
                    double dx = (wp.getX() + 0.5) - player.getX();
                    double dz = (wp.getZ() + 0.5) - player.getZ();
                    double dy = Math.abs(wp.getY() - player.getY());
                    if (dx * dx + dz * dz < 0.65 && dy < 1.5) {
                        pathIndex++;
                    } else {
                        break;
                    }
                }

                // String-pulling lookahead: aim at the farthest directly-walkable waypoint (up to 6 ahead)
                int lookAheadIdx = pathIndex;
                int maxLook = Math.min(currentPath.size() - 1, pathIndex + 6);
                for (int i = maxLook; i > pathIndex; i--) {
                    BlockPos candidate = currentPath.get(i);
                    Vec3 candVec = new Vec3(candidate.getX() + 0.5, candidate.getY(), candidate.getZ() + 0.5);
                    if (hasWalkableLine(level, curPos, candVec)) {
                        lookAheadIdx = i;
                        break;
                    }
                }

                BlockPos wp = currentPath.get(lookAheadIdx);
                aimPoint = new Vec3(wp.getX() + 0.5, wp.getY(), wp.getZ() + 0.5);
            } else {
                aimPoint = target.position();
            }
        }

        steerSmoothly(mc, level, player, aimPoint, target, cfg.sprint);
    }

    private void steerSmoothly(Minecraft mc, Level level, LocalPlayer player, Vec3 waypoint, Entity target, boolean sprint) {
        double dx = waypoint.x - player.getX();
        double dz = waypoint.z - player.getZ();
        float targetYaw = (float) (Mth.atan2(dz, dx) * (180.0 / Math.PI)) - 90.0f;

        // Smooth natural pitch: look gently toward target if nearby, otherwise look slightly forward
        float targetPitch;
        if (player.distanceTo(target) <= 12.0) {
            targetPitch = computeAimToEntity(player, target)[1];
        } else {
            double dy = waypoint.y - player.getY();
            targetPitch = (float) Mth.clamp(6.0 - dy * 8.0, -25.0, 25.0);
        }

        // Feed target into high-FPS SmoothRotator (no abrupt 20Hz snapping!)
        rotator.setTarget(targetYaw, targetPitch, true, 10.5f);

        float yawError = Math.abs(Mth.wrapDegrees(targetYaw - player.getYRot()));

        controllingKeys = true;
        // Move forward once roughly facing the right direction so turns look natural
        mc.options.keyUp.setDown(yawError < 75.0f);
        mc.options.keySprint.setDown(sprint && yawError < 35.0f && !player.isShiftKeyDown());

        // Unstuck side-strafe if needed
        if (unstuckStrafeTicks > 0) {
            unstuckStrafeTicks--;
            mc.options.keyLeft.setDown(unstuckStrafeLeft);
            mc.options.keyRight.setDown(!unstuckStrafeLeft);
        } else {
            mc.options.keyLeft.setDown(false);
            mc.options.keyRight.setDown(false);
        }

        // Predictive ledge jumping + water swimming
        boolean shouldJump = false;
        if (player.isInWater()) {
            shouldJump = true;
        } else if (player.onGround()) {
            if (waypoint.y > player.getY() + 0.45 && yawError < 55.0f) {
                shouldJump = true;
            } else if (player.horizontalCollision) {
                shouldJump = true;
            } else if (hasStepAhead(level, player, targetYaw)) {
                shouldJump = true;
            }
        }
        mc.options.keyJump.setDown(shouldJump);
    }

    /**
     * Checks 0.75 blocks ahead of player's feet to predict a 1-block step-up
     * so the player jumps smoothly before colliding with the block.
     */
    private boolean hasStepAhead(Level level, LocalPlayer player, float yaw) {
        double rad = Math.toRadians(yaw);
        double fx = -Math.sin(rad) * 0.75;
        double fz = Math.cos(rad) * 0.75;
        BlockPos frontFeet = BlockPos.containing(player.getX() + fx, player.getY() + 0.1, player.getZ() + fz);
        if (!isPassable(level, frontFeet)
                && isPassable(level, frontFeet.above())
                && isPassable(level, frontFeet.above(2))) {
            return true;
        }
        return false;
    }

    /**
     * Samples points along a straight horizontal segment to verify it is flat/step-safe and free of hazards.
     */
    private boolean hasWalkableLine(Level level, Vec3 from, Vec3 to) {
        double dx = to.x - from.x;
        double dz = to.z - from.z;
        double horizDist = Math.sqrt(dx * dx + dz * dz);
        if (horizDist < 0.5) return true;
        if (Math.abs(to.y - from.y) > 2.5) return false;

        int steps = Math.max(2, (int) Math.ceil(horizDist * 2.0));
        int prevY = Mth.floor(from.y);

        for (int i = 1; i <= steps; i++) {
            double t = (double) i / steps;
            int bx = Mth.floor(from.x + dx * t);
            int bz = Mth.floor(from.z + dz * t);
            BlockPos stand = findStandableY(level, bx, prevY, bz);
            if (stand == null) return false;
            if (Math.abs(stand.getY() - prevY) > 1) return false;
            prevY = stand.getY();
        }
        return true;
    }

    private float[] computeAimToEntity(LocalPlayer player, Entity target) {
        Vec3 eye = player.getEyePosition();
        Vec3 aim = target.getBoundingBox().getCenter();
        double dx = aim.x - eye.x;
        double dy = aim.y - eye.y;
        double dz = aim.z - eye.z;
        double horiz = Math.sqrt(dx * dx + dz * dz);
        float yaw = (float) (Mth.atan2(dz, dx) * (180.0 / Math.PI)) - 90.0f;
        float pitch = (float) -(Mth.atan2(dy, horiz) * (180.0 / Math.PI));
        return new float[]{yaw, Mth.clamp(pitch, -89.0f, 89.0f)};
    }

    public void stop(Minecraft mc) {
        currentPath = Collections.emptyList();
        pathIndex = 0;
        repathTimer = 0;
        lastGoalPos = null;
        lastPlayerPos = null;
        stuckTicks = 0;
        unstuckStrafeTicks = 0;
        releaseControls(mc, true);
    }

    private void releaseControls(Minecraft mc, boolean clearRotator) {
        if (clearRotator) {
            rotator.clear();
        }
        if (controllingKeys && mc != null && mc.options != null) {
            mc.options.keyUp.setDown(false);
            mc.options.keyJump.setDown(false);
            mc.options.keySprint.setDown(false);
            mc.options.keyLeft.setDown(false);
            mc.options.keyRight.setDown(false);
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
        BlockPos same = new BlockPos(x, baseY, z);
        if (canStandAt(level, same)) return same;

        BlockPos up = new BlockPos(x, baseY + 1, z);
        if (canStandAt(level, up) && isPassable(level, new BlockPos(x, baseY + 2, z))) {
            return up;
        }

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
