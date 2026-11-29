package net.lunacore.luna_npc.client.screen;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Consumer;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.lunacore.luna_npc.api.NpcAdvancedCombat;
import net.lunacore.luna_npc.api.NpcCombatAction;
import net.lunacore.luna_npc.api.NpcCombatActionType;
import net.lunacore.luna_npc.api.NpcCombatAttack;
import net.lunacore.luna_npc.api.NpcCombatComparator;
import net.lunacore.luna_npc.api.NpcCombatCondition;
import net.lunacore.luna_npc.api.NpcCombatMode;
import net.lunacore.luna_npc.api.NpcCombatPhase;
import net.lunacore.luna_npc.api.NpcCombatPlacement;
import net.lunacore.luna_npc.api.NpcCombatRule;
import net.lunacore.luna_npc.api.NpcCombatTrigger;
import net.lunacore.luna_npc.api.NpcJobSettings;
import net.lunacore.luna_npc.api.NpcPhaseSwitch;
import net.lunacore.luna_npc.api.NpcTargetSelector;
import net.lunacore.luna_npc.api.NpcValueSource;
import net.lunacore.luna_npc.api.NpcValueSourceType;
import net.lunacore.luna_npc.api.NpcWarnings;
import net.lunacore.luna_npc.client.widget.CombatFrame;
import net.lunacore.luna_npc.client.widget.CombatRuleGraphWidget;
import net.lunacore.luna_npc.client.widget.CombatRuleGraphWidget.Selection;
import net.lunacore.luna_npc.client.widget.CombatSwitchCard;
import net.lunacore.luna_npc.client.widget.LabeledSlider;
import net.lunacore.luna_npc.client.widget.SimpleSelectionList;
import net.lunacore.luna_npc.npc.NpcDefaults;
import net.lunacore.luna_npc.npc.NpcValidation;

// The advanced-combat editor: the phase canvas on top, and a dock below for the selected rule, phase or switch.
public class CombatGraphScreen extends LunaScreen {

    private static final int MARGIN = 16;
    private static final int TOOLBAR_Y = 28;
    private static final int GRAPH_TOP = 52;
    private static final int COL_GAP = 12;
    private static final int SHARED_FRAME = 0;

    private final Screen parent;
    private final Consumer<NpcAdvancedCombat> onDone;
    private final NpcJobSettings jobs;
    private float engagementRadius;
    private final List<NpcCombatAttack> attackLibrary;
    private final List<CombatFrame> frames = new ArrayList<>();
    private final List<NpcPhaseSwitch> switches;
    private final CombatSwitchCard switchCard;
    private String startPhaseId;
    private final Map<String, Integer> safetyBeforeOff = new HashMap<>();

    private double viewX;
    private double viewY;
    private float viewZoom = 0.9F;
    private Selection selectionKind = Selection.NONE;
    private int selectionFrame = -1;
    private int selectionRule = -1;
    private int conditionSelected = -1;
    private int actionSelected = -1;
    private int switchSelected = -1;
    private boolean deleteArmed;
    private boolean populating;

    private CombatRuleGraphWidget graph;
    private Button warningButton;
    private Button triggerButton;
    private EditBox cooldownField;
    private Button onceButton;
    private SimpleSelectionList conditionList;
    private SimpleSelectionList actionList;
    private EditBox phaseNameField;
    private EditBox safetyField;
    private Button safetyToggle;
    private Button setStartButton;
    private Button deletePhaseButton;
    private Button switchStartButton;
    private SimpleSelectionList switchList;
    private final List<AbstractWidget> ruleDock = new ArrayList<>();
    private final List<AbstractWidget> phaseDock = new ArrayList<>();
    private final List<AbstractWidget> switchDock = new ArrayList<>();

    private int dockTop;
    private int dockHeight;
    private int colAx;
    private int colBx;
    private int colCx;
    private int colW;
    private int rowTop;

    public CombatGraphScreen(Screen parent, NpcAdvancedCombat advanced, NpcJobSettings jobs,
                             Consumer<NpcAdvancedCombat> onDone) {
        super(Component.translatable("gui.luna_npc.combat.graph.title"));
        this.parent = parent;
        this.onDone = onDone;
        this.jobs = jobs;
        this.engagementRadius = advanced.engagementRadius();
        this.attackLibrary = new ArrayList<>(advanced.attackLibrary());
        frames.add(new CombatFrame("", "", 0, advanced.sharedGraphX(), advanced.sharedGraphY(),
                advanced.sharedRules()));
        for (NpcCombatPhase phase : advanced.phases()) {
            frames.add(CombatFrame.of(phase));
        }
        this.switches = new ArrayList<>(advanced.phaseSwitches());
        this.switchCard = new CombatSwitchCard(advanced.switchGraphX(), advanced.switchGraphY());
        this.startPhaseId = advanced.startPhaseId();
        placeEmptyFramesApart();
    }

