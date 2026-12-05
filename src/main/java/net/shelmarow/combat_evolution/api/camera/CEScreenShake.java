package net.shelmarow.combat_evolution.api.camera;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import net.shelmarow.combat_evolution.network.CENetworkHandler;
import net.shelmarow.combat_evolution.network.server.S2CScreenShakePacket;

import java.util.Objects;

public final class CEScreenShake {
    private CEScreenShake() { }

    public static void shake(ServerPlayer player, ScreenShakeEffect effect) {
        Objects.requireNonNull(player, "目标玩家不能为空");
        Objects.requireNonNull(effect, "晃动参数不能为空");
        if (effect.strength() == 0.0F) return;
        CENetworkHandler.sendToPlayer(player, new S2CScreenShakePacket(
                player.level().dimension().location(), effect, player.getRandom().nextLong()));
    }

    public static int shakeAround(Entity source, double radius, ScreenShakeEffect effect) {
        Objects.requireNonNull(source, "晃动来源不能为空");
        if (source.level() instanceof ServerLevel level) {
            return shakeAround(level, source.position(), radius, effect);
        }
        return 0;
    }

    public static int shakeAround(ServerLevel level, Vec3 center, double radius, ScreenShakeEffect effect) {
        Objects.requireNonNull(level, "晃动所在世界不能为空");
        Objects.requireNonNull(center, "晃动中心不能为空");
        Objects.requireNonNull(effect, "晃动参数不能为空");
        if (!Double.isFinite(radius) || radius <= 0.0D
                || !Double.isFinite(center.x) || !Double.isFinite(center.y) || !Double.isFinite(center.z)) {
            throw new IllegalArgumentException("晃动中心必须有效，半径必须为有限正数");
        }
        if (effect.strength() == 0.0F) return 0;
        long seed = level.random.nextLong();
        int recipients = 0;
        for (ServerPlayer player : level.players()) {
            double attenuation = ScreenShakeEffect.distanceAttenuation(player.position().distanceTo(center), radius);
            if (attenuation > 0.0D) {
                CENetworkHandler.sendToPlayer(player, new S2CScreenShakePacket(
                        level.dimension().location(), effect.attenuate(attenuation), seed));
                recipients++;
            }
        }
        return recipients;
    }

    public static void stop(ServerPlayer player) {
        Objects.requireNonNull(player, "目标玩家不能为空");
        CENetworkHandler.sendToPlayer(player, S2CScreenShakePacket.stop(player.level().dimension().location()));
    }
}
