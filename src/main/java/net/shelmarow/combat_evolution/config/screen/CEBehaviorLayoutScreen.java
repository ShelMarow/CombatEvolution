package net.shelmarow.combat_evolution.config.screen;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.List;

@OnlyIn(Dist.CLIENT)
abstract class CEBehaviorLayoutScreen extends Screen {
    protected final Screen parent;
    protected int left, top, panelWidth, bottom, viewportTop, viewportBottom, innerX, innerWidth;
    private final List<PlacedWidget> contentWidgets = new ArrayList<>();
    private final List<TextLine> textLines = new ArrayList<>();
    private final List<Border> borders = new ArrayList<>();
    private final List<Border> sections = new ArrayList<>();
    private final List<Integer> headerLines = new ArrayList<>();
    private int openHeading = -1;
    private final List<HelpArea> helpAreas = new ArrayList<>();
    private final List<CEDatapackButton> fixedButtons = new ArrayList<>();
    private int contentHeight, scroll;
    private boolean draggingScrollbar;
    private int scrollbarDragOffset;

    CEBehaviorLayoutScreen(Screen parent, Component title) {
        super(title);
        this.parent = parent;
    }

    @Override
    protected final void init() {
        super.init();
        panelWidth = Math.max(1, Math.min(740, width - 16));
        left = (width - panelWidth) / 2;
        top = Math.min(8, Math.max(0, height / 12));
        bottom = Math.max(top + 1, height - 8);
        innerX = left + Math.min(18, Math.max(8, panelWidth / 24));
        innerWidth = Math.max(1, panelWidth - (innerX - left) * 2 - 22 - sidebarWidth());
        viewportTop = top + 37;
        viewportBottom = Math.max(viewportTop, bottom - 38);
        contentWidgets.clear();
        textLines.clear();
        borders.clear();
        sections.clear();
        headerLines.clear();
        openHeading = -1;
        helpAreas.clear();
        fixedButtons.clear();
        addFixedWidget(CEDatapackHelp.toggle(left, top, panelWidth));
        int endY = buildContent(viewportTop + 7);
        closeHeading(endY);
        contentHeight = Math.max(0, endY - viewportTop + 5);
        boolean hasDone = this instanceof CEBehaviorNodeScreen || this instanceof CEBehaviorRootScreen;
        int backWidth = Math.min(110, Math.max(1, hasDone ? (panelWidth - 40) / 2 : panelWidth - 32));
        int right = left + panelWidth - 16;
        CEDatapackButton back = new CEDatapackButton(right - backWidth - (hasDone ? backWidth + 8 : 0), bottom - 28,
                backWidth, 20, Component.translatable("config.combat_evolution.back"), false, this::onClose);
        fixedButtons.add(back);
        addRenderableWidget(back);
        if (hasDone) {
            Runnable finish = this instanceof CEBehaviorNodeScreen nodeScreen ? nodeScreen::returnToRoot : this::onClose;
            CEDatapackButton done = new CEDatapackButton(right - backWidth, bottom - 28, backWidth, 20,
                    Component.translatable("config.combat_evolution.datapack_behavior_done"), true,
                    finish);
            fixedButtons.add(done);
            addRenderableWidget(done);
        }
        initSidebarControls();
        updateScroll();
    }

    protected abstract int buildContent(int y);

    protected int sidebarWidth() { return 0; }

    protected List<String> hierarchyPath() { return List.of(); }

    protected void renderSidebar(GuiGraphics graphics, int mouseX, int mouseY) { }

    protected void initSidebarControls() { }

    protected void addFixedWidget(CEDatapackButton button) {
        fixedButtons.add(button);
        addRenderableWidget(button);
    }

    protected void addText(Component text, int x, int y, int color) {
        textLines.add(new TextLine(text, x, y, color));
    }

    protected int addHint(Component text, int y) {
        return addHint(text, innerX + 2, y, Math.max(1, innerWidth - 4), 0xFFA8BACB);
    }

    protected int addInsetHint(Component text, int y, int color) {
        return addHint(text, innerX + 14, y, Math.max(1, innerWidth - 28), color);
    }

