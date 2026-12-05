package net.shelmarow.combat_evolution.client.shader;

import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import java.io.IOException;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterShadersEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.shelmarow.combat_evolution.CombatEvolution;

@Mod.EventBusSubscriber(modid = CombatEvolution.MOD_ID, bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class CEClientShaders {
    static ShaderInstance particleMask;
    static ShaderInstance emissionEntity;
    static ShaderInstance emissionParticle;

    @SubscribeEvent
    public static void registerShaders(RegisterShadersEvent event) throws IOException {
        event.registerShader(new ShaderInstance(event.getResourceProvider(),
                ResourceLocation.fromNamespaceAndPath(CombatEvolution.MOD_ID, "emission_entity"),
                DefaultVertexFormat.NEW_ENTITY), shader -> emissionEntity = shader);
        event.registerShader(new ShaderInstance(event.getResourceProvider(),
                ResourceLocation.fromNamespaceAndPath(CombatEvolution.MOD_ID, "emission_particle"),
                DefaultVertexFormat.PARTICLE), shader -> emissionParticle = shader);
        event.registerShader(new ShaderInstance(event.getResourceProvider(),
                ResourceLocation.fromNamespaceAndPath(CombatEvolution.MOD_ID, "particle_mask"),
                DefaultVertexFormat.POSITION_COLOR), shader -> particleMask = shader);
    }
}
