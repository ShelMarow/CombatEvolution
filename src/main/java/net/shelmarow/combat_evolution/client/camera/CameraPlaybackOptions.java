package net.shelmarow.combat_evolution.client.camera;

public record CameraPlaybackOptions(double speed, double blendIn, double blendOut, int priority, EntryMode entryMode, ExitMode exitMode) {
    public enum EntryMode { CUT, BLEND }
    public enum ExitMode { CUT, BLEND }
    public static final CameraPlaybackOptions DEFAULT = new CameraPlaybackOptions(1, 0.25, 0.25, 0, EntryMode.CUT, ExitMode.CUT);
    public static final CameraPlaybackOptions COMBAT = new CameraPlaybackOptions(1, 0.1, 0.15, 10);

    public CameraPlaybackOptions withPriority(int priority) {
        return new CameraPlaybackOptions(speed, blendIn, blendOut, priority, entryMode, exitMode);
    }

    public CameraPlaybackOptions(double speed, double blendIn, double blendOut, int priority) {
        this(speed, blendIn, blendOut, priority, blendIn > 0 ? EntryMode.BLEND : EntryMode.CUT, blendOut > 0 ? ExitMode.BLEND : ExitMode.CUT);
    }
    public CameraPlaybackOptions(double speed, double blendIn, double blendOut, int priority, EntryMode entryMode) {
        this(speed, blendIn, blendOut, priority, entryMode, blendOut > 0 ? ExitMode.BLEND : ExitMode.CUT);
    }

    public CameraPlaybackOptions {
        CameraKeyframe.number(speed, "speed", 0.05, 16);
        CameraKeyframe.number(blendIn, "blend in", 0, 30);
        CameraKeyframe.number(blendOut, "blend out", 0, 30);
        if (entryMode == null) throw new IllegalArgumentException("Missing entry mode");
        if (exitMode == null) throw new IllegalArgumentException("Missing exit mode");
    }
}