    private int addHint(Component text, int x, int y, int textWidth, int color) {
        for (var line : font.getSplitter().splitLines(text, textWidth, net.minecraft.network.chat.Style.EMPTY)) {
            addText(Component.literal(line.getString()), x, y + 2, color);
            y += 11;
        }
        return y + 6;
    }

    protected int addHeading(Component title, int y) {
        closeHeading(y - 3);
        addText(Component.literal("|  " + font.plainSubstrByWidth(title.getString(), Math.max(1, innerWidth - 20))),
                innerX + 3, y + 3, 0xFF8BE2FF);
        addHelp(CEDatapackHelp.withTitle(title, CEDatapackHelp.label(title)), innerX, y, innerWidth, 20);
        headerLines.add(y);
        openHeading = y + 21;
        return y + 23;
    }

    protected int addCategoryGap(int y) {
        closeHeading(y);
        return y + 22;
    }

    private void closeHeading(int y) {
        if (openHeading >= 0 && y > openHeading) sections.add(new Border(openHeading, y, false));
        openHeading = -1;
    }

    protected int addFoldHeader(Component title, boolean collapsed, Runnable toggle, int y) {
        closeHeading(y - 3);
        int headerY = y;
        CEDatapackButton button = new CEDatapackButton(innerX, y, innerWidth, 20,
                Component.literal(collapsed ? ">  " : "v  ").append(title), false, () -> {
            toggle.run();
            if (collapsed) {
                scroll = Math.max(scroll, headerY - viewportTop - 14);
                updateScroll();
            }
        });
        button.setSectionHeader(true);
        Component sectionHelp = CEDatapackHelp.label(title);
        Component foldHint = Component.translatable("config.combat_evolution.datapack_section_tooltip."
                + (collapsed ? "expand" : "collapse"));
        CEDatapackHelp.attach(button, CEDatapackHelp.withTitle(title,
                sectionHelp == null ? foldHint : sectionHelp.copy().append("\n").append(foldHint)));
        addContentWidget(button);
        headerLines.add(y);
        return y + 24;
    }

    protected void addBorder(int topY, int bottomY) {
        if (bottomY > topY) borders.add(new Border(topY, bottomY, false));
    }

    protected void addItemBorder(int topY, int bottomY) {
        if (bottomY > topY) borders.add(new Border(topY, bottomY, true));
    }

    protected int addFields(JsonObject target, List<Field> fields, int y) {
        return addFields(target, fields, y, innerX, innerWidth);
    }

    protected int addInsetFields(JsonObject target, List<Field> fields, int y) {
        return addFields(target, fields, y, innerX + 12, Math.max(1, innerWidth - 24), 254);
    }

    private int addFields(JsonObject target, List<Field> fields, int y, int startX, int availableWidth) {
        return addFields(target, fields, y, startX, availableWidth, 390);
    }

    private int addFields(JsonObject target, List<Field> fields, int y, int startX, int availableWidth,
                          int twoColumnWidth) {
        int columns = availableWidth >= twoColumnWidth ? 2 : 1;
        int gap = 10;
        int cellWidth = columns == 2 ? (availableWidth - gap) / 2 : availableWidth;
        for (int index = 0; index < fields.size(); index += columns) {
            int rowHeight = 42;
            for (int column = 0; column < columns && index + column < fields.size(); column++) {
                Field field = fields.get(index + column);
                int x = startX + column * (cellWidth + gap);
                rowHeight = Math.max(rowHeight, addField(target, field, x, y, cellWidth));
            }
            y += rowHeight;
        }
        return y;
    }

    protected int addFullWidthField(JsonObject target, Field field, int y) {
        return y + addField(target, field, innerX, y, innerWidth);
    }

    protected int addInsetFullWidthField(JsonObject target, Field field, int y) {
        return y + addField(target, field, innerX + 12, y, Math.max(1, innerWidth - 24));
    }

