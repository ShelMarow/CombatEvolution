package net.shelmarow.combat_evolution.config.screen;

import com.google.gson.JsonObject;
import net.minecraft.Util;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import org.jetbrains.annotations.NotNull;
import org.lwjgl.glfw.GLFW;
import yesman.epicfight.api.animation.AnimationManager;
import yesman.epicfight.api.animation.AnimationPlayer;
import yesman.epicfight.api.animation.types.AttackAnimation;
import yesman.epicfight.api.animation.types.StaticAnimation;
import yesman.epicfight.api.asset.AssetAccessor;
import yesman.epicfight.api.client.animation.ClientAnimator;
import yesman.epicfight.api.client.model.Meshes;
import yesman.epicfight.client.gui.datapack.widgets.ModelPreviewer;
import yesman.epicfight.gameasset.Armatures;

import java.util.List;
import java.util.Locale;

@OnlyIn(Dist.CLIENT)
final class CEAnimationTimelineScreen extends Screen {
    private static final int ROW_HEIGHT = 25;
    private final Screen parent;
    private final JsonObject node;
    private final CEDatapackScrollbar listScrollbar = new CEDatapackScrollbar();
    private final CEDatapackScrollbar trackScrollbar = new CEDatapackScrollbar();
    private JsonObject selected;
    private List<JsonObject> events = List.of();
    private AssetAccessor<? extends StaticAnimation> animation;
    private StaticAnimation animationValue;
    private ModelPreviewer previewer;
    private EditBox startInput, endInput, commandInput, cursorInput;
    private CEDatapackButton playButton, snapButton;
    private int left, top, panelWidth, bottom, bodyTop, bodyBottom;
    private int previewX, previewWidth, editorX, editorWidth, formTop;
    private int listTop, listBottom, listScroll;
    private int timelineTop, trackLeft, trackWidth, trackTop, trackBottom, trackScroll;
    private double duration = 1, cursor, playbackSpeed = 1;
    private boolean playing, snapToTick, syncingInputs, compactForm, initialFocus = true;
    private long lastPlaybackTime;
    private Drag drag = Drag.NONE;
    private JsonObject draggedEvent;
    private double dragAnchor, originalStart, originalEnd;

    CEAnimationTimelineScreen(Screen parent, JsonObject node, JsonObject initialEvent) {
        super(text("title"));
        this.parent = parent;
        this.node = node;
        selected = initialEvent;
        if (initialEvent != null) cursor = CEAnimationTimelineData.time(initialEvent, "timeStart");
    }

    private static Component text(String key, Object... args) {
        return Component.translatable("config.combat_evolution.timeline." + key, args);
    }

    private static String seconds(double value) { return String.format(Locale.ROOT, "%.3f", value); }

    @Override
    protected void init() {
        super.init();
        drag = Drag.NONE;
        events = CEAnimationTimelineData.events(node);
        if (selected == null || events.stream().noneMatch(event -> event == selected))
            selected = events.isEmpty() ? null : events.get(0);
        resolveAnimation();
        panelWidth = Math.max(1, Math.min(1120, width - 12));
        left = (width - panelWidth) / 2;
        top = 6;
        addRenderableWidget(CEDatapackHelp.toggle(left, top, panelWidth));
        bottom = height - 6;
        bodyTop = top + 45;
        int timelineHeight = Math.max(68, Math.min(154, (height - 60) / 3));
        timelineTop = Math.max(bodyTop + 30, bottom - 32 - timelineHeight);
        bodyBottom = timelineTop - 7;
        previewX = left + 10;
        previewWidth = Math.max(1, (panelWidth - 30) * 43 / 100);
        editorX = previewX + previewWidth + 10;
        editorWidth = Math.max(1, left + panelWidth - 10 - editorX);
        listTop = bodyTop + 14;
        int desiredListHeight = Math.max(26, Math.min(100, (bodyBottom - bodyTop) / 3));
        listBottom = Math.min(bodyBottom, listTop + desiredListHeight);
        compactForm = bodyBottom - listBottom - 7 < 142;
        if (compactForm) listBottom = Math.max(listTop, bodyBottom - 29);
        formTop = listBottom + 7;
        listScroll = Math.max(0, Math.min(listScroll, Math.max(0, events.size() - visibleListRows())));
        trackLeft = left + Math.min(96, Math.max(48, panelWidth / 6));
        trackWidth = Math.max(1, left + panelWidth - 20 - trackLeft);
        trackTop = timelineTop + 43;
        trackBottom = Math.max(trackTop, bottom - 39);
        trackScroll = Math.max(0, Math.min(trackScroll, Math.max(0, events.size() - visibleTrackRows())));
        if (initialFocus) {
            int index = indexOf(selected);
            listScroll = reveal(index, listScroll, visibleListRows());
            trackScroll = reveal(index, trackScroll, visibleTrackRows());
            initialFocus = false;
        }
        createPreview();
        createPlaybackControls();
        createEventControls();
        lastPlaybackTime = Util.getMillis();
        int doneWidth = Math.min(100, Math.max(1, panelWidth / 5));
        button(left + panelWidth - doneWidth - 10, bottom - 24, doneWidth, 18,
                Component.translatable("config.combat_evolution.datapack_behavior_done"), true, this::onClose);
        button(left + 10, bottom - 24, Math.min(130, Math.max(1, panelWidth / 4)), 18,
                text("add"), true, this::addEvent);
        updatePlaybackButtons();
    }

