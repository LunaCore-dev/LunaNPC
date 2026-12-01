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
import net.lunacore.luna_npc.api.NpcCombatComparator;
import net.lunacore.luna_npc.api.NpcCombatCondition;
import net.lunacore.luna_npc.api.NpcCombatPhase;
import net.lunacore.luna_npc.api.NpcCombatPlacement;
import net.lunacore.luna_npc.api.NpcCombatRule;
import net.lunacore.luna_npc.api.NpcCombatTrigger;
import net.lunacore.luna_npc.api.NpcCombatTriggerType;
import net.lunacore.luna_npc.api.NpcDefinition;
import net.lunacore.luna_npc.api.NpcPhaseSwitch;
import net.lunacore.luna_npc.api.NpcPlacementCentre;
import net.lunacore.luna_npc.api.NpcPlacementShape;
import net.lunacore.luna_npc.api.NpcTargetSelector;
import net.lunacore.luna_npc.api.NpcValueSource;
import net.lunacore.luna_npc.api.NpcValueSourceType;

// /lunatest advancedboss: two multi-phase advanced bosses that really chase and fight a pack of melee imps.
final class AdvancedBossSetups {

    static final NpcCombatAttack SLASH = new NpcCombatAttack("slash", NpcCombatAttackKind.MELEE, 5.0F, 3.0F, 0.0F,
            "", false, false, 1, 0.0F, List.of(), NpcCombatPlacement.atTarget());
    private static final NpcCombatAttack BOLT = new NpcCombatAttack("bolt", NpcCombatAttackKind.PROJECTILE, 4.0F,
            0.0F, 25.0F, "minecraft:arrow", false, false, 1, 0.0F, List.of(), NpcCombatPlacement.atSelf());
    private static final int BOSS_HEALTH = 80;

    private AdvancedBossSetups() {
    }

    static int setUp(CommandSourceStack source) {
        ServerLevel level = source.getLevel();
        TestNpcs.Layout layout = TestNpcs.Layout.of(source);

        NpcDefinition knight = TestNpcs.define(source.getServer(), "TestAdvKnight");
        knight.setAllianceId("golems");
        knight.setHealth(BOSS_HEALTH);
        knight.setAdvancedCombat(knight());
        TestNpcs.standStill(knight);
        TestNpcs.spawn(level, knight, layout.ground(level, 8, -25));
        TestNpcs.report(source, knight, "chases and slashes (Duel); below 60 % HP Rage adds telegraphed blasts; "
                + "below 25 % Last stand heals and shields once. Enrages after 45 s in any phase.");
        for (int i = 0; i < 3; i++) {
            spawnImp(source, layout, "TestImp" + (i + 1), 20, -27 + 2 * i);
        }

        NpcDefinition ranger = TestNpcs.define(source.getServer(), "TestAdvRanger");
        ranger.setAllianceId("golems");
        ranger.setHealth(BOSS_HEALTH);
        ranger.setAdvancedCombat(ranger());
        TestNpcs.standStill(ranger);
        TestNpcs.spawn(level, ranger, layout.ground(level, 8, 25));
        TestNpcs.report(source, ranger, "shoots every second (Kite) and blinks away when one gets close; with two "
                + "imps on it, Cornered slashes and knocks them back until it is free again.");
        for (int i = 0; i < 2; i++) {
            spawnImp(source, layout, "TestImp" + (i + 4), 20, 24 + 2 * i);
        }
        source.sendSuccess(() -> Component.literal("§aAdvanced boss test set up. §7/lunatest track 40 records it."),
                false);
        return 7;
    }

    private static void spawnImp(CommandSourceStack source, TestNpcs.Layout layout, String name, int forward,
                                 int side) {
        NpcDefinition imp = TestNpcs.define(source.getServer(), name);
        imp.setHealth(70);
        TestNpcs.unarmed(imp);
        imp.giveMeleeWeapon("minecraft:stone_sword", 2.5F);
        imp.setMovement(imp.movement().withWalkSpeed(4.5F));
        TestNpcs.standStill(imp);
        TestNpcs.spawn(source.getLevel(), imp, layout.ground(source.getLevel(), forward, side));
    }