    // Setups from before phases keep their old canvas positions, so lay out empty frames that would overlap.
    private void placeEmptyFramesApart() {
        CombatRuleGraphWidget probe = new CombatRuleGraphWidget(0, 0, 1, 1, frames, switchCard, () -> startPhaseId,
                () -> {
                });
        for (int i = 0; i < frames.size(); i++) {
            CombatFrame frame = frames.get(i);
            if (!frame.rules.isEmpty() || !overlapsAnother(probe, i)) {
                continue;
            }
            int[] spot = probe.newFramePosition();
            frame.anchorX = spot[0];
            frame.anchorY = spot[1];
        }
    }

    private boolean overlapsAnother(CombatRuleGraphWidget probe, int index) {
        int[] mine = probe.frameRect(index);
        for (int i = 0; i < frames.size(); i++) {
            if (i != index && intersects(mine, probe.frameRect(i))) {
                return true;
            }
        }
        return false;
    }

    private static boolean intersects(int[] a, int[] b) {
        return a[0] < b[0] + b[2] && b[0] < a[0] + a[2] && a[1] < b[1] + b[3] && b[1] < a[1] + a[3];
    }

    @Override
    protected void init() {
        ruleDock.clear();
        phaseDock.clear();
        switchDock.clear();
        int graphBottom = this.height - 34;
        int graphHeight = graphBottom - GRAPH_TOP;
        graph = addRenderableWidget(new CombatRuleGraphWidget(MARGIN, GRAPH_TOP, this.width - 2 * MARGIN,
                graphHeight, frames, switchCard, () -> startPhaseId, this::syncDock));
        graph.setView(viewX, viewY, viewZoom);
        graph.restoreSelection(selectionKind, selectionFrame, selectionRule);

        addRenderableWidget(Button.builder(Component.translatable("gui.luna_npc.combat.graph.new_rule"),
                button -> addRule()).bounds(MARGIN, TOOLBAR_Y, 80, 20).build());
        addRenderableWidget(Button.builder(Component.translatable("gui.luna_npc.combat.graph.new_phase"),
                button -> addPhase()).bounds(MARGIN + 84, TOOLBAR_Y, 80, 20).build());
        addRenderableWidget(Button.builder(Component.translatable("gui.luna_npc.combat.graph.library"),
                button -> openLibrary()).bounds(MARGIN + 168, TOOLBAR_Y, 100, 20).build());
        addRenderableWidget(new LabeledSlider(MARGIN + 272, TOOLBAR_Y, 150, 20,
                Component.translatable("gui.luna_npc.combat.graph.engagement"),
                LabeledSlider.Curve.lowBiased(1, NpcValidation.MAX_ENGAGEMENT_RADIUS), engagementRadius,
                v -> String.format(Locale.ROOT, "%.0f", v), v -> engagementRadius = Math.max(1.0F, v)));
        warningButton = addRenderableWidget(Button.builder(Component.empty(), button -> {
        }).bounds(MARGIN + 426, TOOLBAR_Y, 34, 20).build());

        dockHeight = Math.min(Math.max(104, Math.round(this.height * 0.25F)), Math.max(80, graphHeight - 30));
        dockTop = graphBottom - dockHeight;
        buildDock(graphBottom);

        addRenderableWidget(Button.builder(CommonComponents.GUI_DONE, button -> onClose())
                .bounds(this.width / 2 - 102, this.height - 28, 100, 20).build());
        addRenderableWidget(Button.builder(CommonComponents.GUI_CANCEL, button -> cancel())
                .bounds(this.width / 2 + 2, this.height - 28, 100, 20).build());

        syncDock();
    }