    protected int addNumberPair(JsonObject target, String key, int y) {
        JsonArray values = array(target, key);
        while (values.size() < 2) values.add(values.size() == 0 ? 0 : 1);
        int gap = 10;
        boolean stacked = innerWidth < 390;
        int cellWidth = stacked ? innerWidth : Math.max(1, (innerWidth - gap) / 2);
        int labelHeight = 17;
        for (int index = 0; index < 2; index++) {
            Component label = Component.translatable("config.combat_evolution.datapack_field." + key + "_" + index);
            labelHeight = Math.max(labelHeight, font.split(label, Math.max(1, cellWidth - 4)).size() * 10 + 5);
        }
        int rowHeight = labelHeight + 25;
        for (int index = 0; index < 2; index++) {
            int position = index;
            int x = innerX + (stacked ? 0 : index * (cellWidth + gap));
            int rowY = y + (stacked ? index * rowHeight : 0);
            Component label = Component.translatable("config.combat_evolution.datapack_field."
                    + key + "_" + index);
            int labelY = rowY + 2;
            for (var line : font.getSplitter().splitLines(label, Math.max(1, cellWidth - 4), net.minecraft.network.chat.Style.EMPTY)) {
                addText(Component.literal(line.getString()), x + 2, labelY, 0xFFCBD6E2);
                labelY += 10;
            }
            EditBox input = new EditBox(font, x, rowY + labelHeight, cellWidth, 20, label);
            Component help = CEDatapackHelp.field(target, key);
            CEDatapackHelp.attach(input, CEDatapackHelp.withTitle(label, help));
            addHelp(CEDatapackHelp.withTitle(label, help), x, rowY, cellWidth, labelHeight);
            input.setValue(values.get(index).getAsString());
            input.setResponder(raw -> {
                try {
                    double parsed = Double.parseDouble(raw.trim());
                    if (Double.isFinite(parsed)) values.set(position, new JsonPrimitive(parsed));
                } catch (NumberFormatException ignored) { }
            });
            addContentWidget(input);
        }
        return y + (stacked ? 2 : 1) * rowHeight;
    }

    private int addField(JsonObject target, Field field, int x, int y, int fieldWidth) {
        String labelKey = "config.combat_evolution.datapack_field." + field.key.replace('.', '_');
        if (field.key.equals("interruptedWindow") && field.kind == Kind.INTEGER_LIST)
            labelKey = "config.combat_evolution.datapack_field.interruptedLevels";
        Component label = I18n.exists(labelKey) ? Component.translatable(labelKey) : Component.literal(field.key);
        int labelY = y + 2;
        for (var line : font.getSplitter().splitLines(label, Math.max(1, fieldWidth - 4), net.minecraft.network.chat.Style.EMPTY)) {
            addText(Component.literal(line.getString()), x + 2, labelY, 0xFFCBD6E2);
            labelY += 10;
        }
        int inputY = Math.max(y + 17, labelY + 3);
        Component help = CEDatapackHelp.withTitle(label, CEDatapackHelp.field(target, field.key));
        addHelp(help, x, y, fieldWidth, inputY - y);
        addFieldControl(target, field, x, inputY, fieldWidth, label, help);
        return Math.max(42, inputY - y + 25);
    }

    /** 条件与事件使用行内标签，宽屏并排，窄屏自动转为单列。 */
    protected int addCompactFields(JsonObject target, List<Field> fields, int y) {
        int x = innerX + 10;
        int available = Math.max(1, innerWidth - 20);
        int columns = fields.size() >= 3 && available >= 450 ? 3
                : fields.size() >= 2 && available >= 300 ? 2 : 1;
        int gap = 8;
        int cellWidth = Math.max(1, (available - gap * (columns - 1)) / columns);
        boolean stacked = cellWidth < 130;
        int rowHeight = stacked ? 36 : 24;
        for (int index = 0; index < fields.size(); index++) {
            Field field = fields.get(index);
            int cellX = x + index % columns * (cellWidth + gap);
            int cellY = y + index / columns * rowHeight;
            String labelKey = "config.combat_evolution.datapack_field." + field.key.replace('.', '_');
            Component label = I18n.exists(labelKey) ? Component.translatable(labelKey) : Component.literal(field.key);
            Component help = CEDatapackHelp.withTitle(label, CEDatapackHelp.field(target, field.key));
            int labelWidth = stacked ? cellWidth : Math.max(32, Math.min(cellWidth * 43 / 100, font.width(label) + 5));
            int inputX = stacked ? cellX : cellX + labelWidth + 4;
            int inputY = cellY + (stacked ? 12 : 0);
            int inputWidth = stacked ? cellWidth : Math.max(1, cellWidth - labelWidth - 4);
            String visibleLabel = font.plainSubstrByWidth(label.getString(), Math.max(1, labelWidth - 2));
            addText(Component.literal(visibleLabel), cellX + 1, cellY + (stacked ? 0 : 6), 0xFFCBD6E2);
            addHelp(help, cellX, cellY, labelWidth, stacked ? 12 : 20);
            addFieldControl(target, field, inputX, inputY, inputWidth, label, help);
        }
        return y + (fields.size() + columns - 1) / columns * rowHeight;
    }

