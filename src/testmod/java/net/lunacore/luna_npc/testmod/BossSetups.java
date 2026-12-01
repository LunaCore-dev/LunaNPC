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
import net.lunacore.luna_npc.api.NpcAttackEffect;
import net.lunacore.luna_npc.api.NpcCombatAction;
import net.lunacore.luna_npc.api.NpcCombatActionType;
import net.lunacore.luna_npc.api.NpcCombatAttack;
import net.lunacore.luna_npc.api.NpcCombatAttackKind;
import net.lunacore.luna_npc.api.NpcCombatComparator;
import net.lunacore.luna_npc.api.NpcCombatCondition;
import net.lunacore.luna_npc.api.NpcCombatPhase;
import net.lunacore.luna_npc.api.NpcCombatPlacement;
import net.lunacore.luna_npc.api.NpcImpactSettings;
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

// /lunatest boss: "The Tyrant", a four-phase advanced boss built only through the API, fighting four heroes.
final class BossSetups {

    static final String TYRANT_ALLIANCE = "LunaNPC Test: Tyrants";
    static final String HERO_ALLIANCE = "LunaNPC Test: Heroes";
    // Markers the tracker logs, so effects that leave no trace on positions or health still show on the track.
    private static final String EVENT = "tyrant:";

    private BossSetups() {
    }

    static int setUp(CommandSourceStack source) {
        MinecraftServer server = source.getServer();
        ServerLevel level = source.getLevel();
        TestNpcs.Layout layout = TestNpcs.Layout.of(source);
        AllianceRegistry alliances = LunaNpcApi.alliances(server);
        String tyrants = alliances.getOrCreate(TYRANT_ALLIANCE).id();
        String heroes = alliances.getOrCreate(HERO_ALLIANCE).id();
        alliances.setEnemies(tyrants, List.of(heroes));
        alliances.setEnemies(heroes, List.of(tyrants));

        NpcDefinition add = TestNpcs.define(server, "TestTyrantAdd");
        add.setAllianceId(tyrants);
        add.setHealth(10);
        // Persistent only because a test server has no player nearby, which despawns non-persistent adds at once.
        add.setSpawn(add.spawn().withPlacedPersistent(true));
        TestNpcs.unarmed(add);
        add.giveMeleeWeapon("minecraft:iron_axe", 2.0F);

        NpcDefinition tyrant = TestNpcs.define(server, "TestAdvTyrant");
        tyrant.setAllianceId(tyrants);
        tyrant.setHealth(200);
        tyrant.setEquipment(tyrant.equipment().withMainHand("minecraft:netherite_axe"));
        tyrant.setMovement(tyrant.movement().withMovementType("ground").withFlightHeight(6));
        tyrant.setAdvancedCombat(tyrant(add.lunaId()));
        TestNpcs.standStill(tyrant);
        TestNpcs.spawn(level, tyrant, layout.ground(level, 8, 0));
        TestNpcs.report(source, tyrant, "Brawler -> Barrage (flies, 10 s) -> back via Go to phase; Summoner below "
                + "50 %; Final below 20 % or when its adds are dead. Enrages after 60 s.");

        for (int i = 0; i < 4; i++) {
            NpcDefinition hero = TestNpcs.define(server, "TestHero" + (i + 1));
            hero.setAllianceId(heroes);
            hero.setHealth(160);
            TestNpcs.unarmed(hero);
            hero.giveMeleeWeapon("minecraft:iron_sword", 5.0F);
            hero.setMovement(hero.movement().withWalkSpeed(4.5F));
            TestNpcs.standStill(hero);
            TestNpcs.spawn(level, hero, layout.ground(level, 22, -6 + 4 * i));
        }
        source.sendSuccess(() -> Component.literal("§aBoss test set up. §7/lunatest track 90 records the fight."),
                false);
        return 5;
    }

