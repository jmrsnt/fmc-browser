package br.com.futuremc.browser.screen;

import it.unimi.dsi.fastutil.booleans.BooleanConsumer;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

/** Confirmation shown before a chat link opens in the browser. */
public final class LinkPromptScreen extends Screen {
    private static final ResourceLocation LINK = ResourceLocation.fromNamespaceAndPath("mcbrowser", "textures/gui/pixelarticons/link.png");
    private static final ResourceLocation OPEN = ResourceLocation.fromNamespaceAndPath("mcbrowser", "textures/gui/pixelarticons/external-link.png");
    private static final ResourceLocation COPY = ResourceLocation.fromNamespaceAndPath("mcbrowser", "textures/gui/pixelarticons/copy.png");
    private static final ResourceLocation CLOSE = ResourceLocation.fromNamespaceAndPath("mcbrowser", "textures/gui/pixelarticons/close.png");
    private static final ResourceLocation LOCK = ResourceLocation.fromNamespaceAndPath("mcbrowser", "textures/gui/pixelarticons/lock.png");
    private static final Component WARNING = Component.translatable("fmcbrowser.link_prompt.warning");
    private static final int CONTENT_WIDTH = 320;

    private final String url;
    private final BooleanConsumer callback;
    private PromptButton copyButton;
    private boolean finished;

    public LinkPromptScreen(String url, BooleanConsumer callback) {
        super(Component.literal(net.minecraft.client.resources.language.I18n.get("fmcbrowser.link_prompt.title")));
        this.url = url == null ? "" : url;
        this.callback = callback;
    }

    private List<String> urlLines() {
        int max = CONTENT_WIDTH - 16;
        List<String> lines = new ArrayList<>();
        String rest = url;
        while (!rest.isEmpty() && lines.size() < 4) {
            String line = font.plainSubstrByWidth(rest, max);
            if (line.isEmpty()) line = rest.substring(0, 1);
            rest = rest.substring(line.length());
            if (!rest.isEmpty() && lines.size() == 3) {
                line = font.plainSubstrByWidth(line, Math.max(0, max - font.width("..."))) + "...";
                rest = "";
            }
            lines.add(line);
        }
        if (lines.isEmpty()) lines.add("");
        return lines;
    }

    private Layout layout() {
        int urlHeight = urlLines().size() * font.lineHeight + 8;
        int warningHeight = font.split(WARNING, CONTENT_WIDTH - 18).size() * font.lineHeight;
        int height = 22 + 16 + font.lineHeight + 8 + urlHeight + 12 + warningHeight + 14 + 20 + 16;
        int top = this.height / 2 - height / 2;
        int left = this.width / 2 - CONTENT_WIDTH / 2;
        int contentTop = top + 22 + 16;
        int urlTop = contentTop + font.lineHeight + 8;
        int warningTop = urlTop + urlHeight + 12;
        int buttonsY = warningTop + warningHeight + 14;
        return new Layout(left, top, top + height, contentTop, urlTop, urlHeight, warningTop, buttonsY);
    }

    @Override
    protected void init() {
        Layout layout = layout();
        int buttonWidth = 102;
        int gap = 7;
        int x = layout.left + (CONTENT_WIDTH - (buttonWidth * 3 + gap * 2)) / 2;
        PromptButton open = addRenderableWidget(new PromptButton(x, layout.buttonsY, buttonWidth, Component.literal(net.minecraft.client.resources.language.I18n.get("fmcbrowser.action.open")), OPEN, 14, true, button -> finish(true)));
        copyButton = addRenderableWidget(new PromptButton(x + buttonWidth + gap, layout.buttonsY, buttonWidth, Component.literal(net.minecraft.client.resources.language.I18n.get("fmcbrowser.action.copy")), COPY, 14, false, button -> copy()));
        addRenderableWidget(new PromptButton(x + (buttonWidth + gap) * 2, layout.buttonsY, buttonWidth, Component.literal(net.minecraft.client.resources.language.I18n.get("fmcbrowser.action.no")), CLOSE, 13, false, button -> finish(false)));
        setInitialFocus(open);
    }

