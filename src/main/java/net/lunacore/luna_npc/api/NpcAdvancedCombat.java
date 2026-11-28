package net.lunacore.luna_npc.api;

import java.util.ArrayList;
import java.util.List;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.lunacore.luna_npc.npc.NpcValidation;

// The advanced-combat setup: attack library, phases (always at least one), shared rules and phase switch lines.
public record NpcAdvancedCombat(boolean enabled, float engagementRadius, List<NpcCombatAttack> attackLibrary,
                                List<NpcCombatPhase> phases, List<NpcCombatRule> sharedRules, String startPhaseId,
                                List<NpcPhaseSwitch> phaseSwitches, int switchGraphX, int switchGraphY,
                                int sharedGraphX, int sharedGraphY) {

    // Setups saved before phases existed load as this one phase holding all their rules.
    public static final String MAIN_PHASE_ID = "main";
    public static final String MAIN_PHASE_NAME = "Main";
    private static final int DEFAULT_SWITCH_X = -260;
    private static final int DEFAULT_SWITCH_Y = 0;
    private static final int DEFAULT_SHARED_X = -260;
    private static final int DEFAULT_SHARED_Y = 120;

    public NpcAdvancedCombat {
        attackLibrary = List.copyOf(attackLibrary);
        phases = phases.isEmpty() ? List.of(NpcCombatPhase.create(MAIN_PHASE_ID, MAIN_PHASE_NAME))
                : List.copyOf(phases);
        sharedRules = List.copyOf(sharedRules);
        phaseSwitches = List.copyOf(phaseSwitches);
        if (startPhaseId == null || !hasPhase(phases, startPhaseId)) {
            startPhaseId = phases.get(0).id();
        }
    }

    // One phase "Main" holding these rules, as every setup was before phases.
    public NpcAdvancedCombat(boolean enabled, float engagementRadius, List<NpcCombatAttack> attackLibrary,
                             List<NpcCombatRule> rules) {
        this(enabled, engagementRadius, attackLibrary, List.of(mainPhase(rules)), List.of(), MAIN_PHASE_ID,
                List.of(), DEFAULT_SWITCH_X, DEFAULT_SWITCH_Y, DEFAULT_SHARED_X, DEFAULT_SHARED_Y);
    }

    public static final Codec<NpcAdvancedCombat> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            Codec.BOOL.optionalFieldOf("enabled", false).forGetter(NpcAdvancedCombat::enabled),
            Codec.FLOAT.optionalFieldOf("engagement_radius", 24.0F).forGetter(NpcAdvancedCombat::engagementRadius),
            NpcCombatAttack.CODEC.listOf().optionalFieldOf("attacks", List.of())
                    .forGetter(NpcAdvancedCombat::attackLibrary),
            NpcCombatRule.CODEC.listOf().optionalFieldOf("rules", List.of()).forGetter(advanced -> List.of()),
            NpcCombatPhase.CODEC.listOf().optionalFieldOf("phases", List.of()).forGetter(NpcAdvancedCombat::phases),
            NpcCombatRule.CODEC.listOf().optionalFieldOf("shared_rules", List.of())
                    .forGetter(NpcAdvancedCombat::sharedRules),
            Codec.STRING.optionalFieldOf("start_phase", "").forGetter(NpcAdvancedCombat::startPhaseId),
            NpcPhaseSwitch.CODEC.listOf().optionalFieldOf("phase_switches", List.of())
                    .forGetter(NpcAdvancedCombat::phaseSwitches),
            Codec.INT.optionalFieldOf("switch_graph_x", DEFAULT_SWITCH_X).forGetter(NpcAdvancedCombat::switchGraphX),
            Codec.INT.optionalFieldOf("switch_graph_y", DEFAULT_SWITCH_Y).forGetter(NpcAdvancedCombat::switchGraphY),
            Codec.INT.optionalFieldOf("shared_graph_x", DEFAULT_SHARED_X).forGetter(NpcAdvancedCombat::sharedGraphX),
            Codec.INT.optionalFieldOf("shared_graph_y", DEFAULT_SHARED_Y).forGetter(NpcAdvancedCombat::sharedGraphY)
    ).apply(instance, (enabled, radius, attacks, legacyRules, phases, shared, start, switches,
                       switchX, switchY, sharedX, sharedY) -> new NpcAdvancedCombat(enabled, radius, attacks,
            phases.isEmpty() ? List.of(mainPhase(legacyRules)) : phases, shared, start, switches,
            switchX, switchY, sharedX, sharedY)));

    public static final StreamCodec<ByteBuf, NpcAdvancedCombat> STREAM_CODEC = StreamCodec.of(
            (buffer, advanced) -> {
                ByteBufCodecs.BOOL.encode(buffer, advanced.enabled());
                ByteBufCodecs.FLOAT.encode(buffer, advanced.engagementRadius());
                NpcCombatAttack.STREAM_CODEC.apply(ByteBufCodecs.list()).encode(buffer, advanced.attackLibrary());
                NpcCombatPhase.STREAM_CODEC.apply(ByteBufCodecs.list()).encode(buffer, advanced.phases());
                NpcCombatRule.STREAM_CODEC.apply(ByteBufCodecs.list()).encode(buffer, advanced.sharedRules());
                ByteBufCodecs.STRING_UTF8.encode(buffer, advanced.startPhaseId());
                NpcPhaseSwitch.STREAM_CODEC.apply(ByteBufCodecs.list()).encode(buffer, advanced.phaseSwitches());
                ByteBufCodecs.VAR_INT.encode(buffer, advanced.switchGraphX());
                ByteBufCodecs.VAR_INT.encode(buffer, advanced.switchGraphY());
                ByteBufCodecs.VAR_INT.encode(buffer, advanced.sharedGraphX());
                ByteBufCodecs.VAR_INT.encode(buffer, advanced.sharedGraphY());
            },
            buffer -> new NpcAdvancedCombat(
                    ByteBufCodecs.BOOL.decode(buffer),
                    ByteBufCodecs.FLOAT.decode(buffer),
                    NpcCombatAttack.STREAM_CODEC.apply(ByteBufCodecs.list()).decode(buffer),
                    NpcCombatPhase.STREAM_CODEC.apply(ByteBufCodecs.list()).decode(buffer),
                    NpcCombatRule.STREAM_CODEC.apply(ByteBufCodecs.list()).decode(buffer),
                    ByteBufCodecs.STRING_UTF8.decode(buffer),
                    NpcPhaseSwitch.STREAM_CODEC.apply(ByteBufCodecs.list()).decode(buffer),
                    ByteBufCodecs.VAR_INT.decode(buffer),
                    ByteBufCodecs.VAR_INT.decode(buffer),
                    ByteBufCodecs.VAR_INT.decode(buffer),
                    ByteBufCodecs.VAR_INT.decode(buffer)));

    public static NpcAdvancedCombat defaults() {
        return new NpcAdvancedCombat(false, 24.0F, List.of(), List.of());
    }

    private static NpcCombatPhase mainPhase(List<NpcCombatRule> rules) {
        return NpcCombatPhase.create(MAIN_PHASE_ID, MAIN_PHASE_NAME).withRules(rules);
    }

    private static boolean hasPhase(List<NpcCombatPhase> phases, String id) {
        for (NpcCombatPhase phase : phases) {
            if (phase.id().equals(id)) {
                return true;
            }
        }
        return false;
    }

    public NpcAdvancedCombat withEnabled(boolean enabled) {
        return new NpcAdvancedCombat(enabled, engagementRadius, attackLibrary, phases, sharedRules, startPhaseId,
                phaseSwitches, switchGraphX, switchGraphY, sharedGraphX, sharedGraphY);
    }

    public NpcAdvancedCombat withEngagementRadius(float engagementRadius) {
        return new NpcAdvancedCombat(enabled, engagementRadius, attackLibrary, phases, sharedRules, startPhaseId,
                phaseSwitches, switchGraphX, switchGraphY, sharedGraphX, sharedGraphY);
    }

    public NpcAdvancedCombat withAttackLibrary(List<NpcCombatAttack> attackLibrary) {
        return new NpcAdvancedCombat(enabled, engagementRadius, attackLibrary, phases, sharedRules, startPhaseId,
                phaseSwitches, switchGraphX, switchGraphY, sharedGraphX, sharedGraphY);
    }

    public NpcAdvancedCombat withPhases(List<NpcCombatPhase> phases) {
        return new NpcAdvancedCombat(enabled, engagementRadius, attackLibrary, phases, sharedRules, startPhaseId,
                phaseSwitches, switchGraphX, switchGraphY, sharedGraphX, sharedGraphY);
    }

    public NpcAdvancedCombat withSharedRules(List<NpcCombatRule> sharedRules) {
        return new NpcAdvancedCombat(enabled, engagementRadius, attackLibrary, phases, sharedRules, startPhaseId,
                phaseSwitches, switchGraphX, switchGraphY, sharedGraphX, sharedGraphY);
    }

    public NpcAdvancedCombat withStartPhaseId(String startPhaseId) {
        return new NpcAdvancedCombat(enabled, engagementRadius, attackLibrary, phases, sharedRules, startPhaseId,
                phaseSwitches, switchGraphX, switchGraphY, sharedGraphX, sharedGraphY);
    }

    public NpcAdvancedCombat withPhaseSwitches(List<NpcPhaseSwitch> phaseSwitches) {
        return new NpcAdvancedCombat(enabled, engagementRadius, attackLibrary, phases, sharedRules, startPhaseId,
                phaseSwitches, switchGraphX, switchGraphY, sharedGraphX, sharedGraphY);
    }

    public NpcAdvancedCombat withSwitchCardPosition(int x, int y) {
        return new NpcAdvancedCombat(enabled, engagementRadius, attackLibrary, phases, sharedRules, startPhaseId,
                phaseSwitches, x, y, sharedGraphX, sharedGraphY);
    }

    public NpcAdvancedCombat withSharedFramePosition(int x, int y) {
        return new NpcAdvancedCombat(enabled, engagementRadius, attackLibrary, phases, sharedRules, startPhaseId,
                phaseSwitches, switchGraphX, switchGraphY, x, y);
    }

    // Replaces the start phase's rules; the simple way to give a one-phase NPC its rules.
    public NpcAdvancedCombat withRules(List<NpcCombatRule> rules) {
        List<NpcCombatPhase> updated = new ArrayList<>();
        for (NpcCombatPhase phase : phases) {
            updated.add(phase.id().equals(startPhaseId) ? phase.withRules(rules) : phase);
        }
        return withPhases(updated);
    }

    // The phase with this id, or null.
    public NpcCombatPhase phase(String id) {
        for (NpcCombatPhase phase : phases) {
            if (phase.id().equals(id)) {
                return phase;
            }
        }
        return null;
    }

    public NpcCombatPhase startPhase() {
        NpcCombatPhase start = phase(startPhaseId);
        return start != null ? start : phases.get(0);
    }

    // Every rule: the shared ones, then each phase's in order.
    public List<NpcCombatRule> allRules() {
        List<NpcCombatRule> all = new ArrayList<>(sharedRules);
        for (NpcCombatPhase phase : phases) {
            all.addAll(phase.rules());
        }
        return List.copyOf(all);
    }

    // The attack a USE_ATTACK action names, or null when the library has no such entry (a soft warning).
    public NpcCombatAttack attackByName(String name) {
        for (NpcCombatAttack attack : attackLibrary) {
            if (attack.name().equals(name)) {
                return attack;
            }
        }
        return null;
    }

    public boolean isValid() {
        if (engagementRadius < 1.0F || engagementRadius > NpcValidation.MAX_ENGAGEMENT_RADIUS) {
            return false;
        }
        java.util.Set<String> names = new java.util.HashSet<>();
        for (NpcCombatAttack attack : attackLibrary) {
            if (!attack.isValid() || !names.add(attack.name())) {
                return false;
            }
        }
        java.util.Set<String> phaseIds = new java.util.HashSet<>();
        for (NpcCombatPhase phase : phases) {
            if (!phase.isValid() || !phaseIds.add(phase.id())) {
                return false;
            }
        }
        for (NpcCombatRule rule : sharedRules) {
            if (!rule.isValid()) {
                return false;
            }
        }
        for (NpcPhaseSwitch line : phaseSwitches) {
            if (!line.isValid() || !phaseIds.contains(line.toPhaseId())
                    || (!line.fromAnyPhase() && !phaseIds.contains(line.fromPhaseId()))) {
                return false;
            }
        }
        return true;
    }
}