    private static NpcAdvancedCombat tyrant(long addLunaId) {
        NpcCombatAttack cleave = attack("cleave", NpcCombatAttackKind.MELEE, 6.0F, 3.5F, 0.0F, "", 1, 0.0F,
                List.of(new NpcAttackEffect("knockback", 0.0F, 0)), NpcCombatPlacement.atTarget());
        NpcCombatAttack slam = attack("slam", NpcCombatAttackKind.AOE, 5.0F, 4.0F, 0.0F, "", 1, 0.0F,
                List.of(new NpcAttackEffect("minecraft:slowness", 3.0F, 1)), NpcCombatPlacement.atSelf());
        NpcCombatAttack firebolt = attack("firebolt", NpcCombatAttackKind.PROJECTILE, 4.0F, 0.0F, 24.0F,
                "minecraft:fire_charge", 1, 0.0F, List.of(new NpcAttackEffect("flame", 0.0F, 0)),
                NpcCombatPlacement.atSelf()).withLaunchSound("minecraft:entity.blaze.shoot")
                .withImpactSound("minecraft:entity.generic.explode")
                .withImpact(NpcImpactSettings.defaults().withParticle("minecraft:explosion").withParticleSeconds(0.3F)
                        .withRadius(1));
        NpcCombatAttack volley = attack("volley", NpcCombatAttackKind.PROJECTILE, 2.0F, 0.0F, 26.0F,
                "minecraft:arrow", 5, 14.0F, List.of(), NpcCombatPlacement.atSelf());
        NpcCombatAttack beam = attack("beam", NpcCombatAttackKind.BEAM, 3.0F, 1.0F, 0.0F, "", 1, 0.0F, List.of(),
                NpcCombatPlacement.atSelf());
        NpcCombatAttack starfall = attack("starfall", NpcCombatAttackKind.PATTERN, 3.0F, 0.0F, 18.0F,
                "minecraft:arrow", 1, 0.0F, List.of(),
                new NpcCombatPlacement(NpcPlacementCentre.SELF, NpcPlacementShape.STAR_8, 0.0F, 6.0F, 8, 0, 0));

        List<NpcCombatRule> shared = List.of(
                rule(interval(0.4F), List.of(flagIs("airborne", 0.0F), distance(NpcCombatComparator.GREATER, 3.0F)),
                        chase()),
                rule(on(NpcCombatTriggerType.ON_COMBAT_START), List.of(),
                        text(NpcCombatActionType.BOSS_BAR, "The Tyrant"), timer("enrage", 1200),
                        text(NpcCombatActionType.SOUND, "minecraft:entity.wither.spawn"), marker("start")),
                rule(onTimer("enrage"), List.of(), self(NpcCombatActionType.ENRAGE, 1.5F, 600),
                        text(NpcCombatActionType.PARTICLE, "minecraft:angry_villager"), marker("enraged")),
                cooled(rule(new NpcCombatTrigger(NpcCombatTriggerType.ON_DAMAGE_BURST, 0.0F, 12.0F, ""), List.of(),
                        self(NpcCombatActionType.GUARD, 50.0F, 60), marker("guard")), 8.0F),
                rule(on(NpcCombatTriggerType.ON_KILLED_TARGET), List.of(), self(NpcCombatActionType.HEAL, 10.0F, 0),
                        marker("killed")));

        NpcCombatPhase brawler = NpcCombatPhase.create("brawler", "Brawler").withRules(List.of(
                rule(on(NpcCombatTriggerType.ON_PHASE_ENTERED), List.of(), text(NpcCombatActionType.BOSS_BAR,
                        "The Tyrant"), timer("barrage_due", 240), marker("brawler")),
                rule(interval(1.2F), List.of(distance(NpcCombatComparator.LESS_EQUAL, 3.5F)), use("cleave")),
                rule(interval(5.0F), List.of(hostilesNear(4, 2.0F)), use("slam"),
                        all(NpcCombatActionType.KNOCKBACK, 3.0F), marker("slam")),
                rule(interval(3.0F), List.of(distance(NpcCombatComparator.GREATER, 6.0F)), use("firebolt"))))
                .withGraphPosition(0, 0);

        NpcCombatPhase barrage = NpcCombatPhase.create("barrage", "Barrage").withRules(List.of(
                rule(on(NpcCombatTriggerType.ON_PHASE_ENTERED), List.of(), flag(NpcCombatActionType.SET_FLAG,
                        "airborne", 1.0F), nav("fly", 6, 200),
                        new NpcCombatAction(NpcCombatActionType.TELEPORT, NpcTargetSelector.SELF,
                                new NpcCombatPlacement(NpcPlacementCentre.SELF, NpcPlacementShape.RANDOM_IN_AREA,
                                        6.0F, 9.0F, 1, 0, 0), NpcValueSource.constant(0.0F), 0, 0, "", List.of(),
                                false),
                        text(NpcCombatActionType.BOSS_BAR, "The Tyrant: Barrage"), timer("barrage_end", 200),
                        marker("airborne")),
                rule(interval(2.0F), List.of(), new NpcCombatAction(NpcCombatActionType.MOVE_TO,
                        NpcTargetSelector.PRIMARY, new NpcCombatPlacement(NpcPlacementCentre.TARGET,
                        NpcPlacementShape.RANDOM_IN_AREA, 3.0F, 7.0F, 1, 0, 0), NpcValueSource.constant(0.0F), 0, 0,
                        "", List.of(), false), marker("strafe")),
                rule(interval(1.5F), List.of(), use("volley")),
                rule(interval(2.5F), List.of(), use("beam")),
                rule(interval(4.0F), List.of(), use("starfall")),
                rule(onTimer("barrage_end"), List.of(), flag(NpcCombatActionType.CLEAR_FLAG, "airborne", 0.0F),
                        nav("ground", 0, 1), go("brawler"), marker("landed"))))
                .withGraphPosition(320, 0);

        NpcCombatPlacement hazardRing = new NpcCombatPlacement(NpcPlacementCentre.SELF, NpcPlacementShape.AT_CENTRE,
                0.0F, 4.0F, 1, 0, 0);
        NpcCombatPhase summoner = NpcCombatPhase.create("summoner", "Summoner").withRules(List.of(
                once(rule(on(NpcCombatTriggerType.ON_PHASE_ENTERED), List.of(),
                        self(NpcCombatActionType.INVULN, 0.0F, 60), self(NpcCombatActionType.UNTARGETABLE, 0.0F, 60),
                        flag(NpcCombatActionType.CLEAR_FLAG, "airborne", 0.0F), nav("ground", 0, 1),
                        new NpcCombatAction(NpcCombatActionType.SUMMON, NpcTargetSelector.SELF,
                                new NpcCombatPlacement(NpcPlacementCentre.SELF, NpcPlacementShape.RING, 3.0F, 3.0F, 3,
                                        0, 0), NpcValueSource.constant(0.0F), 0, 0, "luna:" + addLunaId, List.of(),
                                false),
                        new NpcCombatAction(NpcCombatActionType.TELEGRAPH, NpcTargetSelector.SELF, hazardRing,
                                NpcValueSource.constant(0.0F), 20, 0, "minecraft:flame", List.of(), false),
                        new NpcCombatAction(NpcCombatActionType.PLACE_HAZARD, NpcTargetSelector.SELF, hazardRing,
                                NpcValueSource.constant(2.0F), 160, 20, "", List.of(
                                new NpcAttackEffect("flame", 0.0F, 0)), false),
                        text(NpcCombatActionType.BOSS_BAR, "The Tyrant: Summoner"), marker("summon"))),
                rule(interval(1.0F), List.of(distance(NpcCombatComparator.LESS_EQUAL, 3.5F)), use("cleave")),
                rule(interval(3.0F), List.of(), all(NpcCombatActionType.PULL, 2.5F),
                        new NpcCombatAction(NpcCombatActionType.WAIT, NpcTargetSelector.SELF,
                                NpcCombatPlacement.atSelf(), NpcValueSource.constant(0.0F), 10, 0, "", List.of(),
                                false), use("slam"), marker("pull_slam")),
                rule(on(NpcCombatTriggerType.ON_ADD_DIED), List.of(), counter("adds_lost"), marker("add_died")),
                cooled(rule(interval(2.0F), List.of(new NpcCombatCondition(new NpcValueSource(
                                NpcValueSourceType.COUNTER_VALUE, 0.0F, 0.0F, 0, "adds_lost"),
                                NpcCombatComparator.GREATER_EQUAL, NpcValueSource.constant(2.0F), false)),
                        new NpcCombatAction(NpcCombatActionType.APPLY_STATUS, NpcTargetSelector.ALL_IN_RANGE,
                                NpcCombatPlacement.atSelf(), NpcValueSource.constant(0.0F), 0, 0, "", List.of(
                                new NpcAttackEffect("minecraft:weakness", 5.0F, 0)), false), marker("weaken")), 6.0F),
                rule(on(NpcCombatTriggerType.ON_ALL_ADDS_DEAD), List.of(), go("final"), marker("adds_dead"))))
                .withGraphPosition(0, 260);

        NpcCombatPlacement blast = new NpcCombatPlacement(NpcPlacementCentre.TARGET, NpcPlacementShape.AT_CENTRE, 0.0F,
                2.5F, 1, 0, 0);
        NpcCombatPhase finalStand = NpcCombatPhase.create("final", "Final stand").withRules(List.of(
                once(rule(on(NpcCombatTriggerType.ON_PHASE_ENTERED), List.of(), self(NpcCombatActionType.HEAL, 30.0F, 0),
                        self(NpcCombatActionType.SHIELD, 20.0F, 100), self(NpcCombatActionType.ENRAGE, 2.0F, 400),
                        text(NpcCombatActionType.BOSS_BAR, "The Tyrant: Final Stand"),
                        text(NpcCombatActionType.SOUND, "minecraft:entity.ender_dragon.growl"), marker("final"))),
                rule(interval(0.7F), List.of(distance(NpcCombatComparator.LESS_EQUAL, 3.5F)), use("cleave")),
                rule(interval(2.5F), List.of(),
                        new NpcCombatAction(NpcCombatActionType.TELEGRAPH, NpcTargetSelector.PRIMARY, blast,
                                NpcValueSource.constant(0.0F), 20, 0, "minecraft:flame", List.of(), false),
                        new NpcCombatAction(NpcCombatActionType.EXPLOSION, NpcTargetSelector.PRIMARY, blast,
                                NpcValueSource.constant(7.0F), 0, 20, "", List.of(), false), marker("blast")),
                rule(interval(4.0F), List.of(), use("starfall")),
                rule(interval(6.0F), List.of(), new NpcCombatAction(NpcCombatActionType.BUFF_SELF,
                        NpcTargetSelector.SELF, NpcCombatPlacement.atSelf(), NpcValueSource.constant(0.0F), 0, 0, "",
                        List.of(new NpcAttackEffect("minecraft:speed", 4.0F, 1)), false),
                        new NpcCombatAction(NpcCombatActionType.CLEANSE, NpcTargetSelector.SELF,
                                NpcCombatPlacement.atSelf(), NpcValueSource.constant(0.0F), 0, 0, "", List.of(), false),
                        marker("buff"))))
                .withGraphPosition(320, 260);

        List<NpcPhaseSwitch> switches = new ArrayList<>();
        switches.add(new NpcPhaseSwitch("brawler", onTimer("barrage_due"), List.of(), "barrage"));
        switches.add(new NpcPhaseSwitch("brawler", hpCrosses(50.0F), List.of(), "summoner"));
        switches.add(new NpcPhaseSwitch("barrage", hpCrosses(50.0F), List.of(), "summoner"));
        switches.add(new NpcPhaseSwitch("summoner", hpCrosses(20.0F), List.of(), "final"));
        return NpcAdvancedCombat.defaults().withEnabled(true).withEngagementRadius(32.0F)
                .withAttackLibrary(List.of(cleave, slam, firebolt, volley, beam, starfall))
                .withPhases(List.of(brawler, barrage, summoner, finalStand)).withStartPhaseId("brawler")
                .withSharedRules(shared).withPhaseSwitches(switches);
    }

