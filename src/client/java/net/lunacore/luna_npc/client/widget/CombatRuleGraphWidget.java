package net.lunacore.luna_npc.client.widget;

import java.util.List;
import java.util.function.Supplier;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.lunacore.luna_npc.api.NpcCombatRule;
import net.lunacore.luna_npc.api.NpcCombatTriggerType;

// The advanced-combat canvas: phase frames wrapping their rule cards, the shared frame and the phase switch card.
public class CombatRuleGraphWidget extends AbstractWidget {

    public enum Selection { NONE, RULE, FRAME, SWITCH }

    public static final int BOX_WIDTH = 98;
    public static final int BOX_HEIGHT = 40;
    private static final int HEADER_H = 12;
    private static final int FRAME_PAD = 8;
    private static final int FRAME_HEADER = 13;
    private static final int FRAME_INFO = 11;
    private static final int FRAME_MIN_W = 130;
    private static final int FRAME_EMPTY_BODY = 22;
    private static final int SWITCH_W = 210;
    private static final int SWITCH_LINE_H = 10;
    private static final int CARD_GAP = 8;
    private static final float MIN_ZOOM = 0.35F;
    private static final float MAX_ZOOM = 2.0F;
    private static final float DEFAULT_ZOOM = 0.9F;
    private static final int GRID_STEP = 48;
    private static final int CLICK_SLOP = 4;

    private static final int CANVAS_BG = 0xFF15151B;
    private static final int GRID_COLOR = 0xFF20202A;
    private static final int BOX_FILL = 0xFF20202A;
    private static final int BOX_BORDER = 0xFF54545F;
    private static final int FRAME_FILL = 0xFF1A1A22;
    private static final int FRAME_HEADER_FILL = 0xFF272733;
    private static final int FRAME_BORDER = 0xFF3C3C48;
    private static final int GOLD = 0xFFE0C060;
    private static final int TEXT_COLOR = 0xFFEDEDF2;
    private static final int MUTED_COLOR = 0xFF9A9AA6;
    private static final int WIRE_COLOR = 0xFF6A6A72;
    private static final float WIRE_LABEL_MIN_ZOOM = 0.55F;
    private static final int WIRE_SLOT = 12;

    private static final int CAT_LIFECYCLE = 0xFF3C4E78;
    private static final int CAT_TIMING = 0xFF2F6E6A;
    private static final int CAT_HEALTH = 0xFF8A4A5E;
    private static final int CAT_DAMAGE = 0xFF8A6A2E;
    private static final int CAT_ADDS = 0xFF3E7A44;
    private static final int CAT_CONTROL = 0xFF5E4A86;

    private final List<CombatFrame> frames;
    private final CombatSwitchCard switchCard;
    private final Supplier<String> startPhaseId;
    private final Runnable onSelectionChanged;

    private double viewX;
    private double viewY;
    private float zoom = DEFAULT_ZOOM;
    private int bottomInset;

    private Selection selection = Selection.NONE;
    private int selectedFrame = -1;
    private int selectedRule = -1;

    private Selection pressed = Selection.NONE;
    private boolean panning;
    private double grabOffsetX;
    private double grabOffsetY;
    private double lastWorldX;
    private double lastWorldY;
    private double dragAccumulated;
    private int dropTargetFrame = -1;

    public CombatRuleGraphWidget(int x, int y, int width, int height, List<CombatFrame> frames,
                                 CombatSwitchCard switchCard, Supplier<String> startPhaseId,
                                 Runnable onSelectionChanged) {
        super(x, y, width, height, Component.empty());
        this.frames = frames;
        this.switchCard = switchCard;
        this.startPhaseId = startPhaseId;
        this.onSelectionChanged = onSelectionChanged;
    }

    public Selection selection() {
        return validate();
    }

    public int selectedFrame() {
        return validate() == Selection.NONE || selection == Selection.SWITCH ? -1 : selectedFrame;
    }

    public int selectedRule() {
        return validate() == Selection.RULE ? selectedRule : -1;
    }

    private Selection validate() {
        boolean frameOk = selectedFrame >= 0 && selectedFrame < frames.size();
        if ((selection == Selection.FRAME && !frameOk) || (selection == Selection.RULE
                && (!frameOk || selectedRule < 0 || selectedRule >= frames.get(selectedFrame).rules.size()))) {
            selection = Selection.NONE;
        }
        return selection;
    }

