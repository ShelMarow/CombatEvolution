package net.shelmarow.combat_evolution.config.screen;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import yesman.epicfight.world.damagesource.StunType;

import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

@OnlyIn(Dist.CLIENT)
final class CEStunEventsScreen extends CEBehaviorLayoutScreen {
    private final JsonObject group;
    private final Component groupLabel;
    private final Set<String> expanded = new HashSet<>();

    CEStunEventsScreen(Screen parent, JsonObject group, Component groupLabel) {
        super(parent, Component.translatable("config.combat_evolution.datapack_stun_events"));
        this.group = group;
        this.groupLabel = groupLabel;
    }

    @Override
    protected int buildContent(int y) {
        y = addHint(groupLabel, y);
        y = addHint(Component.translatable("config.combat_evolution.datapack_hint.stun_events"), y);
        JsonObject stunEvents = group.has("stunEvents") && group.get("stunEvents").isJsonObject()
                ? group.getAsJsonObject("stunEvents") : new JsonObject();
        for (StunType type : StunType.values()) {
            String key = type.name().toLowerCase(Locale.ROOT);
            JsonArray events = stunEvents.has(key) && stunEvents.get(key).isJsonArray()
                    ? stunEvents.getAsJsonArray(key) : new JsonArray();
            y = addFoldHeader(Component.translatable("config.combat_evolution.datapack_counted_section",
                    optionLabel("stunType", key), CEDatapackEditorData.eventCount(events)), !expanded.contains(key), () -> {
                if (!expanded.add(key)) expanded.remove(key);
                minecraft.setScreen(this);
            }, y);
            if (expanded.contains(key)) {
                int sectionTop = y;
                y += 2;
                if (events.isEmpty()) y = addHint(Component.translatable("config.combat_evolution.datapack_hint.no_stun_events"), y);
                for (int index = 0; index < events.size(); index++) {
                    if (!events.get(index).isJsonObject()) continue;
                    JsonObject event = events.get(index).getAsJsonObject();
                    int position = index;
                    y = addCommandRow(event, index + 1, y, () -> {
                        events.remove(position);
                        if (events.isEmpty()) stunEvents.remove(key);
                        if (stunEvents.size() == 0) group.remove("stunEvents");
                        minecraft.setScreen(this);
                    });
                }
                y = addAction(Component.translatable("config.combat_evolution.datapack_add_stun_event"), y, 200, true, () -> {
                    JsonObject event = new JsonObject();
                    event.addProperty("onTarget", false);
                    event.addProperty("command", "");
                    events.add(event);
                    stunEvents.add(key, events);
                    group.add("stunEvents", stunEvents);
                    minecraft.setScreen(this);
                });
                addBorder(sectionTop, y);
            }
            y += 4;
        }
        return y;
    }

    private int addCommandRow(JsonObject event, int number, int y, Runnable remove) {
        int x = innerX + 10;
        int availableWidth = Math.max(1, innerWidth - 20);
        int gap = 4;
        int removeWidth = 22;
        int numberWidth = Math.max(24, font.width("#" + number) + 8);
        int executorWidth = Math.min(Math.max(font.width(executorLabel("false")), font.width(executorLabel("true"))) + 12,
                Math.max(1, availableWidth - numberWidth - removeWidth - gap * 2));
        boolean stacked = availableWidth - numberWidth - executorWidth - removeWidth - gap * 3 < 180;
        int rowY = y + 4;
        int removeX = x + availableWidth - removeWidth;
        int executorX = removeX - gap - executorWidth;
        int commandX = stacked ? x : x + numberWidth + gap;
        int commandY = rowY + (stacked ? 24 : 0);
        int commandWidth = stacked ? availableWidth : Math.max(1, executorX - gap - commandX);
        Component entryLabel = Component.translatable("config.combat_evolution.datapack_command_entry", number);

        addText(Component.literal("#" + number), x + 2, rowY + 6, 0xFF8BE2FF);

        Field commandField = Field.text("command", "");
        EditBox command = new EditBox(font, commandX, commandY, commandWidth, 20, entryLabel);
        command.setMaxLength(32767);
        command.setHint(Component.translatable("config.combat_evolution.datapack_field.command"));
        command.setValue(readValue(event, commandField));
        CEDatapackHelp.attach(command, CEDatapackHelp.field(event, "command"));
        command.setResponder(raw -> writeValue(event, commandField, raw));
        addContentWidget(command);

        Field executorField = Field.bool("onTarget", false);
        CEDatapackButton executor = new CEDatapackButton(executorX, rowY, executorWidth, 20,
                executorLabel(readValue(event, executorField)), false, () -> {});
        CEDatapackHelp.attach(executor, CEDatapackHelp.field(event, "onTarget"));
        executor.setAction(() -> {
            String selected = Boolean.toString(!Boolean.parseBoolean(readValue(event, executorField)));
            writeValue(event, executorField, selected);
            executor.setMessage(executorLabel(selected));
        });
        addContentWidget(executor);

        CEDatapackButton delete = new CEDatapackButton(removeX, rowY, removeWidth, 20,
                Component.literal("x"), false, remove);
        CEDatapackHelp.hint(delete, Component.translatable("config.combat_evolution.datapack_list_remove", entryLabel));
        addContentWidget(delete);

        int bottomY = commandY + 23;
        addItemBorder(y, bottomY);
        return bottomY + 3;
    }

    private static Component executorLabel(String value) {
        return Component.translatable("config.combat_evolution.datapack_command_executor", optionLabel("onTarget", value));
    }
}