    static NpcCombatAttack attack(String name, NpcCombatAttackKind kind, float damage, float range,
                                          float speed, String item, int count, float spread,
                                          List<NpcAttackEffect> effects, NpcCombatPlacement placement) {
        return new NpcCombatAttack(name, kind, damage, range, speed, item, false, false, count, spread, effects,
                placement);
    }

    static NpcCombatRule rule(NpcCombatTrigger trigger, List<NpcCombatCondition> conditions,
                                      NpcCombatAction... actions) {
        return new NpcCombatRule(trigger, conditions, List.of(actions), 0.0F, false, 0, 0);
    }

    static NpcCombatRule once(NpcCombatRule rule) {
        return new NpcCombatRule(rule.trigger(), rule.conditions(), rule.actions(), 0.0F, true, 0, 0);
    }

    static NpcCombatRule cooled(NpcCombatRule rule, float seconds) {
        return new NpcCombatRule(rule.trigger(), rule.conditions(), rule.actions(), seconds, false, 0, 0);
    }

    static NpcCombatTrigger on(NpcCombatTriggerType type) {
        return new NpcCombatTrigger(type, 0.0F, 0.0F, "");
    }

    static NpcCombatTrigger interval(float seconds) {
        return new NpcCombatTrigger(NpcCombatTriggerType.INTERVAL, seconds, 0.0F, "");
    }