    private void buildDock(int graphBottom) {
        int px = MARGIN;
        int pw = this.width - 2 * MARGIN;
        colW = (pw - 20 - 2 * COL_GAP) / 3;
        colAx = px + 10;
        colBx = colAx + colW + COL_GAP;
        colCx = colBx + colW + COL_GAP;
        rowTop = dockTop + 8;
        int btnY = graphBottom - 22;
        int listBottom = btnY - 4;

        triggerButton = dock(ruleDock, Button.builder(Component.empty(), button -> editTrigger())
                .bounds(colAx, rowTop + 11, colW, 16).build());
        cooldownField = dock(ruleDock, new EditBox(this.font, colAx, rowTop + 31, colW, 16,
                Component.translatable("gui.luna_npc.combat.rule.cooldown")));
        cooldownField.setHint(Component.translatable("gui.luna_npc.combat.rule.cooldown"));
        cooldownField.setResponder(this::onCooldownTyped);
        onceButton = dock(ruleDock, Button.builder(Component.empty(), button -> toggleOnce())
                .bounds(colAx, rowTop + 50, colW, 16).build());
        dock(ruleDock, Button.builder(Component.translatable("gui.luna_npc.combat.graph.delete_rule"),
                button -> deleteRule()).bounds(colAx, rowTop + 71, colW, 16).build());
        conditionList = dock(ruleDock, new SimpleSelectionList(colW, listBottom - (rowTop + 11), rowTop + 11));
        conditionList.setX(colBx);
        int third = (colW - 4) / 3;
        dock(ruleDock, iconButton(colBx, btnY, third, "Add", "gui.luna_npc.combat.rule.add_condition",
                this::addCondition));
        dock(ruleDock, iconButton(colBx + third + 2, btnY, third, "Edit", "gui.luna_npc.combat.rule.edit_condition",
                this::editCondition));
        dock(ruleDock, iconButton(colBx + 2 * (third + 2), btnY, third, "Del", "gui.luna_npc.combat.rule.remove",
                this::removeCondition));
        actionList = dock(ruleDock, new SimpleSelectionList(colW, listBottom - (rowTop + 11), rowTop + 11));
        actionList.setX(colCx);
        dock(ruleDock, iconButton(colCx, btnY, third, "Add", "gui.luna_npc.combat.rule.add_action", this::addAction));
        dock(ruleDock, iconButton(colCx + third + 2, btnY, third, "Edit", "gui.luna_npc.combat.rule.edit_action",
                this::editAction));
        dock(ruleDock, iconButton(colCx + 2 * (third + 2), btnY, third, "Del", "gui.luna_npc.combat.rule.remove",
                this::removeAction));

        phaseNameField = dock(phaseDock, new EditBox(this.font, colAx, rowTop + 11, colW, 16,
                Component.translatable("gui.luna_npc.combat.phase.name")));
        phaseNameField.setMaxLength(NpcValidation.MAX_PHASE_NAME_LENGTH);
        phaseNameField.setHint(Component.translatable("gui.luna_npc.combat.phase.name"));
        phaseNameField.setResponder(this::onPhaseNameTyped);
        safetyField = dock(phaseDock, new EditBox(this.font, colAx, rowTop + 31, colW - 44, 16,
                Component.translatable("gui.luna_npc.combat.phase.safety_net")));
        safetyField.setHint(Component.translatable("gui.luna_npc.combat.phase.safety_net"));
        safetyField.setTooltip(Tooltip.create(Component.translatable("gui.luna_npc.combat.phase.safety_net.tooltip")));
        safetyField.setResponder(this::onSafetyTyped);
        safetyToggle = dock(phaseDock, Button.builder(Component.empty(), button -> toggleSafetyNet())
                .bounds(colAx + colW - 40, rowTop + 31, 40, 16).build());
        safetyToggle.setTooltip(Tooltip.create(Component.translatable("gui.luna_npc.combat.phase.safety_toggle.tooltip")));
        setStartButton = dock(phaseDock, Button.builder(Component.translatable("gui.luna_npc.combat.phase.set_start"),
                button -> setStartPhase()).bounds(colAx, rowTop + 50, colW, 16).build());
        deletePhaseButton = dock(phaseDock, Button.builder(Component.empty(), button -> deletePhase())
                .bounds(colAx, rowTop + 71, colW, 16).build());

        switchStartButton = dock(switchDock, Button.builder(Component.empty(), button -> cycleStartPhase())
                .bounds(colAx, rowTop + 11, colW, 16).build());
        int wideW = colCx + colW - colBx;
        switchList = dock(switchDock, new SimpleSelectionList(wideW, listBottom - (rowTop + 11), rowTop + 11));
        switchList.setX(colBx);
        dock(switchDock, iconButton(colBx, btnY, third, "Add", "gui.luna_npc.combat.switch.add", this::addSwitch));
        dock(switchDock, iconButton(colBx + third + 2, btnY, third, "Edit", "gui.luna_npc.combat.switch.edit",
                this::editSwitch));
        dock(switchDock, iconButton(colBx + 2 * (third + 2), btnY, third, "Del", "gui.luna_npc.combat.rule.remove",
                this::removeSwitch));
    }

    private <T extends AbstractWidget> T dock(List<AbstractWidget> group, T widget) {
        addRenderableWidget(widget);
        group.add(widget);
        return widget;
    }

    private Button iconButton(int x, int y, int width, String glyph, String tooltipKey, Runnable action) {
        Button button = Button.builder(Component.literal(glyph), b -> action.run()).bounds(x, y, width, 18).build();
        button.setTooltip(Tooltip.create(Component.translatable(tooltipKey)));
        return button;
    }


    private void syncDock() {
        Selection previous = selectionKind;
        int previousFrame = selectionFrame;
        selectionKind = graph.selection();
        selectionFrame = graph.selectedFrame();
        selectionRule = graph.selectedRule();
        if (previous != selectionKind || previousFrame != selectionFrame) {
            deleteArmed = false;
        }
        boolean rule = selectionKind == Selection.RULE;
        boolean phase = selectionKind == Selection.FRAME && selectionFrame != SHARED_FRAME;
        boolean switchCardSelected = selectionKind == Selection.SWITCH;
        graph.setBottomInset(selectionKind != Selection.NONE ? dockHeight + 4 : 0);
        show(ruleDock, rule);
        show(phaseDock, phase);
        show(switchDock, switchCardSelected);
        refreshSwitchCard();
        refreshWarnings();
        if (rule) {
            syncRuleDock();
        } else if (phase) {
            syncPhaseDock();
        } else if (switchCardSelected) {
            syncSwitchDock();
        }
    }