    private void addFieldControl(JsonObject target, Field field, int x, int inputY, int fieldWidth,
                                 Component label, Component help) {
        String current = readValue(target, field);
        if (field.kind == Kind.BOOLEAN) {
            CEDatapackButton button = new CEDatapackButton(x, inputY, fieldWidth, 20,
                    booleanLabel(field, current), false, () -> {});
            button.setAction(() -> {
                boolean next = !Boolean.parseBoolean(readValue(target, field));
                writeValue(target, field, Boolean.toString(next));
                button.setMessage(booleanLabel(field, Boolean.toString(next)));
                if (field.key.equals("canInsertGlobalBehavior")) minecraft.setScreen(this);
            });
            CEDatapackHelp.attach(button, help);
            addContentWidget(button);
        } else if (field.kind == Kind.SELECT || field.kind == Kind.CYCLE) {
            CEDatapackButton button = new CEDatapackButton(x, inputY, fieldWidth, 20,
                    optionLabel(field, current), false, () -> {});
            button.setAction(() -> {
                if (field.kind == Kind.CYCLE) {
                    String value = readValue(target, field);
                    int index = -1;
                    for (int i = 0; i < field.options.size(); i++)
                        if (field.options.get(i).equalsIgnoreCase(value)) index = i;
                    int next = (index + 1) % field.options.size();
                    String chosen = field.options.get(next);
                    writeValue(target, field, chosen);
                    button.setMessage(optionLabel(field, chosen));
                    if (field.key.equals("interruptType") || field.key.equals("counterType")
                            || field.key.equals("type") || field.key.equals("side")) minecraft.setScreen(this);
                } else minecraft.setScreen(new CEDatapackOptionSelectionScreen(this, label,
                        field.options, current, chosen -> {
                    writeValue(target, field, chosen);
                    button.setMessage(optionLabel(field, chosen));
                }).withHelp(value -> CEDatapackHelp.field(target, field.key)));
            });
            CEDatapackHelp.attach(button, help);
            addContentWidget(button);
        } else {
            EditBox input = new EditBox(font, x, inputY, fieldWidth, 20, label);
            input.setMaxLength(field.kind == Kind.INTEGER_LIST || field.key.equals("command") ? 32767 : 512);
            input.setValue(current);
            CEDatapackHelp.attach(input, help);
            input.setResponder(value -> {
                boolean valid = writeValue(target, field, value);
                input.setTextColor(valid ? 0xFFE0E0E0 : 0xFFFF8585);
                CEDatapackHelp.validation(input, help, valid ? null : Component.translatable(
                        "config.combat_evolution.datapack_invalid_field", label));
            });
            addContentWidget(input);
        }
    }

    private Component optionLabel(Field field, String value) {
        return optionLabel(field.key, value);
    }

    static Component optionLabel(String field, String value) {
        String option = field.equals("side") || field.equals("stunType")
                ? value.toLowerCase(java.util.Locale.ROOT) : value;
        String key = "config.combat_evolution.datapack_option." + field + "." + option;
        return I18n.exists(key) ? Component.translatable(key) : Component.literal(value);
    }

    protected int addAction(Component title, int y, int buttonWidth, boolean primary, Runnable action) {
        CEDatapackButton button = new CEDatapackButton(innerX, y, Math.min(innerWidth, buttonWidth), 22,
                title, primary, action);
        addContentWidget(button);
        return y + 28;
    }

