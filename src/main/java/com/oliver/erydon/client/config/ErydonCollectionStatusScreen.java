package com.oliver.erydon.client.config;

import com.oliver.erydon.client.texturealias.CollectionPackProfile;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.List;

/** Read-only diagnostics; each profile caches one raw-marker read. */
public final class ErydonCollectionStatusScreen extends ErydonConfigUi.PanelScreen {
    private final Screen parent;
    private final List<BodyLine> lines = new ArrayList<>();
    private final List<Component> paragraphs = new ArrayList<>();
    private ErydonTextPanelLayout layout;
    private boolean scrollbarVisible;
    private int scroll;

    public ErydonCollectionStatusScreen(Screen parent) {
        super(Component.translatable("screen.erydon_family.pack.title"));
        this.parent = parent;
    }
    private int panelWidth() { return ErydonConfigUi.panelWidth(width); }
    private int panelHeight() { return layout == null ? ErydonConfigUi.FORM_PANEL_HEIGHT : layout.panelHeight(); }
    private int left() { return ErydonConfigUi.panelLeft(width); }
    private int top() { return ErydonConfigUi.panelTop(height, panelHeight()); }
    private int listTop() { return top() + ErydonTextPanelLayout.CONTENT_TOP; }
    private int listBottom() { return listTop() + layout.viewportHeight(); }
    private int lineHeight() { return ErydonConfigUi.lineHeight(1.0F); }
    private int maxScroll() { return layout == null ? 0 : layout.maxScroll(); }
    private int pageStep() {
        return Math.max(1, layout.viewportHeight() - ErydonTextPanelLayout.INK_ABOVE_DRAW_Y - font.lineHeight);
    }

    @Override protected void init() {
        paragraphs.clear();
        paragraph(Component.translatable("screen.erydon_family.pack.help"));
        boolean found = false;
        if (minecraft != null) for (var profile : minecraft.getResourcePackRepository().getSelectedPacks()) {
            if (!(profile instanceof CollectionPackProfile status)) continue;
            var report = status.erydon$collectionStatus();
            if (!report.isCollection()) continue;
            found = true;
            paragraph(profile.getTitle());
            paragraph(Component.translatable(report.reason().translationKey()));
            paragraph(Component.translatable("screen.erydon_family.pack.metadata", value(report.release()),
                    value(report.resolution()), value(report.assetGeneration()), value(report.familyGeneration())));
        }
        if (!found) paragraph(Component.translatable("screen.erydon_family.pack.empty"));
        scrollbarVisible = false;
        measureContent();
        if (maxScroll() > 0) {
            // Reserve a gutter only when the actual text needs to scroll.
            scrollbarVisible = true;
            measureContent();
            addRenderableWidget(new ErydonConfigUi.ScrollBar(left() + panelWidth() - 23,
                    listTop(), listBottom() - listTop(), () -> scroll, this::maxScroll,
                    value -> scroll = value, lineHeight(), pageStep()));
        }
        addRenderableWidget(new ErydonConfigUi.Button(left() + 24, top() + panelHeight() - 29,
                panelWidth() - 48, 20, Component.translatable("gui.back"), 34, 262,
                button -> onClose()).withStyle(ErydonConfigUi.Button.Style.QUIET));
        scroll = Mth.clamp(scroll, 0, maxScroll());
    }
    private Component value(Object value) {
        return value == null || value.toString().isBlank() ? Component.translatable("screen.erydon_family.pack.unknown")
                : Component.literal(value.toString());
    }
    private void paragraph(Component text) {
        paragraphs.add(text);
    }
    private void measureContent() {
        lines.clear();
        int nextY = ErydonTextPanelLayout.INK_ABOVE_DRAW_Y;
        int textWidth = panelWidth() - 48 - (scrollbarVisible ? 12 : 0);
        for (Component paragraph : paragraphs) {
            if (!lines.isEmpty()) nextY += ErydonTextPanelLayout.PARAGRAPH_GAP;
            List<FormattedCharSequence> wrapped = ErydonConfigUi.wrapReadable(paragraph, textWidth, 1.0F);
            for (int i = 0; i < wrapped.size(); i++) {
                if (i > 0) nextY += lineHeight() - font.lineHeight;
                lines.add(new BodyLine(wrapped.get(i), nextY));
                nextY += font.lineHeight;
            }
        }
        layout = ErydonTextPanelLayout.measure(nextY, ErydonConfigUi.FORM_PANEL_HEIGHT,
                ErydonConfigUi.responsivePanelHeight(height));
    }
    @Override public Component getNarrationMessage() {
        var narration = Component.empty().append(title);
        for (Component paragraph : paragraphs) narration.append(". ").append(paragraph);
        return narration;
    }
    @Override public void render(GuiGraphics context, int mouseX, int mouseY, float delta) {
        ErydonConfigUi.drawBlackBackground(context, width, height);
        ErydonConfigUi.drawPanelBackground(context, left(), top(), left() + panelWidth(), top() + panelHeight());
        ErydonConfigUi.drawPageTitle(context, title, left() + panelWidth() / 2, top() + ErydonConfigUi.PAGE_TITLE_Y_OFFSET);
        int viewportTop = listTop();
        int viewportBottom = listBottom();
        context.enableScissor(left() + 22, viewportTop, left() + panelWidth() - (scrollbarVisible ? 30 : 22), viewportBottom);
        for (BodyLine line : lines) {
            int y = viewportTop + line.offsetY() - scroll;
            if (ErydonTextPanelLayout.showsWholeLine(y, viewportTop, viewportBottom, font.lineHeight)) {
                context.drawString(font, line.text(), left() + 24, y, ErydonConfigUi.TEXT_COLOR, false);
            }
        }
        context.disableScissor();
        super.render(context, mouseX, mouseY, delta);
    }
    @Override public boolean mouseScrolled(double x, double y, double horizontalAmount, double amount) {
        scroll = Mth.clamp(scroll - (int) Math.round(amount * lineHeight() * 3), 0, maxScroll());
        return true;
    }
    @Override public boolean keyPressed(int key, int scanCode, int modifiers) {
        if (maxScroll() == 0) return super.keyPressed(key, scanCode, modifiers);
        switch (key) {
            case GLFW.GLFW_KEY_PAGE_UP -> scroll -= pageStep();
            case GLFW.GLFW_KEY_PAGE_DOWN -> scroll += pageStep();
            case GLFW.GLFW_KEY_HOME -> scroll = 0;
            case GLFW.GLFW_KEY_END -> scroll = maxScroll();
            default -> { return super.keyPressed(key, scanCode, modifiers); }
        }
        scroll = Mth.clamp(scroll, 0, maxScroll());
        return true;
    }
    @Override public void onClose() { if (minecraft != null) minecraft.setScreen(parent); }
    private record BodyLine(FormattedCharSequence text, int offsetY) { }
}
