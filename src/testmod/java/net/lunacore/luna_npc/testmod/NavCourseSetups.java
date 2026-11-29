package net.lunacore.luna_npc.testmod;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.phys.Vec3;
import net.lunacore.luna_npc.api.LunaNpcApi;
import net.lunacore.luna_npc.api.NpcDefinition;
import net.lunacore.luna_npc.api.NpcJobSettings;
import net.lunacore.luna_npc.api.NpcPatrolMode;
import net.lunacore.luna_npc.api.NpcPatrolSpeed;
import net.lunacore.luna_npc.api.NpcPatrolSubType;
import net.lunacore.luna_npc.api.NpcRoute;
import net.lunacore.luna_npc.api.NpcRoutePoint;
import net.lunacore.luna_npc.api.NpcRouteSpeed;
import net.lunacore.luna_npc.api.RouteRegistry;

// /lunatest navcourse: glass-walled lanes, each with one obstacle, walked back and forth on a patrol route by an NPC
// whose size or movement type the obstacle tests. Every lane is passable for its NPC, so a lane it never finishes is a bug.
final class NavCourseSetups {

    private static final int LANE_WIDTH = 9;
    private static final int LANE_PITCH = LANE_WIDTH + 1;
    private static final int START = 2;
    private static final int GOAL = 32;
    private static final int LENGTH = 35;
    private static final int OBSTACLE = 16;
    private static final int CLEAR_HEIGHT = 14;

    private NavCourseSetups() {
    }

    private record Lane(String name, String what, Consumer<NpcDefinition> configure, Obstacle obstacle) {
    }

    @FunctionalInterface
    private interface Obstacle {
        void build(Builder builder);
    }

    // Lane-local block placement: forward runs along the lane, across from 0 to LANE_WIDTH - 1, up from the floor.
    record Builder(ServerLevel level, TestNpcs.Layout layout, int laneSide, int floorY) {

        BlockPos at(int forward, int across, int up) {
            BlockPos column = BlockPos.containing(layout.at(forward + 0.5, laneSide + across + 0.5));
            return new BlockPos(column.getX(), floorY + up, column.getZ());
        }

        // The side a block faces when it faces back down the lane, toward the start.
        Direction facingStart() {
            Vec3 forward = layout.at(1, 0).subtract(layout.at(0, 0));
            if (Math.abs(forward.x) > Math.abs(forward.z)) {
                return forward.x > 0 ? Direction.WEST : Direction.EAST;
            }
            return forward.z > 0 ? Direction.NORTH : Direction.SOUTH;
        }

        void set(int forward, int across, int up, BlockState state) {
            level.setBlock(at(forward, across, up), state, Block.UPDATE_CLIENTS);
        }

        void wallAcross(int forward, int height, BlockState state) {
            for (int across = 0; across < LANE_WIDTH; across++) {
                for (int up = 0; up < height; up++) {
                    set(forward, across, up, state);
                }
            }
        }

        void hole(int forward, int fromAcross, int width, int fromUp, int height) {
            for (int across = fromAcross; across < fromAcross + width; across++) {
                for (int up = fromUp; up < fromUp + height; up++) {
                    set(forward, across, up, Blocks.AIR.defaultBlockState());
                }
            }
        }
    }

    static int setUp(CommandSourceStack source) {
        return setUp(source, "");
    }

