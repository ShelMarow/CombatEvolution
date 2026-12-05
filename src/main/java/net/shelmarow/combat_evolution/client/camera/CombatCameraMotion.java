package net.shelmarow.combat_evolution.client.camera;

import net.minecraft.client.Camera;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.client.event.ViewportEvent;
import net.shelmarow.combat_evolution.client.camera.CameraMotion.Offset;
import net.shelmarow.combat_evolution.mixins.client.CameraTransformAccess;

import java.util.List;

final class CombatCameraMotion {
    private static final double TICK_SECONDS = 0.05;
    private static final double REPLACEMENT_BLEND = 0.10;
    private static final CameraMotion RETURN = new CameraMotion(List.of(
            new CameraMotion.Keyframe(0, Offset.ZERO, CameraEase.SMOOTH),
            new CameraMotion.Keyframe(REPLACEMENT_BLEND, Offset.ZERO, CameraEase.LINEAR)));
    private static CameraMotion motion;
    private static Offset previous = Offset.ZERO;
    private static ClientLevel level;
    private static LocalPlayer player;
    private static int ticks;
    private static float lastPartialTick;

    private CombatCameraMotion() {}

    static boolean play(CameraMotion next) {
        Minecraft mc = Minecraft.getInstance();
        if (!hasGameplayCamera(mc) || !matchesView(mc.options.getCameraType(), next.view())) return false;
        previous = sample(mc.getFrameTime());
        motion = next;
        level = mc.level;
        player = mc.player;
        ticks = 0;
        lastPartialTick = 0;
        return true;
    }

    static void stop() {
        if (motion != null && motion != RETURN && !play(RETURN)) clear();
    }

    static void clear() {
        motion = null;
        previous = Offset.ZERO;
        level = null;
        player = null;
    }

    static void tick() {
        if (motion == null) return;
        Minecraft mc = Minecraft.getInstance();
        if (!canContinue(mc)) {
            clear();
        } else if (!mc.isPaused() && (++ticks - 1) * TICK_SECONDS >= motion.duration()) {
            clear();
        }
    }

    private static boolean hasGameplayCamera(Minecraft mc) {
        return mc.level != null && mc.player != null && mc.player.isAlive()
                && mc.getCameraEntity() == mc.player && !ClientCameraPlayback.active();
    }

    private static boolean matchesView(CameraType cameraType, CameraMotion.View view) {
        return switch (view) {
            case ANY -> true;
            case FIRST_PERSON -> cameraType == CameraType.FIRST_PERSON;
            case THIRD_PERSON_BACK -> cameraType == CameraType.THIRD_PERSON_BACK;
            case THIRD_PERSON_FRONT -> cameraType == CameraType.THIRD_PERSON_FRONT;
        };
    }

    private static boolean canContinue(Minecraft mc) {
        return level == mc.level && player == mc.player && hasGameplayCamera(mc)
                && matchesView(mc.options.getCameraType(), motion.view());
    }

    private static Offset sample(float partialTick) {
        if (motion == null) return Offset.ZERO;
        Minecraft mc = Minecraft.getInstance();
        if (!canContinue(mc)) return Offset.ZERO;
        if (!mc.isPaused()) lastPartialTick = partialTick;
        double seconds = Math.max(0, (ticks - 1 + lastPartialTick) * TICK_SECONDS);
        Offset offset = motion.sample(seconds);
        if (previous.isZero()) return offset;
        double blend = Math.min(REPLACEMENT_BLEND, motion.duration());
        return previous.blend(offset, CameraEase.SMOOTH.apply(seconds / blend));
    }

    static double fov(double fov, float partialTick) {
        float offset = sample(partialTick).fov();
        return offset == 0 ? fov : Mth.clamp(fov + offset, 1, 170);
    }

    static void apply(ViewportEvent.ComputeCameraAngles event) {
        Offset offset = sample((float) event.getPartialTick());
        if (offset.isZero()) return;
        Camera camera = event.getCamera();
        if (offset.position().lengthSqr() > 0) {
            Vec3 start = camera.getPosition();
            Vec3 shift = offset.worldOffset(event.getYaw(), event.getPitch(), event.getRoll());
            // Stop the added movement at nearby surfaces, retaining the base camera's collision result.
            double fraction = unobstructedFraction(start, shift);
            ((CameraTransformAccess) camera).combat_evolution$setPosition(start.add(shift.scale(fraction)));
        }
        event.setYaw(event.getYaw() + offset.yaw());
        event.setPitch(Mth.clamp(event.getPitch() + offset.pitch(), -90, 90));
        event.setRoll(event.getRoll() + offset.roll());
    }

    private static double unobstructedFraction(Vec3 start, Vec3 shift) {
        double length = shift.length();
        if (length < 1.0E-6) return 0;
        double fraction = 1;
        for (int corner = 0; corner < 8; corner++) {
            Vec3 from = start.add(((corner & 1) == 0 ? -0.08 : 0.08),
                    ((corner & 2) == 0 ? -0.08 : 0.08), ((corner & 4) == 0 ? -0.08 : 0.08));
            var hit = level.clip(new ClipContext(from, from.add(shift), ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, player));
            if (hit.getType() != HitResult.Type.MISS)
                fraction = Math.min(fraction, Math.max(0, (from.distanceTo(hit.getLocation()) - 0.02) / length));
        }
        return fraction;
    }
}

