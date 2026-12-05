package net.shelmarow.combat_evolution.config.screen;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import net.shelmarow.combat_evolution.CombatEvolution;
import org.jetbrains.annotations.NotNull;
import yesman.epicfight.api.asset.AssetAccessor;
import yesman.epicfight.api.client.model.Meshes;
import yesman.epicfight.api.client.model.SkinnedMesh;
import yesman.epicfight.client.gui.datapack.widgets.ModelPreviewer;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;
import java.util.function.Function;

@OnlyIn(Dist.CLIENT)
final class CEDatapackOptionSelectionScreen extends Screen {
    private static final int ROW_HEIGHT = 20;
    private final Screen parent;
    private final List<String> options;
    private final Consumer<String> onSelect;
    private final String selected;
    private final Function<String, Component> optionLabel;
    private final Component searchHint;
    private final List<String> filtered = new ArrayList<>();
    private final CEDatapackScrollbar scrollbar = new CEDatapackScrollbar();
    private EditBox search;
    private Function<String, Component> optionHelp = CEDatapackHelp::option;
    private int left, top, panelWidth, bottom, listTop, listBottom, scroll;
    private int listRight;
    private boolean modelPreview;
    private String previewSelection;
    private ModelPreviewer previewer;
    private CEDatapackButton confirmButton;
    private boolean previewAvailable;
    private int previewFooterY;

    CEDatapackOptionSelectionScreen(Screen parent, Component title, List<String> options, String selected, Consumer<String> onSelect) {
        this(parent, title, options, selected, onSelect, Component::literal,
                Component.translatable("config.combat_evolution.datapack_option_search_hint"));
    }

    CEDatapackOptionSelectionScreen(Screen parent, Component title, List<String> options, String selected,
                                    Consumer<String> onSelect, Function<String, Component> optionLabel, Component searchHint) {
        super(title);
        this.parent = parent;
        this.options = List.copyOf(options);
        this.selected = selected;
        this.onSelect = onSelect;
        this.optionLabel = optionLabel;
        this.searchHint = searchHint;
        this.optionHelp = value -> {
            Component help = CEDatapackHelp.option(value);
            return help != null ? help : CEDatapackHelp.label(title);
        };
        filtered.addAll(options);
    }

    CEDatapackOptionSelectionScreen withHelp(Function<String, Component> help) {
        this.optionHelp = help;
        return this;
    }

    CEDatapackOptionSelectionScreen withModelPreview() {
        modelPreview = true;
        previewSelection = selected;
        return this;
    }

    @Override
    protected void init() {
        String query = search == null ? "" : search.getValue();
        int previousScroll = scroll;
        destroyPreview();
        super.init();
        panelWidth = Math.max(1, Math.min(modelPreview ? 920 : 620, width - 12));
        left = (width - panelWidth) / 2;
        top = Math.min(8, Math.max(0, height / 12));
        bottom = Math.max(top + 1, height - 8);
        listRight = modelPreview ? left + panelWidth / 2 - 8 : left + panelWidth - 8;
        int previewWidth = Math.max(1, panelWidth / 2 - 20);
        previewFooterY = bottom - 51 - font.split(Component.translatable(
                "config.combat_evolution.datapack_model_preview_help"), previewWidth).size() * font.lineHeight;
        addRenderableWidget(CEDatapackHelp.toggle(left, top, panelWidth));
        search = new EditBox(font, left + 12, top + 32, Math.max(1, listRight - left - 16), 20,
                Component.translatable("config.combat_evolution.datapack_search_options"));
        search.setHint(searchHint);
        search.setResponder(this::filter);
        search.setValue(query);
        scroll = previousScroll;
        addRenderableWidget(search);
        listTop = Math.min(top + 78, Math.max(top, bottom - 38));
        listBottom = Math.max(listTop, bottom - 38);
        scroll = Math.min(scroll, Math.max(0, filtered.size() - visibleRows()));
        addRenderableWidget(new CEDatapackButton(left + panelWidth - (modelPreview ? 208 : 108), bottom - 28, 96, 20,
                Component.translatable("config.combat_evolution.cancel"), false, this::onClose));
        if (modelPreview) {
            confirmButton = addRenderableWidget(new CEDatapackButton(left + panelWidth - 108, bottom - 28, 96, 20,
                    Component.translatable("config.combat_evolution.select"), true, () -> select(previewSelection)));
            createModelPreview();
        }
    }

