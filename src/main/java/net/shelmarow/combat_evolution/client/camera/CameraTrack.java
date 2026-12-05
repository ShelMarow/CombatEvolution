package net.shelmarow.combat_evolution.client.camera;

import java.util.Comparator;
import java.util.List;

public record CameraTrack(String name, CameraTransform reference, double duration,
                          boolean hideHud, boolean loop,
                          List<CameraKeyframe> keyframes, CameraPlaybackOptions playback) {
    public static final int VERSION = 1;
    public static final int MAX_KEYFRAMES = 512;
    public static final double MAX_DURATION = 3600;

    public CameraTrack {
        if (name == null || name.isBlank() || name.length() > 128)
            throw new IllegalArgumentException("Track name must contain 1-128 characters");
        if (reference == null || playback == null || keyframes == null || keyframes.isEmpty() || keyframes.size() > MAX_KEYFRAMES)
            throw new IllegalArgumentException("Track requires 1-" + MAX_KEYFRAMES + " keyframes and a reference");
        keyframes = keyframes.stream().sorted(Comparator.comparingDouble(CameraKeyframe::time)).toList();
        if (keyframes.get(0).time() != 0) throw new IllegalArgumentException("First keyframe must be at 0 seconds");
        double previous = -1;
        for (CameraKeyframe frame : keyframes) {
            if (frame.time() <= previous) throw new IllegalArgumentException("Keyframe times must be unique");
            previous = frame.time();
        }
        CameraKeyframe.number(duration, "duration", Math.max(0.05, previous), MAX_DURATION);
    }
}