    private void resolveAnimation() {
        animation = null;
        animationValue = null;
        try {
            ResourceLocation id = ResourceLocation.tryParse(CEBehaviorGroupData.text(node, "animation", ""));
            if (id != null) animation = AnimationManager.byKey(id);
            if (animation != null) animationValue = animation.get();
        } catch (RuntimeException ignored) { animation = null; }
        duration = CEAnimationTimelineData.duration(node, animationValue == null ? 0 : animationValue.getTotalTime());
        cursor = CEAnimationTimelineData.clamp(cursor, duration);
        JsonObject params = node.has("animationParams") && node.get("animationParams").isJsonObject()
                ? node.getAsJsonObject("animationParams") : new JsonObject();
        playbackSpeed = params.has("playSpeed") ? CEAnimationTimelineData.time(params, "playSpeed") : 1;
        if (playbackSpeed <= 0) playbackSpeed = 1;
    }

    private void createPreview() {
        if (animationValue == null) { destroyPreview(); return; }
        try {
            boolean created = previewer == null;
            if (created) previewer = new ModelPreviewer(10, 20, 36, 60, null, null, Armatures.BIPED, Meshes.BIPED);
            previewer._setX(previewX);
            previewer._setY(bodyTop + 14);
            previewer._setWidth(previewWidth);
            previewer._setHeight(Math.max(1, bodyBottom - bodyTop - 42));
            previewer.resize(null);
            // 无实体的基础动画层只采样姿势，不执行动画事件或命令。
            ClientAnimator animator = (ClientAnimator) previewer.getAnimator();
            if (created) animator.baseLayer.playAnimationInstantly(animation, animator.getEntityPatch());
            animator.setSoftPause(true);
            addRenderableWidget(previewer);
            syncPreview();
        } catch (RuntimeException exception) {
            destroyPreview();
        }
    }

    private void createPlaybackControls() {
        int y = bodyBottom - 21;
        int gap = 4;
        int small = Math.max(20, Math.min(34, (previewWidth - 2 * gap) / 4));
        int playWidth = Math.max(1, previewWidth - 2 * small - 2 * gap);
        button(previewX, y, small, 20, Component.literal("<"), false, () -> seek(cursor - 0.05));
        playButton = button(previewX + small + gap, y, playWidth, 20, text("play"), true, this::togglePlayback);
        CEDatapackHelp.attach(playButton, text("play_hint", String.format(Locale.ROOT, "%.2f", playbackSpeed)));
        button(previewX + previewWidth - small, y, small, 20, Component.literal(">"), false, () -> seek(cursor + 0.05));
        int cursorWidth = Math.min(74, Math.max(30, panelWidth / 9));
        cursorInput = input(left + panelWidth - cursorWidth - 10, timelineTop + 1, cursorWidth, 18,
                text("cursor"), seconds(cursor), raw -> {
                    if (syncingInputs) return;
                    try {
                        double value = Double.parseDouble(raw);
                        if (!Double.isFinite(value) || value < 0 || value > duration) throw new NumberFormatException();
                        seekWithoutInput(value);
                        cursorInput.setTextColor(0xFFE0E0E0);
                    } catch (NumberFormatException exception) { cursorInput.setTextColor(0xFFFF8585); }
                });
        snapButton = button(trackLeft, timelineTop, Math.min(112, Math.max(1, trackWidth - cursorWidth - 12)), 20,
                text("snap_off"), false, () -> {
                    snapToTick = !snapToTick;
                    updatePlaybackButtons();
                });
        CEDatapackHelp.attach(snapButton, text("snap_hint"));
    }