    // Every lane NPC uses that pathfinding type ("" keeps the default), so all planners run the same course.
    static int setUp(CommandSourceStack source, String pathfinding) {
        MinecraftServer server = source.getServer();
        ServerLevel level = source.getLevel();
        TestNpcs.Layout layout = TestNpcs.Layout.of(source);
        BlockState stone = Blocks.STONE.defaultBlockState();
        BlockState glass = Blocks.GLASS.defaultBlockState();
        List<Lane> lanes = List.of(
                new Lane("TestCourseWall", "wall with one doorway at the far side: walks the detour.", npc -> {
                }, b -> {
                    b.wallAcross(OBSTACLE, 3, stone);
                    b.hole(OBSTACLE, 7, 1, 0, 2);
                }),
                new Lane("TestCourseStairs", "three 1-block steps up, a plateau, three down.", npc -> {
                }, NavCourseSetups::stairs),
                new Lane("TestCourseHole", "player size: a 1x2 hole in the middle and a 3x4 gap at the side.", npc -> {
                }, NavCourseSetups::holeWall),
                new Lane("TestCourseGiant", "size 2 (too big for the 1x2 hole): must use the 3x4 gap.",
                        npc -> npc.setModelSettings(npc.modelSettings().withSize(2.0F)), NavCourseSetups::holeWall),
                new Lane("TestCourseBridge", "3-deep trench with a 1-wide bridge at the side.", npc -> {
                }, b -> {
                    for (int forward = OBSTACLE - 1; forward <= OBSTACLE + 1; forward++) {
                        b.hole(forward, 0, LANE_WIDTH, -3, 3);
                        b.set(forward, 6, -1, stone);
                    }
                }),
                new Lane("TestCourseWater", "2-deep water channel across the lane: swims through.", npc -> {
                }, NavCourseSetups::waterChannel),
                new Lane("TestCourseDoor", "wall with an oak door in the middle, may open doors: opens it.",
                        npc -> npc.setTraits(npc.traits().withCanOpenDoors(true)), NavCourseSetups::doorWall),
                new Lane("TestCourseShut", "same door, may not open doors: turns back at it, never stuck.", npc -> {
                }, NavCourseSetups::doorWall),
                new Lane("TestCourseNoSwim", "water channel, cannot swim: turns back, never wades in.",
                        npc -> npc.setTraits(npc.traits().withCanSwim(false)), NavCourseSetups::waterChannel),
                new Lane("TestCourseNoJump", "stairs, jump height 0: cannot climb, turns back.",
                        npc -> npc.setMovement(npc.movement().withJumpHeight(0.0F)), NavCourseSetups::stairs),
                new Lane("TestCourseHiJump", "2-high wall, jump height 3: hops over it.",
                        npc -> npc.setMovement(npc.movement().withJumpHeight(3.0F)), b -> b.wallAcross(OBSTACLE, 2,
                        stone)),
                new Lane("TestCourseSmall", "size 0.5 through the only way: a 1x1 hole.",
                        npc -> npc.setModelSettings(npc.modelSettings().withSize(0.5F)), b -> {
                    b.wallAcross(OBSTACLE, 3, stone);
                    b.hole(OBSTACLE, 4, 1, 0, 1);
                }),
                new Lane("TestCourseFlyer", "flyer at 3 blocks over an 8-high wall.",
                        npc -> npc.setMovement(npc.movement().withMovementType("air").withFlightHeight(3)), b -> {
                    b.wallAcross(OBSTACLE, 8, stone);
                }),
                new Lane("TestCourseCave", "flyer (height 6) under a 4-high roof: threads a 2x2 hole in a wall.",
                        npc -> npc.setMovement(npc.movement().withMovementType("air").withFlightHeight(6)), b -> {
                    for (int forward = 0; forward < LENGTH; forward++) {
                        for (int across = 0; across < LANE_WIDTH; across++) {
                            b.set(forward, across, 4, Blocks.STONE.defaultBlockState());
                        }
                    }
                    b.wallAcross(OBSTACLE, 4, Blocks.STONE.defaultBlockState());
                    b.hole(OBSTACLE, 3, 2, 1, 2);
                }),
                new Lane("TestCourseBigFly", "size 2 flyer over the 8-high wall.",
                        npc -> {
                            npc.setMovement(npc.movement().withMovementType("air").withFlightHeight(3));
                            npc.setModelSettings(npc.modelSettings().withSize(2.0F));
                        }, b -> b.wallAcross(OBSTACLE, 8, Blocks.STONE.defaultBlockState())),
                new Lane("TestCourseMagma", "avoids magma: one clean block crosses the magma strip.",
                        npc -> npc.setMovement(npc.movement().withAvoidedBlocks(List.of("minecraft:magma_block"))),
                        b -> {
                            for (int forward = OBSTACLE - 2; forward <= OBSTACLE + 2; forward++) {
                                for (int across = 0; across < LANE_WIDTH; across++) {
                                    b.set(forward, across, -1, across == 1 ? stone
                                            : Blocks.MAGMA_BLOCK.defaultBlockState());
                                }
                            }
                        }));

        int firstSide = -(lanes.size() * LANE_PITCH) / 2;
        int lastSide = firstSide + lanes.size() * LANE_PITCH;
        // Ground outside the course, so a rebuild lands where the last one did instead of on top of it.
        int floorY = layout.ground(level, -4, firstSide - 4).getY();
        Builder area = new Builder(level, layout, firstSide, floorY);
        for (int forward = -1; forward <= LENGTH; forward++) {
            for (int across = -1; across <= lastSide - firstSide; across++) {
                for (int up = -4; up < CLEAR_HEIGHT; up++) {
                    area.set(forward, across, up, up < 0 ? stone : Blocks.AIR.defaultBlockState());
                }
            }
        }
        for (int index = 0; index <= lanes.size(); index++) {
            int wallAcross = index * LANE_PITCH - 1;
            for (int forward = -1; forward <= LENGTH; forward++) {
                for (int up = 0; up < CLEAR_HEIGHT; up++) {
                    area.set(forward, wallAcross, up, glass);
                }
            }
        }
        for (int across = -1; across <= lastSide - firstSide; across++) {
            for (int up = 0; up < CLEAR_HEIGHT; up++) {
                area.set(-1, across, up, glass);
                area.set(LENGTH, across, up, glass);
            }
        }

        RouteRegistry routes = LunaNpcApi.routes(server);
        String dimension = level.dimension().identifier().toString();
        for (int index = 0; index < lanes.size(); index++) {
            Lane lane = lanes.get(index);
            Builder builder = new Builder(level, layout, firstSide + index * LANE_PITCH, floorY);
            lane.obstacle().build(builder);
            List<NpcRoutePoint> points = new ArrayList<>();
            points.add(NpcRoutePoint.at(builder.at(START, LANE_WIDTH / 2, 0)).withWaitSeconds(1));
            points.add(NpcRoutePoint.at(builder.at(GOAL, LANE_WIDTH / 2, 0)).withWaitSeconds(1));
            String routeName = PatrolSetups.ROUTE_PREFIX + lane.name();
            NpcRoute existing = routes.byName(routeName);
            if (existing != null) {
                routes.delete(existing.id());
            }
            String routeId = routes.create(routeName, dimension, points, NpcRouteSpeed.WALK).id();

            NpcDefinition npc = TestNpcs.define(server, lane.name());
            TestNpcs.unarmed(npc);
            lane.configure().accept(npc);
            if (!pathfinding.isEmpty()) {
                npc.setMovement(npc.movement().withPathfinding(pathfinding));
            }
            npc.setJobs(NpcJobSettings.patrol(
                    new NpcPatrolSubType(100, routeId, NpcPatrolMode.PING_PONG, NpcPatrolSpeed.ROUTE)));
            TestNpcs.spawn(level, npc, builder.at(START, LANE_WIDTH / 2, 0));
            TestNpcs.report(source, npc, lane.what());
        }
        source.sendSuccess(() -> Component.literal("§aNav course set up. §7/lunatest track 90 records the laps."),
                false);
        return lanes.size();
    }

