package net.lunacore.luna_npc.testmod;

import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.lunacore.luna_npc.api.NpcDefinition;
import net.lunacore.luna_npc.api.NpcWanderSettings;

// /lunatest wanders: restless wanderers of every movement type: on open ground, in the air, under a low roof, in a pool,
// and a non-swimmer on a pool's edge that must never wade in.
final class WanderSetups {

    private static final int POOL = 12;
    private static final int POOL_DEPTH = 4;

    private WanderSetups() {
    }

    static int setUp(CommandSourceStack source) {
        MinecraftServer server = source.getServer();
        ServerLevel level = source.getLevel();
        TestNpcs.Layout layout = TestNpcs.Layout.of(source);

        wanderer(source, "TestWanderWalk", "ground", layout.ground(level, 6, -24), "walks around on open ground.");
        wanderer(source, "TestWanderFly", "air", layout.ground(level, 6, -12), "flies around at its height.");

        BlockPos caveFloor = layout.ground(level, 6, 0);
        BlockState stone = Blocks.STONE.defaultBlockState();
        for (int dx = -6; dx <= 6; dx++) {
            for (int dz = -6; dz <= 6; dz++) {
                boolean wall = Math.abs(dx) == 6 || Math.abs(dz) == 6;
                for (int dy = 0; dy <= 4; dy++) {
                    level.setBlock(caveFloor.offset(dx, dy, dz), wall || dy == 4 ? stone : Blocks.AIR.defaultBlockState(),
                            Block.UPDATE_CLIENTS);
                }
            }
        }
        wanderer(source, "TestWanderCave", "air", caveFloor,
                "flyer (height 6) in a sealed 4-high room: wanders under the roof, never stuck to it.");

        BlockPos poolCorner = layout.ground(level, 0, 12);
        for (int x = 0; x < POOL; x++) {
            for (int z = 0; z < POOL; z++) {
                for (int y = 1; y <= POOL_DEPTH; y++) {
                    level.setBlock(poolCorner.offset(-x, -y, z), Blocks.WATER.defaultBlockState(), Block.UPDATE_CLIENTS);
                }
            }
        }
        NpcDefinition swimmer = wanderer(source, "TestWanderSwim", "water", poolCorner.offset(-6, -2, 6),
                "swims around the pool, never onto land.");
        swimmer.setTraits(swimmer.traits().withCanDrown(false));
        TestNpcs.spawn(level, swimmer, poolCorner.offset(-6, -2, 6));
        NpcDefinition dry = wanderer(source, "TestWanderDry", "ground", poolCorner.offset(-6, 0, POOL + 1),
                "cannot swim, wanders the pool's edge: never steps into the water.");
        dry.setTraits(dry.traits().withCanSwim(false));
        TestNpcs.spawn(level, dry, poolCorner.offset(-6, 0, POOL + 1));
        source.sendSuccess(() -> Component.literal("§aWander test set up. §7/lunatest track 60 records it."), false);
        return 5;
    }

    private static NpcDefinition wanderer(CommandSourceStack source, String name, String movementType, BlockPos at,
                                          String what) {
        NpcDefinition npc = TestNpcs.define(source.getServer(), name);
        TestNpcs.unarmed(npc);
        npc.setMovement(npc.movement().withMovementType(movementType).withFlightHeight(6).withWaterDepth(2)
                .withWander(npc.movement().wander().withBehavior(NpcWanderSettings.RESTLESS).withRadius(8)));
        TestNpcs.spawn(source.getLevel(), npc, at);
        TestNpcs.report(source, npc, what);
        return npc;
    }
}