    private void createEventControls() {
        startInput = null;
        endInput = null;
        commandInput = null;
        if (selected == null) return;
        if (compactForm) {
            int deleteWidth = Math.min(28, Math.max(1, editorWidth / 5));
            button(editorX, formTop, Math.max(1, editorWidth - deleteWidth - 5), 20,
                    text("details"), false, this::editDetails);
            button(editorX + editorWidth - deleteWidth, formTop, deleteWidth, 20,
                    Component.literal("x"), false, this::removeSelected);
            return;
        }
        int y = formTop;
        int deleteWidth = Math.min(30, Math.max(1, editorWidth / 5));
        CEDatapackButton type = button(editorX, y, Math.max(1, editorWidth - deleteWidth - 5), 20,
                CEBehaviorLayoutScreen.optionLabel("type", CEAnimationTimelineData.type(selected)), false, () -> {
                    int index = CEAnimationTimelineData.TYPES.indexOf(CEAnimationTimelineData.type(selected));
                    CEAnimationTimelineData.setType(selected,
                            CEAnimationTimelineData.TYPES.get((index + 1) % CEAnimationTimelineData.TYPES.size()), duration);
                    rebuildWidgets();
                });
        CEDatapackHelp.attach(type, CEDatapackHelp.field(selected, "type"));
        CEDatapackButton remove = button(editorX + editorWidth - deleteWidth, y, deleteWidth, 20,
                Component.literal("x"), false, this::removeSelected);
        CEDatapackHelp.hint(remove, text("delete"));
        y += 24;
        String eventType = CEAnimationTimelineData.type(selected);
        if (!eventType.equals("TICK")) {
            boolean range = eventType.equals("BETWEEN_TIMES");
            int inputWidth = range ? Math.max(1, (editorWidth - 5) / 2) : editorWidth;
            startInput = timeInput(editorX, y + 11, inputWidth, false);
            if (range) endInput = timeInput(editorX + inputWidth + 5, y + 11, inputWidth, true);
            y += 35;
        } else y += 12;
        int executorWidth = Math.min(95, Math.max(36, editorWidth / 3));
        CEDatapackButton executor = button(editorX + editorWidth - executorWidth, y, executorWidth, 20,
                executorLabel(), false, () -> {
                    boolean target = selected.has("onTarget") && selected.get("onTarget").getAsBoolean();
                    selected.addProperty("onTarget", !target);
                    rebuildWidgets();
                });
        CEDatapackHelp.attach(executor, CEDatapackHelp.field(selected, "onTarget"));
        commandInput = input(editorX, y + 24, editorWidth, 20,
                Component.translatable("config.combat_evolution.datapack_field.command"),
                CEBehaviorGroupData.text(selected, "command", ""), raw -> selected.addProperty("command", raw));
        commandInput.setMaxLength(32767);
        commandInput.setHint(text("command_hint"));
    }

    private void editDetails() {
        if (selected == null || minecraft == null) return;
        playing = false;
        minecraft.setScreen(new CEDatapackFormScreen(this, selected, text("title"), List.of(
                CEDatapackFormScreen.Field.select("type", "IN_TIME", CEAnimationTimelineData.TYPES.toArray(String[]::new)),
                CEDatapackFormScreen.Field.decimal("timeStart", 0),
                CEDatapackFormScreen.Field.decimal("timeEnd", 0),
                CEDatapackFormScreen.Field.bool("onTarget", false),
                CEDatapackFormScreen.Field.text("command", "")),
                updated -> CEAnimationTimelineData.validTiming(updated, duration) ? Component.empty() : text("invalid_time")));
    }