    public double viewX() {
        return viewX;
    }

    public double viewY() {
        return viewY;
    }

    public float zoom() {
        return zoom;
    }

    public void setView(double x, double y, float z) {
        this.viewX = x;
        this.viewY = y;
        this.zoom = z;
    }

    public void setBottomInset(int inset) {
        this.bottomInset = Math.max(0, inset);
    }

    public void restoreSelection(Selection kind, int frame, int rule) {
        selection = kind;
        selectedFrame = frame;
        selectedRule = rule;
    }

    public void deselect() {
        selection = Selection.NONE;
        onSelectionChanged.run();
    }

    public void selectFrame(int frame) {
        selection = Selection.FRAME;
        selectedFrame = frame;
        onSelectionChanged.run();
    }

    public void selectRuleAndFocus(int frame, int rule) {
        selection = Selection.RULE;
        selectedFrame = frame;
        selectedRule = rule;
        NpcCombatRule picked = frames.get(frame).rules.get(rule);
        viewX = picked.graphX() + BOX_WIDTH / 2.0 - getWidth() / zoom / 2.0;
        viewY = picked.graphY() + BOX_HEIGHT / 2.0 - (effectiveBottom() - getY()) / zoom / 2.0;
        onSelectionChanged.run();
    }

    public void focusFrame(int frame) {
        int[] rect = frameRect(frame);
        viewX = rect[0] + rect[2] / 2.0 - getWidth() / zoom / 2.0;
        viewY = rect[1] + rect[3] / 2.0 - (effectiveBottom() - getY()) / zoom / 2.0;
    }

    private int effectiveBottom() {
        return getY() + getHeight() - bottomInset;
    }

    // Setups made through the API or from before phases leave cards and frames stacked, so spread out what overlaps.
    public void spreadOverlaps() {
        for (CombatFrame frame : frames) {
            if (rulesOverlap(frame.rules)) {
                layOutRules(frame);
            }
        }
        int[] switchRect = {switchCard.x, switchCard.y, SWITCH_W, switchHeight()};
        for (int i = 0; i < frames.size(); i++) {
            int[] mine = frameRect(i);
            boolean overlaps = intersects(mine, switchRect);
            for (int j = 0; j < i && !overlaps; j++) {
                overlaps = intersects(mine, frameRect(j));
            }
            if (overlaps) {
                int[] spot = newFramePosition();
                moveFrame(i, spot[0] - mine[0], spot[1] - mine[1]);
            }
        }
    }

    private static boolean rulesOverlap(List<NpcCombatRule> rules) {
        for (int i = 0; i < rules.size(); i++) {
            for (int j = i + 1; j < rules.size(); j++) {
                if (intersects(cardRect(rules.get(i)), cardRect(rules.get(j)))) {
                    return true;
                }
            }
        }
        return false;
    }

    private static int[] cardRect(NpcCombatRule rule) {
        return new int[]{rule.graphX(), rule.graphY(), BOX_WIDTH, BOX_HEIGHT};
    }

    private static boolean intersects(int[] a, int[] b) {
        return a[0] < b[0] + b[2] && b[0] < a[0] + a[2] && a[1] < b[1] + b[3] && b[1] < a[1] + a[3];
    }

    private void layOutRules(CombatFrame frame) {
        int columns = (int) Math.ceil(Math.sqrt(frame.rules.size()));
        int left = frame.anchorX + FRAME_PAD;
        int top = frame.anchorY + FRAME_HEADER + FRAME_INFO + FRAME_PAD;
        for (int i = 0; i < frame.rules.size(); i++) {
            frame.rules.set(i, moved(frame.rules.get(i), left + (i % columns) * (BOX_WIDTH + CARD_GAP),
                    top + (i / columns) * (BOX_HEIGHT + CARD_GAP)));
        }
    }

    private void moveFrame(int index, int dx, int dy) {
        CombatFrame frame = frames.get(index);
        frame.anchorX += dx;
        frame.anchorY += dy;
        for (int i = 0; i < frame.rules.size(); i++) {
            NpcCombatRule rule = frame.rules.get(i);
            frame.rules.set(i, moved(rule, rule.graphX() + dx, rule.graphY() + dy));
        }
    }

