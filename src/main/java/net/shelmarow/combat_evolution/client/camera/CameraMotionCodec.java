package net.shelmarow.combat_evolution.client.camera;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;

public final class CameraMotionCodec {
    public static final int MAX_JSON_LENGTH = 65536;

    private CameraMotionCodec() {}

    public static CameraMotion decode(String json) {
        if (json == null || json.length() > MAX_JSON_LENGTH)
            throw new IllegalArgumentException("Camera motion JSON exceeds the size limit");
        try {
            JsonObject root = JsonParser.parseString(json).getAsJsonObject();
            if (number(root, "version", -1) != 1) throw new IllegalArgumentException("Unsupported camera motion version");
            var keyframes = root.getAsJsonArray("keyframes");
            if (keyframes == null || keyframes.size() < 2 || keyframes.size() > CameraMotion.MAX_KEYFRAMES)
                throw new IllegalArgumentException("Invalid camera motion keyframe count");
            var frames = new ArrayList<CameraMotion.Keyframe>(keyframes.size());
            for (JsonElement value : keyframes) {
                JsonObject frame = value.getAsJsonObject();
                var offset = new CameraMotion.Offset(frame.has("position") ? vector(frame.get("position")) : Vec3.ZERO,
                        (float) number(frame, "yaw", 0), (float) number(frame, "pitch", 0),
                        (float) number(frame, "roll", 0), (float) number(frame, "fov", 0));
                frames.add(new CameraMotion.Keyframe(number(frame, "time", -1), offset,
                        CameraEase.valueOf(string(frame, "easing", "SMOOTH")),
                        frame.has("bezierIn") ? vector(frame.get("bezierIn")) : null,
                        frame.has("bezierOut") ? vector(frame.get("bezierOut")) : null));
            }
            return new CameraMotion(frames, CameraMotion.View.valueOf(string(root, "view", "ANY")));
        } catch (JsonParseException | IllegalStateException | ClassCastException error) {
            throw new IllegalArgumentException("Malformed camera motion JSON", error);
        }
    }

    private static Vec3 vector(JsonElement value) {
        if (!value.isJsonArray() || value.getAsJsonArray().size() != 3)
            throw new IllegalArgumentException("Camera motion vector requires [right, up, forward]");
        var components = value.getAsJsonArray();
        return new Vec3(number(components.get(0), "right"), number(components.get(1), "up"),
                number(components.get(2), "forward"));
    }

    private static double number(JsonObject object, String name, double fallback) {
        return object.has(name) ? number(object.get(name), name) : fallback;
    }

    private static double number(JsonElement value, String name) {
        if (!value.isJsonPrimitive() || !value.getAsJsonPrimitive().isNumber())
            throw new IllegalArgumentException("Camera motion " + name + " must be a number");
        return value.getAsDouble();
    }

    private static String string(JsonObject object, String name, String fallback) {
        if (!object.has(name)) return fallback;
        JsonElement value = object.get(name);
        if (!value.isJsonPrimitive() || !value.getAsJsonPrimitive().isString())
            throw new IllegalArgumentException("Camera motion " + name + " must be a string");
        return value.getAsString();
    }
}
