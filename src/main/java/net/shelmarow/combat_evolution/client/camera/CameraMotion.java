package net.shelmarow.combat_evolution.client.camera;

import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

import java.util.List;
import java.util.Objects;


public record CameraMotion(List<Keyframe> keyframes, View view, CameraTrack sourceTrack) {
    public static final int MAX_KEYFRAMES = 64;
    public static final double MAX_DURATION = 30;
    private static final double POSITION_LIMIT = 16;

    public enum View { ANY, FIRST_PERSON, THIRD_PERSON_BACK, THIRD_PERSON_FRONT }

    public CameraMotion(List<Keyframe> keyframes) {
        this(keyframes, View.ANY);
    }

    public CameraMotion(List<Keyframe> keyframes, View view) {
        this(keyframes, view, null);
    }

    public static CameraMotion fromTrack(CameraTrack track, View view) {
        return new CameraMotion(List.of(), view, Objects.requireNonNull(track));
    }

    public CameraMotion {
        Objects.requireNonNull(view);
        keyframes = List.copyOf(keyframes);
        if (sourceTrack != null) {
            if (!keyframes.isEmpty() || sourceTrack.loop() || sourceTrack.duration() / sourceTrack.playback().speed() > MAX_DURATION)
                throw new IllegalArgumentException("Invalid combat camera source track");
            CameraPose first = CameraSampler.sample(sourceTrack, 0, sourceTrack.reference());
            CameraPose last = CameraSampler.sample(sourceTrack, sourceTrack.duration(), sourceTrack.reference());
            if (first.position().distanceToSqr(last.position()) > 1.0E-8
                    || Math.abs(Mth.wrapDegrees(last.yaw() - first.yaw())) > 1.0E-4
                    || Math.abs(last.pitch() - first.pitch()) > 1.0E-4
                    || Math.abs(Mth.wrapDegrees(last.roll() - first.roll())) > 1.0E-4
                    || Math.abs(last.fov() - first.fov()) > 1.0E-4)
                throw new IllegalArgumentException("A combat camera source track must return to its first pose");
        } else {
            if (keyframes.size() < 2 || keyframes.size() > MAX_KEYFRAMES)
                throw new IllegalArgumentException("Camera motion requires 2-" + MAX_KEYFRAMES + " keyframes");
            Keyframe first = keyframes.get(0);
            Keyframe last = keyframes.get(keyframes.size() - 1);
            if (first.seconds() != 0 || !first.offset().isZero() || !last.offset().isZero())
                throw new IllegalArgumentException("Camera motion must start from zero at time 0 and end at zero");
            double previous = -1;
            for (Keyframe frame : keyframes) {
                if (frame.seconds() <= previous)
                    throw new IllegalArgumentException("Camera motion keyframes must have increasing times");
                previous = frame.seconds();
            }
        }
    }

    public double duration() {
        if (sourceTrack != null) return sourceTrack.duration() / sourceTrack.playback().speed();
        return keyframes.get(keyframes.size() - 1).seconds();
    }

    public Offset sample(double seconds) {
        if (!Double.isFinite(seconds) || seconds <= 0 || seconds >= duration()) return Offset.ZERO;
        if (sourceTrack != null) return sampleTrack(seconds);
        for (int i = 1; i < keyframes.size(); i++) {
            Keyframe next = keyframes.get(i);
            if (seconds > next.seconds()) continue;
            Keyframe previous = keyframes.get(i - 1);
            double progress = (seconds - previous.seconds()) / (next.seconds() - previous.seconds());
            double eased = previous.easing().apply(progress);
            Offset offset = previous.offset().blend(next.offset(), eased);
            if (eased <= 0 || eased >= 1 || previous.bezierOut() == null && next.bezierIn() == null)
                return offset;

            Vec3 start = previous.offset().position();
            Vec3 end = next.offset().position();
            Vec3 span = end.subtract(start).scale(1.0 / 3);
            Vec3 firstControl = start.add(previous.bezierOut() == null ? span : previous.bezierOut());
            Vec3 secondControl = end.add(next.bezierIn() == null ? span.reverse() : next.bezierIn());
            Vec3 middle = firstControl.lerp(secondControl, eased);
            Vec3 left = start.lerp(firstControl, eased).lerp(middle, eased);
            Vec3 right = middle.lerp(secondControl.lerp(end, eased), eased);
            Vec3 position = left.lerp(right, eased);
            return new Offset(position, offset.yaw(), offset.pitch(), offset.roll(), offset.fov());
        }
        return Offset.ZERO;
    }

