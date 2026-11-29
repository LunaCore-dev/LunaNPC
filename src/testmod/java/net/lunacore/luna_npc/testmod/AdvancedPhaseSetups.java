package net.lunacore.luna_npc.testmod;

import java.util.List;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.lunacore.luna_npc.api.NpcAdvancedCombat;
import net.lunacore.luna_npc.api.NpcCombatAction;
import net.lunacore.luna_npc.api.NpcCombatActionType;
import net.lunacore.luna_npc.api.NpcCombatAttack;
import net.lunacore.luna_npc.api.NpcCombatAttackKind;
import net.lunacore.luna_npc.api.NpcCombatPhase;
import net.lunacore.luna_npc.api.NpcCombatPlacement;
import net.lunacore.luna_npc.api.NpcCombatRule;
import net.lunacore.luna_npc.api.NpcCombatTrigger;
import net.lunacore.luna_npc.api.NpcCombatTriggerType;
import net.lunacore.luna_npc.api.NpcDefinition;
import net.lunacore.luna_npc.api.NpcJobSettings;
import net.lunacore.luna_npc.api.NpcPatrolMode;
import net.lunacore.luna_npc.api.NpcPatrolSpeed;
import net.lunacore.luna_npc.api.NpcPatrolSubType;
import net.lunacore.luna_npc.api.NpcPhaseSwitch;
import net.lunacore.luna_npc.api.NpcRouteSpeed;
import net.lunacore.luna_npc.api.NpcTargetSelector;
import net.lunacore.luna_npc.api.NpcValueSource;

// /lunatest advancedphases: advanced-combat NPCs next to a sealed-off enemy, one per phase feature.
final class AdvancedPhaseSetups {

    private static final NpcCombatAttack SLASH = new NpcCombatAttack("slash", NpcCombatAttackKind.MELEE, 4.0F, 3.0F,
            0.0F, "", false, false, 1, 0.0F, List.of(), NpcCombatPlacement.atTarget());

    private AdvancedPhaseSetups() {
    }

    static int setUp(CommandSourceStack source) {
        ServerLevel level = source.getLevel();
        TestNpcs.Layout layout = TestNpcs.Layout.of(source);
        String route = PatrolSetups.upsertRoute(level, layout, PatrolSetups.ROUTE_PREFIX + "Advanced", 2,
                NpcRouteSpeed.WALK);
        NpcJobSettings patrol = NpcJobSettings.patrol(
                new NpcPatrolSubType(100, route, NpcPatrolMode.LOOP, NpcPatrolSpeed.ROUTE));

        NpcDefinition guard = TestNpcs.define(source.getServer(), "TestAdvGuard");
        guard.setAdvancedCombat(guardAndEnraged(10, 0));
        guard.setJobs(patrol);
        TestNpcs.spawn(level, guard, layout.ground(level, 10, -8));
        TestNpcs.report(source, guard, "chases; Guard (10 s net) drops the sealed villager and patrols; below 50 % HP it "
                + "switches to Enraged (net off) and holds its target.");

        NpcDefinition noNet = TestNpcs.define(source.getServer(), "TestAdvNoNet");
        noNet.setAdvancedCombat(guardAndEnraged(0, 0));
        noNet.setJobs(patrol);
        TestNpcs.spawn(level, noNet, layout.ground(level, 6, -8));
        TestNpcs.report(source, noNet, "safety net off in every phase: stays locked on the villager (warned).");

        NpcDefinition goTo = TestNpcs.define(source.getServer(), "TestAdvGoTo");
        goTo.setAdvancedCombat(goToPhase());
        TestNpcs.standStill(goTo);
        TestNpcs.spawn(level, goTo, layout.ground(level, 14, -8));
        TestNpcs.report(source, goTo, "combat start runs Go to phase Two (status shows it); its 10 s net drops the "
                + "villager and the fight resets to One.");

        NpcDefinition legacy = TestNpcs.define(source.getServer(), "TestAdvLegacy");
        legacy.setAdvancedCombat(new NpcAdvancedCombat(true, 24.0F, List.of(SLASH), List.of(
                AdvancedBossSetups.chase(), rule(NpcCombatTriggerType.INTERVAL, 1.0F, 0.0F, attack()))));
        legacy.setJobs(patrol);
        TestNpcs.spawn(level, legacy, layout.ground(level, 18, -8));
        TestNpcs.report(source, legacy, "old flat setup (no phases): loads as phase Main with the 10 s net.");

        NpcDefinition ender = TestNpcs.define(source.getServer(), "TestAdvEnd");
        NpcCombatPhase only = NpcCombatPhase.create("only", "Only").withSafetyNetSeconds(0).withRules(List.of(
                rule(NpcCombatTriggerType.INTERVAL, 2.0F, 0.0F, action(NpcCombatActionType.END_COMBAT, ""))));
        ender.setAdvancedCombat(NpcAdvancedCombat.defaults().withEnabled(true).withAttackLibrary(List.of(SLASH))
                .withPhases(List.of(only)));
        TestNpcs.standStill(ender);
        TestNpcs.spawn(level, ender, layout.ground(level, 22, -8));
        TestNpcs.report(source, ender, "End combat every 2 s: leaves the villager alone for 10 s instead of "
                + "grabbing it again the next tick.");

        PatrolSetups.sealEnemyUnderground(level, layout.ground(level, 14, 8).below(4));
        source.sendSuccess(() -> Component.literal("§aAdvanced phases test set up. §7/lunatest status shows phases, "
                + "/lunatest clear removes it."), false);
        return 5;
    }

