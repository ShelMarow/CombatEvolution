package net.shelmarow.combat_evolution.client.shader;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.blaze3d.vertex.VertexConsumer;
import java.util.function.BiConsumer;
import java.util.function.Function;
import net.minecraft.Util;
import net.minecraft.client.particle.ParticleRenderType;
import net.minecraft.client.renderer.EffectInstance;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.resources.ResourceLocation;
import net.shelmarow.combat_evolution.CombatEvolution;
import org.lwjgl.opengl.GL11C;

public class CEWorldShaderEffect extends CECapturedShaderEffect {
    private static final ResourceLocation BASE_COMPOSITE =
            ResourceLocation.fromNamespaceAndPath(CombatEvolution.MOD_ID, "capture_composite");
    private final ResourceLocation program;
    private final String captureSampler;
    private BiConsumer<EffectInstance, CEShaderContext> uniforms = (shader, context) -> {};
    private final Material material;

    public CEWorldShaderEffect(ResourceLocation id, int priority, ResourceLocation program, String captureSampler) {
        super(id, priority);
        this.program = program;
        this.captureSampler = captureSampler;
        material = new Material(this);
    }

    public CEWorldShaderEffect uniforms(BiConsumer<EffectInstance, CEShaderContext> uniforms) {
        this.uniforms = uniforms;
        return this;
    }

    public ParticleRenderType particleRenderType() {
        return material.particles;
    }

    public RenderType entityRenderType(ResourceLocation texture) {
        return material.entities.apply(texture);
    }

    public VertexConsumer entityBuffer(ResourceLocation texture) {
        return material.entities.apply(texture).buffer();
    }

    @Override
    protected ResourceLocation shaderProgram() {
        return CEShaderManager.isEnabled() ? program : BASE_COMPOSITE;
    }

    @Override
    protected ResourceLocation fallbackProgram() {
        return BASE_COMPOSITE;
    }

    @Override
    public final boolean rendersWhenDisabled() {
        return true;
    }

    @Override
    protected void setupUniforms(CEShaderContext context) {
        super.setupUniforms(context);
        if (!CEShaderManager.isEnabled() || isFallbackShader()) {
            shader().setSampler("CaptureSampler", this::capturedTexture);
            return;
        }
        shader().setSampler(captureSampler, this::capturedTexture);
        shader().safeGetUniform("Time").set((context.tick() + context.partialTick()) / 20F);
        uniforms.accept(shader(), context);
    }

    private static class Material extends RenderType {
        private static final TransparencyStateShard BLEND = new TransparencyStateShard("ce_effect_blend", () -> {
            RenderSystem.enableBlend();
            RenderSystem.blendFuncSeparate(GlStateManager.SourceFactor.SRC_ALPHA,
                    GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA, GlStateManager.SourceFactor.ONE,
                    GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA);
        }, () -> {
            RenderSystem.disableBlend();
            RenderSystem.defaultBlendFunc();
        });
        private final Function<ResourceLocation, CEDeferredEntityRenderType> entities;
        private final ParticleRenderType particles;

        private Material(CEWorldShaderEffect effect) {
            super("ce_effect_material", DefaultVertexFormat.PARTICLE, VertexFormat.Mode.QUADS,
                    256, false, false, () -> {}, () -> {});
            entities = Util.memoize(texture -> new CEDeferredEntityRenderType(effect, texture));
            particles = new CEDeferredParticleRenderType(effect) {
                @Override
                protected void setupRenderState(boolean capturing) {
                    RenderSystem.enableDepthTest();
                    RenderSystem.depthFunc(GL11C.GL_LEQUAL);
                    RenderSystem.depthMask(false);
                    RenderSystem.disableCull();
                    BLEND.setupRenderState();
                    RenderSystem.setShader(() -> CEClientShaders.emissionParticle);
                    RenderSystem.setShaderTexture(0, TextureAtlas.LOCATION_PARTICLES);
                }

                @Override
                protected void clearRenderState() {
                    BLEND.clearRenderState();
                    RenderSystem.enableCull();
                    RenderSystem.depthMask(true);
                }
            };
        }
    }
}
