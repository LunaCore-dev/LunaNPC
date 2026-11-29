package net.lunacore.luna_npc.combat.advanced;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.lunacore.luna_npc.api.NpcAdvancedCombat;
import net.lunacore.luna_npc.api.NpcAlliance;
import net.lunacore.luna_npc.api.NpcCombatAction;
import net.lunacore.luna_npc.api.NpcCombatActionType;
import net.lunacore.luna_npc.api.NpcCombatAttack;
import net.lunacore.luna_npc.api.NpcCombatAttackKind;
import net.lunacore.luna_npc.api.NpcCombatPhase;
import net.lunacore.luna_npc.api.NpcCombatRule;
import net.lunacore.luna_npc.api.NpcCombatTrigger;
import net.lunacore.luna_npc.api.NpcPhaseSwitch;
import net.lunacore.luna_npc.api.NpcTargetSelector;
import net.lunacore.luna_npc.alliance.NpcAllianceManager;
import net.lunacore.luna_npc.combat.NpcCombatController;
import net.lunacore.luna_npc.entity.NpcEntity;

// One NPC's advanced-combat brain: targeting, the active phase's safety net, rules, phase switches and runtime state.
public final class AdvancedCombatEngine {

    private static final int ENGAGEMENT_REFRESH_TICKS = 5;
    private static final int DAMAGE_BURST_WINDOW_TICKS = 20;
    private static final int MAX_SUMMONS = 64;

    private final NpcEntity npc;
    private final NpcCombatController controller;

    private ServerLevel level;
    private boolean inCombat;
    private int combatStartTick;
    private int lastHitTick;
    private float prevHpPercent = 100.0F;

    private final Map<String, Float> flags = new HashMap<>();
    private final Map<String, Float> counters = new HashMap<>();
    private final Map<String, Integer> timers = new HashMap<>();
    private final List<UUID> summons = new ArrayList<>();
    private final java.util.Set<String> warnedSummons = new java.util.HashSet<>();
    private final List<Scheduled> scheduled = new ArrayList<>();
    private final List<Telegraph> telegraphs = new ArrayList<>();
    private final List<Hazard> hazards = new ArrayList<>();
    private final Map<UUID, Float> damageByAttacker = new HashMap<>();

    private int shieldTicks;
    private float shieldAmount;
    private int invulnTicks;
    private int guardTicks;
    private float guardReduction;
    private int untargetableTicks;
    private int enrageTicks;
    private float enrageDamageMultiplier = 1.0F;
    private int castingUntilTick;

    private List<LivingEntity> engaged = List.of();
    private List<LivingEntity> hostiles = List.of();
    private List<LivingEntity> players = List.of();
    private java.util.Set<UUID> ignored = java.util.Set.of();

    private NpcAdvancedCombat syncedAdvanced;
    private RuleSlot[] ruleSlots = new RuleSlot[0];
    private String activePhaseId = "";
    private String pendingPhaseId;

    // Events raised while the rules run land in the next tick's set, so a rule's own kill or summon still fires.
    private java.util.EnumSet<TickEvent> events = java.util.EnumSet.noneOf(TickEvent.class);
    private java.util.EnumSet<TickEvent> nextEvents = java.util.EnumSet.noneOf(TickEvent.class);
    private boolean evaluating;
    private LivingEntity watchedTarget;
    private boolean watchedSwinging;
    private boolean watchedUsingItem;
    private final java.util.Set<String> elapsedTimers = new java.util.HashSet<>();
    private final List<int[]> damageBurstLog = new ArrayList<>();

    public AdvancedCombatEngine(NpcEntity npc, NpcCombatController controller) {
        this.npc = npc;
        this.controller = controller;
    }

    NpcEntity npc() {
        return npc;
    }

    ServerLevel level() {
        return level;
    }

    RandomSource random() {
        return npc.getRandom();
    }

    // ---- Main tick ----

