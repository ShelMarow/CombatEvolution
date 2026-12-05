package net.shelmarow.combat_evolution.client.shader;

import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.server.packs.resources.ResourceManagerReloadListener;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.RegisterClientReloadListenersEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.shelmarow.combat_evolution.CombatEvolution;

@Mod.EventBusSubscriber(modid = CombatEvolution.MOD_ID, value = Dist.CLIENT)
public class CEShaderLifecycle {
    @SubscribeEvent
    public static void beginFrame(TickEvent.RenderTickEvent event) {
        if (event.phase == TickEvent.Phase.START) CEShaderManager.resetFrame();
    }

    @SubscribeEvent
    public static void logout(ClientPlayerNetworkEvent.LoggingOut event) {
        reload();
    }

    private static void reload() {
        if (RenderSystem.isOnRenderThread()) CEShaderManager.reload();
        else RenderSystem.recordRenderCall(CEShaderManager::reload);
    }

    @Mod.EventBusSubscriber(modid = CombatEvolution.MOD_ID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.MOD)
    public static class Resources {
        @SubscribeEvent
        public static void register(RegisterClientReloadListenersEvent event) {
            event.registerReloadListener((ResourceManagerReloadListener) manager -> reload());
        }
    }
}
