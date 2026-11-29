package net.lunacore.luna_npc.testmod;

import net.minecraft.commands.CommandSourceStack;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.lunacore.luna_npc.api.NpcDefinition;

// /lunatest fights: simple-combat duels against a fast melee chaser, a bow+sword fighter and a bow-only archer.
final class FightSetups {

    private static final float CHASER_SPEED = 5.5F;

    private FightSetups() {
    }

    static int setUp(CommandSourceStack source) {
        ServerLevel level = source.getLevel();
        TestNpcs.Layout layout = TestNpcs.Layout.of(source);

        NpcDefinition kiter = TestNpcs.define(source.getServer(), "TestKiter");
        kiter.setAllianceId("golems");
        kiter.giveMeleeWeapon("minecraft:iron_sword", 3.0F);
        kiter.giveRangedWeapon("minecraft:bow", "minecraft:arrow", 3.0F);
        TestNpcs.standStill(kiter);
        TestNpcs.spawn(level, kiter, layout.ground(level, 6, -14));
        TestNpcs.report(source, kiter, "bow + sword: should shoot while it keeps its distance, sword when caught.");
        spawnChaser(source, layout, "TestChaser", 18, -14);

        NpcDefinition archer = TestNpcs.define(source.getServer(), "TestArcher");
        archer.setAllianceId("golems");
        TestNpcs.unarmed(archer);
        archer.giveRangedWeapon("minecraft:bow", "minecraft:arrow", 3.0F);
        TestNpcs.standStill(archer);
        TestNpcs.spawn(level, archer, layout.ground(level, 6, 14));
        TestNpcs.report(source, archer, "bow only: should keep shooting even when the chaser corners it.");
        spawnChaser(source, layout, "TestChaser2", 18, 14);

        source.sendSuccess(() -> Component.literal("§aFight test set up. §7/lunatest track 30 records it."), false);
        return 4;
    }

    private static void spawnChaser(CommandSourceStack source, TestNpcs.Layout layout, String name, int forward,
                                    int side) {
        ServerLevel level = source.getLevel();
        NpcDefinition chaser = TestNpcs.define(source.getServer(), name);
        TestNpcs.unarmed(chaser);
        chaser.giveMeleeWeapon("minecraft:wooden_sword", 1.0F);
        chaser.setMovement(chaser.movement().withWalkSpeed(CHASER_SPEED));
        TestNpcs.standStill(chaser);
        TestNpcs.spawn(level, chaser, layout.ground(level, forward, side));
        TestNpcs.report(source, chaser, "fast melee chaser that never lets go.");
    }
}
