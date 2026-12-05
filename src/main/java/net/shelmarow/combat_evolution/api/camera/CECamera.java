package net.shelmarow.combat_evolution.api.camera;

import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import net.shelmarow.combat_evolution.client.camera.*;
import net.shelmarow.combat_evolution.network.CENetworkHandler;

import java.io.IOException;

public final class CECamera {
    private CECamera() {}

    public static CameraTrack load(MinecraftServer server, String id) throws IOException {
        return CameraTrackCodec.decode(CameraFiles.read(server, id, "cameras", CameraTrackCodec.MAX_JSON_LENGTH));
    }

    public static CameraMotion loadMotion(MinecraftServer server, String id) throws IOException {
        return CameraMotionCodec.decode(CameraFiles.read(server, id, "camera_motions", CameraMotionCodec.MAX_JSON_LENGTH));
    }

    public static void play(ServerPlayer viewer, String id) throws IOException {
        CameraTrack track = load(viewer.server, id);
        play(viewer, track, track.reference());
    }

    public static void play(ServerPlayer viewer, String id, Vec3 center, float yaw) throws IOException {
        play(viewer, load(viewer.server, id), new CameraTransform(center, yaw));
    }

    public static void play(ServerPlayer viewer, CameraTrack track, CameraTransform reference) {
        CENetworkHandler.sendToPlayer(viewer, CameraPlaybackPacket.play(viewer.level().dimension().location(), track, reference));
    }

    public static void playMotion(ServerPlayer viewer, String id) throws IOException {
        playMotion(viewer, loadMotion(viewer.server, id));
    }

    public static void playMotion(ServerPlayer viewer, CameraMotion motion) {
        CENetworkHandler.sendToPlayer(viewer, CameraPlaybackPacket.motion(viewer.level().dimension().location(), motion));
    }

    public static void playTrackMotion(ServerPlayer viewer, String id, CameraMotion.View view) throws IOException {
        playMotion(viewer, CameraMotion.fromTrack(load(viewer.server, id), view));
    }

    public static void stop(ServerPlayer viewer) {
        CENetworkHandler.sendToPlayer(viewer, CameraPlaybackPacket.stop(viewer.level().dimension().location()));
    }
}