    private static void show(List<AbstractWidget> group, boolean visible) {
        for (AbstractWidget widget : group) {
            widget.visible = visible;
        }
    }

    private void syncRuleDock() {
        NpcCombatRule rule = currentRule();
        if (rule == null) {
            return;
        }
        triggerButton.setMessage(Component.translatable("gui.luna_npc.combat.rule.trigger")
                .copy().append(": ").append(CombatLabels.trigger(rule.trigger().type())));
        onceButton.setMessage(Component.translatable("gui.luna_npc.combat.rule.once").copy()
                .append(": ").append(rule.once() ? CommonComponents.GUI_YES : CommonComponents.GUI_NO));
        populating = true;
        cooldownField.setValue(CombatText.number(rule.cooldownSeconds()));
        populating = false;
        rebuildConditions();
        rebuildActions();
    }

    private void syncPhaseDock() {
        CombatFrame frame = currentFrame();
        if (frame == null) {
            return;
        }
        populating = true;
        phaseNameField.setValue(frame.name);
        safetyField.setValue(frame.safetyNetSeconds > 0 ? String.valueOf(frame.safetyNetSeconds) : "");
        populating = false;
        safetyField.active = frame.safetyNetSeconds > 0;
        safetyToggle.setMessage(frame.safetyNetSeconds > 0 ? CommonComponents.OPTION_ON : CommonComponents.OPTION_OFF);
        boolean isStart = frame.phaseId.equals(startPhaseId);
        setStartButton.active = !isStart;
        setStartButton.setTooltip(isStart ? Tooltip.create(Component.translatable(
                "gui.luna_npc.combat.phase.already_start")) : null);
        boolean lastPhase = frames.size() <= 2;
        deletePhaseButton.active = !lastPhase;
        deletePhaseButton.setTooltip(lastPhase ? Tooltip.create(Component.translatable(
                "gui.luna_npc.combat.phase.delete_last")) : null);
        deletePhaseButton.setMessage(deleteArmed
                ? Component.translatable("gui.luna_npc.combat.phase.delete_confirm").withStyle(ChatFormatting.RED)
                : Component.translatable("gui.luna_npc.combat.phase.delete"));
    }

    private void syncSwitchDock() {
        switchStartButton.setMessage(Component.translatable("gui.luna_npc.combat.switch.start").copy()
                .append(": ").append(Component.literal(phaseName(startPhaseId))));
        List<SimpleSelectionList.Entry> entries = new ArrayList<>();
        SimpleSelectionList.Entry chosen = null;
        for (int i = 0; i < switches.size(); i++) {
            SimpleSelectionList.Entry entry = new SimpleSelectionList.Entry(String.valueOf(i),
                    Component.literal(switchSummary(switches.get(i))), value -> switchSelected = Integer.parseInt(value));
            entries.add(entry);
            if (i == switchSelected) {
                chosen = entry;
            }
        }
        if (chosen == null) {
            switchSelected = -1;
        }
        switchList.fill(entries, chosen);
    }

    private void refreshSwitchCard() {
        switchCard.startLine = Component.translatable("gui.luna_npc.combat.switch.start").getString() + ": ★ "
                + phaseName(startPhaseId);
        List<String> lines = new ArrayList<>();
        for (NpcPhaseSwitch line : switches) {
            lines.add(switchSummary(line));
        }
        switchCard.lines = lines;
        switchCard.switches = List.copyOf(switches);
    }

    private String switchSummary(NpcPhaseSwitch line) {
        String from = line.fromAnyPhase() ? Component.translatable("gui.luna_npc.combat.switch.any").getString()
                : phaseName(line.fromPhaseId());
        String when = CombatLabels.trigger(line.trigger().type()).getString();
        String extra = line.conditions().isEmpty() ? "" : " +" + line.conditions().size();
        return from + " → " + phaseName(line.toPhaseId()) + " · " + when + extra;
    }

    private void refreshWarnings() {
        List<Component> warnings = warnings();
        warningButton.visible = !warnings.isEmpty();
        warningButton.setMessage(Component.literal("⚠ " + warnings.size()).withStyle(ChatFormatting.RED));
        MutableComponent text = Component.empty();
        for (int i = 0; i < warnings.size(); i++) {
            text.append(i == 0 ? Component.empty() : Component.literal("\n")).append(warnings.get(i));
        }
        warningButton.setTooltip(Tooltip.create(text));
    }

    private List<Component> warnings() {
        NpcAdvancedCombat advanced = build();
        List<Component> warnings = new ArrayList<>();
        if (advanced.allRules().isEmpty()) {
            warnings.add(Component.translatable("gui.luna_npc.combat.warning.no_rules"));
        }
        if (NpcWarnings.advancedHasMissingAttack(advanced)) {
            warnings.add(Component.translatable("gui.luna_npc.combat.warning.missing_attack"));
        }
        if (NpcWarnings.advancedMissingPhase(advanced)) {
            warnings.add(Component.translatable("gui.luna_npc.combat.warning.missing_phase"));
        }
        for (NpcCombatPhase phase : NpcWarnings.advancedUnreachablePhases(advanced)) {
            warnings.add(Component.translatable("gui.luna_npc.combat.warning.unreachable_phase", phase.displayName()));
        }
        if (NpcWarnings.jobFreezesInAdvancedPhase(jobs, NpcCombatMode.ADVANCED, advanced)) {
            for (NpcCombatPhase phase : NpcWarnings.advancedPhasesWithoutSafetyNet(advanced)) {
                warnings.add(Component.translatable("gui.luna_npc.combat.warning.phase_freezes_job",
                        phase.displayName()));
            }
        }
        return warnings;
    }


