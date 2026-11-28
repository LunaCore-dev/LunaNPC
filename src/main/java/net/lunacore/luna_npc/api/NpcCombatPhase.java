package net.lunacore.luna_npc.api;

import java.util.List;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.lunacore.luna_npc.npc.NpcDefaults;

// A named advanced-combat rule group, one active at a time, with its own unreachable-target safety net (0 = off).
public record NpcCombatPhase(String id, String name, int safetyNetSeconds, List<NpcCombatRule> rules,
                             int graphX, int graphY) {

    public NpcCombatPhase {
        rules = List.copyOf(rules);
    }

    public static final Codec<NpcCombatPhase> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            Codec.STRING.fieldOf("id").forGetter(NpcCombatPhase::id),
            Codec.STRING.optionalFieldOf("name", "").forGetter(NpcCombatPhase::name),
            Codec.INT.optionalFieldOf("safety_net_seconds", NpcDefaults.UNREACHABLE_GIVE_UP_SECONDS)
                    .forGetter(NpcCombatPhase::safetyNetSeconds),
            NpcCombatRule.CODEC.listOf().optionalFieldOf("rules", List.of()).forGetter(NpcCombatPhase::rules),
            Codec.INT.optionalFieldOf("graph_x", 0).forGetter(NpcCombatPhase::graphX),
            Codec.INT.optionalFieldOf("graph_y", 0).forGetter(NpcCombatPhase::graphY)
    ).apply(instance, NpcCombatPhase::new));

    public static final StreamCodec<ByteBuf, NpcCombatPhase> STREAM_CODEC = StreamCodec.of(
            (buffer, phase) -> {
                ByteBufCodecs.STRING_UTF8.encode(buffer, phase.id());
                ByteBufCodecs.STRING_UTF8.encode(buffer, phase.name());
                ByteBufCodecs.VAR_INT.encode(buffer, phase.safetyNetSeconds());
                NpcCombatRule.STREAM_CODEC.apply(ByteBufCodecs.list()).encode(buffer, phase.rules());
                ByteBufCodecs.VAR_INT.encode(buffer, phase.graphX());
                ByteBufCodecs.VAR_INT.encode(buffer, phase.graphY());
            },
            buffer -> new NpcCombatPhase(
                    ByteBufCodecs.STRING_UTF8.decode(buffer),
                    ByteBufCodecs.STRING_UTF8.decode(buffer),
                    ByteBufCodecs.VAR_INT.decode(buffer),
                    NpcCombatRule.STREAM_CODEC.apply(ByteBufCodecs.list()).decode(buffer),
                    ByteBufCodecs.VAR_INT.decode(buffer),
                    ByteBufCodecs.VAR_INT.decode(buffer)));

    // A new phase with the default safety net and no rules yet.
    public static NpcCombatPhase create(String id, String name) {
        return new NpcCombatPhase(id, name, NpcDefaults.UNREACHABLE_GIVE_UP_SECONDS, List.of(), 0, 0);
    }

    public NpcCombatPhase withName(String name) {
        return new NpcCombatPhase(id, name, safetyNetSeconds, rules, graphX, graphY);
    }

    public NpcCombatPhase withSafetyNetSeconds(int safetyNetSeconds) {
        return new NpcCombatPhase(id, name, safetyNetSeconds, rules, graphX, graphY);
    }

    public NpcCombatPhase withRules(List<NpcCombatRule> rules) {
        return new NpcCombatPhase(id, name, safetyNetSeconds, rules, graphX, graphY);
    }

    public NpcCombatPhase withGraphPosition(int graphX, int graphY) {
        return new NpcCombatPhase(id, name, safetyNetSeconds, rules, graphX, graphY);
    }

    public boolean safetyNetOn() {
        return safetyNetSeconds > 0;
    }

    // The name to show: the creator's name, or the id when it was left blank.
    public String displayName() {
        return name.isBlank() ? id : name;
    }

    public boolean isValid() {
        if (id == null || id.isBlank() || name == null || safetyNetSeconds < 0) {
            return false;
        }
        for (NpcCombatRule rule : rules) {
            if (!rule.isValid()) {
                return false;
            }
        }
        return true;
    }
}