    private static NpcAdvancedCombat knight() {
        NpcCombatPlacement blast = new NpcCombatPlacement(NpcPlacementCentre.TARGET, NpcPlacementShape.AT_CENTRE,
                0.0F, 2.5F, 1, 0, 0);
        NpcCombatPhase duel = NpcCombatPhase.create("duel", "Duel").withRules(List.of(
                rule(trigger(NpcCombatTriggerType.INTERVAL, 1.0F, 0.0F), List.of(closeTo(3.0F)),
                        List.of(action(NpcCombatActionType.USE_ATTACK, "slash")))));
        NpcCombatPhase rage = NpcCombatPhase.create("rage", "Rage").withRules(List.of(
                rule(trigger(NpcCombatTriggerType.ON_PHASE_ENTERED, 0.0F, 0.0F), List.of(), List.of(
                        action(NpcCombatActionType.PARTICLE, "minecraft:angry_villager"),
                        action(NpcCombatActionType.SOUND, "minecraft:entity.ravager.roar"))),
                rule(trigger(NpcCombatTriggerType.INTERVAL, 0.6F, 0.0F), List.of(closeTo(3.0F)),
                        List.of(action(NpcCombatActionType.USE_ATTACK, "slash"))),
                rule(trigger(NpcCombatTriggerType.INTERVAL, 4.0F, 0.0F), List.of(), List.of(
                        new NpcCombatAction(NpcCombatActionType.TELEGRAPH, NpcTargetSelector.PRIMARY, blast,
                                NpcValueSource.constant(0.0F), 20, 0, "minecraft:flame", List.of(), false),
                        new NpcCombatAction(NpcCombatActionType.EXPLOSION, NpcTargetSelector.PRIMARY, blast,
                                NpcValueSource.constant(6.0F), 0, 20, "", List.of(), false)))))
                .withGraphPosition(240, 0);
        NpcCombatPhase lastStand = NpcCombatPhase.create("last_stand", "Last stand").withRules(List.of(
                new NpcCombatRule(trigger(NpcCombatTriggerType.ON_PHASE_ENTERED, 0.0F, 0.0F), List.of(), List.of(
                        amount(NpcCombatActionType.HEAL, 20.0F, 0),
                        amount(NpcCombatActionType.SHIELD, 10.0F, 100)), 0.0F, true, 0, 0),
                rule(trigger(NpcCombatTriggerType.INTERVAL, 0.5F, 0.0F), List.of(closeTo(3.0F)),
                        List.of(action(NpcCombatActionType.USE_ATTACK, "slash")))))
                .withGraphPosition(480, 0);
        List<NpcCombatRule> shared = List.of(chase(),
                rule(trigger(NpcCombatTriggerType.ON_ENRAGE_TIMER, 45.0F, 0.0F), List.of(),
                        List.of(amount(NpcCombatActionType.ENRAGE, 1.5F, 600))));
        return NpcAdvancedCombat.defaults().withEnabled(true).withAttackLibrary(List.of(SLASH))
                .withPhases(List.of(duel, rage, lastStand)).withStartPhaseId("duel").withSharedRules(shared)
                .withPhaseSwitches(List.of(
                        new NpcPhaseSwitch("", trigger(NpcCombatTriggerType.ON_HP_CROSSES, 0.0F, 60.0F), List.of(),
                                "rage"),
                        new NpcPhaseSwitch("rage", trigger(NpcCombatTriggerType.ON_HP_CROSSES, 0.0F, 25.0F),
                                List.of(), "last_stand")));
    }

