package net.shelmarow.combat_evolution.client.camera;

import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

public final class CameraSampler {
    private CameraSampler() {}

    public static CameraPose sample(CameraTrack track, double seconds, CameraTransform basis) {
        var frames = track.keyframes();
        double time = Math.max(0, Math.min(track.duration(), seconds));
        int low = 0, high = frames.size() - 1;
        while (low < high) {
            int mid = (low + high + 1) >>> 1;
            if (frames.get(mid).time() <= time) low = mid; else high = mid - 1;
        }
        int index = low;
        CameraKeyframe a = frames.get(index), b = frames.get(Math.min(index + 1, frames.size() - 1));
        double t = a == b || a.interpolation() == CameraKeyframe.Interpolation.CUT ? 0 : a.easing().apply((time - a.time()) / (b.time() - a.time()));
        Vec3 local = a.position().lerp(b.position(), t);
        if (a != b && a.interpolation() == CameraKeyframe.Interpolation.CATMULL_ROM) {
            double t2 = t * t, t3 = t2 * t, duration = b.time() - a.time();
            local = a.position().scale(2 * t3 - 3 * t2 + 1)
                    .add(tangent(track, index).scale(duration * (t3 - 2 * t2 + t)))
                    .add(b.position().scale(-2 * t3 + 3 * t2))
                    .add(tangent(track, index + 1).scale(duration * (t3 - t2)));
        }
        if (a != b && a.interpolation() == CameraKeyframe.Interpolation.BEZIER) {
            Vec3 c1 = a.position().add(outgoing(track, index)), c2 = b.position().add(incoming(track, index + 1));
            double u = 1 - t;
            local = a.position().scale(u * u * u).add(c1.scale(3 * u * u * t))
                    .add(c2.scale(3 * u * t * t)).add(b.position().scale(t * t * t));
        }
        float yaw = angle(a.yaw(), b.yaw(), t, a.shortestAngles()) + basis.yaw();
        float pitch = mix(a.pitch(), b.pitch(), t);
        if (a.lookAt() != null || b.lookAt() != null) {
            Vec3 target = a.lookAt() == null ? b.lookAt() : b.lookAt() == null ? a.lookAt() : a.lookAt().lerp(b.lookAt(), t);
            Vec3 delta = target.subtract(local);
            if (delta.lengthSqr() > 1.0E-8) {
                float targetYaw = (float)Math.toDegrees(Math.atan2(-delta.x, delta.z));
                float targetPitch = (float)-Math.toDegrees(Math.atan2(delta.y, Math.hypot(delta.x, delta.z)));
                yaw = angle(a.lookAt() == null ? a.yaw() : targetYaw, b.lookAt() == null ? b.yaw() : targetYaw, t, a.shortestAngles()) + basis.yaw();
                pitch = mix(a.lookAt() == null ? a.pitch() : targetPitch, b.lookAt() == null ? b.pitch() : targetPitch, t);
            }
        }
        return new CameraPose(basis.toWorld(local), yaw, pitch,
                angle(a.roll(), b.roll(), t, a.shortestAngles()), mix(a.fov(), b.fov(), t),
                mix(a.fade(), b.fade(), t), mix(a.letterbox(), b.letterbox(), t));
    }
    public static Vec3 outgoing(CameraTrack track, int index) {
        var frames = track.keyframes(); CameraKeyframe frame = frames.get(index);
        if (frame.bezierOut() != null) return frame.bezierOut();
        return index + 1 >= frames.size() ? Vec3.ZERO : tangent(track, index).scale((frames.get(index + 1).time() - frame.time()) / 3);
    }
    public static Vec3 incoming(CameraTrack track, int index) {
        var frames = track.keyframes(); CameraKeyframe frame = frames.get(index);
        if (frame.bezierIn() != null) return frame.bezierIn();
        return index == 0 ? Vec3.ZERO : tangent(track, index).scale(-(frame.time() - frames.get(index - 1).time()) / 3);
    }
    // Shared velocity, measured per second, keeps unequal-duration segments continuous.
    public static Vec3 tangent(CameraTrack track, int index) {
        var frames = track.keyframes(); CameraKeyframe frame = frames.get(index);
        boolean previous = index > 0 && !cuts(frames.get(index - 1));
        boolean next = index + 1 < frames.size() && !cuts(frame);
        double before = previous ? frame.time() - frames.get(index - 1).time() : 1;
        double after = next ? frames.get(index + 1).time() - frame.time() : 1;
        Vec3 left = previous ? frame.position().subtract(frames.get(index - 1).position()).scale(1 / before) : Vec3.ZERO;
        Vec3 right = next ? frames.get(index + 1).position().subtract(frame.position()).scale(1 / after) : Vec3.ZERO;
        if (!previous) return right;
        if (!next) return left;
        Vec3 velocity = left.scale(after / (before + after)).add(right.scale(before / (before + after)));
        double limit = 3 * Math.min(left.length(), right.length());
        return velocity.length() > limit ? velocity.normalize().scale(limit) : velocity;
    }

    public static boolean cuts(CameraKeyframe frame) {
        return frame.interpolation() == CameraKeyframe.Interpolation.CUT || frame.easing() == CameraEase.HOLD;
    }

    public static float mix(float a, float b, double t) { return (float)(a + (b - a) * t); }
    public static float angle(float a, float b, double t, boolean shortest) {
        return (float)(a + (shortest ? Mth.wrapDegrees(b - a) : b - a) * t);
    }
}