    private EditBox timeInput(int x, int y, int inputWidth, boolean end) {
        String key = end ? "timeEnd" : "timeStart";
        EditBox input = new EditBox(font, x, y, inputWidth, 20, text(end ? "end" : "start"));
        input.setMaxLength(32);
        input.setValue(seconds(CEAnimationTimelineData.time(selected, key)));
        CEDatapackHelp.attach(input, CEDatapackHelp.field(selected, key));
        if (!CEAnimationTimelineData.validTiming(selected, duration)) {
            input.setTextColor(0xFFFF8585);
            CEDatapackHelp.validation(input, CEDatapackHelp.field(selected, key), text("invalid_time"));
        }
        input.setResponder(raw -> {
            if (syncingInputs) return;
            try {
                double value = Double.parseDouble(raw);
                if (!Double.isFinite(value) || value < 0 || value > duration) throw new NumberFormatException();
                if (CEAnimationTimelineData.type(selected).equals("BETWEEN_TIMES")) {
                    double other = CEAnimationTimelineData.time(selected, end ? "timeStart" : "timeEnd");
                    if (end ? value <= other : value >= other) throw new NumberFormatException();
                }
                selected.addProperty(key, value);
                seek(value);
                input.setTextColor(0xFFE0E0E0);
                CEDatapackHelp.attach(input, CEDatapackHelp.field(selected, key));
            } catch (NumberFormatException exception) {
                input.setTextColor(0xFFFF8585);
                CEDatapackHelp.validation(input, CEDatapackHelp.field(selected, key), text("invalid_time"));
            }
        });
        return addRenderableWidget(input);
    }

    private EditBox input(int x, int y, int inputWidth, int inputHeight, Component label, String value,
                          java.util.function.Consumer<String> responder) {
        EditBox input = new EditBox(font, x, y, Math.max(1, inputWidth), inputHeight, label);
        input.setMaxLength(32767);
        input.setValue(value);
        CEDatapackHelp.attach(input, CEDatapackHelp.label(label));
        input.setResponder(responder);
        return addRenderableWidget(input);
    }

    private CEDatapackButton button(int x, int y, int buttonWidth, int buttonHeight,
                                    Component label, boolean primary, Runnable action) {
        return addRenderableWidget(new CEDatapackButton(x, y, Math.max(1, buttonWidth), buttonHeight, label, primary, action));
    }

    private Component executorLabel() {
        boolean target = selected.has("onTarget") && selected.get("onTarget").getAsBoolean();
        return CEBehaviorLayoutScreen.optionLabel("onTarget", Boolean.toString(target));
    }

    private void addEvent() {
        selected = CEAnimationTimelineData.add(node, "IN_TIME", cursor, duration);
        playing = false;
        events = CEAnimationTimelineData.events(node);
        listScroll = Math.max(0, events.size() - visibleListRows());
        trackScroll = Math.max(0, events.size() - visibleTrackRows());
        rebuildWidgets();
    }

    private void removeSelected() {
        if (selected == null) return;
        CEAnimationTimelineData.remove(node, selected);
        selected = null;
        rebuildWidgets();
    }

    private void selectEvent(JsonObject event) {
        selected = event;
        playing = false;
        int index = indexOf(event);
        listScroll = reveal(index, listScroll, visibleListRows());
        trackScroll = reveal(index, trackScroll, visibleTrackRows());
        if (!CEAnimationTimelineData.type(event).equals("TICK"))
            cursor = CEAnimationTimelineData.clamp(CEAnimationTimelineData.time(event, "timeStart"), duration);
        rebuildWidgets();
    }

    private int indexOf(JsonObject event) {
        for (int index = 0; index < events.size(); index++) if (events.get(index) == event) return index;
        return -1;
    }

    private static int reveal(int index, int scroll, int visible) {
        if (index < scroll) return Math.max(0, index);
        return index >= scroll + visible ? Math.max(0, index - visible + 1) : scroll;
    }

    private int visibleListRows() { return Math.max(1, (listBottom - listTop) / ROW_HEIGHT); }
    private int visibleTrackRows() { return Math.max(1, (trackBottom - trackTop) / 20); }

    private void togglePlayback() {
        if (previewer == null) return;
        if (!playing && cursor >= duration) cursor = 0;
        playing = !playing;
        lastPlaybackTime = Util.getMillis();
        updatePlaybackButtons();
    }