    private static NpcAdvancedCombat ranger() {
        NpcCombatPlacement blinkAway = new NpcCombatPlacement(NpcPlacementCentre.SELF, NpcPlacementShape.RANDOM_IN_AREA,
                7.0F, 9.0F, 1, 0, 0);
        NpcCombatCondition swarmed = new NpcCombatCondition(
                new NpcValueSource(NpcValueSourceType.HOSTILES_IN_RADIUS, 0.0F, 0.0F, 4, ""),
                NpcCombatComparator.GREATER_EQUAL, NpcValueSource.constant(2.0F), false);
        NpcCombatCondition free = new NpcCombatCondition(
                new NpcValueSource(NpcValueSourceType.HOSTILES_IN_RADIUS, 0.0F, 0.0F, 4, ""),
                NpcCombatComparator.LESS_EQUAL, NpcValueSource.constant(0.0F), false);
        NpcCombatPhase kite = NpcCombatPhase.create("kite", "Kite").withRules(List.of(
                rule(trigger(NpcCombatTriggerType.INTERVAL, 1.0F, 0.0F), List.of(),
                        List.of(action(NpcCombatActionType.USE_ATTACK, "bolt"))),
                rule(trigger(NpcCombatTriggerType.INTERVAL, 2.0F, 0.0F), List.of(closeTo(5.0F)), List.of(
                        new NpcCombatAction(NpcCombatActionType.TELEPORT, NpcTargetSelector.SELF, blinkAway,
                                NpcValueSource.constant(0.0F), 0, 0, "", List.of(), false)))));
        NpcCombatPhase cornered = NpcCombatPhase.create("cornered", "Cornered").withRules(List.of(
                rule(trigger(NpcCombatTriggerType.INTERVAL, 0.8F, 0.0F), List.of(closeTo(3.0F)),
                        List.of(action(NpcCombatActionType.USE_ATTACK, "slash"))),
                rule(trigger(NpcCombatTriggerType.INTERVAL, 3.0F, 0.0F), List.of(), List.of(
                        new NpcCombatAction(NpcCombatActionType.KNOCKBACK, NpcTargetSelector.ALL_IN_RANGE,
                                NpcCombatPlacement.atSelf(), NpcValueSource.constant(3.0F), 0, 0, "", List.of(),
                                false)))))
                .withGraphPosition(240, 0);
        return NpcAdvancedCombat.defaults().withEnabled(true).withAttackLibrary(List.of(BOLT, SLASH))
                .withPhases(List.of(kite, cornered)).withStartPhaseId("kite")
                .withSharedRules(List.of(rule(trigger(NpcCombatTriggerType.INTERVAL, 0.5F, 0.0F),
                        List.of(farFrom(12.0F)), List.of(chaseAction()))))
                .withPhaseSwitches(List.of(
                        new NpcPhaseSwitch("kite", NpcCombatTrigger.always(), List.of(swarmed), "cornered"),
                        new NpcPhaseSwitch("cornered", NpcCombatTrigger.always(), List.of(free), "kite")));
    }

    // Re-paths to the primary target twice a second, the usual way an advanced NPC chases.
    static NpcCombatRule chase() {
        return rule(trigger(NpcCombatTriggerType.INTERVAL, 0.5F, 0.0F), List.of(), List.of(chaseAction()));
    }

    private static NpcCombatAction chaseAction() {
        return new NpcCombatAction(NpcCombatActionType.MOVE_TO, NpcTargetSelector.PRIMARY, NpcCombatPlacement.atTarget(),
                NpcValueSource.constant(0.0F), 0, 0, "", List.of(), false);
    }

    private static NpcCombatCondition closeTo(float blocks) {
        return new NpcCombatCondition(new NpcValueSource(NpcValueSourceType.DISTANCE_TO_TARGET, 0.0F, 0.0F, 0, ""),
                NpcCombatComparator.LESS_EQUAL, NpcValueSource.constant(blocks), false);
    }

    private static NpcCombatCondition farFrom(float blocks) {
        return new NpcCombatCondition(new NpcValueSource(NpcValueSourceType.DISTANCE_TO_TARGET, 0.0F, 0.0F, 0, ""),
                NpcCombatComparator.GREATER, NpcValueSource.constant(blocks), false);
    }

    private static NpcCombatTrigger trigger(NpcCombatTriggerType type, float seconds, float threshold) {
        return new NpcCombatTrigger(type, seconds, threshold, "");
    }

    private static NpcCombatRule rule(NpcCombatTrigger trigger, List<NpcCombatCondition> conditions,
                                      List<NpcCombatAction> actions) {
        return new NpcCombatRule(trigger, conditions, actions, 0.0F, false, 0, 0);
    }

    private static NpcCombatAction action(NpcCombatActionType type, String arg) {
        return new NpcCombatAction(type, NpcTargetSelector.PRIMARY, NpcCombatPlacement.atSelf(),
                NpcValueSource.constant(0.0F), 0, 0, arg, List.of(), false);
    }

    private static NpcCombatAction amount(NpcCombatActionType type, float value, int durationTicks) {
        return new NpcCombatAction(type, NpcTargetSelector.SELF, NpcCombatPlacement.atSelf(),
                NpcValueSource.constant(value), durationTicks, 0, "", List.of(), false);
    }
}
