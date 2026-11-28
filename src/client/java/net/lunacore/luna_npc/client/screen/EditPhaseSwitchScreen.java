package net.lunacore.luna_npc.client.screen;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.lunacore.luna_npc.api.NpcCombatComparator;
import net.lunacore.luna_npc.api.NpcCombatCondition;
import net.lunacore.luna_npc.api.NpcCombatPhase;
import net.lunacore.luna_npc.api.NpcPhaseSwitch;
import net.lunacore.luna_npc.api.NpcValueSource;
import net.lunacore.luna_npc.api.NpcValueSourceType;
import net.lunacore.luna_npc.client.widget.SimpleSelectionList;
import net.lunacore.luna_npc.npc.NpcValidation;

// One phase switch line: from which phase (or any), the trigger and conditions, and the phase it goes to.
public class EditPhaseSwitchScreen extends LunaScreen {

    private static final int PANEL_WIDTH = 260;
    private static final int PANEL_HEIGHT = 220;

    private final LunaScreen parent;
    private final List<NpcCombatPhase> phases;
    private final Consumer<NpcPhaseSwitch> onDone;
    private NpcPhaseSwitch line;
    private int conditionSelected = -1;

    private Button fromButton;
    private Button toButton;
    private Button triggerButton;
    private SimpleSelectionList conditionList;

    public EditPhaseSwitchScreen(LunaScreen parent, NpcPhaseSwitch current, List<NpcCombatPhase> phases,
                                 Consumer<NpcPhaseSwitch> onDone) {
        super(Component.translatable("gui.luna_npc.combat.switch.title"));
        this.parent = parent;
        this.line = current;
        this.phases = phases;
        this.onDone = onDone;
    }

    private int panelX() {
        return this.width / 2 - PANEL_WIDTH / 2;
    }

    private int panelY() {
        return this.height / 2 - PANEL_HEIGHT / 2;
    }

    @Override
    protected void init() {
        int contentX = panelX() + 12;
        int fieldWidth = PANEL_WIDTH - 24;
        int top = panelY();
        fromButton = addRenderableWidget(Button.builder(Component.empty(), button -> cycleFrom())
                .bounds(contentX, top + 24, fieldWidth, 20).build());
        triggerButton = addRenderableWidget(Button.builder(Component.empty(), button -> editTrigger())
                .bounds(contentX, top + 46, fieldWidth, 20).build());
        toButton = addRenderableWidget(Button.builder(Component.empty(), button -> cycleTo())
                .bounds(contentX, top + 68, fieldWidth, 20).build());
        int listTop = top + 104;
        int buttonY = top + PANEL_HEIGHT - 26;
        int listBottom = buttonY - 26;
        conditionList = addRenderableWidget(new SimpleSelectionList(fieldWidth, listBottom - listTop, listTop));
        conditionList.setX(contentX);
        int third = (fieldWidth - 4) / 3;
        addRenderableWidget(iconButton(contentX, listBottom + 3, third, "Add",
                "gui.luna_npc.combat.rule.add_condition", this::addCondition));
        addRenderableWidget(iconButton(contentX + third + 2, listBottom + 3, third, "Edit",
                "gui.luna_npc.combat.rule.edit_condition", this::editCondition));
        addRenderableWidget(iconButton(contentX + 2 * (third + 2), listBottom + 3, third, "Del",
                "gui.luna_npc.combat.rule.remove", this::removeCondition));
        int buttonWidth = (fieldWidth - 6) / 2;
        addRenderableWidget(Button.builder(CommonComponents.GUI_CANCEL, button -> onClose())
                .bounds(contentX, buttonY, buttonWidth, 20).build());
        addRenderableWidget(Button.builder(CommonComponents.GUI_DONE, button -> save())
                .bounds(contentX + buttonWidth + 6, buttonY, buttonWidth, 20).build());
        refresh();
    }

    private Button iconButton(int x, int y, int width, String glyph, String tooltipKey, Runnable action) {
        Button button = Button.builder(Component.literal(glyph), b -> action.run()).bounds(x, y, width, 18).build();
        button.setTooltip(Tooltip.create(Component.translatable(tooltipKey)));
        return button;
    }

