package net.shelmarow.combat_evolution.client.camera;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.RenderGuiEvent;
import net.minecraftforge.client.event.ViewportEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.shelmarow.combat_evolution.CombatEvolution;
import net.shelmarow.combat_evolution.mixins.client.CameraTransformAccess;

import java.util.Objects;

@Mod.EventBusSubscriber(modid = CombatEvolution.MOD_ID, value = Dist.CLIENT)
public final class ClientCameraPlayback {
    private static final double TICK_SECONDS = 0.05;
    private static ClientLevel level;
    private static LocalPlayer player;
    private static CameraTrack track;
    private static CameraTransform reference;
    private static CameraPose nativePose, entryPose, exitPose;
    private static LocalPlayer nativePlayer;
    private static double previousAge, age, exitDuration;
    private static boolean hideHud, firstFramePending;
    private static float nativeFov = 70;

    private ClientCameraPlayback() {}

    static void receive(CameraPlaybackPacket packet) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || !mc.level.dimension().location().equals(packet.dimension())) return;
        if (packet.track() != null) play(packet.track(), packet.reference());
        else if (packet.motion() != null) playMotion(packet.motion());
        else stop();
    }

    public static boolean play(CameraTrack next) {
        return play(next, next.reference());
    }

    public static boolean play(CameraTrack next, CameraTransform basis) {
        Objects.requireNonNull(next);
        Objects.requireNonNull(basis);
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null || !mc.player.isAlive()) return false;
        if (!sameContext() && (track != null || exitPose != null)) clearCutscene();
        if (track != null && next.playback().priority() < track.playback().priority()) return false;

        CameraPose from = pose(mc.getFrameTime());
        entryPose = from != null ? from : nativePoseFor(mc.player);
        CombatCameraMotion.clear();
        track = next;
        reference = basis;
        level = mc.level;
        player = mc.player;
        exitPose = null;
        hideHud = track.hideHud();
        previousAge = age = 0;
        firstFramePending = track.playback().entryMode() == CameraPlaybackOptions.EntryMode.CUT
                || track.playback().blendIn() == 0;
        return true;
    }

    public static boolean playMotion(CameraMotion motion) {
        return CombatCameraMotion.play(Objects.requireNonNull(motion));
    }

    public static void stop() {
        if (active()) {
            if (track != null) beginExit(pose(Minecraft.getInstance().getFrameTime()));
        } else {
            CombatCameraMotion.stop();
        }
    }

    private static void beginExit(CameraPose from) {
        var options = track.playback();
        track = null;
        firstFramePending = false;
        exitDuration = options.exitMode() == CameraPlaybackOptions.ExitMode.BLEND ? options.blendOut() : 0;
        if (exitDuration <= 0) {
            clearCutscene();
        } else {
            exitPose = from;
            previousAge = age = 0;
        }
    }

    private static boolean sameContext() {
        Minecraft mc = Minecraft.getInstance();
        return level != null && level == mc.level && player == mc.player && player.isAlive();
    }

    public static boolean active() {
        return (track != null || exitPose != null) && sameContext();
    }

    private static void clearCutscene() {
        track = null;
        reference = null;
        entryPose = exitPose = null;
        firstFramePending = hideHud = false;
        level = null;
        player = null;
    }

    @SubscribeEvent
    public static void tick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        CombatCameraMotion.tick();
        Minecraft mc = Minecraft.getInstance();
        if ((track != null || exitPose != null) && !sameContext()) {
            clearCutscene();
        }
        if (!active() || mc.isPaused() || firstFramePending) return;

        if (track != null && !track.loop() && age >= track.duration() / track.playback().speed()) {
            // The final sample remains visible for the preceding render interval.
            beginExit(CameraSampler.sample(track, track.duration(), reference));
        } else if (exitPose != null && age >= exitDuration) {
            clearCutscene();
        } else {
            previousAge = age;
            age += TICK_SECONDS;
        }
    }

    @SubscribeEvent
    public static void logout(ClientPlayerNetworkEvent.LoggingOut event) {
        clearCutscene();
        nativePose = null;
        nativePlayer = null;
        CombatCameraMotion.clear();
    }

    static CameraPose pose(float partialTick) {
        if (!active()) return null;
        double elapsed = Mth.lerp(partialTick, previousAge, age);
        if (track != null) {
            var options = track.playback();
            double seconds = elapsed * options.speed();
            if (track.loop()) seconds %= track.duration();
            CameraPose sample = CameraSampler.sample(track, seconds, reference);
            if (options.entryMode() == CameraPlaybackOptions.EntryMode.BLEND && elapsed < options.blendIn())
                return entryPose.blend(sample, CameraEase.SMOOTH.apply(elapsed / options.blendIn()));
            return sample;
        }
        return exitPose.blend(nativePoseFor(player), CameraEase.SMOOTH.apply(elapsed / exitDuration));
    }

    public static double applyFov(double vanilla, float partialTick) {
        nativeFov = (float) vanilla;
        CameraPose pose = pose(partialTick);
        return pose == null ? CombatCameraMotion.fov(vanilla, partialTick) : pose.fov();
    }

    @SubscribeEvent(priority = EventPriority.LOW)
    public static void angles(ViewportEvent.ComputeCameraAngles event) {
        var camera = event.getCamera();
        nativePlayer = Minecraft.getInstance().player;
        nativePose = new CameraPose(camera.getPosition(), event.getYaw(), event.getPitch(), event.getRoll(), nativeFov, 0, 0);
        CameraPose pose = pose((float) event.getPartialTick());
        if (pose == null) {
            CombatCameraMotion.apply(event);
            return;
        }

        var access = (CameraTransformAccess) camera;
        access.combat_evolution$setPosition(pose.position());
        access.combat_evolution$setDetached(true);
        event.setYaw(pose.yaw());
        event.setPitch(pose.pitch());
        event.setRoll(pose.roll());
    }

    public static void endFrame() {
        if (active()) firstFramePending = false;
    }

    @SubscribeEvent
    public static void hud(RenderGuiEvent.Pre event) {
        if (active() && hideHud) event.setCanceled(true);
    }

    private static CameraPose nativePoseFor(LocalPlayer localPlayer) {
        if (nativePose != null && nativePlayer == localPlayer) return nativePose;
        return new CameraPose(localPlayer.getEyePosition(), localPlayer.getYRot(), localPlayer.getXRot(),
                0, nativeFov, 0, 0);
    }
}