    private void createModelPreview() {
        previewAvailable = false;
        try {
            ResourceLocation id = ResourceLocation.tryParse(previewSelection == null ? "" : previewSelection);
            AssetAccessor<SkinnedMesh> mesh = id == null ? null : Meshes.get(id);
            if (mesh != null && mesh.get() != null) {
                if (previewer == null) {
                    // 直接展示模型原始姿势，不依赖人形骨架，兼容非人形生物模型。
                    // 1.20.1 在构造时立即创建渲染缓冲，必须从一开始就传入有效尺寸。
                    int previewWidth = Math.max(1, panelWidth / 2 - 20);
                    int previewHeight = Math.max(1, previewFooterY - top - 52);
                    previewer = new ModelPreviewer(left + panelWidth / 2 + 8, previewWidth,
                            top + 46, previewHeight, null, null, null, mesh);
                    CEDatapackHelp.attach(previewer, Component.translatable("config.combat_evolution.datapack_model_preview_tooltip"));
                    previewer.resize(null);
                    addRenderableWidget(previewer);
                } else previewer.setMesh(mesh);
                previewAvailable = true;
            }
        } catch (RuntimeException exception) {
            // 失效资源只影响当前预览，仍允许搜索和选择其他模型。
            CombatEvolution.LOGGER.warn("无法创建模型预览：{}", previewSelection, exception);
        }
        if (!previewAvailable && previewer != null) {
            removeWidget(previewer);
            destroyPreview();
        }
        if (confirmButton != null) confirmButton.active = previewAvailable;
    }

    private void filter(String query) {
        filtered.clear();
        String normalized = query.trim().toLowerCase(Locale.ROOT);
        for (String option : options) {
            if (normalized.isEmpty() || optionLabel.apply(option).getString().toLowerCase(Locale.ROOT).contains(normalized)) filtered.add(option);
        }
        scroll = 0;
    }

    private int visibleRows() {
        return Math.max(0, (listBottom - listTop) / ROW_HEIGHT);
    }