    private static NpcAdvancedCombat guardAndEnraged(int guardNet, int enragedNet) {
        NpcCombatPhase guard = NpcCombatPhase.create("guard", "Guard").withSafetyNetSeconds(guardNet)
                .withRules(List.of(rule(NpcCombatTriggerType.INTERVAL, 1.0F, 0.0F, attack())))
                .withGraphPosition(0, 0);
        NpcCombatPhase enraged = NpcCombatPhase.create("enraged", "Enraged").withSafetyNetSeconds(enragedNet)
                .withRules(List.of(
                        rule(NpcCombatTriggerType.ON_PHASE_ENTERED, 0.0F, 0.0F,
                                action(NpcCombatActionType.PARTICLE, "minecraft:angry_villager")),
                        rule(NpcCombatTriggerType.INTERVAL, 0.5F, 0.0F, attack())))
                .withGraphPosition(200, 0);
        NpcPhaseSwitch belowHalf = new NpcPhaseSwitch("", new NpcCombatTrigger(NpcCombatTriggerType.ON_HP_CROSSES,
                0.0F, 50.0F, ""), List.of(), "enraged");
        return NpcAdvancedCombat.defaults().withEnabled(true).withAttackLibrary(List.of(SLASH))
                .withPhases(List.of(guard, enraged)).withStartPhaseId("guard").withPhaseSwitches(List.of(belowHalf))
                .withSharedRules(List.of(AdvancedBossSetups.chase()));
    }

    private static NpcAdvancedCombat goToPhase() {
        NpcCombatPhase one = NpcCombatPhase.create("one", "One").withRules(List.of(
                rule(NpcCombatTriggerType.ON_COMBAT_START, 0.0F, 0.0F, action(NpcCombatActionType.GO_TO_PHASE, "two"))));
        NpcCombatPhase two = NpcCombatPhase.create("two", "Two").withRules(List.of(
                rule(NpcCombatTriggerType.ON_PHASE_ENTERED, 0.0F, 0.0F,
                        action(NpcCombatActionType.PARTICLE, "minecraft:happy_villager"))))
                .withGraphPosition(200, 0);
        return NpcAdvancedCombat.defaults().withEnabled(true).withAttackLibrary(List.of(SLASH))
                .withPhases(List.of(one, two)).withStartPhaseId("one");
    }

    private static NpcCombatRule rule(NpcCombatTriggerType type, float seconds, float threshold,
                                      NpcCombatAction action) {
        return new NpcCombatRule(new NpcCombatTrigger(type, seconds, threshold, ""), List.of(), List.of(action),
                0.0F, false, 0, 0);
    }

    private static NpcCombatAction attack() {
        return action(NpcCombatActionType.USE_ATTACK, SLASH.name());
    }

    private static NpcCombatAction action(NpcCombatActionType type, String arg) {
        return new NpcCombatAction(type, NpcTargetSelector.PRIMARY, NpcCombatPlacement.atSelf(),
                NpcValueSource.constant(0.0F), 0, 0, arg, List.of(), false);
    }
}