    // Where a new rule goes in a frame: under its lowest card, or at the top of an empty frame.
    public int[] newRulePosition(int frame) {
        CombatFrame target = frames.get(frame);
        if (target.rules.isEmpty()) {
            return new int[]{target.anchorX + FRAME_PAD, target.anchorY + FRAME_HEADER + FRAME_INFO + FRAME_PAD};
        }
        int left = Integer.MAX_VALUE;
        int bottom = Integer.MIN_VALUE;
        for (NpcCombatRule rule : target.rules) {
            left = Math.min(left, rule.graphX());
            bottom = Math.max(bottom, rule.graphY() + BOX_HEIGHT);
        }
        return new int[]{left, bottom + CARD_GAP};
    }

    // Where a new frame goes: to the right of everything on the canvas, level with the top.
    public int[] newFramePosition() {
        int right = switchCard.x + SWITCH_W;
        int top = switchCard.y;
        for (int i = 0; i < frames.size(); i++) {
            int[] rect = frameRect(i);
            right = Math.max(right, rect[0] + rect[2]);
            top = Math.min(top, rect[1]);
        }
        return new int[]{right + 3 * CARD_GAP, top};
    }

    // x, y, width, height of a frame in world units; also keeps its anchor on the frame's top-left corner.
    public int[] frameRect(int index) {
        CombatFrame frame = frames.get(index);
        if (frame.rules.isEmpty()) {
            return new int[]{frame.anchorX, frame.anchorY, FRAME_MIN_W,
                    FRAME_HEADER + FRAME_INFO + FRAME_EMPTY_BODY + FRAME_PAD};
        }
        int minX = Integer.MAX_VALUE;
        int minY = Integer.MAX_VALUE;
        int maxX = Integer.MIN_VALUE;
        int maxY = Integer.MIN_VALUE;
        for (NpcCombatRule rule : frame.rules) {
            minX = Math.min(minX, rule.graphX());
            minY = Math.min(minY, rule.graphY());
            maxX = Math.max(maxX, rule.graphX() + BOX_WIDTH);
            maxY = Math.max(maxY, rule.graphY() + BOX_HEIGHT);
        }
        int x = minX - FRAME_PAD;
        int y = minY - FRAME_PAD - FRAME_HEADER - FRAME_INFO;
        int width = Math.max(FRAME_MIN_W, maxX - minX + 2 * FRAME_PAD);
        frame.anchorX = x;
        frame.anchorY = y;
        return new int[]{x, y, width, maxY + FRAME_PAD - y};
    }

    private int switchHeight() {
        return FRAME_HEADER + (1 + Math.max(1, switchCard.lines.size())) * SWITCH_LINE_H + 6;
    }

    private int screenX(double worldX) {
        return getX() + (int) Math.round((worldX - viewX) * zoom);
    }

    private int screenY(double worldY) {
        return getY() + (int) Math.round((worldY - viewY) * zoom);
    }

    private double worldX(double sx) {
        return viewX + (sx - getX()) / zoom;
    }

    private double worldY(double sy) {
        return viewY + (sy - getY()) / zoom;
    }

    private static boolean inside(double wx, double wy, int x, int y, int w, int h) {
        return wx >= x && wx <= x + w && wy >= y && wy <= y + h;
    }

    @Override
    public boolean isMouseOver(double mouseX, double mouseY) {
        return visible && mouseX >= getX() && mouseX < getX() + getWidth()
                && mouseY >= getY() && mouseY < effectiveBottom();
    }