    protected int addChildren(JsonArray children, int y) {
        int removeWidth = Math.min(28, innerWidth);
        int editWidth = Math.max(1, innerWidth - removeWidth - 4);
        for (int index = 0; index < children.size(); index++) {
            if (!children.get(index).isJsonObject()) continue;
            JsonObject child = children.get(index).getAsJsonObject();
            String type = child.has("behaviorType") ? child.get("behaviorType").getAsString() :
                    child.has("animation") ? "animation" : child.has("wanderTime") ? "wander" : "defense";
            String name = child.has("behaviorName") ? child.get("behaviorName").getAsString() : type;
            Component rowTitle = Component.translatable("config.combat_evolution.datapack_behavior_type." + type)
                    .append("  /  " + name);
            CEDatapackButton edit = new CEDatapackButton(innerX, y, editWidth, 22, rowTitle, false,
                    () -> minecraft.setScreen(new CEBehaviorNodeScreen(this, child, hierarchyPath())));
            CEDatapackButton remove = new CEDatapackButton(innerX + innerWidth - removeWidth, y, removeWidth,
                    22, Component.literal("x"), false, () -> {
                children.remove(child);
                minecraft.setScreen(this);
            });
            addContentWidget(edit);
            addContentWidget(remove);
            y += 27;
        }
        CEDatapackButton add = new CEDatapackButton(innerX, y, Math.min(180, innerWidth), 22,
                Component.translatable("config.combat_evolution.datapack_add_child"), true, () -> {
                JsonObject child = new JsonObject();
                child.addProperty("behaviorType", "animation");
                child.addProperty("behaviorName", "behavior_" + (children.size() + 1));
                child.addProperty("animation", "epicfight:biped/combat/longsword_auto1");
                children.add(child);
                minecraft.setScreen(new CEBehaviorNodeScreen(this, child, hierarchyPath()));
        });
        addContentWidget(add);
        return y + 30;
    }

    protected void addHelp(Component help, int x, int y, int areaWidth, int areaHeight) {
        if (help != null) helpAreas.add(new HelpArea(help, x, y, areaWidth, areaHeight));
    }

    protected void addContentWidget(AbstractWidget widget) {
        contentWidgets.add(new PlacedWidget(widget, widget.getY()));
        addRenderableWidget(widget);
    }

    protected static JsonArray array(JsonObject object, String key) {
        if (!object.has(key) || !object.get(key).isJsonArray()) object.add(key, new JsonArray());
        return object.getAsJsonArray(key);
    }

    protected static String readValue(JsonObject root, Field field) {
        JsonElement value = path(root, field.key);
        if (value == null || value.isJsonNull()) return field.defaultValue;
        if (value.isJsonArray()) {
            List<String> parts = new ArrayList<>();
            for (JsonElement element : value.getAsJsonArray()) if (element.isJsonPrimitive()) parts.add(element.getAsString());
            return String.join(", ", parts);
        }
        return value.isJsonPrimitive() ? value.getAsString() : field.defaultValue;
    }

