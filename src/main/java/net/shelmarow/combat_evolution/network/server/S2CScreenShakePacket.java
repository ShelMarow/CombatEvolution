package net.shelmarow.combat_evolution.network.server;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkEvent;
import net.shelmarow.combat_evolution.api.camera.ScreenShakeEffect;
import net.shelmarow.combat_evolution.api.camera.ScreenShakeMode;
import net.shelmarow.combat_evolution.client.camera.CEScreenShakeManager;
import org.jetbrains.annotations.Nullable;

import java.util.Objects;
import java.util.function.Supplier;

/** 服务端下发的播放或停止请求；参数为空表示清除当前维度的全部晃动。 */
public record S2CScreenShakePacket(ResourceLocation dimension, @Nullable ScreenShakeEffect effect, long seed) {
    public S2CScreenShakePacket {
        Objects.requireNonNull(dimension, "目标维度不能为空");
    }

    public static S2CScreenShakePacket stop(ResourceLocation dimension) {
        return new S2CScreenShakePacket(dimension, null, 0L);
    }

    public static void encode(S2CScreenShakePacket message, FriendlyByteBuf buffer) {
        buffer.writeResourceLocation(message.dimension);
        buffer.writeBoolean(message.effect != null);
        if (message.effect != null) {
            ScreenShakeEffect effect = message.effect;
            buffer.writeEnum(effect.mode());
            buffer.writeVarInt(effect.durationTicks());
            buffer.writeFloat(effect.strength());
            buffer.writeFloat(effect.frequency());
            buffer.writeVarInt(effect.fadeInTicks());
            buffer.writeVarInt(effect.fadeOutTicks());
            buffer.writeLong(message.seed);
        }
    }

    public static S2CScreenShakePacket decode(FriendlyByteBuf buffer) {
        ResourceLocation dimension = buffer.readResourceLocation();
        if (!buffer.readBoolean()) return stop(dimension);
        ScreenShakeEffect effect = new ScreenShakeEffect(buffer.readEnum(ScreenShakeMode.class),
                buffer.readVarInt(), buffer.readFloat(), buffer.readFloat(), buffer.readVarInt(), buffer.readVarInt());
        return new S2CScreenShakePacket(dimension, effect, buffer.readLong());
    }

    public static void handle(S2CScreenShakePacket message, Supplier<NetworkEvent.Context> supplier) {
        NetworkEvent.Context context = supplier.get();
        if (context.getDirection() == NetworkDirection.PLAY_TO_CLIENT) {
            context.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT,
                    () -> () -> ClientHandler.handle(message)));
        }
        context.setPacketHandled(true);
    }

    /** 将客户端类的访问隔离到独立类中，避免专用服务器加载镜头代码。 */
    @OnlyIn(Dist.CLIENT)
    private static final class ClientHandler {
        private static void handle(S2CScreenShakePacket message) {
            CEScreenShakeManager.handlePacket(message);
        }
    }
}