    public void tick() {
        if (!(npc.level() instanceof ServerLevel serverLevel)) {
            return;
        }
        level = serverLevel;
        NpcAdvancedCombat advanced = npc.combatSettings().advanced();
        syncRules(advanced);
        if ((npc.tickCount + npc.getId()) % ENGAGEMENT_REFRESH_TICKS == 0) {
            refreshEngagement(advanced.engagementRadius());
        }
        LivingEntity primary = updatePrimaryTarget(advanced);
        applyPendingPhase(advanced);
        primary = tickSafetyNet(advanced, primary);
        watchTargetActions(primary);
        CombatContext ctx = new CombatContext(this, primary);
        evaluating = true;
        evaluateRules(ctx);
        evaluatePhaseSwitches(advanced, ctx);
        runScheduled();
        tickHazards();
        tickTelegraphs();
        tickTimers();
        tickTemporaryStates();
        tickUntargetable();
        pruneSummons();
        if (primary != null && !npc.navigation().isScripted()) {
            faceEntity(primary);
        }
        prevHpPercent = hpPercent();
        evaluating = false;
        java.util.EnumSet<TickEvent> consumed = events;
        consumed.clear();
        events = nextEvents;
        nextEvents = consumed;
    }

    private void syncRules(NpcAdvancedCombat advanced) {
        if (advanced == syncedAdvanced) {
            return;
        }
        syncedAdvanced = advanced;
        List<RuleSlot> slots = new ArrayList<>();
        for (NpcCombatRule rule : advanced.sharedRules()) {
            slots.add(new RuleSlot(rule, ""));
        }
        for (NpcCombatPhase phase : advanced.phases()) {
            for (NpcCombatRule rule : phase.rules()) {
                slots.add(new RuleSlot(rule, phase.id()));
            }
        }
        ruleSlots = slots.toArray(new RuleSlot[0]);
        if (advanced.phase(activePhaseId) == null) {
            activePhaseId = advanced.startPhaseId();
        }
        if (pendingPhaseId != null && advanced.phase(pendingPhaseId) == null) {
            pendingPhaseId = null;
        }
    }

    private void refreshEngagement(double radius) {
        double radiusSq = radius * radius;
        AABB box = npc.getBoundingBox().inflate(radius);
        List<LivingEntity> found = level.getEntitiesOfClass(LivingEntity.class, box,
                other -> other != npc && other.isAlive() && npc.distanceToSqr(other) <= radiusSq);
        NpcAllianceManager alliances = NpcAllianceManager.get(level.getServer());
        java.util.Set<String> mine = alliances.alliancesOf(npc);
        List<LivingEntity> engagedList = new ArrayList<>();
        List<LivingEntity> hostileList = new ArrayList<>();
        List<LivingEntity> playerList = new ArrayList<>();
        for (LivingEntity candidate : found) {
            // Creative/spectator players are out of the fight entirely, exactly as simple combat treats
            // them — so they never count toward targets, hostiles, players or the surrounded/burst scans.
            if (NpcCombatController.isIgnoredPlayer(candidate)) {
                continue;
            }
            engagedList.add(candidate);
            if (candidate instanceof Player player) {
                playerList.add(player);
            }
            if (alliances.classify(mine, alliances.alliancesOf(candidate)) == NpcAlliance.Relation.ENEMY) {
                hostileList.add(candidate);
            }
        }
        engaged = engagedList;
        hostiles = hostileList;
        players = playerList;
        java.util.Set<UUID> inRange = new java.util.HashSet<>();
        java.util.Set<UUID> stillIgnored = new java.util.HashSet<>();
        for (LivingEntity candidate : engagedList) {
            inRange.add(candidate.getUUID());
            if (controller.isGivenUp(candidate)) {
                stillIgnored.add(candidate.getUUID());
            }
        }
        controller.markGrudgesOutsideRange(inRange);
        ignored = stillIgnored;
    }

