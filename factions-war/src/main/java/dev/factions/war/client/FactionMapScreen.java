package dev.factions.war.client;

import dev.factions.war.ui.FactionUiPayload;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import java.util.List;

/**
 * Faction map screen (spec 29). Draws capital dots, labels and war lines from
 * payload data with auto-fit scaling; no new map items are created (vanilla
 * content rule 2).
 */
public class FactionMapScreen extends Screen {

    private static final int MARGIN = 20;
    private static final int MAX_SCALE = 8;

    private final List<FactionUiPayload.Dot> dots;
    private final List<FactionUiPayload.WarLine> warLines;
    private double scale = 1.0;
    private double centerX;
    private double centerZ;

    public FactionMapScreen(FactionUiPayload payload) {
        super(Component.translatable(FactionTextScreen.titleKey(payload.kind()), payload.title()));
        this.dots = payload.dots();
        this.warLines = payload.warLines();
        computeBounds();
    }

    private void computeBounds() {
        long minX = Long.MAX_VALUE;
        long maxX = Long.MIN_VALUE;
        long minZ = Long.MAX_VALUE;
        long maxZ = Long.MIN_VALUE;
        boolean any = false;
        for (FactionUiPayload.Dot d : dots) {
            any = true;
            minX = Math.min(minX, d.x());
            maxX = Math.max(maxX, d.x());
            minZ = Math.min(minZ, d.z());
            maxZ = Math.max(maxZ, d.z());
        }
        for (FactionUiPayload.WarLine l : warLines) {
            any = true;
            minX = Math.min(minX, Math.min(l.x1(), l.x2()));
            maxX = Math.max(maxX, Math.max(l.x1(), l.x2()));
            minZ = Math.min(minZ, Math.min(l.z1(), l.z2()));
            maxZ = Math.max(maxZ, Math.max(l.z1(), l.z2()));
        }
        if (!any) {
            centerX = 0;
            centerZ = 0;
            scale = 1.0;
            return;
        }
        centerX = (minX + maxX) / 2.0;
        centerZ = (minZ + maxZ) / 2.0;
        double spanX = Math.max(1, maxX - minX);
        double spanZ = Math.max(1, maxZ - minZ);
        double fitX = (this.width - MARGIN * 2) / spanX;
        double fitZ = (this.height - MARGIN * 2) / spanZ;
        scale = Math.min(Math.min(fitX, fitZ), MAX_SCALE);
    }

    private int toScreenX(double worldX) {
        return (int) Math.round(this.width / 2.0 + (worldX - centerX) * scale);
    }

    private int toScreenZ(double worldZ) {
        return (int) Math.round(this.height / 2.0 + (worldZ - centerZ) * scale);
    }

    @Override
    public void render(GuiGraphics gfx, int mouseX, int mouseY, float partialTick) {
        super.render(gfx, mouseX, mouseY, partialTick);
        var font = this.minecraft != null ? this.minecraft.font : this.font;

        for (FactionUiPayload.WarLine line : warLines) {
            drawLine(gfx, line.x1(), line.z1(), line.x2(), line.z2(), line.color());
        }
        for (FactionUiPayload.Dot d : dots) {
            int sx = toScreenX(d.x());
            int sz = toScreenZ(d.z());
            gfx.fill(sx - 1, sz - 1, sx + 2, sz + 2, d.color());
            String label = font.plainSubstrByWidth(d.label(), Math.max(8, this.width - sx - 8));
            gfx.drawString(font, label, sx + 4, sz - 4, 0xFFFFFF, true);
        }
        if (dots.isEmpty() && warLines.isEmpty()) {
            gfx.drawCenteredString(font, "-", this.width / 2, this.height / 2, 0xAAAAAA);
        }
    }

    private void drawLine(GuiGraphics gfx, int x1, int z1, int x2, int z2, int color) {
        int sx1 = toScreenX(x1);
        int sz1 = toScreenZ(z1);
        int sx2 = toScreenX(x2);
        int sz2 = toScreenZ(z2);
        int dx = Math.abs(sx2 - sx1);
        int dz = Math.abs(sz2 - sz1);
        int stepX = sx1 < sx2 ? 1 : -1;
        int stepZ = sz1 < sz2 ? 1 : -1;
        int error = dx - dz;
        int x = sx1;
        int z = sz1;
        int guard = 0;
        while (guard++ < 4096) {
            gfx.fill(x, z, x + 1, z + 1, color);
            if (x == sx2 && z == sz2) {
                break;
            }
            int doubled = 2 * error;
            if (doubled > -dz) {
                error -= dz;
                x += stepX;
            }
            if (doubled < dx) {
                error += dx;
                z += stepZ;
            }
        }
    }

    @Override
    public void resize(net.minecraft.client.Minecraft minecraft, int width, int height) {
        super.resize(minecraft, width, height);
        computeBounds();
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
