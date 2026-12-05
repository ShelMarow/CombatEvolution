package net.shelmarow.combat_evolution.config.screen;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import org.jetbrains.annotations.NotNull;
import org.lwjgl.glfw.GLFW;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

import java.util.ArrayList;
import java.util.List;

/** 只为当前页创建控件，避免大型数据包生成过多布局对象。 */
@OnlyIn(Dist.CLIENT)
abstract class CEBehaviorListScreen extends Screen {
    protected final Screen parent;
    protected int left, top, panelWidth, bottom, innerX, innerWidth, listTop, listBottom;
    private final List<AbstractWidget> rowWidgets = new ArrayList<>();
    private List<Row> rows = List.of();
    private String query = "";
    private int pageIndex, rowHeight, capacity, totalCount;
    private CEBehaviorGroupData.Page page;
    private CEDatapackButton previous, next, filter;
    private Confirmation confirmation;
    private CEDatapackButton confirmDelete, cancelDelete;
    private GuiEventListener focusBeforeConfirmation;
    private List<FormattedCharSequence> confirmationTitleLines, confirmationDetailLines;
    private int confirmationX, confirmationY, confirmationWidth, confirmationHeight, confirmationDetailY;

    CEBehaviorListScreen(Screen parent, Component title) {
        super(title);
        this.parent = parent;
    }

    @Override
    protected final void init() {
        super.init();
        rowWidgets.clear();
        panelWidth = Math.max(1, Math.min(860, width - 16));
        left = (width - panelWidth) / 2;
        top = Math.min(8, Math.max(0, height / 12));
        bottom = Math.max(top + 1, height - 8);
        addRenderableWidget(CEDatapackHelp.toggle(left, top, panelWidth));
        innerX = left + 12;
        innerWidth = Math.max(1, panelWidth - 24);
        int searchY = buildHeader(top + 32);
        int filterWidth = Math.min(180, Math.max(70, innerWidth / 3));
        EditBox search = new EditBox(font, innerX, searchY,
                Math.max(1, innerWidth - filterWidth - 6), 20, searchHint());
        search.setMaxLength(256);
        search.setHint(searchHint());
        search.setValue(query);
        search.setResponder(value -> { query = value; refreshRows(true); });
        addRenderableWidget(search);
        filter = button(filterLabel(), innerX + innerWidth - filterWidth, searchY, filterWidth, false, this::openFilter);
        CEDatapackHelp.hint(filter, filterLabel());
        listTop = searchY + 40;
        listBottom = Math.max(listTop, bottom - 65);
        rowHeight = Math.max(1, Math.min(height < 360 ? 42 : 58, listBottom - listTop));
        capacity = Math.max(1, (listBottom - listTop) / rowHeight);
        previous = button(Component.literal("<"), innerX, bottom - 55, 32, false, () -> changePage(-1));
        CEDatapackHelp.hint(previous, tr("list_previous"));
        next = button(Component.literal(">"), innerX + innerWidth - 32, bottom - 55, 32, false, () -> changePage(1));
        CEDatapackHelp.hint(next, tr("list_next"));
        int actionWidth = Math.max(1, (innerWidth - 12) / 3);
        button(addLabel(), innerX, bottom - 28, actionWidth, true, this::addEntry);
        addMiddleAction(innerX + actionWidth + 6, bottom - 28, actionWidth);
        button(Component.translatable("config.combat_evolution.back"), innerX + innerWidth - actionWidth,
                bottom - 28, actionWidth, false, this::onClose);
        refreshRows(false);
        if (confirmation != null) {
            focusBeforeConfirmation = null;
            initConfirmation();
        }
    }

    protected int buildHeader(int y) { return y; }
    protected abstract Component searchHint();
    protected abstract Component filterLabel();
    protected abstract void openFilter();
    protected abstract List<Row> collectRows(String query);
    protected abstract int totalEntries();
    protected abstract Component addLabel();
    protected abstract void addEntry();
    protected abstract Component emptyHint();
    protected void addMiddleAction(int x, int y, int width) { }