    private LivingEntity updatePrimaryTarget(NpcAdvancedCombat advanced) {
        LivingEntity current = controller.target();
        boolean valid = current != null && current.isAlive() && !current.isRemoved()
                && current.level() == level && withinEngagement(current)
                && !NpcCombatController.isIgnoredPlayer(current) && !isReplacedPlayer(current);
        if (current != null && !valid) {
            controller.disengage();
            current = null;
            raise(TickEvent.TARGET_LOST);
        }
        if (current == null) {
            LivingEntity nearest = nearestEligibleHostile();
            if (nearest != null) {
                controller.engage(nearest);
                current = nearest;
                raise(TickEvent.TARGET_ACQUIRED);
            }
        }
        boolean nowInCombat = current != null;
        if (nowInCombat && !inCombat) {
            inCombat = true;
            combatStartTick = npc.tickCount;
            prevHpPercent = hpPercent();
            raise(TickEvent.COMBAT_START);
            raise(TickEvent.PHASE_ENTERED);
            for (RuleSlot slot : ruleSlots) {
                slot.firedOnce = false;
            }
        } else if (!nowInCombat && inCombat) {
            endFight(advanced);
        }
        return current;
    }

    // Everything that only lives for one fight resets once it is over, so the next one starts fresh.
    private void endFight(NpcAdvancedCombat advanced) {
        inCombat = false;
        activePhaseId = advanced.startPhaseId();
        pendingPhaseId = null;
        flags.clear();
        counters.clear();
        timers.clear();
        damageByAttacker.clear();
    }

    // After a respawn the server replaces a player's entity; the old instance would pin the NPC forever.
    private boolean isReplacedPlayer(LivingEntity candidate) {
        return candidate instanceof Player
                && level.getServer().getPlayerList().getPlayer(candidate.getUUID()) != candidate;
    }

    private void applyPendingPhase(NpcAdvancedCombat advanced) {
        if (pendingPhaseId == null) {
            return;
        }
        String next = pendingPhaseId;
        pendingPhaseId = null;
        if (!next.equals(activePhaseId) && advanced.phase(next) != null) {
            activePhaseId = next;
            raise(TickEvent.PHASE_ENTERED);
        }
    }

    // The active phase's safety net: a target that stayed unreachable for its seconds is ignored.
    private LivingEntity tickSafetyNet(NpcAdvancedCombat advanced, LivingEntity primary) {
        if (primary == null) {
            return null;
        }
        double reach = strikeReach(advanced);
        int stuckTicks = controller.chaseProgress().update(npc, primary,
                npc.hasLineOfSight(primary) && npc.distanceTo(primary) <= reach, reach);
        NpcCombatPhase phase = advanced.phase(activePhaseId);
        if (phase == null || !phase.safetyNetOn() || stuckTicks < phase.safetyNetSeconds() * 20) {
            return primary;
        }
        ignoreTarget();
        return null;
    }

    // Only melee has a short reach; projectiles, beams and blasts land anywhere in the bubble the NPC can see.
    // The farthest the NPC can hit from: unlimited with any non-melee attack (or none defined), else its longest melee reach.
    private static double strikeReach(NpcAdvancedCombat advanced) {
        if (advanced.attackLibrary().isEmpty()) {
            return Double.MAX_VALUE;
        }
        double reach = 0.0;
        for (NpcCombatAttack attack : advanced.attackLibrary()) {
            if (attack.kind() != NpcCombatAttackKind.MELEE) {
                return Double.MAX_VALUE;
            }
            reach = Math.max(reach, Math.max(1.0, attack.range()));
        }
        return reach;
    }

    private boolean withinEngagement(LivingEntity entity) {
        double radius = npc.combatSettings().advanced().engagementRadius();
        return npc.distanceToSqr(entity) <= radius * radius;
    }

    // The nearest hostile the NPC has not given up on; used to pick a new primary target.
    private LivingEntity nearestEligibleHostile() {
        LivingEntity best = null;
        double bestSq = Double.MAX_VALUE;
        for (LivingEntity candidate : hostiles) {
            double distSq = npc.distanceToSqr(candidate);
            if (distSq < bestSq && candidate.isAlive() && !candidate.isRemoved()
                    && !ignored.contains(candidate.getUUID())) {
                best = candidate;
                bestSq = distSq;
            }
        }
        return best;
    }

