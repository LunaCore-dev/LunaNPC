package net.lunacore.luna_npc.client.screen;

import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.CycleButton;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.lunacore.luna_npc.api.NpcImpactSettings;
import net.lunacore.luna_npc.npc.NpcValidation;

// Edits where a library attack lands: the particle showered there, for how long, over what radius, and
// whether it blows a crater of that radius into the terrain.
public class EditAttackImpactScreen extends LunaScreen {

    private static final int PANEL_WIDTH = 300;
    private static final int PANEL_HEIGHT = 102;
    private static final int COL_GAP = 10;
    private static final int NUM_LABEL_W = 44;
    private static final int Y_PARTICLE = 24;
    private static final int Y_CRATER = 46;

    private final LunaScreen parent;
    private final Consumer<NpcImpactSettings> onDone;
    private NpcImpactSettings impact;
    private Button particleButton;

    public EditAttackImpactScreen(LunaScreen parent, NpcImpactSettings current, Consumer<NpcImpactSettings> onDone) {
        super(Component.translatable("gui.luna_npc.combat.attack.impact.title"));
        this.parent = parent;
        this.onDone = onDone;
        this.impact = current;
    }

    private int panelX() {
        return this.width / 2 - PANEL_WIDTH / 2;
    }

    private int panelY() {
        return this.height / 2 - PANEL_HEIGHT / 2;
    }

    private int col1X() {
        return panelX() + 12;
    }

    private int col2X() {
        return col1X() + colW() + COL_GAP;
    }

    private int colW() {
        return (PANEL_WIDTH - 24 - COL_GAP) / 2;
    }

    @Override
    protected void init() {
        int top = panelY();
        particleButton = addRenderableWidget(Button.builder(particleLabel(),
                        button -> Minecraft.getInstance().setScreenAndShow(new ParticlePickerScreen(this,
                                impact.particleId(), value -> impact = impact.withParticle(value))))
                .bounds(col1X(), top + Y_PARTICLE, colW(), 20)
                .tooltip(Tooltip.create(Component.translatable("gui.luna_npc.combat.attack.impact_particle.tooltip")))
                .build());
        addNumeric(col2X(), top + Y_PARTICLE, impact.particleSeconds(), value -> impact = impact.withParticleSeconds(
                Math.clamp(value, 0.0F, NpcValidation.MAX_IMPACT_PARTICLE_SECONDS)));
        addNumeric(col1X(), top + Y_CRATER, impact.radius(), value -> impact = impact.withRadius(
                Math.clamp(Math.round(value), NpcValidation.MIN_IMPACT_RADIUS, NpcValidation.MAX_IMPACT_RADIUS)));
        addRenderableWidget(CycleButton.booleanBuilder(CommonComponents.GUI_YES, CommonComponents.GUI_NO,
                        impact.destroyBlocks())
                .withTooltip(value -> Tooltip.create(
                        Component.translatable("gui.luna_npc.combat.attack.impact_crater.tooltip")))
                .create(col2X(), top + Y_CRATER, colW(), 20,
                        Component.translatable("gui.luna_npc.combat.attack.impact_crater"),
                        (button, value) -> impact = impact.withDestroyBlocks(value)));

        int inner = PANEL_WIDTH - 24;
        int buttonWidth = (inner - 6) / 2;
        int buttonY = top + PANEL_HEIGHT - 26;
        addRenderableWidget(Button.builder(CommonComponents.GUI_CANCEL,
                        button -> Minecraft.getInstance().setScreenAndShow(parent))
                .bounds(col1X(), buttonY, buttonWidth, 20).build());
        addRenderableWidget(Button.builder(CommonComponents.GUI_DONE, button -> {
            onDone.accept(impact);
            Minecraft.getInstance().setScreenAndShow(parent);
        }).bounds(col1X() + buttonWidth + 6, buttonY, buttonWidth, 20).build());
    }

    private void addNumeric(int x, int y, float initial, Consumer<Float> onValue) {
        EditBox field = addRenderableWidget(new EditBox(this.font, x + NUM_LABEL_W, y, colW() - NUM_LABEL_W,
                20, Component.empty()));
        field.setValue(CombatText.number(initial));
        field.setResponder(text -> CombatText.parse(text).ifPresent(onValue));
    }

    private Component particleLabel() {
        String shown = impact.particleId().isBlank() ? "—" : impact.particleId().replaceFirst(".*:", "");
        return Component.translatable("gui.luna_npc.combat.attack.impact_particle").copy().append(": " + shown);
    }

    @Override
    public void onClose() {
        Minecraft.getInstance().setScreenAndShow(parent);
    }

    @Override
    protected void extractPanels(GuiGraphicsExtractor graphics) {
        titledPanel(graphics, panelX(), panelY(), PANEL_WIDTH, PANEL_HEIGHT, this.title);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
        super.extractRenderState(graphics, mouseX, mouseY, partialTick);
        particleButton.setMessage(particleLabel());
        int top = panelY();
        graphics.text(this.font, Component.translatable("gui.luna_npc.combat.attack.impact_seconds"), col2X(),
                top + Y_PARTICLE + 6, LABEL_COLOR);
        graphics.text(this.font, Component.translatable("gui.luna_npc.combat.attack.impact_radius"), col1X(),
                top + Y_CRATER + 6, LABEL_COLOR);
    }
}
