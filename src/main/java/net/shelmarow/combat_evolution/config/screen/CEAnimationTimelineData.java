package net.shelmarow.combat_evolution.config.screen;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** 按秒编辑动画时间；浏览和校验不会改写导入的事件。 */
final class CEAnimationTimelineData {
    static final List<String> TYPES = List.of("IN_TIME", "BETWEEN_TIMES", "TICK");
    private static final double MIN_RANGE = 0.001;

    private CEAnimationTimelineData() { }

    static List<JsonObject> events(JsonObject node) {
        List<JsonObject> result = new ArrayList<>();
        if (node.has("timeEvents") && node.get("timeEvents").isJsonArray())
            for (JsonElement value : node.getAsJsonArray("timeEvents"))
                if (value.isJsonObject()) result.add(value.getAsJsonObject());
        return result;
    }

    static String type(JsonObject event) {
        return CEBehaviorGroupData.text(event, "type", "IN_TIME").toUpperCase(Locale.ROOT);
    }

    static double time(JsonObject event, String key) {
        try {
            double value = event.has(key) ? event.get(key).getAsDouble() : 0;
            return Double.isFinite(value) ? value : 0;
        } catch (RuntimeException ignored) { return 0; }
    }

    static double duration(JsonObject node, double animationDuration) {
        if (Double.isFinite(animationDuration) && animationDuration > 0) return animationDuration;
        double end = 1;
        for (JsonObject event : events(node)) {
            end = Math.max(end, time(event, "timeStart"));
            end = Math.max(end, time(event, "timeEnd"));
        }
        return end;
    }

    static double clamp(double value, double duration) {
        return Double.isFinite(value) ? Math.max(0, Math.min(duration, value)) : 0;
    }

    static double timeAt(double mouseX, int left, int width, double duration, boolean snapToTick) {
        double value = clamp((mouseX - left) / Math.max(1, width) * duration, duration);
        double step = snapToTick ? 20 : 1000;
        return clamp(Math.round(value * step) / step, duration);
    }

    static JsonObject add(JsonObject node, String type, double cursor, double duration) {
        JsonObject event = new JsonObject();
        event.addProperty("command", "");
        event.addProperty("onTarget", false);
        event.addProperty("timeStart", clamp(cursor, duration));
        setType(event, type, duration);
        CEBehaviorGroupData.writableArray(node, "timeEvents").add(event);
        return event;
    }

    static void setType(JsonObject event, String type, double duration) {
        type = type.toUpperCase(Locale.ROOT);
        if (!TYPES.contains(type)) throw new IllegalArgumentException("Unknown time event type: " + type);
        event.addProperty("type", type);
        // 保留暂不使用的时间字段，切换为每刻执行后再切回时不会丢失原配置。
        if (type.equals("TICK")) return;
        double start = clamp(time(event, "timeStart"), duration);
        if (type.equals("BETWEEN_TIMES")) {
            double end = clamp(time(event, "timeEnd"), duration);
            if (end <= start) {
                end = Math.min(duration, start + 0.25);
                if (end <= start) start = Math.max(0, end - 0.25);
            }
            event.addProperty("timeEnd", end);
        }
        event.addProperty("timeStart", start);
    }

    static void setBoundary(JsonObject event, boolean endBoundary, double value, double duration) {
        value = clamp(value, duration);
        if (type(event).equals("BETWEEN_TIMES")) {
            double gap = Math.min(MIN_RANGE, duration);
            double start = clamp(time(event, "timeStart"), Math.max(0, duration - gap));
            double end = Math.max(start + gap, clamp(time(event, "timeEnd"), duration));
            if (endBoundary) end = Math.max(start + gap, value);
            else start = Math.min(end - gap, value);
            event.addProperty("timeStart", start);
            event.addProperty("timeEnd", end);
        } else if (type(event).equals("IN_TIME")) event.addProperty("timeStart", value);
    }

    static boolean validTiming(JsonObject event, double duration) {
        String type = type(event);
        if (!TYPES.contains(type)) return false;
        if (type.equals("TICK")) return true;
        double start = rawTime(event, "timeStart");
        if (!Double.isFinite(start) || start < 0 || start > duration) return false;
        if (type.equals("BETWEEN_TIMES")) {
            double end = rawTime(event, "timeEnd");
            return Double.isFinite(end) && end > start && end <= duration;
        }
        return true;
    }

    private static double rawTime(JsonObject event, String key) {
        try { return event.has(key) ? event.get(key).getAsDouble() : Double.NaN; }
        catch (RuntimeException ignored) { return Double.NaN; }
    }

    static void moveRange(JsonObject event, double originalStart, double originalEnd, double delta, double duration) {
        double start = clamp(originalStart, duration);
        double end = Math.max(start, clamp(originalEnd, duration));
        delta = Math.max(-start, Math.min(duration - end, delta));
        event.addProperty("timeStart", start + delta);
        event.addProperty("timeEnd", end + delta);
    }

    static void remove(JsonObject node, JsonObject event) {
        CEBehaviorGroupData.remove(node, "timeEvents", event);
    }
}
