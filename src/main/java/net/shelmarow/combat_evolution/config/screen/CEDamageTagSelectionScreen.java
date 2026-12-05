package net.shelmarow.combat_evolution.config.screen;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.function.Consumer;

/** 搜索并勾选攻击附加的伤害标签，应用前不修改父页面的数据。 */
@OnlyIn(Dist.CLIENT)
final class CEDamageTagSelectionScreen extends Screen {
    private static final int ROW_HEIGHT = 29;
    private static final String PREFIX = "config.combat_evolution.damage_tag.";
    private final Screen parent;
    private final Consumer<List<String>> onApply;
    private final Set<String> selected;
    private final List<String> options;
    private final List<String> filtered = new ArrayList<>();
    private final CEDatapackScrollbar scrollbar = new CEDatapackScrollbar();
    private EditBox search;
    private int left, top, panelWidth, bottom, listTop, listBottom, scroll;

    CEDamageTagSelectionScreen(Screen parent, String value, Consumer<List<String>> onApply) {
        super(Component.translatable("config.combat_evolution.damage_tags_title"));
        this.parent = parent;
        this.onApply = onApply;
        this.selected = new LinkedHashSet<>(CEDamageTagSelectionData.selection(value));
        Minecraft client = Minecraft.getInstance();
        List<String> loaded = client.level == null ? List.of()
                : client.level.registryAccess().registryOrThrow(Registries.DAMAGE_TYPE).getTagNames()
                .map(tag -> tag.location().toString()).toList();
        this.options = CEDamageTagSelectionData.options(loaded, selected);
    }

    @Override
    protected void init() {
        String query = search == null ? "" : search.getValue();
        int previousScroll = scroll;
        super.init();
        panelWidth = Math.max(1, Math.min(680, width - 12));
        left = (width - panelWidth) / 2;
        top = Math.min(8, Math.max(0, height / 12));
        bottom = Math.max(top + 1, height - 8);
        listTop = Math.min(top + 77, Math.max(top, bottom - 36));
        listBottom = Math.max(listTop, bottom - 36);
        addRenderableWidget(CEDatapackHelp.toggle(left, top, panelWidth));
        search = new EditBox(font, left + 12, top + 32, Math.max(1, panelWidth - 24), 20,
                Component.translatable("config.combat_evolution.datapack_search_options"));
        search.setHint(Component.translatable("config.combat_evolution.damage_tags_search"));
        search.setResponder(this::filter);
        search.setValue(query);
        filter(query);
        scroll = Math.max(0, Math.min(previousScroll, Math.max(0, filtered.size() - visibleRows())));
        addRenderableWidget(search);
        CEDatapackHelp.attach(search, CEDatapackHelp.text("field.damage_tags"));

        int buttonWidth = Math.max(1, Math.min(94, (panelWidth - 36) / 3));
        addRenderableWidget(new CEDatapackButton(left + 12, bottom - 27, buttonWidth, 20,
                Component.translatable("config.combat_evolution.damage_tags_clear"), false, selected::clear));
        addRenderableWidget(new CEDatapackButton(left + panelWidth - 18 - buttonWidth * 2, bottom - 27,
                buttonWidth, 20, Component.translatable("config.combat_evolution.cancel"), false, this::onClose));
        addRenderableWidget(new CEDatapackButton(left + panelWidth - 12 - buttonWidth, bottom - 27,
                buttonWidth, 20, Component.translatable("config.combat_evolution.apply"), true, () -> {
            onApply.accept(List.copyOf(selected));
            onClose();
        }));
    }

    private static Component label(String id) {
        String key = PREFIX + id.replace(':', '.');
        return I18n.exists(key) ? Component.translatable(key) : Component.literal(id);
    }

    private static Component help(String id) {
        String key = PREFIX + id.replace(':', '.') + ".help";
        Component description = I18n.exists(key) ? Component.translatable(key)
                : Component.translatable("config.combat_evolution.damage_tags_custom_help");
        return label(id).copy().append("\n").append(id).append("\n").append(description);
    }

    private void filter(String query) {
        filtered.clear();
        String normalized = query.trim().toLowerCase(Locale.ROOT);
        for (String id : options) {
            if (id.toLowerCase(Locale.ROOT).contains(normalized)
                    || label(id).getString().toLowerCase(Locale.ROOT).contains(normalized)) filtered.add(id);
        }
        scroll = 0;
    }

    private int visibleRows() { return Math.max(0, (listBottom - listTop) / ROW_HEIGHT); }

