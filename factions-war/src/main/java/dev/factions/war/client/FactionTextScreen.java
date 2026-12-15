package dev.factions.war.client;

import dev.factions.war.ui.FactionUiPayload;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import java.util.List;

/**
 * Scrollable text screen for chronicle, diplomacy, economy, army and social
 * data (spec 29). Vanilla-only: pure code rendering, no new content.
 */
public class FactionTextScreen extends Screen {

    private static final int LINE_HEIGHT = 12;
    private static final int MARGIN = 12;
    private static final int SCROLL_STEP = 3;

    private final List<String> lines;
    private int offset;

    public FactionTextScreen(FactionUiPayload payload) {
        super(Component.translatable(titleKey(payload.kind()), payload.title()));
        this.lines = payload.lines();
    }

    static String titleKey(String kind) {
        return "screen.factionswar." + kind + ".title";
    }

    @Override
    public void render(GuiGraphics gfx, int mouseX, int mouseY, float partialTick) {
        super.render(gfx, mouseX, mouseY, partialTick);
        var font = this.minecraft != null ? this.minecraft.font : this.font;
        int maxWidth = this.width - MARGIN * 2;
        int y = 24;
        int visible = 0;
        for (int i = offset; i < lines.size() && y < this.height - MARGIN; i++) {
            String line = lines.get(i);
            String clipped = font.plainSubstrByWidth(line, maxWidth);
            gfx.drawString(font, clipped, MARGIN, y, 0xFFFFFF, true);
            y += LINE_HEIGHT;
            visible++;
        }
        if (lines.isEmpty()) {
            gfx.drawCenteredString(font, "-", this.width / 2, this.height / 2, 0xAAAAAA);
        }
        if (offset > 0 || offset + visible < lines.size()) {
            String indicator = (offset + 1) + "-" + (offset + visible) + " / " + lines.size();
            gfx.drawString(font, indicator, MARGIN, this.height - MARGIN - 4, 0x888888, true);
        }
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        int visibleRows = Math.max(1, (this.height - 24 - MARGIN) / LINE_HEIGHT);
        int maxOffset = Math.max(0, lines.size() - visibleRows);
        offset = Math.max(0, Math.min(maxOffset, offset + (scrollY > 0 ? -SCROLL_STEP : SCROLL_STEP)));
        return true;
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
