package net.lunacore.luna_npc.api;

import java.util.List;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;

// A phase switch line: in fromPhaseId (blank = any), when the trigger fires and the conditions pass, go to toPhaseId.
public record NpcPhaseSwitch(String fromPhaseId, NpcCombatTrigger trigger, List<NpcCombatCondition> conditions,
                             String toPhaseId) {

    public NpcPhaseSwitch {
        conditions = List.copyOf(conditions);
    }

    public static final Codec<NpcPhaseSwitch> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            Codec.STRING.optionalFieldOf("from", "").forGetter(NpcPhaseSwitch::fromPhaseId),
            NpcCombatTrigger.CODEC.optionalFieldOf("trigger", NpcCombatTrigger.always())
                    .forGetter(NpcPhaseSwitch::trigger),
            NpcCombatCondition.CODEC.listOf().optionalFieldOf("conditions", List.of())
                    .forGetter(NpcPhaseSwitch::conditions),
            Codec.STRING.fieldOf("to").forGetter(NpcPhaseSwitch::toPhaseId)
    ).apply(instance, NpcPhaseSwitch::new));

    public static final StreamCodec<ByteBuf, NpcPhaseSwitch> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.STRING_UTF8, NpcPhaseSwitch::fromPhaseId,
            NpcCombatTrigger.STREAM_CODEC, NpcPhaseSwitch::trigger,
            NpcCombatCondition.STREAM_CODEC.apply(ByteBufCodecs.list()), NpcPhaseSwitch::conditions,
            ByteBufCodecs.STRING_UTF8, NpcPhaseSwitch::toPhaseId,
            NpcPhaseSwitch::new);

    public boolean fromAnyPhase() {
        return fromPhaseId.isBlank();
    }

    public NpcPhaseSwitch withFrom(String fromPhaseId) {
        return new NpcPhaseSwitch(fromPhaseId, trigger, conditions, toPhaseId);
    }

    public NpcPhaseSwitch withTrigger(NpcCombatTrigger trigger) {
        return new NpcPhaseSwitch(fromPhaseId, trigger, conditions, toPhaseId);
    }

    public NpcPhaseSwitch withConditions(List<NpcCombatCondition> conditions) {
        return new NpcPhaseSwitch(fromPhaseId, trigger, conditions, toPhaseId);
    }

    public NpcPhaseSwitch withTo(String toPhaseId) {
        return new NpcPhaseSwitch(fromPhaseId, trigger, conditions, toPhaseId);
    }

    public boolean isValid() {
        if (fromPhaseId == null || toPhaseId == null || toPhaseId.isBlank() || trigger == null || !trigger.isValid()) {
            return false;
        }
        for (NpcCombatCondition condition : conditions) {
            if (!condition.isValid()) {
                return false;
            }
        }
        return true;
    }
}