    private LivingEntity nearestHostile() {
        LivingEntity best = null;
        double bestSq = Double.MAX_VALUE;
        for (LivingEntity candidate : hostiles) {
            double distSq = npc.distanceToSqr(candidate);
            if (distSq < bestSq) {
                best = candidate;
                bestSq = distSq;
            }
        }
        return best;
    }

    // ---- Rule evaluation ----

    private void evaluateRules(CombatContext ctx) {
        for (RuleSlot slot : ruleSlots) {
            if (slot.cooldownTicks > 0) {
                slot.cooldownTicks--;
            }
            if (!slot.phaseId.isEmpty() && !slot.phaseId.equals(activePhaseId)) {
                continue;
            }
            NpcCombatRule rule = slot.rule;
            if (slot.cooldownTicks > 0 || (rule.once() && slot.firedOnce)) {
                continue;
            }
            if (!triggerFires(rule.trigger(), ctx) || !CombatValueEvaluator.allMatch(rule.conditions(), ctx)) {
                continue;
            }
            executeRule(rule, ctx);
            slot.firedOnce = true;
            slot.cooldownTicks = Math.max(1, Mth.ceil(rule.cooldownSeconds() * 20.0F));
        }
    }

    // The first matching switch line picks the next phase, from the next tick; lines only apply in a fight.
    private void evaluatePhaseSwitches(NpcAdvancedCombat advanced, CombatContext ctx) {
        if (!inCombat) {
            return;
        }
        for (NpcPhaseSwitch line : advanced.phaseSwitches()) {
            if ((line.fromAnyPhase() || line.fromPhaseId().equals(activePhaseId))
                    && !line.toPhaseId().equals(activePhaseId)
                    && triggerFires(line.trigger(), ctx) && CombatValueEvaluator.allMatch(line.conditions(), ctx)) {
                goToPhase(line.toPhaseId());
                return;
            }
        }
    }

    private boolean triggerFires(NpcCombatTrigger trigger, CombatContext ctx) {
        return switch (trigger.type()) {
            case ALWAYS -> true;
            case INTERVAL -> {
                int period = Math.max(1, Mth.ceil(trigger.seconds() * 20.0F));
                yield inCombat && (npc.tickCount - combatStartTick) % period == 0;
            }
            case ON_COMBAT_START -> events.contains(TickEvent.COMBAT_START);
            case ON_HP_CROSSES -> prevHpPercent > trigger.threshold() && hpPercent() <= trigger.threshold();
            case ON_TOOK_DAMAGE -> events.contains(TickEvent.TOOK_DAMAGE);
            case ON_DEALT_DAMAGE -> events.contains(TickEvent.DEALT_DAMAGE);
            case ON_KILLED_TARGET -> events.contains(TickEvent.KILLED_TARGET);
            case ON_ADD_DIED -> events.contains(TickEvent.ADD_DIED);
            case ON_ALL_ADDS_DEAD -> events.contains(TickEvent.ALL_ADDS_DEAD);
            case ON_TARGET_ACQUIRED -> events.contains(TickEvent.TARGET_ACQUIRED);
            case ON_TARGET_LOST -> events.contains(TickEvent.TARGET_LOST);
            case ON_TIMER_ELAPSED -> elapsedTimers.contains(trigger.key());
            case ON_INTERRUPTED -> events.contains(TickEvent.INTERRUPTED);
            case ON_TARGET_ACTION -> events.contains(TickEvent.TARGET_ACTION);
            case ON_STATUS_APPLIED -> events.contains(TickEvent.STATUS_APPLIED);
            case ON_SURROUNDED -> hostiles.size() >= trigger.threshold();
            case ON_DAMAGE_BURST -> damageInWindow() >= trigger.threshold();
            case ON_ENRAGE_TIMER -> {
                int at = Math.max(1, Mth.ceil(trigger.seconds() * 20.0F));
                yield inCombat && npc.tickCount - combatStartTick == at;
            }
            case ON_PHASE_ENTERED -> events.contains(TickEvent.PHASE_ENTERED);
        };
    }