    private int totalRules() {
        int total = 0;
        for (CombatFrame frame : frames) {
            total += frame.rules.size();
        }
        return total;
    }

    // New rules land in the selected frame (or the selected rule's), else in the start phase.
    private void addRule() {
        if (totalRules() >= NpcValidation.MAX_COMBAT_RULES_GUI) {
            return;
        }
        int frame = selectionKind == Selection.RULE || selectionKind == Selection.FRAME ? selectionFrame
                : frameIndexOf(startPhaseId);
        if (frame < 0) {
            frame = 1;
        }
        int[] spot = graph.newRulePosition(frame);
        List<NpcCombatRule> rules = frames.get(frame).rules;
        rules.add(new NpcCombatRule(NpcCombatTrigger.always(), List.of(), List.of(), 0.0F, false, spot[0], spot[1]));
        conditionSelected = -1;
        actionSelected = -1;
        graph.selectRuleAndFocus(frame, rules.size() - 1);
    }

    private void addPhase() {
        if (frames.size() - 1 >= NpcValidation.MAX_COMBAT_PHASES_GUI) {
            return;
        }
        int[] spot = graph.newFramePosition();
        String id = freshPhaseId();
        String name = Component.translatable("gui.luna_npc.combat.phase.default_name", frames.size()).getString();
        frames.add(new CombatFrame(id, name, NpcDefaults.UNREACHABLE_GIVE_UP_SECONDS, spot[0], spot[1], List.of()));
        graph.focusFrame(frames.size() - 1);
        graph.selectFrame(frames.size() - 1);
    }

    private String freshPhaseId() {
        for (int n = frames.size(); ; n++) {
            String id = "phase_" + n;
            if (frameIndexOf(id) < 0) {
                return id;
            }
        }
    }

    private int frameIndexOf(String phaseId) {
        for (int i = 1; i < frames.size(); i++) {
            if (frames.get(i).phaseId.equals(phaseId)) {
                return i;
            }
        }
        return -1;
    }

    private String phaseName(String phaseId) {
        int index = frameIndexOf(phaseId);
        return index < 0 ? phaseId : frames.get(index).displayName();
    }

    private List<NpcCombatPhase> phaseList() {
        List<NpcCombatPhase> phases = new ArrayList<>();
        for (int i = 1; i < frames.size(); i++) {
            graph.frameRect(i);
            phases.add(frames.get(i).toPhase());
        }
        return phases;
    }

    private void openLibrary() {
        captureView();
        Minecraft.getInstance().setScreenAndShow(new AttackLibraryScreen(this, attackLibrary, updated -> {
            attackLibrary.clear();
            attackLibrary.addAll(updated);
        }));
    }


    private CombatFrame currentFrame() {
        return selectionFrame > SHARED_FRAME && selectionFrame < frames.size() ? frames.get(selectionFrame) : null;
    }

    private void onPhaseNameTyped(String text) {
        CombatFrame frame = currentFrame();
        if (!populating && frame != null) {
            frame.name = text;
            refreshSwitchCard();
            refreshWarnings();
        }
    }

    private void onSafetyTyped(String text) {
        CombatFrame frame = currentFrame();
        if (populating || frame == null) {
            return;
        }
        try {
            int seconds = Integer.parseInt(text.trim());
            if (seconds >= 1) {
                frame.safetyNetSeconds = seconds;
            }
        } catch (NumberFormatException ignored) {
        }
    }

    private void toggleSafetyNet() {
        CombatFrame frame = currentFrame();
        if (frame == null) {
            return;
        }
        if (frame.safetyNetSeconds > 0) {
            safetyBeforeOff.put(frame.phaseId, frame.safetyNetSeconds);
            frame.safetyNetSeconds = 0;
        } else {
            frame.safetyNetSeconds = safetyBeforeOff.getOrDefault(frame.phaseId, NpcDefaults.UNREACHABLE_GIVE_UP_SECONDS);
        }
        syncPhaseDock();
        refreshWarnings();
    }

    private void setStartPhase() {
        CombatFrame frame = currentFrame();
        if (frame != null) {
            startPhaseId = frame.phaseId;
            syncDock();
        }
    }

    // The first click arms the button and the second deletes; the phase's rules and switch lines go with it.
    private void deletePhase() {
        CombatFrame frame = currentFrame();
        if (frame == null || frames.size() <= 2) {
            return;
        }
        if (!deleteArmed) {
            deleteArmed = true;
            syncPhaseDock();
            return;
        }
        deleteArmed = false;
        frames.remove(selectionFrame);
        switches.removeIf(line -> line.toPhaseId().equals(frame.phaseId) || line.fromPhaseId().equals(frame.phaseId));
        if (frame.phaseId.equals(startPhaseId)) {
            startPhaseId = frames.get(1).phaseId;
        }
        graph.deselect();
    }