    protected final CEDatapackButton button(Component label, int x, int y, int width, boolean primary, Runnable action) {
        return addRenderableWidget(new CEDatapackButton(x, y, Math.max(1, width), 20, label, primary, action));
    }

    protected final void refreshRows(boolean resetPage) {
        if (resetPage) pageIndex = 0;
        rows = collectRows(query);
        totalCount = totalEntries();
        page = CEBehaviorGroupData.page(rows.size(), capacity, pageIndex);
        pageIndex = page.index();
        for (AbstractWidget widget : rowWidgets) removeWidget(widget);
        rowWidgets.clear();
        for (int index = page.start(); index < page.end(); index++) {
            Row row = rows.get(index);
            int y = listTop + (index - page.start()) * rowHeight;
            int editWidth = Math.min(56, Math.max(32, innerWidth / 6));
            CEDatapackButton edit = button(tr("list_edit"), innerX + innerWidth - editWidth - 34,
                    y + (rowHeight - 20) / 2, editWidth, false, row.open);
            CEDatapackHelp.hint(edit, row.tooltip());
            CEDatapackButton remove = button(Component.literal("x"), innerX + innerWidth - 28,
                    y + (rowHeight - 20) / 2, 22, false, row.remove);
            CEDatapackHelp.hint(remove, tr("list_remove", row.title));
            edit.visible = remove.visible = rowHeight >= 30 && y + rowHeight <= listBottom;
            rowWidgets.add(edit);
            rowWidgets.add(remove);
        }
        if (previous != null) previous.active = pageIndex > 0;
        if (next != null) next.active = pageIndex + 1 < page.count();
        if (filter != null) {
            filter.setMessage(filterLabel());
            CEDatapackHelp.hint(filter, filterLabel());
        }
    }

    protected final void confirmDeletion(Component title, Component detail, Runnable action) {
        if (confirmation != null) return;
        confirmation = new Confirmation(title, detail, action);
        focusBeforeConfirmation = getFocused();
        setDragging(false);
        initConfirmation();
    }

    private void initConfirmation() {
        confirmationWidth = Math.max(1, Math.min(420, width - 32));
        int textWidth = Math.max(1, confirmationWidth - 32);
        confirmationTitleLines = font.split(confirmation.title, textWidth);
        confirmationDetailLines = font.split(confirmation.detail, textWidth);
        confirmationHeight = 72 + (confirmationTitleLines.size() + confirmationDetailLines.size()) * 11;
        confirmationX = (width - confirmationWidth) / 2;
        confirmationY = (height - confirmationHeight) / 2;
        confirmationDetailY = confirmationY + 24 + confirmationTitleLines.size() * 11;
        int buttonWidth = Math.max(1, (confirmationWidth - 40) / 2);
        int buttonY = confirmationY + confirmationHeight - 34;
        cancelDelete = addWidget(new CEDatapackButton(confirmationX + 16, buttonY, buttonWidth, 20,
                Component.translatable("gui.cancel"), false, () -> closeConfirmation(false)));
        confirmDelete = addWidget(new CEDatapackButton(confirmationX + confirmationWidth - 16 - buttonWidth,
                buttonY, buttonWidth, 20, tr("confirm_delete"), false, () -> closeConfirmation(true)));
        confirmDelete.setDanger(true);
        setFocused(cancelDelete);
    }

    private void closeConfirmation(boolean confirmed) {
        if (confirmation == null) return;
        Runnable action = confirmation.action;
        confirmation = null;
        removeWidget(cancelDelete);
        removeWidget(confirmDelete);
        setFocused(null);
        if (!confirmed && focusBeforeConfirmation != null && children().contains(focusBeforeConfirmation))
            setFocused(focusBeforeConfirmation);
        focusBeforeConfirmation = null;
        setDragging(false);
        if (confirmed) {
            action.run();
            refreshRows(false);
        }
    }

    private void changePage(int delta) {
        int selected = Math.max(0, Math.min(page.count() - 1, pageIndex + delta));
        if (selected == pageIndex) return;
        pageIndex = selected;
        refreshRows(false);
    }

