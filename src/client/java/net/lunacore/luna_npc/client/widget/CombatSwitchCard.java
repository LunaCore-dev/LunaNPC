package net.lunacore.luna_npc.client.widget;

import java.util.ArrayList;
import java.util.List;

// The phase switch card's canvas position and the text lines the host screen keeps current for it.
public final class CombatSwitchCard {

    public int x;
    public int y;
    public String startLine = "";
    public List<String> lines = new ArrayList<>();

    public CombatSwitchCard(int x, int y) {
        this.x = x;
        this.y = y;
    }
}