    private void cycleStartPhase() {
        int index = frameIndexOf(startPhaseId);
        int next = index < 0 || index + 1 >= frames.size() ? 1 : index + 1;
        startPhaseId = frames.get(next).phaseId;
        syncDock();
    }

    private void addSwitch() {
        if (switches.size() >= NpcValidation.MAX_PHASE_SWITCHES_GUI) {
            return;
        }
        captureView();
        String to = frames.size() > 2 && frames.get(1).phaseId.equals(startPhaseId) ? frames.get(2).phaseId
                : frames.get(1).phaseId;
        NpcPhaseSwitch fresh = new NpcPhaseSwitch("", new NpcCombatTrigger(
                net.lunacore.luna_npc.api.NpcCombatTriggerType.ON_HP_CROSSES, 0.0F, 50.0F, ""), List.of(), to);
        Minecraft.getInstance().setScreenAndShow(new EditPhaseSwitchScreen(this, fresh, phaseList(), updated -> {
            switches.add(updated);
            switchSelected = switches.size() - 1;
        }));
    }

    private void editSwitch() {
        if (switchSelected < 0 || switchSelected >= switches.size()) {
            return;
        }
        int index = switchSelected;
        captureView();
        Minecraft.getInstance().setScreenAndShow(new EditPhaseSwitchScreen(this, switches.get(index), phaseList(),
                updated -> {
                    if (index < switches.size()) {
                        switches.set(index, updated);
                    }
                }));
    }

    private void removeSwitch() {
        if (switchSelected < 0 || switchSelected >= switches.size()) {
            return;
        }
        switches.remove(switchSelected);
        switchSelected = -1;
        syncDock();
    }


    private NpcCombatRule currentRule() {
        if (selectionKind != Selection.RULE || selectionFrame < 0 || selectionFrame >= frames.size()) {
            return null;
        }
        List<NpcCombatRule> rules = frames.get(selectionFrame).rules;
        return selectionRule >= 0 && selectionRule < rules.size() ? rules.get(selectionRule) : null;
    }

    private void replaceRule(NpcCombatRule updated) {
        if (currentRule() != null) {
            frames.get(selectionFrame).rules.set(selectionRule, updated);
        }
    }

    private void deleteRule() {
        if (currentRule() == null) {
            return;
        }
        frames.get(selectionFrame).rules.remove(selectionRule);
        conditionSelected = -1;
        actionSelected = -1;
        graph.deselect();
    }

    private void editTrigger() {
        NpcCombatRule rule = currentRule();
        if (rule == null) {
            return;
        }
        captureView();
        Minecraft.getInstance().setScreenAndShow(new CombatTriggerScreen(this, rule.trigger(), updated -> {
            NpcCombatRule live = currentRule();
            if (live != null) {
                replaceRule(new NpcCombatRule(updated, live.conditions(), live.actions(),
                        live.cooldownSeconds(), live.once(), live.graphX(), live.graphY()));
            }
        }));
    }

    private void onCooldownTyped(String text) {
        NpcCombatRule rule = currentRule();
        if (populating || rule == null) {
            return;
        }
        CombatText.parse(text).ifPresent(value -> replaceRule(new NpcCombatRule(rule.trigger(),
                rule.conditions(), rule.actions(), Math.max(0.0F, value), rule.once(), rule.graphX(),
                rule.graphY())));
    }

    private void toggleOnce() {
        NpcCombatRule rule = currentRule();
        if (rule == null) {
            return;
        }
        replaceRule(new NpcCombatRule(rule.trigger(), rule.conditions(), rule.actions(),
                rule.cooldownSeconds(), !rule.once(), rule.graphX(), rule.graphY()));
        syncRuleDock();
    }

    private void addCondition() {
        NpcCombatRule rule = currentRule();
        if (rule == null || rule.conditions().size() >= NpcValidation.MAX_COMBAT_CONDITIONS_GUI) {
            return;
        }
        captureView();
        NpcCombatCondition fresh = new NpcCombatCondition(
                new NpcValueSource(NpcValueSourceType.SELF_HP_PERCENT, 0.0F, 0.0F, 0, ""),
                NpcCombatComparator.LESS_EQUAL, NpcValueSource.constant(50.0F), false);
        Minecraft.getInstance().setScreenAndShow(new CombatConditionScreen(this, fresh, updated -> {
            NpcCombatRule live = currentRule();
            if (live == null) {
                return;
            }
            List<NpcCombatCondition> conditions = new ArrayList<>(live.conditions());
            conditions.add(updated);
            replaceRule(withConditions(live, conditions));
            conditionSelected = conditions.size() - 1;
        }));
    }

