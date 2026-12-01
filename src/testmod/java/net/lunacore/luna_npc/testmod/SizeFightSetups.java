package net.lunacore.luna_npc.testmod;

import net.minecraft.commands.CommandSourceStack;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.lunacore.luna_npc.api.NpcDefinition;

// /lunatest sizefights: simple-combat duels between very different body sizes, so melee reach and approach are
// proven for a giant, a tiny fighter and a normal one hunting a tiny target.
final class SizeFightSetups {

    private SizeFightSetups() {
    }

    static int setUp(CommandSourceStack source) {
        ServerLevel level = source.getLevel();
        TestNpcs.Layout layout = TestNpcs.Layout.of(source);
        duel(source, layout, "TestGiantBrute", 4.0F, "TestSizeFoe1", 1.0F, -16,
                "size 4 sword fighter vs a normal one: must land hits, not stand inside it.");
        duel(source, layout, "TestTinyBiter", 0.3F, "TestSizeFoe2", 1.0F, 0,
                "size 0.3 sword fighter vs a normal one: must reach and hit.");
        duel(source, layout, "TestSizeHunter", 1.0F, "TestTinyPrey", 0.3F, 16,
                "normal fighter vs a size 0.3 one: must find and hit the tiny target.");
        source.sendSuccess(() -> Component.literal("§aSize fights set up. §7/lunatest track 30 records them."), false);
        return 6;
    }

    private static void duel(CommandSourceStack source, TestNpcs.Layout layout, String name, float size,
                             String foeName, float foeSize, int side, String what) {
        ServerLevel level = source.getLevel();
        NpcDefinition fighter = TestNpcs.define(source.getServer(), name);
        fighter.setAllianceId("golems");
        TestNpcs.unarmed(fighter);
        fighter.giveMeleeWeapon("minecraft:iron_sword", 2.0F);
        fighter.setModelSettings(fighter.modelSettings().withSize(size));
        TestNpcs.standStill(fighter);
        TestNpcs.spawn(level, fighter, layout.ground(level, 6, side));
        TestNpcs.report(source, fighter, what);

        NpcDefinition foe = TestNpcs.define(source.getServer(), foeName);
        TestNpcs.unarmed(foe);
        foe.giveMeleeWeapon("minecraft:wooden_sword", 1.0F);
        foe.setModelSettings(foe.modelSettings().withSize(foeSize));
        TestNpcs.standStill(foe);
        TestNpcs.spawn(level, foe, layout.ground(level, 16, side));
    }
}
