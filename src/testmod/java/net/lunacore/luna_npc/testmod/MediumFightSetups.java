package net.lunacore.luna_npc.testmod;

import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.lunacore.luna_npc.api.NpcDefinition;
import net.lunacore.luna_npc.api.NpcHeightPreference;

// /lunatest mediumfights: simple-combat duels across movement types: a flyer diving on a ground fighter, a
// fixed-height flyer neither side can reach, a swimmer fighting in a pool and one whose foe stands on the shore.
final class MediumFightSetups {

    private static final int POOL = 12;
    private static final int POOL_DEPTH = 5;

    private MediumFightSetups() {
    }

    static int setUp(CommandSourceStack source) {
        ServerLevel level = source.getLevel();
        TestNpcs.Layout layout = TestNpcs.Layout.of(source);

        NpcDefinition diver = fighter(source, "TestSkyDiver");
        diver.setMovement(diver.movement().withMovementType("air").withFlightHeight(4));
        TestNpcs.spawn(level, diver, layout.ground(level, 6, -24));
        TestNpcs.report(source, diver, "flyer (give-way): dives to the ground fighter and trades hits.");
        foe(source, "TestSkyFoe1", layout.ground(level, 16, -24));

        NpcDefinition high = fighter(source, "TestSkyHigh");
        high.setMovement(high.movement().withMovementType("air").withFlightHeight(6)
                .withFlightHeightPreference(NpcHeightPreference.defaults().withFixed(true)));
        TestNpcs.spawn(level, high, layout.ground(level, 6, -8));
        TestNpcs.report(source, high, "fixed 6-high melee flyer: neither side can reach, both give up after 10 s.");
        foe(source, "TestSkyFoe2", layout.ground(level, 16, -8));

        BlockPos poolCorner = layout.ground(level, 4, 8);
        for (int x = 0; x < POOL; x++) {
            for (int z = 0; z < POOL; z++) {
                for (int y = 1; y <= POOL_DEPTH; y++) {
                    level.setBlock(poolCorner.offset(-x, -y, z), Blocks.WATER.defaultBlockState(), Block.UPDATE_CLIENTS);
                }
            }
        }
        NpcDefinition shark = fighter(source, "TestShark");
        shark.setMovement(shark.movement().withMovementType("water").withWaterDepth(2));
        shark.setTraits(shark.traits().withCanDrown(false));
        TestNpcs.spawn(level, shark, poolCorner.offset(-3, -3, 3));
        TestNpcs.report(source, shark, "swimmer vs a swimming ground fighter in the pool: they fight in the water.");
        NpcDefinition swimFoe = foe(source, "TestSwimFoe", poolCorner.offset(-6, -1, 6));
        swimFoe.setTraits(swimFoe.traits().withCanSwim(true));
        TestNpcs.spawn(level, swimFoe, poolCorner.offset(-6, -1, 6));

        NpcDefinition shark2 = fighter(source, "TestShark2");
        shark2.setMovement(shark2.movement().withMovementType("water").withWaterDepth(2));
        shark2.setTraits(shark2.traits().withCanDrown(false));
        TestNpcs.spawn(level, shark2, poolCorner.offset(-9, -3, 2));
        TestNpcs.report(source, shark2, "swimmer vs a foe 3 blocks up the shore: neither reaches, both give up.");
        foe(source, "TestShoreFoe", poolCorner.offset(-6, 0, POOL + 3));

        source.sendSuccess(() -> Component.literal("§aMedium fights set up. §7/lunatest track 40 records them."),
                false);
        return 8;
    }

    private static NpcDefinition fighter(CommandSourceStack source, String name) {
        NpcDefinition npc = TestNpcs.define(source.getServer(), name);
        npc.setAllianceId("golems");
        TestNpcs.unarmed(npc);
        npc.giveMeleeWeapon("minecraft:iron_sword", 2.0F);
        TestNpcs.standStill(npc);
        return npc;
    }

    private static NpcDefinition foe(CommandSourceStack source, String name, BlockPos at) {
        NpcDefinition npc = TestNpcs.define(source.getServer(), name);
        TestNpcs.unarmed(npc);
        npc.giveMeleeWeapon("minecraft:wooden_sword", 1.0F);
        TestNpcs.standStill(npc);
        TestNpcs.spawn(source.getLevel(), npc, at);
        return npc;
    }
}