    private Offset sampleTrack(double seconds) {
        CameraPose first = CameraSampler.sample(sourceTrack, 0, sourceTrack.reference());
        CameraPose current = CameraSampler.sample(sourceTrack, seconds * sourceTrack.playback().speed(), sourceTrack.reference());
        Vec3 delta = current.position().subtract(first.position());
        Vec3 local = Offset.toLocal(delta, first.yaw(), first.pitch(), first.roll());
        return new Offset(new Vec3(Mth.clamp(local.x, -POSITION_LIMIT, POSITION_LIMIT),
                Mth.clamp(local.y, -POSITION_LIMIT, POSITION_LIMIT), Mth.clamp(local.z, -POSITION_LIMIT, POSITION_LIMIT)),
                Mth.wrapDegrees(current.yaw() - first.yaw()), Mth.clamp(current.pitch() - first.pitch(), -90, 90),
                Mth.wrapDegrees(current.roll() - first.roll()), current.fov() - first.fov());
    }

    public record Keyframe(double seconds, Offset offset, CameraEase easing, Vec3 bezierIn, Vec3 bezierOut) {
        public Keyframe(double seconds, Offset offset, CameraEase easing) {
            this(seconds, offset, easing, null, null);
        }

        public Keyframe {
            CameraKeyframe.number(seconds, "motion time", 0, MAX_DURATION);
            Objects.requireNonNull(offset);
            Objects.requireNonNull(easing);
            if (bezierIn != null)
                CameraKeyframe.vector(offset.position().add(bezierIn), "motion incoming control point", POSITION_LIMIT);
            if (bezierOut != null)
                CameraKeyframe.vector(offset.position().add(bezierOut), "motion outgoing control point", POSITION_LIMIT);
        }
    }

    public record Offset(Vec3 position, float yaw, float pitch, float roll, float fov) {
        public static final Offset ZERO = new Offset(Vec3.ZERO, 0, 0, 0, 0);

        public Offset {
            CameraKeyframe.vector(position, "motion position", POSITION_LIMIT);
            CameraKeyframe.number(yaw, "motion yaw", -180, 180);
            CameraKeyframe.number(pitch, "motion pitch", -90, 90);
            CameraKeyframe.number(roll, "motion roll", -180, 180);
            CameraKeyframe.number(fov, "motion FOV", -169, 169);
        }

        public boolean isZero() {
            return position.lengthSqr() == 0 && yaw == 0 && pitch == 0 && roll == 0 && fov == 0;
        }

        public Offset blend(Offset next, double amount) {
            if (amount <= 0) return this;
            if (amount >= 1) return next;
            return new Offset(position.lerp(next.position, amount),
                    CameraSampler.mix(yaw, next.yaw, amount), CameraSampler.mix(pitch, next.pitch, amount),
                    CameraSampler.mix(roll, next.roll, amount), CameraSampler.mix(fov, next.fov, amount));
        }

        public Vec3 worldOffset(float yaw, float pitch, float roll) {
            Vec3 forward = direction(yaw, pitch);
            Vec3 right = direction(yaw + 90, 0);
            Vec3 up = right.cross(forward);
            double radians = Math.toRadians(roll);
            double sin = Math.sin(radians);
            double cos = Math.cos(radians);
            return right.scale(position.x * cos + position.y * sin)
                    .add(up.scale(position.y * cos - position.x * sin))
                    .add(forward.scale(position.z));
        }

        private static Vec3 toLocal(Vec3 delta, float yaw, float pitch, float roll) {
            Vec3 forward = direction(yaw, pitch);
            Vec3 right = direction(yaw + 90, 0);
            Vec3 up = right.cross(forward);
            double radians = Math.toRadians(roll);
            double sin = Math.sin(radians), cos = Math.cos(radians);
            return new Vec3(delta.dot(right.scale(cos).subtract(up.scale(sin))),
                    delta.dot(right.scale(sin).add(up.scale(cos))), delta.dot(forward));
        }

        private static Vec3 direction(float yaw, float pitch) {
            double horizontal = Math.toRadians(yaw), vertical = Math.toRadians(pitch);
            return new Vec3(-Math.sin(horizontal) * Math.cos(vertical), -Math.sin(vertical),
                    Math.cos(horizontal) * Math.cos(vertical));
        }
    }
}