    protected static Component tr(String key, Object... args) {
        return Component.translatable("config.combat_evolution.datapack_" + key, args);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double delta) {
        if (confirmation != null) return true;
        if (mouseX >= innerX && mouseX < innerX + innerWidth && mouseY >= listTop && mouseY < listBottom) {
            if (delta != 0) changePage(delta < 0 ? 1 : -1);
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, delta);
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (confirmation != null) {
            if (cancelDelete.isMouseOver(mouseX, mouseY)) {
                setFocused(cancelDelete);
                cancelDelete.mouseClicked(mouseX, mouseY, button);
            } else if (confirmDelete.isMouseOver(mouseX, mouseY)) {
                setFocused(confirmDelete);
                confirmDelete.mouseClicked(mouseX, mouseY, button);
            }
            return true;
        }
        if (super.mouseClicked(mouseX, mouseY, button)) {
            if (confirmation != null) { setFocused(cancelDelete); setDragging(false); }
            return true;
        }
        Row row = rowAt(mouseX, mouseY);
        if (button == 0 && row != null) {
            row.open.run();
            return true;
        }
        return false;
    }

    @Override
    public void onClose() {
        if (confirmation != null) closeConfirmation(false);
        else if (minecraft != null) minecraft.setScreen(parent);
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY) {
        return confirmation != null || super.mouseDragged(mouseX, mouseY, button, dragX, dragY);
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        return confirmation != null || super.mouseReleased(mouseX, mouseY, button);
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (confirmation == null) return super.keyPressed(keyCode, scanCode, modifiers);
        switch (keyCode) {
            case GLFW.GLFW_KEY_ESCAPE -> closeConfirmation(false);
            case GLFW.GLFW_KEY_TAB, GLFW.GLFW_KEY_LEFT, GLFW.GLFW_KEY_RIGHT, GLFW.GLFW_KEY_UP, GLFW.GLFW_KEY_DOWN ->
                    setFocused(getFocused() == cancelDelete ? confirmDelete : cancelDelete);
            case GLFW.GLFW_KEY_ENTER, GLFW.GLFW_KEY_KP_ENTER, GLFW.GLFW_KEY_SPACE ->
                    closeConfirmation(getFocused() == confirmDelete);
        }
        return true;
    }

    @Override
    public boolean keyReleased(int keyCode, int scanCode, int modifiers) {
        return confirmation != null || super.keyReleased(keyCode, scanCode, modifiers);
    }

    @Override
    public boolean charTyped(char codePoint, int modifiers) {
        return confirmation != null || super.charTyped(codePoint, modifiers);
    }

    @Override
    public Component getNarrationMessage() {
        return confirmation == null ? super.getNarrationMessage()
                : confirmation.title.copy().append(". ").append(confirmation.detail);
    }

