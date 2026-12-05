package net.shelmarow.combat_evolution.config.screen;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import net.shelmarow.combat_evolution.ai.condition.CurrentAngle;
import yesman.epicfight.world.damagesource.StunType;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/** Data rules shared by the editor and its regression checks, without client initialization. */
final class CEDatapackEditorData {
    static final List<String> COMMON_EVENTS = List.of("onBehaviorStart", "exBehavior", "onHurtEvent");
    static final List<String> ANIMATION_EVENTS = List.of("timeEvents", "hitEvents", "blockedEvents");
    static final List<String> DEFENSE_EVENTS = List.of("onGuardHit", "beforeCounter", "onCounterStart");
    static final List<String> ALL_EVENTS = List.of("onBehaviorStart", "exBehavior", "onHurtEvent",
            "timeEvents", "hitEvents", "blockedEvents", "onGuardHit", "beforeCounter", "onCounterStart");

    private CEDatapackEditorData() { }

    static String[] angleSides() {
        return Arrays.stream(CurrentAngle.TargetSide.values())
                .map(side -> side.name().toLowerCase(Locale.ROOT)).toArray(String[]::new);
    }

    static String[] phaseStunTypes() {
        return java.util.stream.Stream.concat(java.util.stream.Stream.of("default"),
                Arrays.stream(StunType.values()).map(type -> type.name().toLowerCase(Locale.ROOT)))
                .toArray(String[]::new);
    }

    static JsonArray integerList(String raw) {
        JsonArray result = new JsonArray();
        for (String part : raw.split(",")) {
            String value = part.trim();
            if (!value.isEmpty()) result.add(new BigDecimal(value).intValueExact());
        }
        return result;
    }

    static boolean supportsEvent(String type, String key) {
        return COMMON_EVENTS.contains(key)
                || (type.equals("animation") && ANIMATION_EVENTS.contains(key))
                || (type.equals("defense") && DEFENSE_EVENTS.contains(key));
    }

    static List<String> availableEvents(String type, JsonObject node) {
        List<String> keys = new ArrayList<>();
        for (String key : ALL_EVENTS) {
            if (key.equals("exBehavior") || !supportsEvent(type, key)) continue;
            if ((key.equals("onHurtEvent") || key.equals("beforeCounter")) && node.has(key)) continue;
            keys.add(key);
        }
        return keys;
    }

    static void removeUnsupportedEvents(String type, JsonObject node) {
        ALL_EVENTS.stream().filter(key -> !supportsEvent(type, key)).forEach(node::remove);
    }

    static void setInterruptType(JsonObject node, String type) {
        type = type.toUpperCase(Locale.ROOT);
        if (type.equals("NONE")) {
            node.remove("interruptType");
            node.remove("interruptedWindow");
            return;
        }
        String previous = node.has("interruptType") ? node.get("interruptType").getAsString() : "NONE";
        node.addProperty("interruptType", type);
        if (!type.equalsIgnoreCase(previous) || !node.has("interruptedWindow")) {
            JsonArray values = new JsonArray();
            if (type.equals("TIME")) {
                values.add(0.0);
                values.add(1.0);
            } else values.add(1);
            node.add("interruptedWindow", values);
        }
    }

    /** Repair integral doubles written by older editor versions, preserving other data. */
    static void normalizeIntegerLists(JsonObject document) {
        for (JsonElement group : array(document, "combatBehaviors")) {
            if (!group.isJsonObject()) continue;
            for (JsonElement root : array(group.getAsJsonObject(), "behaviorRoots")) {
                if (root.isJsonObject()) normalizeNodes(array(root.getAsJsonObject(), "firstBehaviors"));
            }
        }
    }

    private static void normalizeNodes(JsonArray nodes) {
        for (JsonElement element : nodes) {
            if (!element.isJsonObject()) continue;
            JsonObject node = element.getAsJsonObject();
            if (node.has("interruptType") && node.get("interruptType").getAsString().equalsIgnoreCase("LEVEL"))
                normalizeList(node, "interruptedWindow");
            for (JsonElement entry : array(node, "conditions")) {
                if (!entry.isJsonObject()) continue;
                JsonObject condition = entry.getAsJsonObject();
                String type = condition.has("type") ? condition.get("type").getAsString() : "";
                if (type.equals("combat_evolution:phase_contain")) normalizeList(condition, "phases");
                if (type.equals("combat_evolution:attack_level_contain")) normalizeList(condition, "levels");
            }
            normalizeNodes(array(node, "nextBehaviors"));
        }
    }

    private static void normalizeList(JsonObject object, String key) {
        if (!object.has(key) || !object.get(key).isJsonArray()) return;
        JsonArray integers = new JsonArray();
        try {
            for (JsonElement value : object.getAsJsonArray(key)) {
                if (!value.isJsonPrimitive() || !value.getAsJsonPrimitive().isNumber()) return;
                integers.add(value.getAsBigDecimal().intValueExact());
            }
            object.add(key, integers);
        } catch (NumberFormatException | ArithmeticException ignored) {
            // Leave genuinely invalid imports visible so the author can correct them.
        }
    }

    static int eventCount(JsonElement value) {
        if (value == null) return 0;
        if (value.isJsonObject()) return 1;
        if (!value.isJsonArray()) return 0;
        int count = 0;
        for (JsonElement entry : value.getAsJsonArray()) if (entry.isJsonObject()) count++;
        return count;
    }

    static int stunEventCount(JsonObject group) {
        if (!group.has("stunEvents") || !group.get("stunEvents").isJsonObject()) return 0;
        return group.getAsJsonObject("stunEvents").entrySet().stream()
                .mapToInt(entry -> eventCount(entry.getValue())).sum();
    }

    private static JsonArray array(JsonObject object, String key) {
        return object.has(key) && object.get(key).isJsonArray() ? object.getAsJsonArray(key) : new JsonArray();
    }
}