    protected static boolean writeValue(JsonObject root, Field field, String raw) {
        String value = raw.trim();
        if (field.key.equals("interruptType")) {
            CEDatapackEditorData.setInterruptType(root, value);
            return true;
        }
        if (value.isEmpty()) {
            if (field.key.equals("interruptedWindow")) return false;
            removePath(root, field.key);
            return true;
        }
        try {
            JsonElement parsed = switch (field.kind) {
                case STRING, SELECT, CYCLE -> new JsonPrimitive(value);
                case BOOLEAN -> new JsonPrimitive(Boolean.parseBoolean(value));
                case INTEGER -> new JsonPrimitive(Integer.parseInt(value));
                case DECIMAL -> {
                    double number = Double.parseDouble(value);
                    yield Double.isFinite(number) ? new JsonPrimitive(number) : null;
                }
                case INTEGER_LIST -> CEDatapackEditorData.integerList(value);
                case STRING_LIST -> {
                    JsonArray values = new JsonArray();
                    for (String part : value.split(",")) {
                        String item = part.trim();
                        if (item.isEmpty()) continue;
                        values.add(item);
                    }
                    yield values;
                }
            };
            if (parsed != null) {
                if (field.key.equals("interruptedWindow") && parsed.isJsonArray() && parsed.getAsJsonArray().isEmpty())
                    return false;
                setPath(root, field.key, parsed);
                if (field.key.equals("type")) {
                    if (value.equals("TICK")) {
                        removePath(root, "timeStart");
                        removePath(root, "timeEnd");
                    } else if (value.equals("IN_TIME")) {
                        if (path(root, "timeStart") == null && path(root, "timeEnd") != null)
                            setPath(root, "timeStart", path(root, "timeEnd").deepCopy());
                        if (path(root, "timeStart") == null) setPath(root, "timeStart", new JsonPrimitive(0));
                        removePath(root, "timeEnd");
                    } else if (value.equals("BETWEEN_TIMES")) {
                        if (path(root, "timeStart") == null) setPath(root, "timeStart", new JsonPrimitive(0));
                        if (path(root, "timeEnd") == null)
                            setPath(root, "timeEnd", path(root, "timeStart").deepCopy());
                    }
                }
                if (field.key.equals("counterType")) {
                    if (!value.equals("RANDOM")) removePath(root, "counterChance");
                    if (!value.equals("END")) removePath(root, "maxGuardHit");
                }
                return true;
            }
        } catch (NumberFormatException | ArithmeticException ignored) {
        }
        return false;
    }

    private static JsonElement path(JsonObject root, String key) {
        String[] parts = key.split("\\.");
        JsonObject current = root;
        for (int index = 0; index < parts.length - 1; index++) {
            if (!current.has(parts[index]) || !current.get(parts[index]).isJsonObject()) return null;
            current = current.getAsJsonObject(parts[index]);
        }
        return current.get(parts[parts.length - 1]);
    }

    private static void setPath(JsonObject root, String key, JsonElement value) {
        String[] parts = key.split("\\.");
        JsonObject current = root;
        for (int index = 0; index < parts.length - 1; index++) {
            if (!current.has(parts[index]) || !current.get(parts[index]).isJsonObject()) current.add(parts[index], new JsonObject());
            current = current.getAsJsonObject(parts[index]);
        }
        current.add(parts[parts.length - 1], value);
    }

    private static void removePath(JsonObject root, String key) {
        String[] parts = key.split("\\.");
        JsonObject current = root;
        for (int index = 0; index < parts.length - 1; index++) {
            if (!current.has(parts[index]) || !current.get(parts[index]).isJsonObject()) return;
            current = current.getAsJsonObject(parts[index]);
        }
        current.remove(parts[parts.length - 1]);
    }

    private Component booleanLabel(Field field, String value) {
        if (field.key.equals("onTarget")) return optionLabel("onTarget", value);
        return Boolean.parseBoolean(value) ? Component.translatable("config.combat_evolution.on")
                : Component.translatable("config.combat_evolution.off");
    }

