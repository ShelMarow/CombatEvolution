package net.shelmarow.combat_evolution.config.screen;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/** 复用主编辑器的青色边线、自动换行、淡入和鼠标跟随样式。 */
@OnlyIn(Dist.CLIENT)
final class CEDatapackTooltip {
    private Component content;
    private double x, y;
    private float alpha;
    private long lastUpdate;
    private boolean positioned;

    void clear() {
        content = null;
        alpha = 0;
        positioned = false;
    }

    void render(GuiGraphics graphics, Font font, Component hovered, int mouseX, int mouseY,
                int screenWidth, int screenHeight) {
        long now = System.nanoTime() / 1_000_000L;
        long elapsed = lastUpdate == 0 ? 16 : Math.min(50, Math.max(0, now - lastUpdate));
        lastUpdate = now;
        if (hovered != null) {
            if (!Objects.equals(content, hovered)) {
                content = hovered;
                if (alpha <= 0) positioned = false;
            }
            alpha = Math.min(1, alpha + elapsed / 110.0F);
        } else alpha = Math.max(0, alpha - elapsed / 110.0F);
        if (alpha <= 0 || content == null) return;

        String text = content.getString();
        int newline = text.indexOf('\n');
        String title = newline < 0 ? "" : text.substring(0, newline);
        String body = newline < 0 ? text : text.substring(newline + 1);
        int maxWidth = Math.max(1, screenWidth - 28);
        int wrapWidth = Math.min(220, maxWidth);
        List<FormattedCharSequence> titleLines = font.split(Component.literal(title), wrapWidth);
        List<FormattedCharSequence> bodyLines = font.split(Component.literal(body), wrapWidth);
        // 矮屏优先增加宽度，使长说明尽可能完整地留在屏幕内。
        while (24 + (titleLines.size() + bodyLines.size()) * 10 > screenHeight - 8 && wrapWidth < maxWidth) {
            wrapWidth = Math.min(maxWidth, wrapWidth + 60);
            titleLines = font.split(Component.literal(title), wrapWidth);
            bodyLines = font.split(Component.literal(body), wrapWidth);
        }
        if (title.isEmpty()) titleLines = List.of();
        int maxLines = Math.max(1, (screenHeight - 28) / 10);
        List<FormattedCharSequence> lines = new ArrayList<>(titleLines);
        lines.addAll(bodyLines);
        if (lines.size() > maxLines) {
            lines = new ArrayList<>(lines.subList(0, maxLines));
            lines.set(lines.size() - 1, Component.literal("…").getVisualOrderText());
        }
        int textWidth = 1;
        for (FormattedCharSequence line : lines) textWidth = Math.max(textWidth, font.width(line));
        int boxWidth = Math.min(Math.max(1, screenWidth - 8), textWidth + 20);
        int boxHeight = 16 + lines.size() * 10;
        int targetX = mouseX + 14;
        if (targetX + boxWidth > screenWidth - 4) targetX = mouseX - boxWidth - 14;
        targetX = Math.max(4, Math.min(targetX, screenWidth - boxWidth - 4));
        int targetY = mouseY + 14;
        if (targetY + boxHeight > screenHeight - 4) targetY = mouseY - boxHeight - 10;
        targetY = Math.max(4, Math.min(targetY, screenHeight - boxHeight - 4));
        float move = 1 - (float) Math.exp(-elapsed / 85.0F);
        if (!positioned) {
            x = targetX;
            y = targetY;
            positioned = true;
        } else {
            x += (targetX - x) * move;
            y += (targetY - y) * move;
        }
        int drawX = Math.max(4, Math.min((int) x, screenWidth - boxWidth - 4));
        int drawY = Math.max(4, Math.min((int) y, screenHeight - boxHeight - 4));
        int opacity = Math.round(alpha * 255);
        graphics.pose().pushPose();
        graphics.pose().translate(0, Math.round((1 - alpha) * 3), 400);
        graphics.fill(drawX, drawY, drawX + boxWidth, drawY + boxHeight, withAlpha(0xF0161D27, opacity));
        graphics.fill(drawX, drawY, drawX + boxWidth, drawY + 1, withAlpha(0xFF64D2FF, opacity));
        graphics.fill(drawX, drawY, drawX + 2, drawY + boxHeight, withAlpha(0xFF64D2FF, opacity));
        graphics.fill(drawX + 2, drawY + boxHeight - 1, drawX + boxWidth, drawY + boxHeight, withAlpha(0xFF405165, opacity));
        for (int index = 0; index < lines.size(); index++) graphics.drawString(font, lines.get(index),
                drawX + 10, drawY + 6 + index * 10,
                withAlpha(index < titleLines.size() ? 0xFF8BE2FF : 0xFFEAF7FC, opacity));
        graphics.pose().popPose();
    }

    private static int withAlpha(int color, int alpha) {
        return ((color >>> 24) * alpha / 255 << 24) | (color & 0x00FFFFFF);
    }
}