    private void select(String value) {
        onSelect.accept(value);
        if (minecraft != null) minecraft.setScreen(parent);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double delta) {
        if (insideList(mouseX, mouseY)) {
            scroll = Math.max(0, Math.min(Math.max(0, filtered.size() - visibleRows()),
                    scroll - (int) Math.signum(delta) * 3));
            return true;
        }
        if (previewer != null && previewer.isMouseOver(mouseX, mouseY))
            return previewer.mouseScrolled(mouseX, mouseY, delta);
        return super.mouseScrolled(mouseX, mouseY, delta);
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (scrollbar.press(mouseX, mouseY, button, listRight - 5, listTop, listBottom,
                filtered.size(), visibleRows(), scroll, value -> scroll = value)) return true;
        if (button == 0 && insideList(mouseX, mouseY)) {
            int index = scroll + (int) (mouseY - listTop) / ROW_HEIGHT;
            if (index >= 0 && index < filtered.size()) {
                if (modelPreview) {
                    previewSelection = filtered.get(index);
                    createModelPreview();
                } else select(filtered.get(index));
                return true;
            }
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY) {
        if (scrollbar.drag(mouseY, button, value -> scroll = value)) return true;
        if (previewer != null && previewer.mouseDragged(mouseX, mouseY, button, dragX, dragY)) return true;
        return super.mouseDragged(mouseX, mouseY, button, dragX, dragY);
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        if (scrollbar.release(button)) return true;
        return super.mouseReleased(mouseX, mouseY, button);
    }

    @Override
    public void onClose() {
        if (minecraft != null) minecraft.setScreen(parent);
    }

    private boolean insideList(double mouseX, double mouseY) {
        return mouseX >= left + 8 && mouseX < listRight && mouseY >= listTop && mouseY < listBottom;
    }

    @Override
    public void tick() {
        super.tick();
        if (previewer != null) previewer._tick();
    }

    @Override
    public void removed() {
        destroyPreview();
        super.removed();
    }

    private void destroyPreview() {
        if (previewer != null) {
            previewer.onDestroy();
            previewer = null;
        }
    }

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
        graphics.drawString(font, Component.literal(filtered.size() + " / " + options.size()),
                left + 13, top + 58, 0xFF64D2FF);
        graphics.fill(left + 8, listTop, listRight, listBottom, 0xA91D2632);
        graphics.fill(left + 8, listTop, listRight, listTop + 1, 0xFF344658);
        graphics.enableScissor(left + 8, listTop, listRight, listBottom);
        int visible = visibleRows();
        for (int row = 0; row < visible && scroll + row < filtered.size(); row++) {
            int y = listTop + row * ROW_HEIGHT;
            String option = filtered.get(scroll + row);
            boolean active = option.equalsIgnoreCase(modelPreview ? previewSelection : selected);
            boolean hovered = mouseX >= left + 8 && mouseX < listRight && mouseY >= y && mouseY < y + ROW_HEIGHT;
            graphics.fill(left + 9, y, listRight - 1, y + ROW_HEIGHT - 1,
                    active ? 0xFF214D69 : hovered ? 0xFF34485C : 0xA91D2632);
            graphics.drawString(font, font.plainSubstrByWidth(optionLabel.apply(option).getString(),
                    Math.max(1, listRight - left - 26)), left + 15, y + 6, 0xFFE7ECF2);
        }
        graphics.disableScissor();
        scrollbar.render(graphics, listRight - 5, listTop, listBottom,
                filtered.size(), visibleRows(), scroll);
        CEDatapackViewport.drawDividers(graphics, left + 8, listRight, listTop, listBottom);
        if (modelPreview) renderPreviewLabels(graphics);
        super.render(graphics, mouseX, mouseY, partialTick);
        Component help = null;
        if (insideList(mouseX, mouseY) && mouseX < listRight - 10) {
            int row = (mouseY - listTop) / ROW_HEIGHT;
            int index = scroll + row;
            if (row < visibleRows() && index < filtered.size()) {
                String option = filtered.get(index);
                help = CEDatapackHelp.withTitle(optionLabel.apply(option), optionHelp.apply(option));
            }
        }
        CEDatapackHelp.render(this, graphics, font, mouseX, mouseY, help, false,
                widget -> true);
    }

    private void renderPreviewLabels(GuiGraphics graphics) {
        int x = left + panelWidth / 2 + 8;
        int previewWidth = Math.max(1, panelWidth / 2 - 20);
        graphics.fill(x - 6, top + 30, x - 5, bottom - 34, 0xFF344658);
        graphics.drawString(font, Component.translatable("config.combat_evolution.datapack_model_preview"),
                x, top + 32, 0xFF64D2FF);
        if (!previewAvailable) {
            graphics.drawWordWrap(font, Component.translatable("config.combat_evolution.datapack_model_preview_unavailable"),
                    x, top + 64, previewWidth, 0xFFB9C8D8);
        }
        graphics.drawString(font, font.plainSubstrByWidth(previewSelection == null ? "" : previewSelection, previewWidth),
                x, previewFooterY, 0xFFE7ECF2);
        graphics.drawWordWrap(font, Component.translatable("config.combat_evolution.datapack_model_preview_help"),
                x, previewFooterY + 13, previewWidth, 0xFFB9C8D8);
    }
}
