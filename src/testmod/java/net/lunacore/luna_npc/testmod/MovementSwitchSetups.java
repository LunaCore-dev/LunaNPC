package net.lunacore.luna_npc.testmod;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.lunacore.luna_npc.api.AllianceRegistry;
import net.lunacore.luna_npc.api.LunaNpcApi;
import net.lunacore.luna_npc.api.NpcAdvancedCombat;
import net.lunacore.luna_npc.api.NpcCombatAction;
import net.lunacore.luna_npc.api.NpcCombatActionType;
import net.lunacore.luna_npc.api.NpcCombatComparator;
import net.lunacore.luna_npc.api.NpcCombatPhase;
import net.lunacore.luna_npc.api.NpcCombatPlacement;
import net.lunacore.luna_npc.api.NpcCombatRule;
import net.lunacore.luna_npc.api.NpcCombatTriggerType;
import net.lunacore.luna_npc.api.NpcDefinition;
import net.lunacore.luna_npc.api.NpcTargetSelector;
import net.lunacore.luna_npc.api.NpcValueSource;

// /lunatest navswitch: Switch nav mode in real fights: ground NPCs that take off (fixed and give-way, hovering and
// chasing), a native flyer for comparison and a flyer that is grounded, each against its own standing dummy.
final class MovementSwitchSetups {

    private static final int LANE = 14;
    private static final String EVENT = "move:";

    private MovementSwitchSetups() {
    }

    private record Variant(String name, String movementType, List<NpcCombatRule> rules, String what) {
    }

    static int setUp(CommandSourceStack source) {
        MinecraftServer server = source.getServer();
        ServerLevel level = source.getLevel();
        TestNpcs.Layout layout = TestNpcs.Layout.of(source);
        AllianceRegistry alliances = LunaNpcApi.alliances(server);
        String tyrants = alliances.getOrCreate(BossSetups.TYRANT_ALLIANCE).id();
        String heroes = alliances.getOrCreate(BossSetups.HERO_ALLIANCE).id();
        alliances.setEnemies(tyrants, List.of(heroes));
        alliances.setEnemies(heroes, List.of(tyrants));

        NpcCombatRule chase = BossSetups.rule(BossSetups.interval(0.5F),
                List.of(BossSetups.distance(NpcCombatComparator.GREATER, 2.5F)), BossSetups.chase());
        List<Variant> variants = List.of(
                new Variant("TestTakeOffHover", "ground", List.of(takeOff(true)),
                        "ground NPC, takes off to 6 blocks (fixed) for 15 s, no movement rules: should hover up."),
                new Variant("TestTakeOffChase", "ground", List.of(takeOff(true), chase),
                        "takes off to 6 blocks (fixed) and chases: should stay up high above the dummy."),
                new Variant("TestTakeOffGive", "ground", List.of(takeOff(false), chase),
                        "takes off (give-way) and chases: cruises at 6, drops to the dummy's height on approach."),
                new Variant("TestNativeFlyer", "air", List.of(chase),
                        "native flyer at 6 blocks (control): the take-off variants should look like this."),
                new Variant("TestGrounded", "air", List.of(BossSetups.rule(BossSetups.on(
                                NpcCombatTriggerType.ON_COMBAT_START), List.of(), nav("ground", 300, false),
                        BossSetups.text(NpcCombatActionType.CUSTOM_EVENT, EVENT + "grounded")), chase),
                        "native flyer switched to ground for 15 s: should drop and walk, then fly again."));
        int lane = 0;
        for (Variant variant : variants) {
            double side = (lane - variants.size() / 2.0) * LANE;
            NpcDefinition npc = TestNpcs.define(server, variant.name());
            npc.setAllianceId(tyrants);
            TestNpcs.unarmed(npc);
            npc.setMovement(npc.movement().withMovementType(variant.movementType()).withFlightHeight(6));
            npc.setAdvancedCombat(NpcAdvancedCombat.defaults().withEnabled(true).withEngagementRadius(10.0F)
                    .withPhases(List.of(NpcCombatPhase.create("main", "Main").withRules(variant.rules())))
                    .withStartPhaseId("main"));
            TestNpcs.standStill(npc);
            TestNpcs.spawn(level, npc, layout.ground(level, 4, side));
            TestNpcs.report(source, npc, variant.what());

            NpcDefinition dummy = TestNpcs.define(server, "TestNavDummy" + (lane + 1));
            dummy.setAllianceId(heroes);
            TestNpcs.unarmed(dummy);
            dummy.setHealth(1000);
            TestNpcs.standStill(dummy);
            TestNpcs.spawn(level, dummy, layout.ground(level, 12, side));
            lane++;
        }
        source.sendSuccess(() -> Component.literal("§aNav switch test set up. §7/lunatest track 25 records it."),
                false);
        return variants.size();
    }

    private static NpcCombatRule takeOff(boolean fixed) {
        List<NpcCombatAction> actions = new ArrayList<>();
        actions.add(nav("fly", 300, fixed));
        actions.add(BossSetups.text(NpcCombatActionType.CUSTOM_EVENT, EVENT + "takeoff"));
        return new NpcCombatRule(BossSetups.on(NpcCombatTriggerType.ON_COMBAT_START), List.of(), actions, 0.0F, false,
                0, 0);
    }

    private static NpcCombatAction nav(String mode, int ticks, boolean fixed) {
        return new NpcCombatAction(NpcCombatActionType.SWITCH_NAV_MODE, NpcTargetSelector.SELF,
                NpcCombatPlacement.atSelf(), NpcValueSource.constant(6.0F), ticks, 0, mode, List.of(), fixed);
    }
}
