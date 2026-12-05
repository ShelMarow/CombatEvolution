package net.shelmarow.combat_evolution.config.screen;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/** 只读列表查询保留原始 JSON 对象及数据包中的排列顺序。 */
final class CEBehaviorGroupData {
    private CEBehaviorGroupData() { }

    static List<Entry> entries(JsonObject object, String key) {
        List<Entry> result = new ArrayList<>();
        JsonArray values = array(object, key);
        for (int index = 0; index < values.size(); index++)
            if (values.get(index).isJsonObject()) result.add(new Entry(index + 1, values.get(index).getAsJsonObject()));
        return result;
    }

    static List<Entry> groups(JsonObject document, String query, String style) {
        boolean searching = !query.isBlank();
        return entries(document, "combatBehaviors").stream().filter(entry -> {
            JsonObject group = entry.value;
            return (style.isEmpty() || style.equalsIgnoreCase(style(group)))
                    && (!searching || matches(query, categories(group) + " " + style(group) + " " + entry.number + " "
                    + rootSearchText(group)));
        }).toList();
    }

    static List<Entry> roots(JsonObject group, String query, String kind) {
        boolean searching = !query.isBlank();
        return entries(group, "behaviorRoots").stream().filter(entry -> {
            boolean global = isGlobal(entry.value);
            return (kind.isEmpty() || (kind.equals("global") ? global : !global))
                    && (!searching || matches(query, rootName(entry) + " " + nodeNames(array(entry.value, "firstBehaviors"))));
        }).toList();
    }

    static JsonObject groupForRoot(JsonObject document, JsonObject root) {
        if (document == null || root == null) return null;
        // 内容相同的根可能分属不同战斗集，必须根据实际编辑的对象确定归属。
        for (Entry group : entries(document, "combatBehaviors"))
            for (Entry candidate : entries(group.value, "behaviorRoots"))
                if (candidate.value == root) return group.value;
        return null;
    }

    static List<String> globalRootNames(JsonObject group) {
        if (group == null) return List.of();
        return entries(group, "behaviorRoots").stream().map(Entry::value)
                .filter(CEBehaviorGroupData::isGlobal)
                .filter(root -> root.has("rootName") && root.get("rootName").isJsonPrimitive())
                .map(root -> root.get("rootName").getAsString()).distinct()
                .sorted(String.CASE_INSENSITIVE_ORDER).toList();
    }

    static List<String> styles(JsonObject document) {
        return entries(document, "combatBehaviors").stream().map(entry -> style(entry.value))
                .map(value -> value.toLowerCase(Locale.ROOT)).distinct().sorted().toList();
    }

    static String style(JsonObject group) { return text(group, "style", "common"); }

    static String categories(JsonObject group) {
        List<String> categories = new ArrayList<>();
        for (JsonElement value : array(group, "weaponCategories"))
            if (value.isJsonPrimitive()) categories.add(value.getAsString());
        return String.join(", ", categories);
    }

    static String rootName(Entry root) { return text(root.value, "rootName", "behavior_root_" + root.number); }

    static boolean isGlobal(JsonObject root) {
        return root.has("isGlobal") && root.get("isGlobal").isJsonPrimitive() && root.get("isGlobal").getAsBoolean();
    }

    static String text(JsonObject object, String key, String fallback) {
        return object.has(key) && object.get(key).isJsonPrimitive() ? object.get(key).getAsString() : fallback;
    }

    static JsonObject addGroup(JsonObject document) {
        JsonObject group = new JsonObject();
        JsonArray categories = new JsonArray();
        categories.add("fist");
        group.add("weaponCategories", categories);
        group.addProperty("style", "common");
        group.add("behaviorRoots", new JsonArray());
        writableArray(document, "combatBehaviors").add(group);
        return group;
    }

    static JsonObject addRoot(JsonObject group) {
        Set<String> names = new LinkedHashSet<>();
        entries(group, "behaviorRoots").forEach(entry -> names.add(rootName(entry)));
        int number = 1;
        while (names.contains("behavior_root_" + number)) number++;
        JsonObject root = new JsonObject();
        root.addProperty("rootName", "behavior_root_" + number);
        root.add("firstBehaviors", new JsonArray());
        writableArray(group, "behaviorRoots").add(root);
        return root;
    }

    static void remove(JsonObject owner, String key, JsonObject target) {
        JsonArray values = array(owner, key);
        for (int index = 0; index < values.size(); index++) {
            if (values.get(index) == target) {
                values.remove(index);
                return;
            }
        }
    }

    static JsonArray writableArray(JsonObject owner, String key) {
        if (!owner.has(key) || !owner.get(key).isJsonArray()) owner.add(key, new JsonArray());
        return owner.getAsJsonArray(key);
    }

    static Page page(int count, int capacity, int requestedPage) {
        capacity = Math.max(1, capacity);
        int pages = Math.max(1, (count + capacity - 1) / capacity);
        int index = Math.max(0, Math.min(pages - 1, requestedPage));
        int start = index * capacity;
        return new Page(index, pages, start, Math.min(count, start + capacity));
    }

    private static boolean matches(String query, String text) {
        String normalized = text.toLowerCase(Locale.ROOT);
        for (String word : query.trim().toLowerCase(Locale.ROOT).split("\\s+"))
            if (!normalized.contains(word)) return false;
        return true;
    }

    private static String rootSearchText(JsonObject group) {
        StringBuilder result = new StringBuilder();
        for (Entry root : entries(group, "behaviorRoots"))
            result.append(' ').append(rootName(root)).append(' ').append(nodeNames(array(root.value, "firstBehaviors")));
        return result.toString();
    }

    private static String nodeNames(JsonArray nodes) {
        StringBuilder result = new StringBuilder();
        for (JsonElement element : nodes) {
            if (!element.isJsonObject()) continue;
            JsonObject node = element.getAsJsonObject();
            result.append(' ').append(text(node, "behaviorName", ""));
            result.append(nodeNames(array(node, "nextBehaviors")));
        }
        return result.toString();
    }

    private static JsonArray array(JsonObject object, String key) {
        return object.has(key) && object.get(key).isJsonArray() ? object.getAsJsonArray(key) : new JsonArray();
    }

    record Entry(int number, JsonObject value) { }
    record Page(int index, int count, int start, int end) { }
}
