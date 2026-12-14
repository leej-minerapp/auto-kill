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
import org.jspecify.annotations.Nullable;

import java.util.*;

/**
 * Standalone 3D A* pathfinder with 100% FREE-CAMERA 4-way movement (W/A/S/D).
 * Never locks or turns the player's camera view — you can look around freely
 * while your character automatically navigates toward the target entity.
 */
public class SimplePathfinder {
    private static final int MAX_NODES = 2400;
    private static final int REPATH_INTERVAL_TICKS = 15;

    private List<BlockPos> currentPath = Collections.emptyList();
    private int pathIndex = 0;
    private int repathTimer = 0;
    private @Nullable BlockPos lastGoalPos = null;
    private boolean controllingKeys = false;

    // Stuck detection
    private @Nullable Vec3 lastPlayerPos = null;
    private int stuckTicks = 0;
    private int unstuckTicks = 0;
    private boolean unstuckRight = true;

    private static final int[][] CARDINAL_AND_DIAG = {
            {1, 0}, {-1, 0}, {0, 1}, {0, -1},
            {1, 1}, {1, -1}, {-1, 1}, {-1, -1}
    };

    public void tick(Minecraft mc, @Nullable Entity target, boolean paused) {
        LocalPlayer player = mc.player;
        Level level = mc.level;
        if (player == null || level == null || target == null) {
            releaseControls(mc);
            return;
        }

        AutoKillConfig cfg = AutoKillConfig.get();
        double dist = player.distanceTo(target);

        if (paused || dist <= cfg.stopDistance) {
            releaseControls(mc);
            return;
        }

        // Stuck detection
        Vec3 curPos = player.position();
        if (lastPlayerPos != null && curPos.distanceToSqr(lastPlayerPos) < 0.015) {
            stuckTicks++;
            if (stuckTicks >= 15) {
                stuckTicks = 0;
                unstuckTicks = 8;
                unstuckRight = !unstuckRight;
                repathTimer = 0;
            }
        } else {
            stuckTicks = 0;
        }
        lastPlayerPos = curPos;

        // Direct-line shortcut when clear & safely walkable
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

                // String-pulling lookahead to skip grid zigzagging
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

        moveFreeCamera(mc, level, player, aimPoint, cfg.sprint);
    }

    /**
     * Moves toward waypoint using W/A/S/D relative to the player's current free camera yaw.
     * Never modifies player.yRot or player.xRot!
     */
    private void moveFreeCamera(Minecraft mc, Level level, LocalPlayer player, Vec3 waypoint, boolean sprint) {
        double dx = waypoint.x - player.getX();
        double dz = waypoint.z - player.getZ();
        float desiredYaw = (float) (Mth.atan2(dz, dx) * (180.0 / Math.PI)) - 90.0f;

        // Angle of desired movement relative to where the player is currently looking
        // In Minecraft: positive yaw turns right, negative yaw turns left
        float relAngle = Mth.wrapDegrees(desiredYaw - player.getYRot());
        float absRel = Math.abs(relAngle);

        boolean forward = absRel < 67.5f;
        boolean backward = absRel > 112.5f;
        boolean right = relAngle > 22.5f && relAngle < 157.5f;
        boolean left = relAngle < -22.5f && relAngle > -157.5f;

        if (unstuckTicks > 0) {
            unstuckTicks--;
            right = unstuckRight;
            left = !unstuckRight;
        }

        controllingKeys = true;
        mc.options.keyUp.setDown(forward);
        mc.options.keyDown.setDown(backward);
        mc.options.keyLeft.setDown(left);
        mc.options.keyRight.setDown(right);

        // Always sprint at full speed while Auto Kill is moving (works with free camera too!)
        boolean moving = forward || backward || left || right;
        boolean canSprint = sprint && moving && !player.isShiftKeyDown() && !player.isUsingItem()
                && !player.isInWater() && player.getFoodData().getFoodLevel() > 6;
        mc.options.keySprint.setDown(canSprint);
        if (canSprint && !player.horizontalCollision) {
            player.setSprinting(true);
        }

        // Only jump when actually needed for terrain (water, step-up ledge, or horizontal obstacle)
        boolean shouldJump = false;
        if (player.isInWater()) {
            shouldJump = true;
        } else if (player.onGround()) {
            if (waypoint.y > player.getY() + 0.55) {
                shouldJump = true;
            } else if (player.horizontalCollision) {
                shouldJump = true;
            } else if (hasStepAhead(level, player, desiredYaw)) {
                shouldJump = true;
            }
        }
        mc.options.keyJump.setDown(shouldJump);
    }

    private boolean hasStepAhead(Level level, LocalPlayer player, float moveYaw) {
        double rad = Math.toRadians(moveYaw);
        double fx = -Math.sin(rad) * 0.72;
        double fz = Math.cos(rad) * 0.72;
        BlockPos frontFeet = BlockPos.containing(player.getX() + fx, player.getY() + 0.1, player.getZ() + fz);
        return !isPassable(level, frontFeet)
                && isPassable(level, frontFeet.above())
                && isPassable(level, frontFeet.above(2));
    }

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

    public void stop(@Nullable Minecraft mc) {
        currentPath = Collections.emptyList();
        pathIndex = 0;
        repathTimer = 0;
        lastGoalPos = null;
        lastPlayerPos = null;
        stuckTicks = 0;
        unstuckTicks = 0;
        releaseControls(mc);
    }

    private void releaseControls(@Nullable Minecraft mc) {
        if (controllingKeys && mc != null && mc.options != null) {
            mc.options.keyUp.setDown(false);
            mc.options.keyDown.setDown(false);
            mc.options.keyLeft.setDown(false);
            mc.options.keyRight.setDown(false);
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

    private @Nullable BlockPos findStandableY(Level level, int x, int baseY, int z) {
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
        final @Nullable Node parent;
        final double g;
        final double h;
        final double f;

        Node(BlockPos pos, @Nullable Node parent, double g, double h) {
            this.pos = pos;
            this.parent = parent;
            this.g = g;
            this.h = h;
            this.f = g + h;
        }
    }
}
