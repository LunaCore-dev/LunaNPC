package net.lunacore.luna_npc.client.widget;

import java.util.ArrayList;
import java.util.List;

// The phase switch card's canvas position, its switch lines and their text, kept current by the host screen.
public final class CombatSwitchCard {

    public int x;
    public int y;
    public String startLine = "";
    public List<String> lines = new ArrayList<>();
    public List<net.lunacore.luna_npc.api.NpcPhaseSwitch> switches = new ArrayList<>();

    public CombatSwitchCard(int x, int y) {
        this.x = x;
        this.y = y;
    }
}