    private void executeRule(NpcCombatRule rule, CombatContext ctx) {
        int cumulativeDelay = 0;
        for (NpcCombatAction action : rule.actions()) {
            if (action.type() == NpcCombatActionType.WAIT) {
                cumulativeDelay += action.durationTicks();
                continue;
            }
            int total = cumulativeDelay + action.delayTicks();
            if (total <= 0) {
                CombatActionExecutor.execute(action, ctx, this);
            } else {
                scheduled.add(new Scheduled(action, targetId(ctx.primaryTarget), npc.tickCount + total));
                castingUntilTick = Math.max(castingUntilTick, npc.tickCount + total);
            }
        }
    }

    private void runScheduled() {
        if (scheduled.isEmpty()) {
            return;
        }
        List<Scheduled> due = new ArrayList<>();
        scheduled.removeIf(entry -> {
            if (entry.fireTick <= npc.tickCount) {
                due.add(entry);
                return true;
            }
            return false;
        });
        for (Scheduled entry : due) {
            LivingEntity target = controller.target();
            if (entry.targetId != null && level.getEntity(entry.targetId) instanceof LivingEntity living
                    && living.isAlive()) {
                target = living;
            }
            CombatActionExecutor.execute(entry.action, new CombatContext(this, target), this);
        }
    }

    // ---- Target selection (used by the action executor) ----

    List<LivingEntity> resolveTargets(NpcTargetSelector selector, LivingEntity primary) {
        return switch (selector) {
            case PRIMARY -> primary != null ? List.of(primary) : List.of();
            case SELF -> List.of(npc);
            case ALL_IN_RANGE, EACH -> new ArrayList<>(hostiles);
            case ALL_PLAYERS -> new ArrayList<>(players);
            case NEAREST -> singletonOrEmpty(nearestHostile());
            case FARTHEST -> singletonOrEmpty(extremeHostile(false, false));
            case LOWEST_HP -> singletonOrEmpty(extremeHostile(true, true));
            case HIGHEST_DAMAGE -> singletonOrEmpty(highestDamageHostile(primary));
            case RANDOM -> hostiles.isEmpty() ? List.of()
                    : List.of(hostiles.get(random().nextInt(hostiles.size())));
        };
    }

    private List<LivingEntity> singletonOrEmpty(LivingEntity entity) {
        return entity == null ? List.of() : List.of(entity);
    }

    private LivingEntity extremeHostile(boolean byHealth, boolean lowest) {
        LivingEntity best = null;
        double bestValue = lowest ? Double.MAX_VALUE : -Double.MAX_VALUE;
        for (LivingEntity candidate : hostiles) {
            double value = byHealth ? candidate.getHealth() : npc.distanceToSqr(candidate);
            if (lowest ? value < bestValue : value > bestValue) {
                best = candidate;
                bestValue = value;
            }
        }
        return best;
    }

    private LivingEntity highestDamageHostile(LivingEntity fallback) {
        LivingEntity best = null;
        float bestDamage = -1.0F;
        for (LivingEntity candidate : hostiles) {
            float dealt = damageByAttacker.getOrDefault(candidate.getUUID(), 0.0F);
            if (dealt > bestDamage) {
                best = candidate;
                bestDamage = dealt;
            }
        }
        return best != null ? best : fallback;
    }

    // ---- Value sources scoped to the engagement bubble ----

    int countHostilesInRadius(int radius) {
        return countWithin(hostiles, radius);
    }

    int countPlayersInRadius(int radius) {
        return countWithin(players, radius);
    }

    private int countWithin(List<LivingEntity> list, int radius) {
        if (radius <= 0) {
            return list.size();
        }
        double radiusSq = (double) radius * radius;
        int count = 0;
        for (LivingEntity entity : list) {
            if (npc.distanceToSqr(entity) <= radiusSq) {
                count++;
            }
        }
        return count;
    }

    int summonsAlive() {
        return summons.size();
    }

    int playersInEngagement() {
        return players.size();
    }

    float secondsInCombat() {
        return inCombat ? (npc.tickCount - combatStartTick) / 20.0F : 0.0F;
    }

    float secondsSinceHit() {
        return (npc.tickCount - lastHitTick) / 20.0F;
    }