    static NpcCombatTrigger onTimer(String key) {
        return new NpcCombatTrigger(NpcCombatTriggerType.ON_TIMER_ELAPSED, 0.0F, 0.0F, key);
    }

    static NpcCombatTrigger hpCrosses(float percent) {
        return new NpcCombatTrigger(NpcCombatTriggerType.ON_HP_CROSSES, 0.0F, percent, "");
    }

    static NpcCombatCondition distance(NpcCombatComparator comparator, float blocks) {
        return new NpcCombatCondition(new NpcValueSource(NpcValueSourceType.DISTANCE_TO_TARGET, 0.0F, 0.0F, 0, ""),
                comparator, NpcValueSource.constant(blocks), false);
    }

    static NpcCombatCondition flagIs(String key, float value) {
        return new NpcCombatCondition(new NpcValueSource(NpcValueSourceType.FLAG_VALUE, 0.0F, 0.0F, 0, key),
                NpcCombatComparator.EQUAL, NpcValueSource.constant(value), false);
    }

    static NpcCombatCondition hostilesNear(int radius, float atLeast) {
        return new NpcCombatCondition(new NpcValueSource(NpcValueSourceType.HOSTILES_IN_RADIUS, 0.0F, 0.0F, radius, ""),
                NpcCombatComparator.GREATER_EQUAL, NpcValueSource.constant(atLeast), false);
    }