    @Override
    public void onClick(MouseButtonEvent event, boolean doubleClick) {
        dragAccumulated = 0;
        panning = false;
        pressed = Selection.NONE;
        double wx = worldX(event.x());
        double wy = worldY(event.y());
        lastWorldX = wx;
        lastWorldY = wy;
        for (int f = frames.size() - 1; f >= 0; f--) {
            List<NpcCombatRule> rules = frames.get(f).rules;
            for (int r = rules.size() - 1; r >= 0; r--) {
                NpcCombatRule rule = rules.get(r);
                if (inside(wx, wy, rule.graphX(), rule.graphY(), BOX_WIDTH, BOX_HEIGHT)) {
                    pressed = Selection.RULE;
                    grabOffsetX = wx - rule.graphX();
                    grabOffsetY = wy - rule.graphY();
                    select(Selection.RULE, f, r);
                    return;
                }
            }
        }
        if (inside(wx, wy, switchCard.x, switchCard.y, SWITCH_W, switchHeight())) {
            pressed = Selection.SWITCH;
            select(Selection.SWITCH, -1, -1);
            return;
        }
        for (int f = frames.size() - 1; f >= 0; f--) {
            int[] rect = frameRect(f);
            if (inside(wx, wy, rect[0], rect[1], rect[2], rect[3])) {
                pressed = Selection.FRAME;
                select(Selection.FRAME, f, -1);
                return;
            }
        }
        panning = true;
    }

    private void select(Selection kind, int frame, int rule) {
        if (kind != selection || frame != selectedFrame || rule != selectedRule) {
            selection = kind;
            selectedFrame = frame;
            selectedRule = rule;
            onSelectionChanged.run();
        }
    }

    @Override
    protected void onDrag(MouseButtonEvent event, double dragX, double dragY) {
        dragAccumulated += Math.abs(dragX) + Math.abs(dragY);
        double wx = worldX(event.x());
        double wy = worldY(event.y());
        int dx = (int) Math.round(wx - lastWorldX);
        int dy = (int) Math.round(wy - lastWorldY);
        if (panning) {
            viewX -= dragX / zoom;
            viewY -= dragY / zoom;
            return;
        }
        if (pressed == Selection.RULE && selection == Selection.RULE) {
            List<NpcCombatRule> rules = frames.get(selectedFrame).rules;
            int nx = (int) Math.round(wx - grabOffsetX);
            int ny = (int) Math.round(wy - grabOffsetY);
            rules.set(selectedRule, moved(rules.get(selectedRule), nx, ny));
            dropTargetFrame = frameUnderCard(nx + BOX_WIDTH / 2.0, ny + BOX_HEIGHT / 2.0);
            return;
        }
        if (dx == 0 && dy == 0) {
            return;
        }
        lastWorldX += dx;
        lastWorldY += dy;
        if (pressed == Selection.SWITCH) {
            switchCard.x += dx;
            switchCard.y += dy;
        } else if (pressed == Selection.FRAME && selectedFrame >= 0 && selectedFrame < frames.size()) {
            moveFrame(selectedFrame, dx, dy);
        }
    }

    // Another frame whose box holds this point, so a dropped card moves its rule there.
    private int frameUnderCard(double wx, double wy) {
        for (int f = frames.size() - 1; f >= 0; f--) {
            if (f == selectedFrame) {
                continue;
            }
            int[] rect = frameRect(f);
            if (inside(wx, wy, rect[0], rect[1], rect[2], rect[3])) {
                return f;
            }
        }
        return -1;
    }

    @Override
    public void onRelease(MouseButtonEvent event) {
        if (dragAccumulated < CLICK_SLOP && panning) {
            deselect();
        }
        if (pressed == Selection.RULE && dropTargetFrame >= 0 && selection == Selection.RULE) {
            NpcCombatRule rule = frames.get(selectedFrame).rules.remove(selectedRule);
            List<NpcCombatRule> target = frames.get(dropTargetFrame).rules;
            target.add(rule);
            select(Selection.RULE, dropTargetFrame, target.size() - 1);
        }
        dropTargetFrame = -1;
        pressed = Selection.NONE;
        panning = false;
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (!isMouseOver(mouseX, mouseY)) {
            return false;
        }
        double anchorWorldX = worldX(mouseX);
        double anchorWorldY = worldY(mouseY);
        zoom = (float) Math.clamp(zoom * (scrollY > 0 ? 1.1 : 1 / 1.1), MIN_ZOOM, MAX_ZOOM);
        viewX = anchorWorldX - (mouseX - getX()) / zoom;
        viewY = anchorWorldY - (mouseY - getY()) / zoom;
        return true;
    }

    private static NpcCombatRule moved(NpcCombatRule rule, int x, int y) {
        return new NpcCombatRule(rule.trigger(), rule.conditions(), rule.actions(),
                rule.cooldownSeconds(), rule.once(), x, y);
    }