    float flag(String key) {
        return flags.getOrDefault(key, 0.0F);
    }

    float counter(String key) {
        return counters.getOrDefault(key, 0.0F);
    }

    List<LivingEntity> hostiles() {
        return hostiles;
    }

    List<LivingEntity> engaged() {
        return engaged;
    }

    private float hpPercent() {
        double max = npc.lunaMaxHealth();
        return max <= 0.0 ? 0.0F : (float) (npc.lunaHealth() / max * 100.0);
    }

    // ---- State mutators (called by the action executor) ----

    void setFlag(String key, float value) {
        if (!key.isEmpty()) {
            flags.put(key, value);
        }
    }

    void clearFlag(String key) {
        flags.remove(key);
    }

    void incCounter(String key, float delta) {
        if (!key.isEmpty()) {
            counters.merge(key, delta, Float::sum);
        }
    }

    void startTimer(String key, int ticks) {
        if (!key.isEmpty()) {
            timers.put(key, Math.max(1, ticks));
        }
    }

    void addSummon(UUID uuid) {
        if (summons.size() < MAX_SUMMONS) {
            summons.add(uuid);
        }
    }

    // True the first time a given summon id trips a warning this fight, so a boss summoning every few
    // seconds logs the advisory once instead of spamming the console.
    boolean shouldWarnSummon(String id) {
        return warnedSummons.add(id);
    }

    void addTelegraph(List<net.minecraft.world.phys.Vec3> points, double radius, int ticks, String particleId) {
        telegraphs.add(new Telegraph(points, radius, Math.max(1, ticks), particleId));
    }

    void addHazard(List<net.minecraft.world.phys.Vec3> points, double radius, int ticks, float damagePerTick,
                   java.util.List<net.lunacore.luna_npc.api.NpcAttackEffect> effects) {
        hazards.add(new Hazard(points, radius, Math.max(1, ticks), damagePerTick, effects));
    }

    void grantShield(float amount, int ticks) {
        shieldAmount = amount;
        shieldTicks = Math.max(1, ticks);
    }

    void grantInvuln(int ticks) {
        invulnTicks = Math.max(1, ticks);
    }

    void grantGuard(float reduction, int ticks) {
        guardReduction = Mth.clamp(reduction, 0.0F, 1.0F);
        guardTicks = Math.max(1, ticks);
    }

    void grantUntargetable(int ticks) {
        untargetableTicks = Math.max(1, ticks);
    }

    void enrage(float damageMultiplier, int ticks) {
        enrageDamageMultiplier = Math.max(0.0F, damageMultiplier);
        enrageTicks = Math.max(1, ticks);
    }

    float enrageDamageMultiplier() {
        return enrageTicks > 0 ? enrageDamageMultiplier : 1.0F;
    }

    void switchAggro(LivingEntity newTarget) {
        if (newTarget != null && newTarget != npc) {
            controller.engage(newTarget);
        }
    }

    // Leaves everyone in the fight alone, like a give-up, so the next tick doesn't pick them right back up.
    void endCombat() {
        LivingEntity current = controller.target();
        java.util.Set<UUID> nowIgnored = new java.util.HashSet<>(ignored);
        for (LivingEntity hostile : hostiles) {
            controller.giveUpOn(hostile);
            nowIgnored.add(hostile.getUUID());
        }
        if (current != null) {
            controller.giveUpOn(current);
            nowIgnored.add(current.getUUID());
            raise(TickEvent.TARGET_LOST);
        }
        controller.disengage();
        ignored = nowIgnored;
        scheduled.clear();
    }

    // Drops the primary target until it moves away from where it is or hits the NPC.
    void ignoreTarget() {
        LivingEntity current = controller.target();
        if (current == null) {
            return;
        }
        controller.ignoreTarget();
        java.util.Set<UUID> nowIgnored = new java.util.HashSet<>(ignored);
        nowIgnored.add(current.getUUID());
        ignored = nowIgnored;
        raise(TickEvent.TARGET_LOST);
    }