    private void updatePlaybackButtons() {
        if (playButton != null) {
            playButton.active = previewer != null;
            playButton.setMessage(text(playing ? "pause" : "play"));
        }
        if (snapButton != null) {
            snapButton.setPrimary(snapToTick);
            snapButton.setMessage(text(snapToTick ? "snap_on" : "snap_off"));
        }
    }

    private void seek(double time) {
        seekWithoutInput(time);
        updateCursorInput();
    }

    private void seekWithoutInput(double time) {
        playing = false;
        cursor = CEAnimationTimelineData.clamp(time, duration);
        updatePlaybackButtons();
        syncPreview();
    }

    private void updateCursorInput() {
        if (cursorInput == null || cursorInput.isFocused()) return;
        syncingInputs = true;
        cursorInput.setValue(seconds(cursor));
        cursorInput.setTextColor(0xFFE0E0E0);
        syncingInputs = false;
    }

    private void syncTimeInputs() {
        syncingInputs = true;
        if (startInput != null) {
            startInput.setValue(seconds(CEAnimationTimelineData.time(selected, "timeStart")));
            startInput.setTextColor(0xFFE0E0E0);
            CEDatapackHelp.attach(startInput, CEDatapackHelp.field(selected, "timeStart"));
        }
        if (endInput != null) {
            endInput.setValue(seconds(CEAnimationTimelineData.time(selected, "timeEnd")));
            endInput.setTextColor(0xFFE0E0E0);
            CEDatapackHelp.attach(endInput, CEDatapackHelp.field(selected, "timeEnd"));
        }
        syncingInputs = false;
    }

    private void syncPreview() {
        if (previewer == null) return;
        AnimationPlayer player = previewer.getAnimator().getPlayerFor(null);
        if (player != null) player.setElapsedTime((float) cursor);
    }