    private void copy() {
        if (minecraft != null) minecraft.keyboardHandler.setClipboard(url);
        copyButton.setMessage(Component.literal(net.minecraft.client.resources.language.I18n.get("fmcbrowser.action.copied")));
    }

    private void finish(boolean open) {
        if (finished) return;
        finished = true;
        callback.accept(open);
    }

    @Override
    public void onClose() { finish(false); }

    @Override
    public void renderBackground(GuiGraphics g, int mx, int my, float delta) {
        Layout layout = layout();
        int l = layout.left - 18;
        int r = layout.left + CONTENT_WIDTH + 18;
        renderBlurredBackground(delta);
        g.fill(0, 0, width, height, 0x28000000);
        g.fill(l + 4, layout.top + 4, r + 4, layout.bottom + 4, 0x70000000);
        g.fill(l - 2, layout.top - 2, r + 2, layout.bottom + 2, 0xFF0D0F12);
        g.fill(l - 1, layout.top - 1, r + 1, layout.bottom + 1, 0xFF373B42);
        g.fill(l, layout.top, r, layout.bottom, 0xFF252A2E);
        g.fill(l, layout.top, r, layout.top + 22, 0xFF52605B);
        g.fill(layout.left, layout.urlTop, layout.left + CONTENT_WIDTH, layout.urlTop + layout.urlHeight, 0xFFF7F8F8);
    }

    @Override
    public void render(GuiGraphics g, int mx, int my, float delta) {
        super.render(g, mx, my, delta);
        Layout layout = layout();
        g.blit(LINK, layout.left - 12, layout.top + 4, 14, 14, 0F, 0F, 24, 24, 24, 24);
        g.drawString(font, net.minecraft.client.resources.language.I18n.get("fmcbrowser.link_prompt.title"), layout.left + 6, layout.top + 7, 0xFFF5F5F5, false);
        g.drawCenteredString(font, net.minecraft.client.resources.language.I18n.get("fmcbrowser.link_prompt.confirm"), width / 2, layout.contentTop, 0xFFFFFFFF);
        int lineY = layout.urlTop + 4;
        for (String line : urlLines()) {
            g.drawString(font, line, layout.left + 8, lineY, 0xFF191C20, false);
            lineY += font.lineHeight;
        }
        g.blit(LOCK, layout.left, layout.warningTop, 12, 12, 0F, 0F, 24, 24, 24, 24);
        int warningY = layout.warningTop + 2;
        for (var line : font.split(WARNING, CONTENT_WIDTH - 18)) {
            g.drawString(font, line, layout.left + 16, warningY, 0xFFFFD588, false);
            warningY += font.lineHeight;
        }
    }

    @Override
    public boolean isPauseScreen() { return false; }

    private record Layout(int left, int top, int bottom, int contentTop, int urlTop, int urlHeight, int warningTop, int buttonsY) {}

    private final class PromptButton extends Button {
        private final ResourceLocation icon;
        private final int iconSize;
        private final boolean primary;

        PromptButton(int x, int y, int width, Component label, ResourceLocation icon, int iconSize, boolean primary, OnPress press) {
            super(x, y, width, 20, label, press, DEFAULT_NARRATION);
            this.icon = icon;
            this.iconSize = iconSize;
            this.primary = primary;
        }

        @Override
        protected void renderWidget(GuiGraphics g, int mx, int my, float delta) {
            int color = primary
                    ? (isHoveredOrFocused() ? 0xFF687A73 : 0xFF52605B)
                    : (isHoveredOrFocused() ? 0xFF6A7278 : 0xFF51575C);
            g.fill(getX(), getY(), getX() + getWidth(), getY() + getHeight(), color);
            int textWidth = font.width(getMessage());
            int start = getX() + Math.max(4, (getWidth() - (iconSize + 4 + textWidth)) / 2);
            g.blit(icon, start, getY() + (20 - iconSize) / 2, iconSize, iconSize, 0F, 0F, 24, 24, 24, 24);
            g.drawString(font, getMessage(), start + iconSize + 4, getY() + 6, 0xFFFFFFFF, false);
        }
    }
}
