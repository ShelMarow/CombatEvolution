package net.shelmarow.combat_evolution.client.shader;

import java.util.function.BiConsumer;
import java.util.function.BooleanSupplier;
import net.minecraft.client.renderer.EffectInstance;
import net.minecraft.resources.ResourceLocation;

public class CEConfiguredShaderEffect extends CEFullscreenShaderEffect {
    private final ResourceLocation program;
    private final BooleanSupplier active;
    private final BiConsumer<EffectInstance, CEShaderContext> uniforms;

    public CEConfiguredShaderEffect(ResourceLocation id, int priority, ResourceLocation program,
                                    BooleanSupplier active, BiConsumer<EffectInstance, CEShaderContext> uniforms) {
        super(id, priority);
        this.program = program;
        this.active = active;
        this.uniforms = uniforms;
    }

    @Override
    public boolean isActive() { return active.getAsBoolean(); }

    @Override
    protected ResourceLocation shaderProgram() { return program; }

    @Override
    protected void setupUniforms(CEShaderContext context) {
        super.setupUniforms(context);
        shader().safeGetUniform("Time").set((context.tick() + context.partialTick()) / 20F);
        uniforms.accept(shader(), context);
    }
}