    private static void stairs(Builder builder) {
        int[] heights = {1, 2, 3, 3, 3, 2, 1};
        for (int step = 0; step < heights.length; step++) {
            for (int up = 0; up < heights[step]; up++) {
                for (int across = 0; across < LANE_WIDTH; across++) {
                    builder.set(OBSTACLE - 3 + step, across, up, Blocks.STONE.defaultBlockState());
                }
            }
        }
    }

    private static void waterChannel(Builder builder) {
        for (int forward = OBSTACLE - 1; forward <= OBSTACLE + 1; forward++) {
            for (int across = 0; across < LANE_WIDTH; across++) {
                builder.set(forward, across, -1, Blocks.WATER.defaultBlockState());
                builder.set(forward, across, -2, Blocks.WATER.defaultBlockState());
            }
        }
    }

    private static void doorWall(Builder builder) {
        builder.wallAcross(OBSTACLE, 3, Blocks.STONE.defaultBlockState());
        BlockState door = Blocks.OAK_DOOR.defaultBlockState().setValue(DoorBlock.FACING, builder.facingStart());
        builder.set(OBSTACLE, 4, 0, door.setValue(DoorBlock.HALF, DoubleBlockHalf.LOWER));
        builder.set(OBSTACLE, 4, 1, door.setValue(DoorBlock.HALF, DoubleBlockHalf.UPPER));
    }

    private static void holeWall(Builder builder) {
        BlockState stone = Blocks.STONE.defaultBlockState();
        builder.wallAcross(OBSTACLE, 5, stone);
        builder.hole(OBSTACLE, 4, 1, 0, 2);
        builder.hole(OBSTACLE, 0, 3, 0, 4);
    }
}
