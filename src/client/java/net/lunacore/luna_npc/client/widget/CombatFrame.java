package net.lunacore.luna_npc.client.widget;

import java.util.ArrayList;
import java.util.List;
import net.lunacore.luna_npc.api.NpcCombatPhase;
import net.lunacore.luna_npc.api.NpcCombatRule;

// One editable frame on the combat canvas: a phase, or the shared "Every phase" group (blank phaseId).
public final class CombatFrame {

    public final String phaseId;
    public String name;
    public int safetyNetSeconds;
    public int anchorX;
    public int anchorY;
    public final List<NpcCombatRule> rules;

    public CombatFrame(String phaseId, String name, int safetyNetSeconds, int anchorX, int anchorY,
                       List<NpcCombatRule> rules) {
        this.phaseId = phaseId;
        this.name = name;
        this.safetyNetSeconds = safetyNetSeconds;
        this.anchorX = anchorX;
        this.anchorY = anchorY;
        this.rules = new ArrayList<>(rules);
    }

    public static CombatFrame of(NpcCombatPhase phase) {
        return new CombatFrame(phase.id(), phase.name(), phase.safetyNetSeconds(), phase.graphX(), phase.graphY(),
                phase.rules());
    }

    public boolean shared() {
        return phaseId.isEmpty();
    }

    public String displayName() {
        return name.isBlank() ? phaseId : name;
    }

    public NpcCombatPhase toPhase() {
        return new NpcCombatPhase(phaseId, name, safetyNetSeconds, rules, anchorX, anchorY);
    }
}