    // Queues a switch to that phase for the next tick; false when there is no such phase.
    public boolean goToPhase(String phaseId) {
        if (phaseId == null || npc.combatSettings().advanced().phase(phaseId) == null) {
            return false;
        }
        pendingPhaseId = phaseId;
        return true;
    }

    public String activePhaseId() {
        NpcAdvancedCombat advanced = npc.combatSettings().advanced();
        return advanced.phase(activePhaseId) != null ? activePhaseId : advanced.startPhaseId();
    }

    float secondsTargetUnreachable() {
        return controller.target() == null ? 0.0F : controller.chaseProgress().ticksWithoutProgress() / 20.0F;
    }

    NpcCombatController controller() {
        return controller;
    }

    // ---- Event hooks (called from the entity / controller) ----

    public void onTookDamage(float amount, LivingEntity attacker) {
        lastHitTick = npc.tickCount;
        raise(TickEvent.TOOK_DAMAGE);
        damageBurstLog.add(new int[]{npc.tickCount, Mth.ceil(amount)});
        if (attacker != null) {
            damageByAttacker.merge(attacker.getUUID(), amount, Float::sum);
        }
        if (npc.tickCount < castingUntilTick) {
            raise(TickEvent.INTERRUPTED);
        }
    }

    public void onDealtDamage(LivingEntity victim) {
        raise(TickEvent.DEALT_DAMAGE);
        if (victim != null && (victim.isDeadOrDying() || victim.isRemoved())) {
            raise(TickEvent.KILLED_TARGET);
        }
    }

    // Incoming damage passed through the active defensive buffs. Full block (invuln) returns 0.
    public float mitigate(float amount) {
        if (invulnTicks > 0) {
            return 0.0F;
        }
        float result = amount;
        if (guardTicks > 0) {
            result *= (1.0F - guardReduction);
        }
        if (shieldTicks > 0 && shieldAmount > 0.0F) {
            float absorbed = Math.min(shieldAmount, result);
            shieldAmount -= absorbed;
            result -= absorbed;
            if (shieldAmount <= 0.0F) {
                shieldTicks = 0;
            }
        }
        return result;
    }

    public boolean isInvulnerable() {
        return invulnTicks > 0;
    }

    public boolean isUntargetable() {
        return untargetableTicks > 0;
    }

    // ---- Per-tick upkeep ----

    private void tickHazards() {
        if (hazards.isEmpty()) {
            return;
        }
        hazards.removeIf(hazard -> {
            hazard.tick(this);
            return --hazard.ticksRemaining <= 0;
        });
    }

    private void tickTelegraphs() {
        if (telegraphs.isEmpty()) {
            return;
        }
        telegraphs.removeIf(telegraph -> {
            telegraph.tick(this);
            return --telegraph.ticksRemaining <= 0;
        });
    }

    private void tickTimers() {
        elapsedTimers.clear();
        if (timers.isEmpty()) {
            return;
        }
        timers.entrySet().removeIf(entry -> {
            int left = entry.getValue() - 1;
            if (left <= 0) {
                elapsedTimers.add(entry.getKey());
                return true;
            }
            entry.setValue(left);
            return false;
        });
    }

    private void tickTemporaryStates() {
        if (shieldTicks > 0) {
            shieldTicks--;
        }
        if (invulnTicks > 0) {
            invulnTicks--;
        }
        if (guardTicks > 0) {
            guardTicks--;
        }
        if (enrageTicks > 0) {
            enrageTicks--;
        }
        damageBurstLog.removeIf(entry -> npc.tickCount - entry[0] > DAMAGE_BURST_WINDOW_TICKS);
    }

    private void tickUntargetable() {
        if (untargetableTicks <= 0) {
            return;
        }
        untargetableTicks--;
        for (LivingEntity candidate : engaged) {
            if (candidate instanceof net.minecraft.world.entity.Mob mob && mob.getTarget() == npc) {
                mob.setTarget(null);
            }
        }
    }

