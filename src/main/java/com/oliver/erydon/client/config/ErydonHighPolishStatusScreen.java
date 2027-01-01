package com.oliver.erydon.client.config;

import com.oliver.erydon.ErydonConfig;
import com.oliver.erydon.HighPolishSettings;
import com.oliver.erydon.client.ErydonHighPolish;
import com.oliver.erydon.client.ErydonHighPolishStatus;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Read-only, scrollable saved/startup/runtime details; opening this never applies draft choices. */
final class ErydonHighPolishStatusScreen extends ErydonConfigUi.PanelScreen {
    private final Screen parent;
    private final HighPolishSettings draft;
    private int scroll;
    private int maxScroll;
    private List<Component> statusParagraphs;
    private final List<FormattedCharSequence> lines = new ArrayList<>();

    ErydonHighPolishStatusScreen(Screen parent, HighPolishSettings draft) {
        super(Component.translatable("screen.erydon.polish.status"));
        this.parent = parent;
        this.draft = draft;
    }

    private int panelWidth() { return Math.min(540, Math.max(260, width - 24)); }
    private int panelHeight() { return Math.max(238, Math.min(400, height - 16)); }
    private int left() { return (width - panelWidth()) / 2; }
    private int top() { return Math.max(0, (height - panelHeight()) / 2); }

    @Override protected void init() {
        // Runtime options are queried on open/resize, never from render or terrain mesh emission.
        statusParagraphs = paragraphs();
        lines.clear();
        for (Component paragraph : statusParagraphs) {
            if (!lines.isEmpty()) lines.add(FormattedCharSequence.EMPTY);
            lines.addAll(ErydonConfigUi.wrapReadable(paragraph, panelWidth() - 54, ErydonConfigUi.BODY_TEXT_SCALE));
        }
        addRenderableWidget(new ErydonConfigUi.ScrollBar(left() + panelWidth() - 23, top() + 70,
                panelHeight() - 120, () -> scroll, () -> maxScroll, value -> scroll = value,
                ErydonConfigUi.lineHeight(ErydonConfigUi.BODY_TEXT_SCALE), panelHeight() - 120));
        addRenderableWidget(new ErydonConfigUi.Button(left() + 20, top() + panelHeight() - 34,
                panelWidth() - 40, 20, Component.translatable("gui.back"), 64, 84, button -> onClose()));
    }

    private List<Component> paragraphs() {
        var saved = ErydonConfig.clientSettings().highPolish();
        var startup = ErydonHighPolish.activeSettings();
        var runtime = ErydonHighPolishStatus.capture();
        List<Component> result = new ArrayList<>();
        result.add(Component.translatable("option.erydon.polish.status.saved", summary(saved)));
        result.add(Component.translatable("option.erydon.polish.status.startup", summary(startup)));
        if (!draft.equals(saved)) result.add(Component.translatable("option.erydon.polish.status.draft", summary(draft)));
        result.add(Component.translatable("option.erydon.polish.preferences."
                + ErydonHighPolishStatus.preferences(draft, saved, startup).name().toLowerCase(Locale.ROOT)));
        result.add(Component.translatable("option.erydon.polish.status."
                + runtime.state().name().toLowerCase(Locale.ROOT)));
        if (!runtime.detail().isBlank()) result.add(Component.literal(runtime.detail()));
        result.add(Component.translatable("option.erydon.polish.status.scope"));
        result.add(Component.translatable("option.erydon.high_polish.restart"));
        for (String material : HighPolishSettings.MATERIALS) {
            var savedStone = saved.stones().get(material);
            var startupStone = startup.stones().get(material);
            var draftStone = draft.stones().get(material);
            if (savedStone.equals(startupStone) && draftStone.equals(savedStone)) continue;
            result.add(Component.literal(Character.toUpperCase(material.charAt(0)) + material.substring(1)));
            result.add(Component.translatable("option.erydon.polish.status.saved", stoneSummary(savedStone)));
            result.add(Component.translatable("option.erydon.polish.status.startup", stoneSummary(startupStone)));
            if (!draftStone.equals(savedStone))
                result.add(Component.translatable("option.erydon.polish.status.draft", stoneSummary(draftStone)));
        }
        return result;
    }