    private int hoveredIndex(double mouseX, double mouseY) {
        if (mouseX < left + 9 || mouseX >= left + panelWidth - 19
                || mouseY < listTop || mouseY >= listTop + visibleRows() * ROW_HEIGHT) return -1;
        int index = scroll + (int) (mouseY - listTop) / ROW_HEIGHT;
        return index < filtered.size() ? index : -1;
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (scrollbar.press(mouseX, mouseY, button, left + panelWidth - 13, listTop, listBottom,
                filtered.size(), visibleRows(), scroll, value -> scroll = value)) return true;
        int index = hoveredIndex(mouseX, mouseY);
        if (button == 0 && index >= 0) {
            String id = filtered.get(index);
            if (!selected.remove(id)) selected.add(id);
            return true;
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double delta) {
        if (mouseX >= left + 8 && mouseX < left + panelWidth - 8 && mouseY >= listTop && mouseY < listBottom) {
            scroll = Math.max(0, Math.min(Math.max(0, filtered.size() - visibleRows()),
                    scroll - (int) Math.signum(delta) * 3));
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, delta);
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY) {
        if (scrollbar.drag(mouseY, button, value -> scroll = value)) return true;
        return super.mouseDragged(mouseX, mouseY, button, dragX, dragY);
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        if (scrollbar.release(button)) return true;
        return super.mouseReleased(mouseX, mouseY, button);
    }

    @Override
    public void onClose() { if (minecraft != null) minecraft.setScreen(parent); }

    @Override
    public void render(@NotNull GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        renderBackground(graphics);
        graphics.fill(0, 0, width, height, 0xB0090D13);
        graphics.fill(left, top, left + panelWidth, bottom, 0xE6161D27);
        graphics.fill(left, top, left + panelWidth, top + 1, 0xFF3A4656);
        graphics.fill(left, bottom - 1, left + panelWidth, bottom, 0xFF3A4656);
        graphics.fill(left, top, left + 1, bottom, 0xFF3A4656);
        graphics.fill(left + panelWidth - 1, top, left + panelWidth, bottom, 0xFF3A4656);
        CEDatapackHelp.drawTitle(graphics, font, title, left, panelWidth, top + 11);
        graphics.drawString(font, Component.translatable("config.combat_evolution.damage_tags_count", selected.size()),
                left + 13, top + 59, 0xFF8BE2FF);
        String count = filtered.size() + " / " + options.size();
        graphics.drawString(font, count, left + panelWidth - 14 - font.width(count), top + 59, 0xFFA9B5C4);
        graphics.fill(left + 8, listTop, left + panelWidth - 8, listBottom, 0xA91D2632);
        graphics.enableScissor(left + 8, listTop, left + panelWidth - 8, listBottom);
        int hovered = hoveredIndex(mouseX, mouseY);
        for (int row = 0; row < visibleRows() && row + scroll < filtered.size(); row++) {
            int index = row + scroll;
            int y = listTop + row * ROW_HEIGHT;
            String id = filtered.get(index);
            boolean active = selected.contains(id);
            graphics.fill(left + 9, y, left + panelWidth - 19, y + ROW_HEIGHT - 1,
                    active ? 0xFF214D69 : index == hovered ? 0xFF34485C : 0xA91D2632);
            graphics.fill(left + 15, y + 9, left + 27, y + 21, 0xFF526477);
            graphics.fill(left + 16, y + 10, left + 26, y + 20, 0xFF101923);
            if (active) graphics.fill(left + 18, y + 12, left + 24, y + 18, 0xFF64D2FF);
            String name = label(id).getString();
            int textWidth = Math.max(1, panelWidth - 61);
            graphics.drawString(font, font.plainSubstrByWidth(name, textWidth),
                    left + 34, y + (name.equals(id) ? 10 : 4), 0xFFE7ECF2);
            if (!name.equals(id)) graphics.drawString(font, font.plainSubstrByWidth(id, textWidth),
                    left + 34, y + 16, 0xFFA9B5C4);
        }
        if (filtered.isEmpty()) graphics.drawString(font,
                Component.translatable("config.combat_evolution.damage_tags_empty"), left + 16, listTop + 10, 0xFFA9B5C4);
        graphics.disableScissor();
        scrollbar.render(graphics, left + panelWidth - 13, listTop, listBottom, filtered.size(), visibleRows(), scroll);
        CEDatapackViewport.drawDividers(graphics, left + 8, left + panelWidth - 8, listTop, listBottom);
        super.render(graphics, mouseX, mouseY, partialTick);
        CEDatapackHelp.render(this, graphics, font, mouseX, mouseY,
                hovered < 0 ? null : help(filtered.get(hovered)), false, widget -> true);
    }
}