    private void pruneSummons() {
        if (summons.isEmpty()) {
            return;
        }
        int before = summons.size();
        summons.removeIf(uuid -> {
            net.minecraft.world.entity.Entity entity = level.getEntity(uuid);
            return entity == null || !entity.isAlive();
        });
        if (summons.size() < before) {
            raise(TickEvent.ADD_DIED);
            if (summons.isEmpty()) {
                raise(TickEvent.ALL_ADDS_DEAD);
            }
        }
    }

    private float damageInWindow() {
        float total = 0.0F;
        for (int[] entry : damageBurstLog) {
            if (npc.tickCount - entry[0] <= DAMAGE_BURST_WINDOW_TICKS) {
                total += entry[1];
            }
        }
        return total;
    }

    private void raise(TickEvent event) {
        (evaluating ? nextEvents : events).add(event);
    }

    // The primary target starting a swing or an item use (bow draw, shield, eating) counts as it acting.
    private void watchTargetActions(LivingEntity primary) {
        if (primary == null) {
            watchedTarget = null;
            return;
        }
        boolean swinging = primary.isSwinging();
        boolean usingItem = primary.isUsingItem();
        if (primary == watchedTarget && ((swinging && !watchedSwinging) || (usingItem && !watchedUsingItem))) {
            raise(TickEvent.TARGET_ACTION);
        }
        watchedTarget = primary;
        watchedSwinging = swinging;
        watchedUsingItem = usingItem;
    }

    public void onStatusApplied() {
        raise(TickEvent.STATUS_APPLIED);
    }

    private enum TickEvent {
        COMBAT_START, TARGET_ACQUIRED, TARGET_LOST, TOOK_DAMAGE, DEALT_DAMAGE, KILLED_TARGET, ADD_DIED, ALL_ADDS_DEAD, INTERRUPTED, TARGET_ACTION, STATUS_APPLIED, PHASE_ENTERED
    }

    private void faceEntity(LivingEntity entity) {
        double dx = entity.getX() - npc.getX();
        double dz = entity.getZ() - npc.getZ();
        float yaw = (float) (Mth.atan2(dz, dx) * (180.0 / Math.PI)) - 90.0F;
        npc.setYRot(yaw);
        npc.setYBodyRot(yaw);
        npc.setYHeadRot(yaw);
    }

    private UUID targetId(LivingEntity target) {
        return target == null ? null : target.getUUID();
    }

    // ---- Runtime-only records for scheduled work and lingering effects ----

    private record Scheduled(NpcCombatAction action, UUID targetId, int fireTick) {
    }

    // One rule with its runtime state; phaseId is "" for a rule shared by every phase.
    private static final class RuleSlot {
        final NpcCombatRule rule;
        final String phaseId;
        int cooldownTicks;
        boolean firedOnce;

        RuleSlot(NpcCombatRule rule, String phaseId) {
            this.rule = rule;
            this.phaseId = phaseId;
        }
    }

    private static final class Telegraph {
        final List<net.minecraft.world.phys.Vec3> points;
        final double radius;
        int ticksRemaining;
        final String particleId;

        Telegraph(List<net.minecraft.world.phys.Vec3> points, double radius, int ticks, String particleId) {
            this.points = points;
            this.radius = radius;
            this.ticksRemaining = ticks;
            this.particleId = particleId;
        }

        void tick(AdvancedCombatEngine engine) {
            CombatActionExecutor.spawnMarkerRing(engine.level(), points, radius, particleId);
        }
    }

    private static final class Hazard {
        final List<net.minecraft.world.phys.Vec3> points;
        final double radius;
        int ticksRemaining;
        final float damagePerTick;
        final java.util.List<net.lunacore.luna_npc.api.NpcAttackEffect> effects;

        Hazard(List<net.minecraft.world.phys.Vec3> points, double radius, int ticks, float damagePerTick,
               java.util.List<net.lunacore.luna_npc.api.NpcAttackEffect> effects) {
            this.points = points;
            this.radius = radius;
            this.ticksRemaining = ticks;
            this.damagePerTick = damagePerTick;
            this.effects = effects;
        }

        void tick(AdvancedCombatEngine engine) {
            CombatActionExecutor.applyHazardTick(engine, points, radius, damagePerTick, effects);
        }
    }
}