    @Override
    protected void extractWidgetRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY,
                                            float partialTick) {
        int bottom = effectiveBottom();
        graphics.enableScissor(getX(), getY(), getX() + getWidth(), bottom);
        graphics.fill(getX(), getY(), getX() + getWidth(), bottom, CANVAS_BG);
        extractGrid(graphics, bottom);
        Font font = Minecraft.getInstance().font;
        List<Wire> wires = routeWires();
        // Wires run under the frames and cards so they never cross a card's text; ends and labels go on top.
        for (Wire wire : wires) {
            GraphWires.bezier(graphics, screenX(wire.fromX), screenY(wire.fromY), wire.fromDir, screenX(wire.toX),
                    screenY(wire.toY), wire.toDir, zoom >= 0.9F ? 2 : 1, wire.color);
        }
        for (int f = 0; f < frames.size(); f++) {
            extractFrame(graphics, font, f);
        }
        extractSwitchCard(graphics, font);
        for (int f = 0; f < frames.size(); f++) {
            extractCards(graphics, font, f);
        }
        for (Wire wire : wires) {
            extractWireEnds(graphics, font, wire);
        }
        graphics.disableScissor();
        graphics.outline(getX(), getY(), getWidth(), bottom - getY(), BOX_BORDER);
    }

    private void extractGrid(GuiGraphicsExtractor graphics, int bottom) {
        int step = Math.round(GRID_STEP * zoom);
        if (step < 8) {
            return;
        }
        int firstX = getX() - Math.floorMod(screenX(0), step);
        for (int x = firstX; x <= getX() + getWidth(); x += step) {
            graphics.fill(x, getY(), x + 1, bottom, GRID_COLOR);
        }
        int firstY = getY() - Math.floorMod(screenY(0), step);
        for (int y = firstY; y <= bottom; y += step) {
            graphics.fill(getX(), y, getX() + getWidth(), y + 1, GRID_COLOR);
        }
    }

    private boolean onScreen(int worldX, int worldY, int worldW, int worldH) {
        int x = screenX(worldX);
        int y = screenY(worldY);
        return x + Math.round(worldW * zoom) >= getX() && x <= getX() + getWidth()
                && y + Math.round(worldH * zoom) >= getY() && y <= effectiveBottom();
    }

    private void extractFrame(GuiGraphicsExtractor graphics, Font font, int index) {
        CombatFrame frame = frames.get(index);
        int[] rect = frameRect(index);
        if (!onScreen(rect[0], rect[1], rect[2], rect[3])) {
            return;
        }
        int x = screenX(rect[0]);
        int y = screenY(rect[1]);
        int w = Math.round(rect[2] * zoom);
        int h = Math.round(rect[3] * zoom);
        boolean highlighted = (selection == Selection.FRAME && selectedFrame == index) || dropTargetFrame == index;
        graphics.fill(x, y, x + w, y + h, FRAME_FILL);
        graphics.fill(x + 1, y + 1, x + w - 1, y + Math.max(3, Math.round(FRAME_HEADER * zoom)), FRAME_HEADER_FILL);
        graphics.outline(x, y, w, h, highlighted ? GOLD : FRAME_BORDER);
        org.joml.Matrix3x2fStack pose = graphics.pose();
        pose.pushMatrix();
        pose.translate(x, y);
        pose.scale(zoom, zoom);
        boolean start = !frame.shared() && frame.phaseId.equals(startPhaseId.get());
        String title = frame.shared() ? Component.translatable("gui.luna_npc.combat.graph.every_phase").getString()
                : frame.displayName();
        int titleX = 4;
        if (start) {
            graphics.text(font, Component.literal("★"), titleX, 3, GOLD);
            titleX += font.width("★ ");
        }
        graphics.text(font, clip(font, title, rect[2] - titleX - 4), titleX, 3, TEXT_COLOR);
        Component info = frame.shared() ? Component.translatable("gui.luna_npc.combat.graph.every_phase_info")
                : frame.safetyNetSeconds > 0
                ? Component.translatable("gui.luna_npc.combat.graph.safety_net_on", frame.safetyNetSeconds)
                : Component.translatable("gui.luna_npc.combat.graph.safety_net_off");
        graphics.text(font, clip(font, info.getString(), rect[2] - 8), 4, FRAME_HEADER + 2, MUTED_COLOR);
        if (frame.rules.isEmpty()) {
            graphics.text(font, clip(font, Component.translatable("gui.luna_npc.combat.graph.empty_frame").getString(),
                    rect[2] - 8), 4, FRAME_HEADER + FRAME_INFO + 6, MUTED_COLOR);
        }
        pose.popMatrix();
    }

    // One connector in world units: it leaves its source on the side facing the target and enters the target's near side.
    private record Wire(int fromX, int fromY, int fromDir, int target, int toX, int toY, int toDir, String label,
                        int color, boolean port) {
    }

    private record WireSource(int[] rect, int y, int target, String label, int color, boolean port) {
    }

    // The start arrow, every switch line (from its phase, or from the card for "any") and every Go to phase action.
    private List<Wire> routeWires() {
        java.util.Map<String, Integer> byId = new java.util.HashMap<>();
        for (int f = 0; f < frames.size(); f++) {
            if (!frames.get(f).shared()) {
                byId.put(frames.get(f).phaseId, f);
            }
        }
        List<WireSource> sources = new java.util.ArrayList<>();
        boolean cardSelected = selection == Selection.SWITCH;
        int[] switchRect = {switchCard.x, switchCard.y, SWITCH_W, switchHeight()};
        Integer start = byId.get(startPhaseId.get());
        if (start != null) {
            sources.add(new WireSource(switchRect, switchCard.y + FRAME_HEADER + 7, start, "\u2605",
                    cardSelected ? GOLD : WIRE_COLOR, false));
        }
        for (int i = 0; i < switchCard.switches.size(); i++) {
            net.lunacore.luna_npc.api.NpcPhaseSwitch line = switchCard.switches.get(i);
            Integer to = byId.get(line.toPhaseId());
            if (to == null) {
                continue;
            }
            String label = Component.translatable("gui.luna_npc.combat.trigger."
                    + line.trigger().type().getSerializedName()).getString()
                    + (line.conditions().isEmpty() ? "" : " +" + line.conditions().size());
            Integer from = line.fromAnyPhase() ? null : byId.get(line.fromPhaseId());
            if (from == null) {
                sources.add(new WireSource(switchRect, switchCard.y + FRAME_HEADER + 7 + (i + 1) * SWITCH_LINE_H, to,
                        label, cardSelected ? GOLD : WIRE_COLOR, false));
            } else {
                int[] rect = frameRect(from);
                boolean lit = cardSelected || (selection == Selection.FRAME && selectedFrame == from);
                sources.add(new WireSource(rect, rect[1] + FRAME_HEADER / 2, to, label, lit ? GOLD : WIRE_COLOR,
                        false));
            }
        }
        String goTo = Component.translatable("gui.luna_npc.combat.action.go_to_phase").getString();
        for (int f = 0; f < frames.size(); f++) {
            List<NpcCombatRule> rules = frames.get(f).rules;
            for (int r = 0; r < rules.size(); r++) {
                NpcCombatRule rule = rules.get(r);
                for (net.lunacore.luna_npc.api.NpcCombatAction action : rule.actions()) {
                    Integer to = action.type() == net.lunacore.luna_npc.api.NpcCombatActionType.GO_TO_PHASE
                            ? byId.get(action.stringArg()) : null;
                    if (to == null) {
                        continue;
                    }
                    boolean lit = selection == Selection.RULE && selectedFrame == f && selectedRule == r;
                    sources.add(new WireSource(cardRect(rule), rule.graphY() + BOX_HEIGHT / 2, to, goTo,
                            lit ? GOLD : WIRE_COLOR, true));
                }
            }
        }
        return placeWireEnds(sources);
    }

    // Each wire enters the side of its target that faces its source, and wires sharing a side get their own
    // slot down it, ordered by source height so they don't cross on the way in.
    private List<Wire> placeWireEnds(List<WireSource> sources) {
        java.util.Map<Long, List<WireSource>> bySide = new java.util.LinkedHashMap<>();
        for (WireSource source : sources) {
            int[] target = frameRect(source.target());
            boolean fromLeft = source.rect()[0] + source.rect()[2] / 2 <= target[0] + target[2] / 2;
            bySide.computeIfAbsent(source.target() * 2L + (fromLeft ? 0 : 1), key -> new java.util.ArrayList<>())
                    .add(source);
        }
        List<Wire> wires = new java.util.ArrayList<>();
        for (java.util.Map.Entry<Long, List<WireSource>> side : bySide.entrySet()) {
            int target = (int) (side.getKey() / 2);
            boolean fromLeft = side.getKey() % 2 == 0;
            int[] rect = frameRect(target);
            List<WireSource> group = side.getValue();
            group.sort(java.util.Comparator.comparingInt(WireSource::y));
            int first = rect[1] + FRAME_HEADER / 2;
            int slot = group.size() <= 1 ? 0 : Math.min(WIRE_SLOT, (rect[3] - FRAME_HEADER) / (group.size() - 1));
            int toX = fromLeft ? rect[0] : rect[0] + rect[2];
            for (int i = 0; i < group.size(); i++) {
                WireSource source = group.get(i);
                int[] from = source.rect();
                boolean exitRight = from[0] + from[2] / 2 <= toX;
                wires.add(new Wire(exitRight ? from[0] + from[2] : from[0], source.y(), exitRight ? 1 : -1, target,
                        toX, first + i * slot, fromLeft ? 1 : -1, source.label(), source.color(), source.port()));
            }
        }
        return wires;
    }

    // The arrow head, the label beside it and, for a card's own wire, a port dot on the card's edge.
    private void extractWireEnds(GuiGraphicsExtractor graphics, Font font, Wire wire) {
        int x3 = screenX(wire.toX);
        int y3 = screenY(wire.toY);
        GraphWires.arrowInto(graphics, x3, y3, wire.toDir, wire.color);
        if (wire.port) {
            int px = screenX(wire.fromX);
            int py = screenY(wire.fromY);
            graphics.fill(px - 2, py - 2, px + 2, py + 2, wire.color);
        }
        if (zoom < WIRE_LABEL_MIN_ZOOM || wire.label.isEmpty()) {
            return;
        }
        int textWidth = font.width(wire.label);
        int width = Math.round(textWidth * zoom * 0.8F);
        int labelX = wire.toDir > 0 ? x3 - 7 - width : x3 + 7;
        org.joml.Matrix3x2fStack pose = graphics.pose();
        pose.pushMatrix();
        pose.translate(labelX, y3);
        pose.scale(zoom * 0.8F, zoom * 0.8F);
        graphics.fill(-2, -6, textWidth + 2, 5, CANVAS_BG);
        graphics.text(font, Component.literal(wire.label), 0, -4, wire.color == GOLD ? GOLD : MUTED_COLOR);
        pose.popMatrix();
    }

    private void extractSwitchCard(GuiGraphicsExtractor graphics, Font font) {
        int height = switchHeight();
        if (!onScreen(switchCard.x, switchCard.y, SWITCH_W, height)) {
            return;
        }
        int x = screenX(switchCard.x);
        int y = screenY(switchCard.y);
        int w = Math.round(SWITCH_W * zoom);
        int h = Math.round(height * zoom);
        graphics.fill(x, y, x + w, y + h, BOX_FILL);
        graphics.fill(x + 1, y + 1, x + w - 1, y + Math.max(3, Math.round(FRAME_HEADER * zoom)), FRAME_HEADER_FILL);
        graphics.outline(x, y, w, h, selection == Selection.SWITCH ? GOLD : BOX_BORDER);
        org.joml.Matrix3x2fStack pose = graphics.pose();
        pose.pushMatrix();
        pose.translate(x, y);
        pose.scale(zoom, zoom);
        graphics.text(font, Component.translatable("gui.luna_npc.combat.graph.switch_card"), 4, 3, TEXT_COLOR);
        int lineY = FRAME_HEADER + 3;
        graphics.text(font, clip(font, switchCard.startLine, SWITCH_W - 8), 4, lineY, GOLD);
        if (switchCard.lines.isEmpty()) {
            graphics.text(font, clip(font, Component.translatable("gui.luna_npc.combat.graph.no_switches").getString(),
                    SWITCH_W - 8), 4, lineY + SWITCH_LINE_H, MUTED_COLOR);
        }
        for (String line : switchCard.lines) {
            lineY += SWITCH_LINE_H;
            graphics.text(font, clip(font, line, SWITCH_W - 8), 4, lineY, MUTED_COLOR);
        }
        pose.popMatrix();
    }

    private void extractCards(GuiGraphicsExtractor graphics, Font font, int frameIndex) {
        List<NpcCombatRule> rules = frames.get(frameIndex).rules;
        for (int i = 0; i < rules.size(); i++) {
            NpcCombatRule rule = rules.get(i);
            if (!onScreen(rule.graphX(), rule.graphY(), BOX_WIDTH, BOX_HEIGHT)) {
                continue;
            }
            int x = screenX(rule.graphX());
            int y = screenY(rule.graphY());
            int w = Math.round(BOX_WIDTH * zoom);
            int h = Math.round(BOX_HEIGHT * zoom);
            boolean selected = selection == Selection.RULE && selectedFrame == frameIndex && selectedRule == i;
            graphics.fill(x, y, x + w, y + h, BOX_FILL);
            graphics.fill(x + 1, y + 1, x + w - 1, y + Math.max(3, Math.round(HEADER_H * zoom)),
                    categoryColor(rule.trigger().type()));
            graphics.outline(x, y, w, h, selected ? GOLD : BOX_BORDER);
            extractCardText(graphics, font, rule, x, y);
        }
    }

    // Drawn in the card's unscaled space under a zoomed pose, so text keeps its proportions at any zoom.
    private void extractCardText(GuiGraphicsExtractor graphics, Font font, NpcCombatRule rule, int x, int y) {
        org.joml.Matrix3x2fStack pose = graphics.pose();
        pose.pushMatrix();
        pose.translate(x, y);
        pose.scale(zoom, zoom);
        String name = Component.translatable("gui.luna_npc.combat.trigger."
                + rule.trigger().type().getSerializedName()).getString();
        graphics.text(font, clip(font, name, BOX_WIDTH - 6), 3, 2, TEXT_COLOR);
        String counts = "C" + rule.conditions().size() + "  A" + rule.actions().size();
        graphics.text(font, Component.literal(counts), 3, HEADER_H + 2, MUTED_COLOR);
        String badge = badge(rule);
        if (!badge.isEmpty()) {
            graphics.text(font, Component.literal(badge), 3, HEADER_H + 13, GOLD);
        }
        pose.popMatrix();
    }

    private static String badge(NpcCombatRule rule) {
        StringBuilder builder = new StringBuilder();
        if (rule.cooldownSeconds() > 0.0F) {
            builder.append("⟳").append(String.format(java.util.Locale.ROOT, "%.1fs", rule.cooldownSeconds()));
        }
        if (rule.once()) {
            if (builder.length() > 0) {
                builder.append("  ");
            }
            builder.append("1×");
        }
        return builder.toString();
    }

    private static int categoryColor(NpcCombatTriggerType type) {
        return switch (type) {
            case ALWAYS, ON_COMBAT_START, ON_TARGET_ACQUIRED, ON_TARGET_LOST, ON_PHASE_ENTERED -> CAT_LIFECYCLE;
            case INTERVAL, ON_TIMER_ELAPSED, ON_ENRAGE_TIMER -> CAT_TIMING;
            case ON_HP_CROSSES -> CAT_HEALTH;
            case ON_TOOK_DAMAGE, ON_DEALT_DAMAGE, ON_DAMAGE_BURST, ON_INTERRUPTED -> CAT_DAMAGE;
            case ON_KILLED_TARGET, ON_ADD_DIED, ON_ALL_ADDS_DEAD -> CAT_ADDS;
            case ON_SURROUNDED, ON_STATUS_APPLIED, ON_TARGET_ACTION -> CAT_CONTROL;
        };
    }

    private static Component clip(Font font, String text, int maxWidth) {
        if (font.width(text) <= maxWidth) {
            return Component.literal(text);
        }
        String value = text;
        while (!value.isEmpty() && font.width(value + "…") > maxWidth) {
            value = value.substring(0, value.length() - 1);
        }
        return Component.literal(value + "…");
    }

    @Override
    protected void updateWidgetNarration(NarrationElementOutput output) {
        defaultButtonNarrationText(output);
    }

    @Override
    public void playDownSound(net.minecraft.client.sounds.SoundManager soundManager) {
    }
}