    private void editCondition() {
        NpcCombatRule rule = currentRule();
        if (rule == null || conditionSelected < 0 || conditionSelected >= rule.conditions().size()) {
            return;
        }
        int index = conditionSelected;
        captureView();
        Minecraft.getInstance().setScreenAndShow(new CombatConditionScreen(this,
                rule.conditions().get(index), updated -> {
                    NpcCombatRule live = currentRule();
                    if (live == null || index >= live.conditions().size()) {
                        return;
                    }
                    List<NpcCombatCondition> conditions = new ArrayList<>(live.conditions());
                    conditions.set(index, updated);
                    replaceRule(withConditions(live, conditions));
                }));
    }

    private void removeCondition() {
        NpcCombatRule rule = currentRule();
        if (rule == null || conditionSelected < 0 || conditionSelected >= rule.conditions().size()) {
            return;
        }
        List<NpcCombatCondition> conditions = new ArrayList<>(rule.conditions());
        conditions.remove(conditionSelected);
        replaceRule(withConditions(rule, conditions));
        conditionSelected = -1;
        rebuildConditions();
    }

    private void addAction() {
        NpcCombatRule rule = currentRule();
        if (rule == null || rule.actions().size() >= NpcValidation.MAX_COMBAT_ACTIONS_GUI) {
            return;
        }
        captureView();
        NpcCombatAction fresh = new NpcCombatAction(NpcCombatActionType.USE_ATTACK, NpcTargetSelector.PRIMARY,
                NpcCombatPlacement.atTarget(), NpcValueSource.constant(0.0F), 0, 0, "", List.of(), false);
        Minecraft.getInstance().setScreenAndShow(new CombatActionScreen(this, fresh, attackNames(), phaseList(),
                updated -> {
                    NpcCombatRule live = currentRule();
                    if (live == null) {
                        return;
                    }
                    List<NpcCombatAction> actions = new ArrayList<>(live.actions());
                    actions.add(updated);
                    replaceRule(withActions(live, actions));
                    actionSelected = actions.size() - 1;
                }));
    }

    private void editAction() {
        NpcCombatRule rule = currentRule();
        if (rule == null || actionSelected < 0 || actionSelected >= rule.actions().size()) {
            return;
        }
        int index = actionSelected;
        captureView();
        Minecraft.getInstance().setScreenAndShow(new CombatActionScreen(this, rule.actions().get(index),
                attackNames(), phaseList(), updated -> {
                    NpcCombatRule live = currentRule();
                    if (live == null || index >= live.actions().size()) {
                        return;
                    }
                    List<NpcCombatAction> actions = new ArrayList<>(live.actions());
                    actions.set(index, updated);
                    replaceRule(withActions(live, actions));
                }));
    }

    private void removeAction() {
        NpcCombatRule rule = currentRule();
        if (rule == null || actionSelected < 0 || actionSelected >= rule.actions().size()) {
            return;
        }
        List<NpcCombatAction> actions = new ArrayList<>(rule.actions());
        actions.remove(actionSelected);
        replaceRule(withActions(rule, actions));
        actionSelected = -1;
        rebuildActions();
    }

    private List<String> attackNames() {
        List<String> names = new ArrayList<>();
        for (NpcCombatAttack attack : attackLibrary) {
            names.add(attack.name());
        }
        return names;
    }