    static NpcCombatAction use(String attack) {
        return new NpcCombatAction(NpcCombatActionType.USE_ATTACK, NpcTargetSelector.PRIMARY,
                NpcCombatPlacement.atTarget(), NpcValueSource.constant(0.0F), 0, 0, attack, List.of(), false);
    }

    static NpcCombatAction chase() {
        return new NpcCombatAction(NpcCombatActionType.MOVE_TO, NpcTargetSelector.PRIMARY, NpcCombatPlacement.atTarget(),
                NpcValueSource.constant(0.0F), 0, 0, "", List.of(), false);
    }

    static NpcCombatAction text(NpcCombatActionType type, String arg) {
        return new NpcCombatAction(type, NpcTargetSelector.SELF, NpcCombatPlacement.atSelf(),
                NpcValueSource.constant(0.0F), 0, 0, arg, List.of(), false);
    }

    static NpcCombatAction marker(String what) {
        return text(NpcCombatActionType.CUSTOM_EVENT, EVENT + what);
    }

    static NpcCombatAction go(String phaseId) {
        return text(NpcCombatActionType.GO_TO_PHASE, phaseId);
    }

    static NpcCombatAction timer(String key, int ticks) {
        return new NpcCombatAction(NpcCombatActionType.START_TIMER, NpcTargetSelector.SELF, NpcCombatPlacement.atSelf(),
                NpcValueSource.constant(0.0F), ticks, 0, key, List.of(), false);
    }

    static NpcCombatAction flag(NpcCombatActionType type, String key, float value) {
        return new NpcCombatAction(type, NpcTargetSelector.SELF, NpcCombatPlacement.atSelf(),
                NpcValueSource.constant(value), 0, 0, key, List.of(), false);
    }

    static NpcCombatAction counter(String key) {
        return new NpcCombatAction(NpcCombatActionType.INC_COUNTER, NpcTargetSelector.SELF, NpcCombatPlacement.atSelf(),
                NpcValueSource.constant(1.0F), 0, 0, key, List.of(), false);
    }

    static NpcCombatAction self(NpcCombatActionType type, float amount, int ticks) {
        return new NpcCombatAction(type, NpcTargetSelector.SELF, NpcCombatPlacement.atSelf(),
                NpcValueSource.constant(amount), ticks, 0, "", List.of(), false);
    }

    static NpcCombatAction all(NpcCombatActionType type, float amount) {
        return new NpcCombatAction(type, NpcTargetSelector.ALL_IN_RANGE, NpcCombatPlacement.atSelf(),
                NpcValueSource.constant(amount), 0, 0, "", List.of(), false);
    }

    static NpcCombatAction nav(String mode, int height, int ticks) {
        return new NpcCombatAction(NpcCombatActionType.SWITCH_NAV_MODE, NpcTargetSelector.SELF,
                NpcCombatPlacement.atSelf(), NpcValueSource.constant(height), ticks, 0, mode, List.of(), true);
    }
}
