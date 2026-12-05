package net.shelmarow.combat_evolution.client.camera;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkEvent;

import java.util.ArrayList;
import java.util.Objects;
import java.util.function.Supplier;

public record CameraPlaybackPacket(ResourceLocation dimension, CameraTrack track, CameraTransform reference, CameraMotion motion) {
    private enum Action { STOP, PLAY, MOTION, TRACK_MOTION }

    public static CameraPlaybackPacket play(ResourceLocation dimension, CameraTrack track, CameraTransform reference) {
        return new CameraPlaybackPacket(dimension, Objects.requireNonNull(track), Objects.requireNonNull(reference), null);
    }

    public static CameraPlaybackPacket motion(ResourceLocation dimension, CameraMotion motion) {
        return new CameraPlaybackPacket(dimension, null, null, Objects.requireNonNull(motion));
    }

    public static CameraPlaybackPacket stop(ResourceLocation dimension) {
        return new CameraPlaybackPacket(dimension, null, null, null);
    }

    public static void encode(CameraPlaybackPacket packet, FriendlyByteBuf buffer) {
        buffer.writeResourceLocation(packet.dimension);
        if (packet.track != null) {
            buffer.writeEnum(Action.PLAY);
            buffer.writeUtf(CameraTrackCodec.encode(packet.track), CameraTrackCodec.MAX_JSON_LENGTH);
            writeVector(buffer, packet.reference.center());
            buffer.writeFloat(packet.reference.yaw());
        } else if (packet.motion != null) {
            CameraMotion motion = packet.motion;
            CameraTrack source = motion.sourceTrack();
            buffer.writeEnum(source == null ? Action.MOTION : Action.TRACK_MOTION);
            buffer.writeEnum(motion.view());
            if (source != null) {
                buffer.writeUtf(CameraTrackCodec.encode(source), CameraTrackCodec.MAX_JSON_LENGTH);
                return;
            }
            buffer.writeVarInt(motion.keyframes().size());
            for (var frame : motion.keyframes()) {
                var offset = frame.offset();
                buffer.writeDouble(frame.seconds());
                writeVector(buffer, offset.position());
                buffer.writeFloat(offset.yaw());
                buffer.writeFloat(offset.pitch());
                buffer.writeFloat(offset.roll());
                buffer.writeFloat(offset.fov());
                buffer.writeEnum(frame.easing());
                buffer.writeNullable(frame.bezierIn(), CameraPlaybackPacket::writeVector);
                buffer.writeNullable(frame.bezierOut(), CameraPlaybackPacket::writeVector);
            }
        } else {
            buffer.writeEnum(Action.STOP);
        }
    }

    public static CameraPlaybackPacket decode(FriendlyByteBuf buffer) {
        ResourceLocation dimension = buffer.readResourceLocation();
        return switch (buffer.readEnum(Action.class)) {
            case STOP -> stop(dimension);
            case PLAY -> play(dimension, CameraTrackCodec.decode(buffer.readUtf(CameraTrackCodec.MAX_JSON_LENGTH)),
                    new CameraTransform(readVector(buffer), buffer.readFloat()));
            case MOTION -> motion(dimension, readMotion(buffer));
            case TRACK_MOTION -> {
                var view = buffer.readEnum(CameraMotion.View.class);
                yield motion(dimension, CameraMotion.fromTrack(
                        CameraTrackCodec.decode(buffer.readUtf(CameraTrackCodec.MAX_JSON_LENGTH)), view));
            }
        };
    }

    private static CameraMotion readMotion(FriendlyByteBuf buffer) {
        CameraMotion.View view = buffer.readEnum(CameraMotion.View.class);
        int count = buffer.readVarInt();
        if (count < 2 || count > CameraMotion.MAX_KEYFRAMES)
            throw new IllegalArgumentException("Invalid camera motion keyframe count");
        var frames = new ArrayList<CameraMotion.Keyframe>(count);
        for (int i = 0; i < count; i++) {
            double time = buffer.readDouble();
            var offset = new CameraMotion.Offset(readVector(buffer), buffer.readFloat(), buffer.readFloat(),
                    buffer.readFloat(), buffer.readFloat());
            frames.add(new CameraMotion.Keyframe(time, offset, buffer.readEnum(CameraEase.class),
                    buffer.readNullable(CameraPlaybackPacket::readVector), buffer.readNullable(CameraPlaybackPacket::readVector)));
        }
        return new CameraMotion(frames, view);
    }

    private static void writeVector(FriendlyByteBuf buffer, Vec3 value) {
        buffer.writeDouble(value.x);
        buffer.writeDouble(value.y);
        buffer.writeDouble(value.z);
    }

    private static Vec3 readVector(FriendlyByteBuf buffer) {
        return new Vec3(buffer.readDouble(), buffer.readDouble(), buffer.readDouble());
    }

    public static void handle(CameraPlaybackPacket packet, Supplier<NetworkEvent.Context> supplier) {
        NetworkEvent.Context context = supplier.get();
        if (context.getDirection() == NetworkDirection.PLAY_TO_CLIENT) {
            context.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT,
                    () -> () -> ClientCameraPlayback.receive(packet)));
        }
        context.setPacketHandled(true);
    }
}
