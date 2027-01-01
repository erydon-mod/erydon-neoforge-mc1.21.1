package com.oliver.erydon.client.config;

import com.oliver.erydon.client.FamilyClientPreferences;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/** The notice preference is shared with the companion mods in this instance. */
public final class ErydonFamilyConfigScreen extends ErydonConfigUi.PanelScreen {
    private final Screen parent;
    private boolean showNotice = FamilyClientPreferences.showResourcePackNotice();
    private boolean saveFailed;

    public ErydonFamilyConfigScreen(Screen parent) {
        super(Component.translatable("screen.erydon.family_preferences.title"));
        this.parent = parent;
    }

    @Override
    protected void init() {
        int x = ErydonConfigUi.panelLeft(width) + 24;
        int y = ErydonConfigUi.panelTop(height, ErydonConfigUi.FORM_PANEL_HEIGHT);
        int w = ErydonConfigUi.panelWidth(width) - 48;
        addRenderableWidget(new ErydonConfigUi.Toggle(x, y + 78, w, 24,
                Component.translatable("option.erydon.family.pack_notice"),
                Component.translatable("option.erydon.family.pack_notice.description"),
                () -> showNotice, value -> showNotice = value));
        int bottom = y + ErydonConfigUi.FORM_PANEL_HEIGHT - 29;
        addRenderableWidget(new ErydonConfigUi.Button(x, bottom, (w - 8) / 2, 20,
                Component.translatable("gui.cancel"), 146, 172, button -> onClose()));
        addRenderableWidget(new ErydonConfigUi.Button(x + (w + 8) / 2, bottom, (w - 8) / 2, 20,
                Component.translatable("gui.done"), 188, 306, button -> {
                    if (FamilyClientPreferences.saveResourcePackNotice(showNotice)) onClose();
                    else saveFailed = true;
                }).withStyle(ErydonConfigUi.Button.Style.PRIMARY));
    }

    @Override
    public void render(GuiGraphics context, int mouseX, int mouseY, float delta) {
        ErydonConfigUi.drawBlackBackground(context, width, height);
        int left = ErydonConfigUi.panelLeft(width);
        int top = ErydonConfigUi.panelTop(height, ErydonConfigUi.FORM_PANEL_HEIGHT);
        int w = ErydonConfigUi.panelWidth(width);
        ErydonConfigUi.drawPanelBackground(context, left, top, left + w, top + ErydonConfigUi.FORM_PANEL_HEIGHT);
        ErydonConfigUi.drawPageTitle(context, title, left + w / 2, top + ErydonConfigUi.PAGE_TITLE_Y_OFFSET);
        Component description = Component.translatable("option.erydon.family.pack_notice.description");
        int descriptionTop = top + 113;
        int descriptionBottom = saveFailed ? statusTop(top) - 4
                : top + ErydonConfigUi.FORM_PANEL_HEIGHT - 35;
        int maxLines = Math.max(1, 1 + (descriptionBottom - descriptionTop - font.lineHeight)
                / ErydonConfigUi.lineHeight(ErydonConfigUi.DESCRIPTION_TEXT_SCALE));
        ErydonConfigUi.drawWrappedScaledText(context,
                description, left + 24, descriptionTop, w - 48, maxLines,
                ErydonConfigUi.DESCRIPTION_TEXT_SCALE, ErydonConfigUi.MUTED_TEXT_COLOR);
        if (saveFailed) ErydonConfigUi.drawStatusStrip(context,
                Component.translatable("message.erydon.config.status.save_failed"), left + 24,
                statusTop(top), w - 48, ErydonConfigUi.StatusTone.ERROR);
        super.render(context, mouseX, mouseY, delta);
        if (mouseX >= left + 24 && mouseX < left + w - 24) {
            if (mouseY >= descriptionTop && mouseY < descriptionBottom
                    && ErydonConfigUi.wrap(description.getString(), w - 48, ErydonConfigUi.DESCRIPTION_TEXT_SCALE).size() > maxLines) {
                context.renderTooltip(font, font.split(description, w - 48), mouseX, mouseY);
            } else if (saveFailed && mouseY >= statusTop(top)
                    && mouseY < statusTop(top) + ErydonConfigUi.STATUS_STRIP_HEIGHT) {
                context.renderTooltip(font, font.split(
                        Component.translatable("message.erydon.config.status.save_failed"), w - 48), mouseX, mouseY);
            }
        }
    }

    private static int statusTop(int panelTop) {
        return panelTop + ErydonConfigUi.FORM_PANEL_HEIGHT - 29 - ErydonConfigUi.STATUS_STRIP_HEIGHT - 4;
    }

    @Override public Component getNarrationMessage() {
        var narration = super.getNarrationMessage().copy().append(". ")
                .append(Component.translatable("option.erydon.family.pack_notice.description"));
        if (saveFailed) narration.append(". ").append(Component.translatable("message.erydon.config.status.save_failed"));
        return narration;
    }

    @Override
    public void onClose() { if (minecraft != null) minecraft.setScreen(parent); }
}