    private void refresh() {
        fromButton.setMessage(Component.translatable("gui.luna_npc.combat.switch.from").copy().append(": ")
                .append(line.fromAnyPhase() ? Component.translatable("gui.luna_npc.combat.switch.any")
                        : Component.literal(phaseName(line.fromPhaseId()))));
        triggerButton.setMessage(Component.translatable("gui.luna_npc.combat.rule.trigger").copy().append(": ")
                .append(CombatLabels.trigger(line.trigger().type())));
        toButton.setMessage(Component.translatable("gui.luna_npc.combat.switch.to").copy().append(": ")
                .append(Component.literal(phaseName(line.toPhaseId()))));
        List<SimpleSelectionList.Entry> entries = new ArrayList<>();
        SimpleSelectionList.Entry chosen = null;
        for (int i = 0; i < line.conditions().size(); i++) {
            SimpleSelectionList.Entry entry = new SimpleSelectionList.Entry(String.valueOf(i),
                    CombatLabels.conditionSummary(line.conditions().get(i)),
                    value -> conditionSelected = Integer.parseInt(value));
            entries.add(entry);
            if (i == conditionSelected) {
                chosen = entry;
            }
        }
        if (chosen == null) {
            conditionSelected = -1;
        }
        conditionList.fill(entries, chosen);
    }

    private String phaseName(String id) {
        for (NpcCombatPhase phase : phases) {
            if (phase.id().equals(id)) {
                return phase.displayName();
            }
        }
        return id;
    }

    private int phaseIndex(String id) {
        for (int i = 0; i < phases.size(); i++) {
            if (phases.get(i).id().equals(id)) {
                return i;
            }
        }
        return -1;
    }

    // Any, then each phase in order.
    private void cycleFrom() {
        int next = line.fromAnyPhase() ? 0 : phaseIndex(line.fromPhaseId()) + 1;
        line = line.withFrom(next >= phases.size() ? "" : phases.get(next).id());
        refresh();
    }

    private void cycleTo() {
        int next = (phaseIndex(line.toPhaseId()) + 1) % phases.size();
        line = line.withTo(phases.get(next).id());
        refresh();
    }

    private void editTrigger() {
        Minecraft.getInstance().setScreenAndShow(new CombatTriggerScreen(this, line.trigger(), updated -> {
            line = line.withTrigger(updated);
        }));
    }

    private void addCondition() {
        if (line.conditions().size() >= NpcValidation.MAX_COMBAT_CONDITIONS_GUI) {
            return;
        }
        NpcCombatCondition fresh = new NpcCombatCondition(
                new NpcValueSource(NpcValueSourceType.SELF_HP_PERCENT, 0.0F, 0.0F, 0, ""),
                NpcCombatComparator.LESS_EQUAL, NpcValueSource.constant(50.0F), false);
        Minecraft.getInstance().setScreenAndShow(new CombatConditionScreen(this, fresh, updated -> {
            List<NpcCombatCondition> conditions = new ArrayList<>(line.conditions());
            conditions.add(updated);
            line = line.withConditions(conditions);
            conditionSelected = conditions.size() - 1;
        }));
    }

    private void editCondition() {
        if (conditionSelected < 0 || conditionSelected >= line.conditions().size()) {
            return;
        }
        int index = conditionSelected;
        Minecraft.getInstance().setScreenAndShow(new CombatConditionScreen(this, line.conditions().get(index),
                updated -> {
                    List<NpcCombatCondition> conditions = new ArrayList<>(line.conditions());
                    conditions.set(index, updated);
                    line = line.withConditions(conditions);
                }));
    }

    private void removeCondition() {
        if (conditionSelected < 0 || conditionSelected >= line.conditions().size()) {
            return;
        }
        List<NpcCombatCondition> conditions = new ArrayList<>(line.conditions());
        conditions.remove(conditionSelected);
        line = line.withConditions(conditions);
        conditionSelected = -1;
        refresh();
    }

    private void save() {
        onDone.accept(line);
        Minecraft.getInstance().setScreenAndShow(parent);
    }

    @Override
    public void onClose() {
        Minecraft.getInstance().setScreenAndShow(parent);
    }

    @Override
    protected void extractPanels(GuiGraphicsExtractor graphics) {
        titledPanel(graphics, panelX(), panelY(), PANEL_WIDTH, PANEL_HEIGHT, this.title);
        int listTop = panelY() + 104;
        int listBottom = panelY() + PANEL_HEIGHT - 52;
        graphics.outline(panelX() + 12, listTop, PANEL_WIDTH - 24, listBottom - listTop, PANEL_BORDER);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
        super.extractRenderState(graphics, mouseX, mouseY, partialTick);
        graphics.text(this.font, Component.translatable("gui.luna_npc.combat.rule.conditions",
                line.conditions().size()), panelX() + 12, panelY() + 93, SECTION_COLOR);
    }
}
