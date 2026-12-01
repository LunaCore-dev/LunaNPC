package net.lunacore.luna_npc.testmod;

import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.lunacore.luna_npc.api.NpcDefinition;

// /lunatest rangedsight: bow fighters whose foe is out of sight: sealed in a glass box (seen but never shootable or
// reachable, so the archer must give up) and behind a short wall (the foe walks round into the archer's arrows).
final class RangedSightSetups {

    private RangedSightSetups() {
    }

    static int setUp(CommandSourceStack source) {
        ServerLevel level = source.getLevel();
        TestNpcs.Layout layout = TestNpcs.Layout.of(source);

        BlockPos boxFloor = layout.ground(level, 16, -8);
        BlockState glass = Blocks.GLASS.defaultBlockState();
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                for (int dy = 0; dy <= 3; dy++) {
                    boolean shell = dx != 0 || dz != 0 || dy == 3;
                    level.setBlock(boxFloor.offset(dx, dy, dz), shell ? glass : Blocks.AIR.defaultBlockState(),
                            Block.UPDATE_CLIENTS);
                }
            }
        }
        archer(source, "TestGlassArcher", layout.ground(level, 4, -8),
                "foe sealed in glass: seen but never shootable or reachable, gives up after 10 s.");
        chaser(source, "TestBoxedFoe", boxFloor);

        BlockPos wallCentre = layout.ground(level, 10, 8);
        for (int side = -2; side <= 2; side++) {
            for (int dy = 0; dy < 3; dy++) {
                level.setBlock(BlockPos.containing(layout.at(10.5, 8.5 + side)).atY(wallCentre.getY() + dy),
                        Blocks.STONE.defaultBlockState(), Block.UPDATE_CLIENTS);
            }
        }
        archer(source, "TestWallArcher", layout.ground(level, 4, 8),
                "foe behind a 5-wide wall: it walks round and the archer shoots it once it is in sight.");
        chaser(source, "TestWallFoe", layout.ground(level, 16, 8));
        source.sendSuccess(() -> Component.literal("§aRanged sight test set up. §7/lunatest track 30 records it."),
                false);
        return 4;
    }

    private static void archer(CommandSourceStack source, String name, BlockPos at, String what) {
        NpcDefinition npc = TestNpcs.define(source.getServer(), name);
        npc.setAllianceId("golems");
        TestNpcs.unarmed(npc);
        npc.giveRangedWeapon("minecraft:bow", "minecraft:arrow", 2.0F);
        TestNpcs.standStill(npc);
        TestNpcs.spawn(source.getLevel(), npc, at);
        TestNpcs.report(source, npc, what);
    }

    private static void chaser(CommandSourceStack source, String name, BlockPos at) {
        NpcDefinition npc = TestNpcs.define(source.getServer(), name);
        TestNpcs.unarmed(npc);
        npc.giveMeleeWeapon("minecraft:wooden_sword", 1.0F);
        npc.setHealth(400);
        TestNpcs.standStill(npc);
        TestNpcs.spawn(source.getLevel(), npc, at);
    }
}