    @Override
    public void tick() {
        super.tick();
        if (previewer != null) {
            syncPreview();
            previewer._tick();
        }
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (listScrollbar.press(mouseX, mouseY, button, editorX + editorWidth - 4, listTop, listBottom,
                events.size(), visibleListRows(), listScroll, value -> listScroll = value)) return true;
        if (trackScrollbar.press(mouseX, mouseY, button, left + panelWidth - 8, trackTop, trackBottom,
                events.size(), visibleTrackRows(), trackScroll, value -> trackScroll = value)) return true;
        if (button == 0 && mouseX >= editorX && mouseX < editorX + editorWidth - 8
                && mouseY >= listTop && mouseY < listBottom) {
            int index = listScroll + (int) (mouseY - listTop) / ROW_HEIGHT;
            if (index < events.size()) selectEvent(events.get(index));
            return true;
        }
        if (button == 0 && mouseX >= trackLeft - 5 && mouseX <= trackLeft + trackWidth + 5) {
            if (mouseY >= timelineTop + 21 && mouseY < trackTop) {
                setFocused(null);
                drag = Drag.CURSOR;
                seek(timeAt(mouseX));
                return true;
            }
            if (mouseY >= trackTop && mouseY < trackBottom) {
                int index = trackScroll + (int) (mouseY - trackTop) / 20;
                if (index >= events.size()) return true;
                JsonObject event = events.get(index);
                double start = CEAnimationTimelineData.time(event, "timeStart");
                double end = CEAnimationTimelineData.time(event, "timeEnd");
                String type = CEAnimationTimelineData.type(event);
                boolean atStart = Math.abs(mouseX - xAt(start)) <= 6;
                boolean atEnd = type.equals("BETWEEN_TIMES") && Math.abs(mouseX - xAt(end)) <= 6;
                boolean inRange = type.equals("BETWEEN_TIMES") && mouseX > xAt(start) && mouseX < xAt(end);
                selectEvent(event);
                setFocused(null);
                draggedEvent = event;
                originalStart = start;
                originalEnd = end;
                dragAnchor = timeAt(mouseX);
                drag = type.equals("TICK") ? Drag.CURSOR : atEnd ? Drag.END
                        : atStart ? Drag.START : inRange ? Drag.RANGE : Drag.CURSOR;
                updateDrag(mouseX);
                return true;
            }
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    private double timeAt(double mouseX) {
        return CEAnimationTimelineData.timeAt(mouseX, trackLeft, trackWidth, duration, snapToTick);
    }

    private int xAt(double time) {
        return trackLeft + (int) Math.round(CEAnimationTimelineData.clamp(time, duration) / duration * trackWidth);
    }

    private void updateDrag(double mouseX) {
        double time = timeAt(mouseX);
        if (drag == Drag.START || drag == Drag.END) {
            CEAnimationTimelineData.setBoundary(draggedEvent, drag == Drag.END, time, duration);
            time = CEAnimationTimelineData.time(draggedEvent, drag == Drag.END ? "timeEnd" : "timeStart");
            syncTimeInputs();
        } else if (drag == Drag.RANGE) {
            CEAnimationTimelineData.moveRange(draggedEvent, originalStart, originalEnd, time - dragAnchor, duration);
            syncTimeInputs();
        }
        seek(time);
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double dx, double dy) {
        if (button == 0 && drag != Drag.NONE) { updateDrag(mouseX); return true; }
        if (listScrollbar.drag(mouseY, button, value -> listScroll = value)
                || trackScrollbar.drag(mouseY, button, value -> trackScroll = value)) return true;
        if (previewer != null && previewer.mouseDragged(mouseX, mouseY, button, dx, dy)) return true;
        return super.mouseDragged(mouseX, mouseY, button, dx, dy);
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        boolean handled = button == 0 && drag != Drag.NONE;
        if (button == 0) { drag = Drag.NONE; draggedEvent = null; }
        handled |= listScrollbar.release(button) | trackScrollbar.release(button);
        return super.mouseReleased(mouseX, mouseY, button) || handled;
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double delta) {
        if (mouseX >= editorX && mouseX < editorX + editorWidth && mouseY >= listTop && mouseY < listBottom) {
            listScroll = Math.max(0, Math.min(Math.max(0, events.size() - visibleListRows()), listScroll - (int) Math.signum(delta) * 2));
            return true;
        }
        if (mouseY >= trackTop && mouseY < trackBottom) {
            trackScroll = Math.max(0, Math.min(Math.max(0, events.size() - visibleTrackRows()), trackScroll - (int) Math.signum(delta) * 2));
            return true;
        }
        if (previewer != null && previewer.isMouseOver(mouseX, mouseY))
            return previewer.mouseScrolled(mouseX, mouseY, delta);
        return super.mouseScrolled(mouseX, mouseY, delta);
    }

    @Override
    public boolean keyPressed(int key, int scanCode, int modifiers) {
        if (getFocused() instanceof EditBox) return super.keyPressed(key, scanCode, modifiers);
        if (key == GLFW.GLFW_KEY_SPACE) { togglePlayback(); return true; }
        if (key == GLFW.GLFW_KEY_LEFT || key == GLFW.GLFW_KEY_RIGHT) {
            seek(cursor + (key == GLFW.GLFW_KEY_LEFT ? -0.05 : 0.05));
            return true;
        }
        return super.keyPressed(key, scanCode, modifiers);
    }

    @Override
    public void removed() {
        destroyPreview();
        super.removed();
    }

    private void destroyPreview() {
        if (previewer != null) { previewer.onDestroy(); previewer = null; }
    }

    @Override
    public void onClose() {
        playing = false;
        if (minecraft != null) minecraft.setScreen(parent);
    }

    @Override
    public void render(@NotNull GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        long now = Util.getMillis();
        if (playing) {
            cursor = Math.min(duration, cursor + Math.max(0, now - lastPlaybackTime) / 1000.0 * playbackSpeed);
            if (cursor >= duration) { playing = false; updatePlaybackButtons(); }
            updateCursorInput();
        }
        lastPlaybackTime = now;
        syncPreview();
        renderBackground(graphics);
        graphics.fill(0, 0, width, height, 0xB0090D13);
        graphics.fill(left, top, left + panelWidth, bottom, 0xF0161D27);
        CEDatapackHelp.drawTitle(graphics, font, title, left, panelWidth, top + 7);
        String animationId = CEBehaviorGroupData.text(node, "animation", "-");
        graphics.drawString(font, font.plainSubstrByWidth(animationId, panelWidth - 20), left + 10, top + 23, 0xFFB7C8D8);
        graphics.drawString(font, text("preview"), previewX, bodyTop, 0xFF8BE2FF);
        graphics.drawString(font, text("events", events.size()), editorX, bodyTop, 0xFF8BE2FF);
        if (previewer == null)
            graphics.drawWordWrap(font, text("missing_animation"), previewX + 5, bodyTop + 25,
                    Math.max(1, previewWidth - 10), 0xFFFFCF79);
        renderEventList(graphics, mouseX, mouseY);
        renderFormLabels(graphics);
        renderTimeline(graphics, mouseX, mouseY);
        super.render(graphics, mouseX, mouseY, partialTick);
        Component hoverHelp = null;
        boolean errorHint = false;
        if (mouseX >= trackLeft && mouseX <= trackLeft + trackWidth
                && mouseY >= timelineTop + 26 && mouseY < trackBottom)
            hoverHelp = text("drag_hint", seconds(timeAt(mouseX)));
        else if (mouseX >= editorX && mouseX < editorX + editorWidth && mouseY >= listTop && mouseY < listBottom) {
            int index = listScroll + (mouseY - listTop) / ROW_HEIGHT;
            if (index < events.size() && !CEAnimationTimelineData.validTiming(events.get(index), duration)) {
                hoverHelp = text("invalid_time");
                errorHint = true;
            }
        }
        CEDatapackHelp.render(this, graphics, font, mouseX, mouseY, hoverHelp, errorHint, widget -> true);
    }

    private void renderEventList(GuiGraphics graphics, int mouseX, int mouseY) {
        graphics.fill(editorX, listTop, editorX + editorWidth, listBottom, 0xFF101923);
        graphics.enableScissor(editorX, listTop, editorX + editorWidth - 7, listBottom);
        for (int row = 0; row < visibleListRows() && row + listScroll < events.size(); row++) {
            int index = row + listScroll;
            JsonObject event = events.get(index);
            int y = listTop + row * ROW_HEIGHT;
            boolean hovered = mouseX >= editorX && mouseX < editorX + editorWidth && mouseY >= y && mouseY < y + ROW_HEIGHT;
            graphics.fill(editorX, y, editorX + editorWidth - 7, y + ROW_HEIGHT - 1,
                    event == selected ? 0xFF214D69 : hovered ? 0xFF34485C : 0xFF202F3D);
            String label = (index + 1) + ". " + eventSummary(event);
            boolean valid = CEAnimationTimelineData.validTiming(event, duration);
            graphics.drawString(font, font.plainSubstrByWidth(label, Math.max(1, editorWidth - 16)),
                    editorX + 4, y + 3, valid ? 0xFFE7ECF2 : 0xFFFF9999);
            String command = CEBehaviorGroupData.text(event, "command", "");
            graphics.drawString(font, font.plainSubstrByWidth(command.isBlank() ? text("empty_command").getString() : command,
                    Math.max(1, editorWidth - 16)), editorX + 4, y + 14, 0xFFA9B9C8);
        }
        if (events.isEmpty()) graphics.drawWordWrap(font, text("empty"), editorX + 4, listTop + 4,
                Math.max(1, editorWidth - 12), 0xFFA9B9C8);
        graphics.disableScissor();
        listScrollbar.render(graphics, editorX + editorWidth - 4, listTop, listBottom,
                events.size(), visibleListRows(), listScroll);
    }

    private String eventSummary(JsonObject event) {
        String type = CEAnimationTimelineData.type(event);
        if (type.equals("TICK")) return CEBehaviorLayoutScreen.optionLabel("type", type).getString();
        String time = seconds(CEAnimationTimelineData.time(event, "timeStart")) + " s";
        return type.equals("BETWEEN_TIMES") ? time + " - " + seconds(CEAnimationTimelineData.time(event, "timeEnd")) + " s" : time;
    }

    private void renderFormLabels(GuiGraphics graphics) {
        if (selected == null || compactForm) return;
        graphics.enableScissor(editorX, formTop, editorX + editorWidth, bodyBottom);
        String type = CEAnimationTimelineData.type(selected);
        if (!type.equals("TICK")) {
            graphics.drawString(font, text("start"), editorX, formTop + 25, 0xFFB7C8D8);
            if (type.equals("BETWEEN_TIMES")) graphics.drawString(font, text("end"),
                    editorX + (editorWidth - 5) / 2 + 5, formTop + 25, 0xFFB7C8D8);
        } else graphics.drawString(font, text("tick_hint"), editorX, formTop + 25, 0xFFB7C8D8);
        if (commandInput != null) graphics.drawString(font,
                Component.translatable("config.combat_evolution.datapack_field.command"),
                editorX, commandInput.getY() - 17, 0xFFB7C8D8);
        graphics.disableScissor();
    }

    private void renderTimeline(GuiGraphics graphics, int mouseX, int mouseY) {
        graphics.fill(left + 8, timelineTop - 3, left + panelWidth - 8, bottom - 31, 0xFF101923);
        graphics.drawString(font, text("seconds"), left + 12, timelineTop + 6, 0xFF8BE2FF);
        int rulerY = timelineTop + 26;
        int divisions = Math.max(2, Math.min(10, trackWidth / 55));
        for (int step = 0; step <= divisions; step++) {
            int x = trackLeft + trackWidth * step / divisions;
            graphics.fill(x, rulerY + 10, x + 1, trackBottom, 0xFF344658);
            String label = String.format(Locale.ROOT, "%.2f", duration * step / divisions);
            graphics.drawString(font, label, Math.min(x - font.width(label) / 2, left + panelWidth - font.width(label) - 8),
                    rulerY, 0xFFB9C8D8);
        }
        renderAttackPhases(graphics, rulerY + 10);
        graphics.enableScissor(left + 8, trackTop, left + panelWidth - 13, trackBottom);
        for (int row = 0; row < visibleTrackRows() && trackScroll + row < events.size(); row++) {
            int index = trackScroll + row;
            JsonObject event = events.get(index);
            int y = trackTop + row * 20;
            String type = CEAnimationTimelineData.type(event);
            graphics.drawString(font, "#" + (index + 1), left + 13, y + 6,
                    !CEAnimationTimelineData.validTiming(event, duration) ? 0xFFFF9999
                            : event == selected ? 0xFF8BE2FF : 0xFFA9B9C8);
            graphics.fill(trackLeft, y + 2, trackLeft + trackWidth, y + 18, event == selected ? 0x8830526B : 0x66202F3D);
            int color = event == selected ? 0xFF64D2FF : 0xFFB396E8;
            int start = xAt(CEAnimationTimelineData.time(event, "timeStart"));
            if (type.equals("TICK")) {
                graphics.fill(trackLeft, y + 6, trackLeft + trackWidth, y + 14, 0xAA68AC86);
                graphics.drawString(font, CEBehaviorLayoutScreen.optionLabel("type", type), trackLeft + 5, y + 6, 0xFFF1F5F9);
            } else if (type.equals("BETWEEN_TIMES")) {
                int end = xAt(CEAnimationTimelineData.time(event, "timeEnd"));
                graphics.fill(start, y + 6, Math.max(start + 1, end), y + 14, color & 0x00FFFFFF | 0xAA000000);
                handle(graphics, start, y, color);
                handle(graphics, end, y, color);
            } else handle(graphics, start, y, color);
        }
        graphics.disableScissor();
        int cursorX = xAt(cursor);
        graphics.fill(cursorX, rulerY + 9, cursorX + 1, trackBottom, 0xFFFFD36B);
        graphics.fill(cursorX - 3, rulerY + 9, cursorX + 4, rulerY + 13, 0xFFFFD36B);
        trackScrollbar.render(graphics, left + panelWidth - 8, trackTop, trackBottom,
                events.size(), visibleTrackRows(), trackScroll);
    }

    private void renderAttackPhases(GuiGraphics graphics, int y) {
        if (!(animationValue instanceof AttackAnimation attack)) return;
        for (AttackAnimation.Phase phase : attack.phases) {
            if (!Float.isFinite(phase.preDelay) || !Float.isFinite(phase.contact)) continue;
            int start = xAt(phase.preDelay);
            int end = xAt(phase.contact);
            if (end > start) graphics.fill(start, y, end, y + 5, 0xFFD98B4C);
        }
    }

    private static void handle(GuiGraphics graphics, int x, int y, int color) {
        graphics.fill(x - 2, y + 3, x + 3, y + 17, color);
        graphics.fill(x - 4, y + 7, x + 5, y + 13, color);
    }

    private enum Drag { NONE, CURSOR, START, END, RANGE }
}