    private void updateScroll() {
        int viewHeight = viewportBottom - viewportTop;
        scroll = Math.max(0, Math.min(scroll, Math.max(0, contentHeight - viewHeight)));
        for (PlacedWidget placed : contentWidgets) {
            int y = placed.y - scroll;
            placed.widget.setY(y);
            placed.widget.visible = y + placed.widget.getHeight() > viewportTop && y < viewportBottom;
        }
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double delta) {
        if (mouseY >= viewportTop && mouseY < viewportBottom) {
            scroll -= (int) Math.signum(delta) * 18;
            updateScroll();
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, delta);
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (button == 0) {
            for (CEDatapackButton fixed : fixedButtons) {
                if (mouseX >= fixed.getX() && mouseX < fixed.getX() + fixed.getWidth()
                        && mouseY >= fixed.getY() && mouseY < fixed.getY() + fixed.getHeight()) {
                    return super.mouseClicked(mouseX, mouseY, button);
                }
            }
        }
        if (button == 0 && hasScrollbar() && mouseX >= scrollbarX() - 2 && mouseX <= scrollbarX() + 4
                && mouseY >= viewportTop && mouseY < viewportBottom) {
            scrollbarDragOffset = Math.max(0, Math.min(thumbHeight(), (int) mouseY - thumbTop()));
            draggingScrollbar = true;
            dragScrollbar(mouseY);
            return true;
        }
        if (button == 0 && (mouseY < viewportTop || mouseY >= viewportBottom)) {
            for (PlacedWidget placed : contentWidgets) {
                AbstractWidget widget = placed.widget;
                if (widget.visible && mouseX >= widget.getX() && mouseX < widget.getX() + widget.getWidth()
                        && mouseY >= widget.getY() && mouseY < widget.getY() + widget.getHeight()) return true;
            }
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY) {
        if (draggingScrollbar && button == 0) {
            dragScrollbar(mouseY);
            return true;
        }
        return super.mouseDragged(mouseX, mouseY, button, dragX, dragY);
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        if (button == 0 && draggingScrollbar) {
            draggingScrollbar = false;
            return true;
        }
        return super.mouseReleased(mouseX, mouseY, button);
    }

    private boolean hasScrollbar() {
        return contentHeight > viewportBottom - viewportTop && viewportBottom > viewportTop;
    }

    private int scrollbarX() {
        return sidebarWidth() > 0 ? innerX + innerWidth + 6 : left + panelWidth - 10;
    }

    private int thumbHeight() {
        int track = viewportBottom - viewportTop;
        return Math.min(track, Math.max(20, track * track / Math.max(1, contentHeight)));
    }

    private int thumbTop() {
        int travel = viewportBottom - viewportTop - thumbHeight();
        int max = Math.max(1, contentHeight - (viewportBottom - viewportTop));
        return viewportTop + travel * scroll / max;
    }

    private void dragScrollbar(double mouseY) {
        int travel = viewportBottom - viewportTop - thumbHeight();
        if (travel <= 0) return;
        int at = Math.max(0, Math.min(travel, (int) mouseY - scrollbarDragOffset - viewportTop));
        scroll = at * (contentHeight - (viewportBottom - viewportTop)) / travel;
        updateScroll();
    }

    @Override
    public void onClose() {
        if (minecraft != null) minecraft.setScreen(parent);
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
        graphics.enableScissor(left + 7, viewportTop, left + panelWidth - 7, viewportBottom);
        for (int headerY : headerLines) {
            int y = headerY - scroll;
            if (y + 20 <= viewportTop || y >= viewportBottom) continue;
            graphics.fill(innerX - 5, y, innerX + innerWidth + 5, y + 20, 0xFF223342);
            graphics.fill(innerX - 5, y, innerX - 2, y + 20, 0xFF64D2FF);
        }
        for (Border border : sections) {
            int y1 = border.top - scroll;
            int y2 = border.bottom - scroll;
            if (y2 <= viewportTop || y1 >= viewportBottom) continue;
            graphics.fill(innerX - 5, y1, innerX + innerWidth + 5, y2, 0xFF17232F);
            graphics.fill(innerX - 5, y1, innerX + innerWidth + 5, y1 + 1, 0xFF405165);
            graphics.fill(innerX - 5, y2 - 1, innerX + innerWidth + 5, y2, 0xFF405165);
            graphics.fill(innerX - 5, y1, innerX - 4, y2, 0xFF405165);
            graphics.fill(innerX + innerWidth + 4, y1, innerX + innerWidth + 5, y2, 0xFF405165);
        }
        List<Border> orderedBorders = new ArrayList<>(borders);
        orderedBorders.sort((first, second) -> Integer.compare(second.bottom - second.top, first.bottom - first.top));
        for (Border border : orderedBorders) {
            int y1 = border.top - scroll;
            int y2 = border.bottom - scroll;
            if (y2 <= viewportTop || y1 >= viewportBottom) continue;
            int borderLeft = border.item ? innerX + 4 : innerX - 5;
            int borderRight = border.item ? innerX + innerWidth - 4 : innerX + innerWidth + 5;
            graphics.fill(borderLeft + 1, y1 + 1, borderRight - 1, y2,
                    border.item ? 0xFF283A49 : 0xFF1B2835);
            graphics.fill(borderLeft, y1, borderRight, y1 + 1, 0xFF405165);
            graphics.fill(borderLeft, y2, borderRight, y2 + 1, 0xFF405165);
            graphics.fill(borderLeft, y1, borderLeft + 1, y2 + 1, 0xFF405165);
            graphics.fill(borderRight - 1, y1, borderRight, y2 + 1, 0xFF405165);
        }
        for (int headerY : headerLines) {
            int y = headerY - scroll + 18;
            if (y >= viewportTop && y < viewportBottom) {
                graphics.fill(innerX + 10, y, innerX + innerWidth - 4, y + 1, 0xFF405165);
            }
        }
        for (TextLine line : textLines) {
            int y = line.y - scroll;
            if (y + 9 >= viewportTop && y < viewportBottom) {
                graphics.drawString(font, line.text, line.x, y, line.color);
            }
        }
        List<Boolean> visibility = new ArrayList<>(fixedButtons.size());
        for (CEDatapackButton button : fixedButtons) {
            visibility.add(button.visible);
            button.visible = false;
        }
        super.render(graphics, mouseX, mouseY, partialTick);
        graphics.disableScissor();
        CEDatapackViewport.drawDividers(graphics, left + 10, left + panelWidth - 10, viewportTop, viewportBottom);
        renderSidebar(graphics, mouseX, mouseY);
        for (int index = 0; index < fixedButtons.size(); index++) {
            CEDatapackButton button = fixedButtons.get(index);
            button.visible = visibility.get(index);
            if (button.visible) button.render(graphics, mouseX, mouseY, partialTick);
        }
        graphics.fill(left + 10, bottom - 37, left + panelWidth - 10, bottom - 36, 0xFF46576B);
        if (hasScrollbar()) {
            int x = scrollbarX();
            graphics.fill(x, viewportTop, x + 4, viewportBottom, 0xFF1B2530);
            graphics.fill(x, thumbTop(), x + 4, thumbTop() + thumbHeight(), 0xFF71869A);
        }
        Component labelHelp = null;
        if (mouseY >= viewportTop && mouseY < viewportBottom) {
            for (HelpArea area : helpAreas) {
                int y = area.y - scroll;
                if (mouseX >= area.x && mouseX < area.x + area.width && mouseY >= y && mouseY < y + area.height) {
                    labelHelp = area.help;
                    break;
                }
            }
        }
        CEDatapackHelp.render(this, graphics, font, mouseX, mouseY, labelHelp, false,
                widget -> fixedButtons.contains(widget) || mouseY >= viewportTop && mouseY < viewportBottom);
    }

    protected enum Kind { STRING, INTEGER, DECIMAL, BOOLEAN, SELECT, CYCLE, STRING_LIST, INTEGER_LIST }

    protected record Field(String key, Kind kind, String defaultValue, List<String> options) {
        static Field text(String key, String value) { return new Field(key, Kind.STRING, value, List.of()); }
        static Field integer(String key, int value) { return new Field(key, Kind.INTEGER, Integer.toString(value), List.of()); }
        static Field decimal(String key, double value) { return new Field(key, Kind.DECIMAL, Double.toString(value), List.of()); }
        static Field bool(String key, boolean value) { return new Field(key, Kind.BOOLEAN, Boolean.toString(value), List.of()); }
        static Field select(String key, String value, String... options) { return new Field(key, Kind.SELECT, value, List.of(options)); }
        static Field cycle(String key, String value, String... options) { return new Field(key, Kind.CYCLE, value, List.of(options)); }
        static Field stringList(String key) { return new Field(key, Kind.STRING_LIST, "", List.of()); }
        static Field integerList(String key) { return new Field(key, Kind.INTEGER_LIST, "", List.of()); }
    }

    private record PlacedWidget(AbstractWidget widget, int y) { }
    private record TextLine(Component text, int x, int y, int color) { }
    private record HelpArea(Component help, int x, int y, int width, int height) { }
    private record Border(int top, int bottom, boolean item) { }
}
