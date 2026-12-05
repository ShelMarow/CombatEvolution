package net.shelmarow.combat_evolution.client.shader;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.EffectInstance;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import net.shelmarow.combat_evolution.CombatEvolution;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL11C;

import java.io.IOException;

@OnlyIn(Dist.CLIENT)
public abstract class CEFullscreenShaderEffect extends CEShaderEffect {
    private final BufferBuilder builder = new BufferBuilder(256);
    private EffectInstance shader;
    private Matrix4f projection;
    private int projectionWidth;
    private int projectionHeight;
    private boolean loadFailed;
    private ResourceLocation loadedProgram;
    private boolean fallback;

    protected CEFullscreenShaderEffect(ResourceLocation id, int priority) {
        super(id, priority);
    }

    protected abstract ResourceLocation shaderProgram();

    protected ResourceLocation fallbackProgram() {
        return null;
    }

    protected final boolean isFallbackShader() {
        return fallback;
    }

    protected boolean replacesOutput() {
        return true;
    }

    protected final EffectInstance shader() {
        return shader;
    }

    public final boolean isShaderLoaded() {
        return shader != null;
    }

    public final void initialize() {
        ensureShader();
    }

    @Override
    public final void render(CEShaderContext context) {
        ensureShader();
        if (shader == null) {
            return;
        }

        beforeRender(context);
        RenderTarget source = context.source();
        RenderTarget target = context.target();
        updateProjection(target.width, target.height);
        setupUniforms(context);

        source.unbindWrite();
        target.bindWrite(false);
        RenderSystem.viewport(0, 0, target.width, target.height);
        RenderSystem.disableDepthTest();
        RenderSystem.disableCull();
        RenderSystem.disableColorLogicOp();
        RenderSystem.disableScissor();
        RenderSystem.colorMask(true, true, true, true);
        GL11C.glDisable(GL11C.GL_STENCIL_TEST);
        RenderSystem.depthMask(false);
        RenderSystem.depthFunc(GL11C.GL_ALWAYS);
        shader.setSampler("DiffuseSampler", source::getColorTextureId);

        try {
            shader.apply();
            if (replacesOutput()) {
                RenderSystem.disableBlend();
            }
            builder.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION);
            builder.vertex(0.0D, 0.0D, 500.0D).endVertex();
            builder.vertex(target.width, 0.0D, 500.0D).endVertex();
            builder.vertex(target.width, target.height, 500.0D).endVertex();
            builder.vertex(0.0D, target.height, 500.0D).endVertex();
            CEShaderBuffers.draw(builder.end());
        } finally {
            shader.clear();
            target.unbindWrite();
        }
    }

    protected void beforeRender(CEShaderContext context) {
    }

    protected void setupUniforms(CEShaderContext context) {
        shader.safeGetUniform("ProjMat").set(projection);
        shader.safeGetUniform("OutSize").set((float) context.width(), (float) context.height());
    }

    @Override
    public void reload() {
        close();
    }

    @Override
    public void close() {
        if (shader != null) {
            shader.close();
            shader = null;
        }
        projection = null;
        projectionWidth = 0;
        projectionHeight = 0;
        loadFailed = false;
        loadedProgram = null;
        fallback = false;
    }

    private void ensureShader() {
        ResourceLocation program = shaderProgram();
        if (!program.equals(loadedProgram)) {
            // 切换效果开关时只更换程序，不调用子类 close 以免丢掉本帧已捕获的几何。
            if (shader != null) shader.close();
            shader = null;
            loadFailed = false;
            loadedProgram = program;
            fallback = false;
        }
        if (shader != null || loadFailed) {
            return;
        }
        try {
            shader = new EffectInstance(
                    Minecraft.getInstance().getResourceManager(),
                    program.toString()
            );
        } catch (IOException | RuntimeException exception) {
            loadFailed = true;
            ResourceLocation fallbackProgram = fallbackProgram();
            if (fallbackProgram == null || fallbackProgram.equals(program)) {
                throw new IllegalStateException("Unable to load CE shader effect " + id(), exception);
            }
            CombatEvolution.LOGGER.error("Unable to load CE shader effect {}; using base composite", id(), exception);
            try {
                shader = new EffectInstance(Minecraft.getInstance().getResourceManager(), fallbackProgram.toString());
                fallback = true;
            } catch (IOException | RuntimeException fallbackFailure) {
                fallbackFailure.addSuppressed(exception);
                throw new IllegalStateException("Unable to load CE shader fallback " + id(), fallbackFailure);
            }
        }
    }

    private void updateProjection(int width, int height) {
        if (projection != null && projectionWidth == width && projectionHeight == height) {
            return;
        }
        projectionWidth = width;
        projectionHeight = height;
        projection = new Matrix4f().setOrtho(
                0.0F, (float) width,
                0.0F, (float) height,
                0.1F, 1000.0F
        );
    }
}