    @Override
    public void render(@NotNull GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        int pointerX = confirmation == null ? mouseX : -1;
        int pointerY = confirmation == null ? mouseY : -1;
        renderBackground(graphics);
        graphics.fill(0, 0, width, height, 0xB0090D13);
        graphics.fill(left, top, left + panelWidth, bottom, 0xF0161D27);
        graphics.fill(left, top, left + panelWidth, top + 1, 0xFF526477);
        CEDatapackHelp.drawTitle(graphics, font, title, left, panelWidth, top + 11);
        renderHeader(graphics);
        graphics.drawString(font, tr("list_results", rows.size(), totalCount), innerX, listTop - 14, 0xFF8BE2FF);
        graphics.fill(innerX - 2, listTop - 2, innerX + innerWidth + 2, listBottom + 1, 0xFF101923);
        graphics.enableScissor(innerX, listTop, innerX + innerWidth, listBottom);
        for (int index = page.start(); index < page.end(); index++) {
            Row row = rows.get(index);
            int y = listTop + (index - page.start()) * rowHeight;
            if (rowHeight < 30 || y + rowHeight > listBottom) continue;
            boolean hovered = pointerX >= innerX && pointerX < innerX + innerWidth && pointerY >= y && pointerY < y + rowHeight - 3;
            graphics.fill(innerX, y, innerX + innerWidth, y + rowHeight - 3, hovered ? 0xFF304659 : 0xFF223342);
            graphics.fill(innerX, y, innerX + 2, y + rowHeight - 3, 0xFF4C9BB8);
            int textWidth = Math.max(1, innerWidth - 110);
            graphics.drawString(font, clipped(row.title, textWidth), innerX + 9, y + 7, 0xFFF1F5F9);
            if (rowHeight >= 40) graphics.drawString(font, clipped(row.detail, textWidth), innerX + 9, y + 22, 0xFFB9CEDF);
            if (rowHeight >= 54) graphics.drawString(font, clipped(row.summary, textWidth), innerX + 9, y + 37, 0xFF8CA5BB);
        }
        if (rows.isEmpty()) {
            int y = listTop + 12;
            for (var line : font.split(emptyHint(), Math.max(1, innerWidth - 24))) {
                graphics.drawString(font, line, innerX + 12, y, 0xFFB0C0D0);
                y += 11;
            }
        }
        graphics.disableScissor();
        graphics.drawCenteredString(font, tr("list_page", pageIndex + 1, page.count()),
                left + panelWidth / 2, bottom - 49, 0xFFCBD6E2);
        graphics.fill(innerX, bottom - 33, innerX + innerWidth, bottom - 32, 0xFF405165);
        super.render(graphics, pointerX, pointerY, partialTick);
        if (confirmation != null) {
            renderConfirmation(graphics, mouseX, mouseY, partialTick);
            return;
        }
        Row hovered = rowAt(pointerX, pointerY);
        CEDatapackHelp.render(this, graphics, font, mouseX, mouseY,
                hovered == null ? null : hovered.tooltip(), true, widget -> true);
    }

    private void renderConfirmation(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        graphics.pose().pushPose();
        graphics.pose().translate(0, 0, 400);
        graphics.fill(0, 0, width, height, 0xA0000000);
        int right = confirmationX + confirmationWidth;
        int bottom = confirmationY + confirmationHeight;
        graphics.fill(confirmationX + 4, confirmationY + 4, right + 4, bottom + 4, 0x80000000);
        graphics.fill(confirmationX - 1, confirmationY - 1, right + 1, bottom + 1, 0xFF526477);
        graphics.fill(confirmationX, confirmationY, right, bottom, 0xFF19232F);
        graphics.fill(confirmationX, confirmationY, right, confirmationY + 2, 0xFFB95E68);
        int y = confirmationY + 14;
        for (FormattedCharSequence line : confirmationTitleLines) {
            graphics.drawString(font, line, confirmationX + 16, y, 0xFFF1F5F9);
            y += 11;
        }
        y = confirmationDetailY;
        for (FormattedCharSequence line : confirmationDetailLines) {
            graphics.drawString(font, line, confirmationX + 16, y, 0xFFB9CEDF);
            y += 11;
        }
        cancelDelete.render(graphics, mouseX, mouseY, partialTick);
        confirmDelete.render(graphics, mouseX, mouseY, partialTick);
        graphics.pose().popPose();
    }

    private Row rowAt(double mouseX, double mouseY) {
        if (page == null || rowHeight < 30 || mouseX < innerX || mouseX >= innerX + innerWidth - 96
                || mouseY < listTop || mouseY >= listBottom) return null;
        int offset = ((int) mouseY - listTop) / rowHeight;
        int y = listTop + offset * rowHeight;
        int index = page.start() + offset;
        return index < page.end() && y + rowHeight <= listBottom && mouseY < y + rowHeight - 3
                ? rows.get(index) : null;
    }

    protected void renderHeader(GuiGraphics graphics) { }

    protected final String clipped(Component component, int width) {
        String text = component.getString();
        return font.width(text) <= width ? text
                : font.plainSubstrByWidth(text, Math.max(1, width - font.width("..."))) + "...";
    }

    protected record Row(Component title, Component detail, Component summary, Runnable open, Runnable remove) {
        Component tooltip() { return title.copy().append("\n").append(detail).append("\n").append(summary); }
    }

    private record Confirmation(Component title, Component detail, Runnable action) { }
}