    private static Component stoneSummary(HighPolishSettings.Stone stone) {
        return Component.translatable("option.erydon.polish.stone_values", finish(stone.base().key()),
                finish(stone.herringbone().key()), finish(stone.weave().key()), finish(stone.inlays().key()));
    }

    private static Component finish(String key) { return Component.translatable("option.erydon.polish." + key); }

    private static Component summary(HighPolishSettings settings) {
        return Component.translatable("option.erydon.polish.status.summary", onOff(settings.enabled()),
                onOff(settings.glazing()), onOff(settings.twoWay()));
    }

    private static Component onOff(boolean value) {
        return Component.translatable(value ? "option.erydon.polish.on" : "option.erydon.polish.off");
    }

    @Override public void render(GuiGraphics context, int mouseX, int mouseY, float delta) {
        ErydonConfigUi.drawBlackBackground(context, width, height);
        int x = left(), y = top(), w = panelWidth(), h = panelHeight();
        ErydonConfigUi.drawPanelBackground(context, x, y, x + w, y + h);
        ErydonConfigUi.drawPageTitle(context, title, x + w / 2, y + ErydonConfigUi.PAGE_TITLE_Y_OFFSET);
        int contentTop = y + 70, contentBottom = y + h - 50;
        int lineHeight = ErydonConfigUi.lineHeight(ErydonConfigUi.BODY_TEXT_SCALE);
        int firstLineY = contentTop + ErydonTextPanelLayout.INK_ABOVE_DRAW_Y;
        int inkBottom = firstLineY + Math.max(0, lines.size() - 1) * lineHeight + font.lineHeight;
        maxScroll = Math.max(0, inkBottom - contentBottom);
        scroll = Math.min(scroll, maxScroll);
        context.enableScissor(x + 20, contentTop, x + w - 20, contentBottom);
        for (int i = 0; i < lines.size(); i++) {
            int lineY = firstLineY + i * lineHeight - scroll;
            if (ErydonTextPanelLayout.showsWholeLine(lineY, contentTop, contentBottom, font.lineHeight)) {
                context.drawString(font, lines.get(i), x + 24, lineY, ErydonConfigUi.TEXT_COLOR, false);
            }
        }
        context.disableScissor();
        super.render(context, mouseX, mouseY, delta);
    }

    @Override public boolean mouseScrolled(double mouseX, double mouseY, double horizontalAmount, double amount) {
        scroll = Math.max(0, Math.min(maxScroll, scroll - (int) Math.round(amount * 24)));
        return true;
    }

    @Override public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (keyCode == GLFW.GLFW_KEY_HOME || keyCode == GLFW.GLFW_KEY_END) {
            scroll = keyCode == GLFW.GLFW_KEY_HOME ? 0 : maxScroll;
            return true;
        }
        int step = switch (keyCode) {
            case GLFW.GLFW_KEY_DOWN -> 24;
            case GLFW.GLFW_KEY_UP -> -24;
            case GLFW.GLFW_KEY_PAGE_UP -> -100;
            case GLFW.GLFW_KEY_PAGE_DOWN -> 100;
            default -> 0;
        };
        if (step != 0) {
            scroll = Math.max(0, Math.min(maxScroll, scroll + step));
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    @Override public Component getNarrationMessage() {
        if (statusParagraphs == null) statusParagraphs = paragraphs();
        var narration = title.copy();
        for (Component paragraph : statusParagraphs) narration.append(". ").append(paragraph);
        return narration;
    }

    @Override public void onClose() { if (minecraft != null) minecraft.setScreen(parent); }
}
