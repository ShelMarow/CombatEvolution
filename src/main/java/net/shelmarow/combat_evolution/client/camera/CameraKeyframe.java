package net.shelmarow.combat_evolution.client.camera;

import net.minecraft.world.phys.Vec3;


public record CameraKeyframe(double time, Vec3 position, float yaw, float pitch, float roll,
                             float fov, float fade, float letterbox, Vec3 lookAt,
                             CameraEase easing, Interpolation interpolation, boolean shortestAngles,
                             Vec3 bezierIn, Vec3 bezierOut) {
    public enum Interpolation { LINEAR, CATMULL_ROM, BEZIER, CUT }

    public CameraKeyframe {
        number(time, "time", 0, CameraTrack.MAX_DURATION);
        vector(position, "position", 8192);
        number(yaw, "yaw", -360_000, 360_000);
        number(pitch, "pitch", -90, 90);
        number(roll, "roll", -360_000, 360_000);
        number(fov, "FOV", 1, 170);
        number(fade, "fade", 0, 1);
        number(letterbox, "letterbox", 0, 0.45);
        if (lookAt != null) vector(lookAt, "look-at target", 8192);
        if (bezierIn != null) vector(bezierIn, "Bezier incoming offset", 8192);
        if (bezierOut != null) vector(bezierOut, "Bezier outgoing offset", 8192);
        if (easing == null || interpolation == null) throw new IllegalArgumentException("Missing interpolation");
    }

    static void number(double value, String name, double minimum, double maximum) {
        if (!Double.isFinite(value) || value < minimum || value > maximum)
            throw new IllegalArgumentException(name + " must be between " + minimum + " and " + maximum);
    }

    static void vector(Vec3 value, String name, double limit) {
        if (value == null) throw new IllegalArgumentException("Missing " + name);
        number(value.x, name + " X", -limit, limit);
        number(value.y, name + " Y", -limit, limit);
        number(value.z, name + " Z", -limit, limit);
    }
}
