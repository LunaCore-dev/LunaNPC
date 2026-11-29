package net.lunacore.luna_npc.testmod;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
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

// /lunatest swimcourse: walled pools, each with one obstacle, swum back and forth on a patrol route by a water NPC.
// Every pool is passable for its swimmer, so a pool it never finishes is a bug.
final class SwimCourseSetups {

    private static final int WIDTH = 9;
    private static final int PITCH = WIDTH + 1;
    private static final int DEPTH = 6;
    private static final int LENGTH = 35;
    private static final int OBSTACLE = 16;

    private SwimCourseSetups() {
    }

    private record Pool(String name, String what, Consumer<NpcDefinition> configure,
                        Consumer<NavCourseSetups.Builder> obstacle) {
    }

    static int setUp(CommandSourceStack source) {
        MinecraftServer server = source.getServer();
        ServerLevel level = source.getLevel();
        TestNpcs.Layout layout = TestNpcs.Layout.of(source);
        BlockState stone = Blocks.STONE.defaultBlockState();
        BlockState water = Blocks.WATER.defaultBlockState();
        List<Pool> pools = List.of(
                new Pool("TestSwimHole", "full-depth wall with a 2x2 hole on the floor.", npc -> {
                }, b -> {
                    wallAcross(b, stone);
                    hole(b, 3, 2, -DEPTH, 2, water);
                }),
                new Pool("TestSwimGiant", "size 2 swimmer: a 1x1 hole it cannot use and a 3x4 one it can.",
                        npc -> npc.setModelSettings(npc.modelSettings().withSize(2.0F)), b -> {
                    wallAcross(b, stone);
                    hole(b, 0, 3, -DEPTH, 4, water);
                    hole(b, 6, 1, -3, 1, water);
                }),
                new Pool("TestSwimShallow", "a 1-deep shallow stretch: swims through it at the surface.", npc -> {
                }, b -> {
                    for (int forward = OBSTACLE - 2; forward <= OBSTACLE + 2; forward++) {
                        for (int across = 0; across < WIDTH; across++) {
                            for (int up = -DEPTH; up < -1; up++) {
                                b.set(forward, across, up, stone);
                            }
                        }
                    }
                }),
                new Pool("TestSwimBar", "a dry 1-wide land bar splits the pool: hops over it.", npc -> {
                }, b -> {
                    for (int across = 0; across < WIDTH; across++) {
                        for (int up = -DEPTH; up < 0; up++) {
                            b.set(OBSTACLE, across, up, stone);
                        }
                    }
                }));

        int firstSide = -(pools.size() * PITCH) / 2;
        // Raised tanks, so the full depth fits above the bottom of the world (a superflat floor is at y -64).
        int floorY = layout.ground(level, -4, firstSide - 4).getY() + DEPTH + 1;
        NavCourseSetups.Builder area = new NavCourseSetups.Builder(level, layout, firstSide, floorY);
        int span = pools.size() * PITCH;
        for (int forward = -1; forward <= LENGTH; forward++) {
            for (int across = -1; across < span; across++) {
                for (int up = -DEPTH - 1; up < 6; up++) {
                    boolean wall = forward == -1 || forward == LENGTH || across == -1 || (across + 1) % PITCH == 0;
                    BlockState state = up >= 0 ? Blocks.AIR.defaultBlockState()
                            : up == -DEPTH - 1 || wall ? stone : water;
                    area.set(forward, across, up, state);
                }
            }
        }

        RouteRegistry routes = LunaNpcApi.routes(server);
        String dimension = level.dimension().identifier().toString();
        for (int index = 0; index < pools.size(); index++) {
            Pool pool = pools.get(index);
            NavCourseSetups.Builder builder = new NavCourseSetups.Builder(level, layout, firstSide + index * PITCH,
                    floorY);
            pool.obstacle().accept(builder);
            List<NpcRoutePoint> points = new ArrayList<>();
            points.add(NpcRoutePoint.at(builder.at(2, WIDTH / 2, -3)).withWaitSeconds(1));
            points.add(NpcRoutePoint.at(builder.at(LENGTH - 3, WIDTH / 2, -3)).withWaitSeconds(1));
            String routeName = PatrolSetups.ROUTE_PREFIX + pool.name();
            NpcRoute existing = routes.byName(routeName);
            if (existing != null) {
                routes.delete(existing.id());
            }
            String routeId = routes.create(routeName, dimension, points, NpcRouteSpeed.WALK).id();

            NpcDefinition npc = TestNpcs.define(server, pool.name());
            TestNpcs.unarmed(npc);
            npc.setMovement(npc.movement().withMovementType("water").withWaterDepth(3));
            npc.setTraits(npc.traits().withCanDrown(false));
            pool.configure().accept(npc);
            npc.setJobs(NpcJobSettings.patrol(
                    new NpcPatrolSubType(100, routeId, NpcPatrolMode.PING_PONG, NpcPatrolSpeed.ROUTE)));
            TestNpcs.spawn(level, npc, builder.at(2, WIDTH / 2, -3));
            TestNpcs.report(source, npc, pool.what());
        }
        source.sendSuccess(() -> Component.literal("§aSwim course set up. §7/lunatest track 90 records the laps."),
                false);
        return pools.size();
    }

    private static void wallAcross(NavCourseSetups.Builder builder, BlockState state) {
        for (int across = 0; across < WIDTH; across++) {
            for (int up = -DEPTH; up < 5; up++) {
                builder.set(OBSTACLE, across, up, state);
            }
        }
    }

    private static void hole(NavCourseSetups.Builder builder, int fromAcross, int width, int fromUp, int height,
                             BlockState fill) {
        for (int across = fromAcross; across < fromAcross + width; across++) {
            for (int up = fromUp; up < fromUp + height; up++) {
                builder.set(OBSTACLE, across, up, fill);
            }
        }
    }
}