    private void rebuildConditions() {
        NpcCombatRule rule = currentRule();
        List<NpcCombatCondition> conditions = rule == null ? List.of() : rule.conditions();
        List<SimpleSelectionList.Entry> entries = new ArrayList<>();
        SimpleSelectionList.Entry chosen = null;
        for (int i = 0; i < conditions.size(); i++) {
            SimpleSelectionList.Entry entry = new SimpleSelectionList.Entry(String.valueOf(i),
                    CombatLabels.conditionSummary(conditions.get(i)),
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

    private void rebuildActions() {
        NpcCombatRule rule = currentRule();
        List<NpcCombatAction> actions = rule == null ? List.of() : rule.actions();
        List<SimpleSelectionList.Entry> entries = new ArrayList<>();
        SimpleSelectionList.Entry chosen = null;
        for (int i = 0; i < actions.size(); i++) {
            NpcCombatAction action = actions.get(i);
            Component label = action.type() == NpcCombatActionType.GO_TO_PHASE
                    ? CombatLabels.action(action.type()).copy().append(": " + phaseName(action.stringArg()))
                    : CombatLabels.actionSummary(action);
            SimpleSelectionList.Entry entry = new SimpleSelectionList.Entry(String.valueOf(i), label,
                    value -> actionSelected = Integer.parseInt(value));
            entries.add(entry);
            if (i == actionSelected) {
                chosen = entry;
            }
        }
        if (chosen == null) {
            actionSelected = -1;
        }
        actionList.fill(entries, chosen);
    }

    private static NpcCombatRule withConditions(NpcCombatRule rule, List<NpcCombatCondition> conditions) {
        return new NpcCombatRule(rule.trigger(), conditions, rule.actions(), rule.cooldownSeconds(),
                rule.once(), rule.graphX(), rule.graphY());
    }

    private static NpcCombatRule withActions(NpcCombatRule rule, List<NpcCombatAction> actions) {
        return new NpcCombatRule(rule.trigger(), rule.conditions(), actions, rule.cooldownSeconds(),
                rule.once(), rule.graphX(), rule.graphY());
    }


    private void captureView() {
        viewX = graph.viewX();
        viewY = graph.viewY();
        viewZoom = graph.zoom();
    }

    private NpcAdvancedCombat build() {
        graph.frameRect(SHARED_FRAME);
        CombatFrame shared = frames.get(SHARED_FRAME);
        return new NpcAdvancedCombat(true, engagementRadius, List.copyOf(attackLibrary), phaseList(),
                List.copyOf(shared.rules), startPhaseId, List.copyOf(switches), switchCard.x, switchCard.y,
                shared.anchorX, shared.anchorY);
    }

    private void cancel() {
        Minecraft.getInstance().setScreenAndShow(parent);
    }

    @Override
    public void onClose() {
        onDone.accept(build());
        Minecraft.getInstance().setScreenAndShow(parent);
    }

    @Override
    protected void extractPanels(GuiGraphicsExtractor graphics) {
        if (selectionKind == Selection.NONE) {
            return;
        }
        panel(graphics, MARGIN, dockTop, this.width - 2 * MARGIN, dockHeight);
        int btnY = dockTop + dockHeight - 22;
        if (selectionKind == Selection.RULE) {
            graphics.outline(colBx, rowTop + 11, colW, btnY - 4 - (rowTop + 11), PANEL_BORDER);
            graphics.outline(colCx, rowTop + 11, colW, btnY - 4 - (rowTop + 11), PANEL_BORDER);
        } else if (selectionKind == Selection.SWITCH) {
            graphics.outline(colBx, rowTop + 11, colCx + colW - colBx, btnY - 4 - (rowTop + 11), PANEL_BORDER);
        }
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
        super.extractRenderState(graphics, mouseX, mouseY, partialTick);
        screenTitle(graphics);
        Component count = Component.translatable("gui.luna_npc.combat.graph.rule_count", totalRules(),
                frames.size() - 1);
        graphics.text(this.font, count, this.width - MARGIN - this.font.width(count), TOOLBAR_Y + 6, LABEL_COLOR);
        switch (selectionKind) {
            case NONE -> graphics.centeredText(this.font, Component.translatable("gui.luna_npc.combat.graph.hint"),
                    this.width / 2, this.height - 46, LABEL_COLOR);
            case RULE -> extractRuleDockText(graphics);
            case FRAME -> extractFrameDockText(graphics);
            case SWITCH -> {
                graphics.text(this.font, Component.translatable("gui.luna_npc.combat.switch.section"),
                        colAx, rowTop, SECTION_COLOR);
                graphics.textWithWordWrap(this.font, Component.translatable("gui.luna_npc.combat.switch.info"),
                        colAx, rowTop + 34, colW, LABEL_COLOR);
                graphics.text(this.font, Component.translatable("gui.luna_npc.combat.switch.lines", switches.size()),
                        colBx, rowTop, SECTION_COLOR);
            }
        }
    }

    private void extractRuleDockText(GuiGraphicsExtractor graphics) {
        NpcCombatRule rule = currentRule();
        if (rule == null) {
            return;
        }
        CombatFrame frame = frames.get(selectionFrame);
        Component where = frame.shared() ? Component.translatable("gui.luna_npc.combat.graph.every_phase")
                : Component.literal(frame.displayName());
        graphics.text(this.font, Component.translatable("gui.luna_npc.combat.rule.section").copy().append(" · ")
                .append(where), colAx, rowTop, SECTION_COLOR);
        graphics.text(this.font, Component.translatable("gui.luna_npc.combat.rule.conditions",
                rule.conditions().size()), colBx, rowTop, SECTION_COLOR);
        graphics.text(this.font, Component.translatable("gui.luna_npc.combat.rule.actions",
                rule.actions().size()), colCx, rowTop, SECTION_COLOR);
    }

    private void extractFrameDockText(GuiGraphicsExtractor graphics) {
        if (selectionFrame == SHARED_FRAME) {
            graphics.text(this.font, Component.translatable("gui.luna_npc.combat.graph.every_phase"),
                    colAx, rowTop, SECTION_COLOR);
            graphics.textWithWordWrap(this.font, Component.translatable("gui.luna_npc.combat.phase.shared_info"),
                    colAx, rowTop + 14, colW * 2, LABEL_COLOR);
            return;
        }
        CombatFrame frame = currentFrame();
        if (frame == null) {
            return;
        }
        graphics.text(this.font, Component.translatable("gui.luna_npc.combat.phase.section"), colAx, rowTop,
                SECTION_COLOR);
        graphics.text(this.font, Component.translatable("gui.luna_npc.combat.phase.rules", frame.rules.size()),
                colBx, rowTop, SECTION_COLOR);
        graphics.textWithWordWrap(this.font, Component.translatable("gui.luna_npc.combat.phase.info"),
                colBx, rowTop + 14, colW * 2 + COL_GAP, LABEL_COLOR);
    }
}
