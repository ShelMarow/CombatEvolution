package net.shelmarow.combat_evolution.client.camera;

import com.google.gson.*;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;

public final class CameraTrackCodec {
    public static final int MAX_JSON_LENGTH = 262144;
    private static final Gson GSON = new Gson();
    private CameraTrackCodec() {}

    public static String encode(CameraTrack track) {
        JsonObject root = new JsonObject();
        root.addProperty("version", CameraTrack.VERSION);
        root.addProperty("name", track.name());
        root.add("center", vector(track.reference().center()));
        root.addProperty("referenceYaw", track.reference().yaw());
        root.addProperty("duration", track.duration());
        root.addProperty("hideHud", track.hideHud());
        root.addProperty("loop", track.loop());
        JsonObject playback = new JsonObject();
        playback.addProperty("speed", track.playback().speed()); playback.addProperty("blendIn", track.playback().blendIn());
        playback.addProperty("blendOut", track.playback().blendOut()); playback.addProperty("priority", track.playback().priority());
        playback.addProperty("entryMode", track.playback().entryMode().name());
        playback.addProperty("exitMode", track.playback().exitMode().name());
        root.add("playback", playback);
        JsonArray frames = new JsonArray();
        for (CameraKeyframe frame : track.keyframes()) {
            JsonObject f = new JsonObject();
            f.addProperty("time", frame.time()); f.add("position", vector(frame.position()));
            f.addProperty("yaw", frame.yaw()); f.addProperty("pitch", frame.pitch()); f.addProperty("roll", frame.roll());
            f.addProperty("fov", frame.fov()); f.addProperty("fade", frame.fade()); f.addProperty("letterbox", frame.letterbox());
            if (frame.lookAt() != null) f.add("lookAt", vector(frame.lookAt()));
            if (frame.bezierIn() != null) f.add("bezierIn", vector(frame.bezierIn()));
            if (frame.bezierOut() != null) f.add("bezierOut", vector(frame.bezierOut()));
            f.addProperty("easing", frame.easing().name()); f.addProperty("interpolation", frame.interpolation().name());
            f.addProperty("shortestAngles", frame.shortestAngles()); frames.add(f);
        }
        root.add("keyframes", frames);
        String json = GSON.toJson(root);
        if (json.length() > MAX_JSON_LENGTH) throw new IllegalArgumentException("Camera file exceeds size limit");
        return json;
    }

    public static CameraTrack decode(String json) {
        if (json == null || json.length() > MAX_JSON_LENGTH) throw new IllegalArgumentException("Camera file exceeds size limit");
        try {
            JsonObject root = JsonParser.parseString(json).getAsJsonObject();
            if (!root.has("version") || number(root, "version", -1) != CameraTrack.VERSION)
                throw new IllegalArgumentException("Unsupported camera file version");
            JsonArray array = root.getAsJsonArray("keyframes");
            if (array == null || array.size() > CameraTrack.MAX_KEYFRAMES) throw new IllegalArgumentException("Invalid keyframe count");
            var frames = new ArrayList<CameraKeyframe>();
            for (JsonElement element : array) {
                JsonObject f = element.getAsJsonObject();
                frames.add(new CameraKeyframe(number(f, "time", 0), vector(f.get("position")),
                        (float)number(f, "yaw", 0), (float)number(f, "pitch", 0), (float)number(f, "roll", 0),
                        (float)number(f, "fov", 70), (float)number(f, "fade", 0), (float)number(f, "letterbox", 0),
                        f.has("lookAt") ? vector(f.get("lookAt")) : null,
                        CameraEase.valueOf(string(f, "easing", "SMOOTH")),
                        CameraKeyframe.Interpolation.valueOf(string(f, "interpolation", "CATMULL_ROM")), bool(f, "shortestAngles", true),
                        f.has("bezierIn") ? vector(f.get("bezierIn")) : null, f.has("bezierOut") ? vector(f.get("bezierOut")) : null));
            }
            JsonObject playback = root.has("playback") ? root.getAsJsonObject("playback") : new JsonObject();
            double priority = number(playback, "priority", 0);
            if (!Double.isFinite(priority) || priority < Integer.MIN_VALUE || priority > Integer.MAX_VALUE || priority != Math.rint(priority))
                throw new IllegalArgumentException("Invalid camera priority");
            return new CameraTrack(string(root, "name", "Untitled"),
                    new CameraTransform(vector(root.get("center")), (float)number(root, "referenceYaw", 0)),
                    number(root, "duration", frames.isEmpty() ? 1 : Math.max(1, frames.get(frames.size() - 1).time())),
                    bool(root, "hideHud", true), bool(root, "loop", false), frames,
                    new CameraPlaybackOptions(number(playback, "speed", 1), number(playback, "blendIn", 0.25), number(playback, "blendOut", 0.25), (int)priority,
                            CameraPlaybackOptions.EntryMode.valueOf(string(playback, "entryMode", playback.size() == 0 ? "CUT" : number(playback, "blendIn", 0.25) > 0 ? "BLEND" : "CUT")),
                            CameraPlaybackOptions.ExitMode.valueOf(string(playback, "exitMode", playback.size() == 0 ? "CUT" : number(playback, "blendOut", 0.25) > 0 ? "BLEND" : "CUT"))));
        } catch (JsonParseException | IllegalStateException | NullPointerException ex) {
            throw new IllegalArgumentException("Malformed camera JSON", ex);
        }
    }

    private static JsonArray vector(Vec3 v) { JsonArray a = new JsonArray(); a.add(v.x); a.add(v.y); a.add(v.z); return a; }
    private static Vec3 vector(JsonElement value) {
        if (value == null || !value.isJsonArray() || value.getAsJsonArray().size() != 3)
            throw new IllegalArgumentException("Position requires [x, y, z]");
        JsonArray a = value.getAsJsonArray();
        return new Vec3(a.get(0).getAsDouble(), a.get(1).getAsDouble(), a.get(2).getAsDouble());
    }
    private static double number(JsonObject o, String key, double fallback) { return o.has(key) ? o.get(key).getAsDouble() : fallback; }
    private static boolean bool(JsonObject o, String key, boolean fallback) { return o.has(key) ? o.get(key).getAsBoolean() : fallback; }
    private static String string(JsonObject o, String key, String fallback) { return o.has(key) ? o.get(key).getAsString() : fallback; }
}
