package net.shelmarow.combat_evolution.client.camera;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.ViewportEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.shelmarow.combat_evolution.CombatEvolution;
import net.shelmarow.combat_evolution.api.camera.ScreenShakeEffect;
import net.shelmarow.combat_evolution.config.CEClientConfig;
import net.shelmarow.combat_evolution.network.server.S2CScreenShakePacket;

import java.util.Objects;
import java.util.concurrent.ThreadLocalRandom;

/** 客户端本地播放入口；效果叠加到镜头角度，不修改玩家朝向或服务端状态。 */
@OnlyIn(Dist.CLIENT)
@Mod.EventBusSubscriber(modid = CombatEvolution.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE, value = Dist.CLIENT)
public final class CEScreenShakeManager {
    private static final ScreenShakeEngine ENGINE = new ScreenShakeEngine();
    private static ClientLevel activeLevel;
    private static LocalPlayer activePlayer;
    private static double renderPartialTick;

    private CEScreenShakeManager() { }

    /** 只在当前客户端播放，允许从其他线程调用，实际变更会提交到客户端线程。 */
    public static void play(ScreenShakeEffect effect) {
        Objects.requireNonNull(effect, "晃动参数不能为空");
        Minecraft.getInstance().execute(() -> add(effect, ThreadLocalRandom.current().nextLong()));
    }

    /** 清除当前客户端全部晃动，允许从其他线程调用。 */
    public static void clear() {
        Minecraft.getInstance().execute(ENGINE::clear);
    }

    /** 由网络处理器在客户端线程调用，丢弃不属于当前维度的过期请求。 */
    public static void handlePacket(S2CScreenShakePacket packet) {
        Minecraft minecraft = Minecraft.getInstance();
        synchronizeContext(minecraft);
        if (minecraft.level == null || minecraft.player == null
                || !minecraft.level.dimension().location().equals(packet.dimension())) return;
        if (packet.effect() == null) ENGINE.clear();
        else add(packet.effect(), packet.seed());
    }

    private static void add(ScreenShakeEffect effect, long seed) {
        Minecraft minecraft = Minecraft.getInstance();
        synchronizeContext(minecraft);
        if (minecraft.level != null && minecraft.player != null && enabled()) ENGINE.add(effect, seed);
    }

    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        Minecraft minecraft = Minecraft.getInstance();
        synchronizeContext(minecraft);
        if (!enabled()) ENGINE.clear();
        else if (minecraft.level != null && !minecraft.isPaused()) ENGINE.tick();
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onCameraAngles(ViewportEvent.ComputeCameraAngles event) {
        Minecraft minecraft = Minecraft.getInstance();
        synchronizeContext(minecraft);
        if (!enabled()) {
            ENGINE.clear();
            return;
        }
        if (minecraft.level == null || minecraft.player == null || ENGINE.size() == 0) return;
        if (!minecraft.isPaused()) renderPartialTick = event.getPartialTick();
        ScreenShakeEngine.Offset offset = ENGINE.sample(renderPartialTick, CEClientConfig.SCREEN_SHAKE_STRENGTH.get());
        // 在其他镜头计算完成后叠加偏移，兼容第一人称、第三人称和战斗镜头。
        event.setPitch(event.getPitch() + (float) offset.pitch());
        event.setYaw(event.getYaw() + (float) offset.yaw());
        event.setRoll(event.getRoll() + (float) offset.roll());
    }

    @SubscribeEvent
    public static void onLogout(ClientPlayerNetworkEvent.LoggingOut event) {
        ENGINE.clear();
        activeLevel = null;
        activePlayer = null;
        renderPartialTick = 0.0D;
    }

    private static boolean enabled() {
        return CEClientConfig.ENABLE_SCREEN_SHAKE.get() && CEClientConfig.SCREEN_SHAKE_STRENGTH.get() > 0.0D;
    }

    private static void synchronizeContext(Minecraft minecraft) {
        // 切换维度、重新进入存档或重生时，不把旧效果带到新镜头。
        if (activeLevel != minecraft.level || activePlayer != minecraft.player) {
            ENGINE.clear();
            activeLevel = minecraft.level;
            activePlayer = minecraft.player;
            renderPartialTick = 0.0D;
        }
    }
}
