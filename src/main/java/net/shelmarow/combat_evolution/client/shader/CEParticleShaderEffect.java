package net.shelmarow.combat_evolution.client.shader;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL11C;
import org.lwjgl.opengl.GL30C;


@OnlyIn(Dist.CLIENT)
public abstract class CEParticleShaderEffect extends CEShaderEffect {
    private TextureTarget sceneTarget;
    private TextureTarget currentTarget;
    private TextureTarget maskTarget;
    private final BufferBuilder reusableBlurBuilder = new BufferBuilder(256);
    private final BufferBuilder reusableEffectBuilder = new BufferBuilder(256);
    private BufferBuilder blurBuilder;
    private BufferBuilder effectBuilder;
    private BufferBuilder.RenderedBuffer blurGeometry;
    private BufferBuilder.RenderedBuffer effectGeometry;
    private int maskVertexCount;
    private int effectVertexCount;
    private ShaderInstance particleShader;
    private CEShaderManager.RenderState captureState;
    private RenderTarget captureSourceTarget;
    private Matrix4f captureModelView;
    private Matrix4f captureProjection;
    private boolean compositeGeometryStarted;
    private boolean captureStarted;
    private boolean captured;

    protected CEParticleShaderEffect(ResourceLocation id, int priority) {
        super(id, priority);
    }

    public final void setShader(ShaderInstance shader) {
        particleShader = shader;
    }

    protected final ShaderInstance shader() {
        return particleShader;
    }

    public final boolean hasPendingEffect() {
        return effectGeometry != null
                && particleShader != null
                && sceneTarget != null
                && currentTarget != null
                && maskTarget != null;
    }

    @Override
    public final boolean isActive() {
        return hasPendingEffect();
    }

    @Override
    public final void beginParticleCapture() {
        beginCapture();
    }

    @Override
    public final void endParticleCapture() {
        finishCapture();
    }

    @Override
    public final void render(CEShaderContext context) {
        applyPending(context);
    }

    /** 同帧多次捕获累积到同一目标；render 或 resetFrame 后重新清屏。 */
    public void beginCapture() {
        if (captureStarted) throw new IllegalStateException("重复开启着色器捕获: " + id());
        captureState = CEShaderManager.RenderState.capture();
        RenderTarget sceneSource = CEShaderManager.getFrameSource();
        captureSourceTarget = sceneSource;
        int width = sceneSource.width;
        int height = sceneSource.height;
        captureModelView = new Matrix4f(RenderSystem.getModelViewMatrix());
        captureProjection = new Matrix4f(RenderSystem.getProjectionMatrix());
        captureStarted = true;
        try {
            if (!ensureTargets(width, height)) {
                restoreCaptureState();
                return;
            }

            RenderSystem.disableScissor();
            RenderSystem.disableColorLogicOp();
            GL11C.glDisable(GL11C.GL_STENCIL_TEST);
            RenderSystem.colorMask(true, true, true, true);
            RenderSystem.depthMask(true);
            if (!captured) {
                currentTarget.clear(Minecraft.ON_OSX);
                maskTarget.clear(Minecraft.ON_OSX);
                captured = true;
            }
            currentTarget.copyDepthFrom(sceneSource);
            currentTarget.bindWrite(false);
            RenderSystem.viewport(0, 0, currentTarget.width, currentTarget.height);

            blurBuilder = reusableBlurBuilder;
            blurBuilder.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
            if (effectGeometry == null) {
                effectBuilder = reusableEffectBuilder;
                effectBuilder.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION);
            }
        } catch (RuntimeException | Error failure) {
            restoreCaptureState();
            resetBatchState();
            throw failure;
        }
    }

    public void recordMaskVertex(float x, float y, float z) {
        if (blurBuilder == null || captureModelView == null || captureProjection == null) {
            return;
        }

        // 保留原始顶点，由 GPU 在透视除法之前完成齐次坐标裁剪。
        blurBuilder.vertex(x, y, z)
                .color(255, 255, 255, 255)
                .endVertex();
        if (effectBuilder != null && !compositeGeometryStarted) {
            effectBuilder.vertex(-1.0F, -1.0F, 0.0F).endVertex();
            effectBuilder.vertex(1.0F, -1.0F, 0.0F).endVertex();
            effectBuilder.vertex(1.0F, 1.0F, 0.0F).endVertex();
            effectBuilder.vertex(-1.0F, 1.0F, 0.0F).endVertex();
            compositeGeometryStarted = true;
        }
        maskVertexCount++;
        effectVertexCount++;
    }

    public void recordMaskVertex(float x, float y, float z, float u, float v) {
        recordMaskVertex(x, y, z);
    }

    public void finishCapture() {
        if (blurBuilder == null) {
            return;
        }

        try {
            BufferBuilder.RenderedBuffer mask = blurBuilder.end();
            blurBuilder = null;
            if (maskVertexCount >= 4 && maskVertexCount % 4 == 0) blurGeometry = mask;
            else mask.release();
            if (effectBuilder != null) {
                BufferBuilder.RenderedBuffer effect = effectBuilder.end();
                effectBuilder = null;
                if (effectVertexCount >= 4) effectGeometry = effect;
                else effect.release();
            }
            if (blurGeometry != null) renderMask();
        } catch (RuntimeException | Error failure) {
            restoreCaptureState();
            resetBatchState();
            throw failure;
        } finally {
            maskVertexCount = 0;
            effectVertexCount = 0;
            compositeGeometryStarted = false;
            restoreCaptureState();
        }
    }

    private void applyPending(CEShaderContext context) {
        RenderTarget source = context.source();
        RenderTarget target = context.target();
        if (effectGeometry == null || particleShader == null || sceneTarget == null
                || currentTarget == null || maskTarget == null) {
            resetBatchState();
            return;
        }

        CEShaderManager.RenderState state = CEShaderManager.RenderState.capture();

        try {
            // 光影的 G-buffer 已在最终合成后输出到 context.source；捕获阶段的主颜色不是完整场景。
            CEShaderManager.copy(source, sceneTarget);
            target.bindWrite(false);
            GL11C.glDrawBuffer(GL30C.GL_COLOR_ATTACHMENT0);
            RenderSystem.viewport(0, 0, target.width, target.height);

            RenderSystem.disableDepthTest();
            RenderSystem.disableBlend();
            RenderSystem.disableCull();
            RenderSystem.disableColorLogicOp();
            RenderSystem.disableScissor();
            RenderSystem.colorMask(true, true, true, true);
            GL11C.glDisable(GL11C.GL_STENCIL_TEST);
            RenderSystem.depthMask(false);
            RenderSystem.setShaderTexture(0, currentTarget.getColorTextureId());
            RenderSystem.setShaderTexture(1, sceneTarget.getColorTextureId());
            RenderSystem.setShaderTexture(2, maskTarget.getColorTextureId());
            RenderSystem.setShaderTexture(3, source.getColorTextureId());
            particleShader.setSampler("ParticleSampler", currentTarget.getColorTextureId());
            particleShader.setSampler("SceneSampler", sceneTarget.getColorTextureId());
            particleShader.setSampler("MaskSampler", maskTarget.getColorTextureId());
            particleShader.setSampler("SourceSampler", source.getColorTextureId());
            configureShader(context);
            RenderSystem.setShader(() -> particleShader);
            BufferBuilder.RenderedBuffer submitted = effectGeometry;
            effectGeometry = null;
            // 合成四边形本身已经是裁剪坐标，不应再次应用世界透视矩阵。
            CEShaderBuffers.drawWithShader(submitted, new Matrix4f(), new Matrix4f(), particleShader);
        } finally {
            try {
                particleShader.clear();
            } finally {
                state.restore();
                resetBatchState();
            }
        }
    }

    @Override
    public void resetFrame() {
        if (captureStarted) restoreCaptureState();
        resetBatchState();
    }

    @Override
    public void reload() {
        resetFrame();
        CEShaderManager.RenderState state = CEShaderManager.RenderState.capture();
        try {
            destroyTargets();
        } finally {
            Minecraft.getInstance().getMainRenderTarget().bindWrite(false);
            state.restore();
        }
    }

    @Override
    public void close() {
        reload();
        particleShader = null;
    }

    protected void configureShader(CEShaderContext context) {
    }

    protected final void setShaderSampler(String samplerName, int textureId) {
        if (particleShader != null) {
            particleShader.setSampler(samplerName, textureId);
        }
    }

    private void resetBatchState() {
        if (blurBuilder != null) blurBuilder.end().release();
        if (effectBuilder != null) effectBuilder.end().release();
        if (blurGeometry != null) blurGeometry.release();
        if (effectGeometry != null) effectGeometry.release();
        blurBuilder = null;
        effectBuilder = null;
        blurGeometry = null;
        effectGeometry = null;
        maskVertexCount = 0;
        effectVertexCount = 0;
        compositeGeometryStarted = false;
        captureStarted = false;
        captured = false;
    }

    private void restoreCaptureState() {
        if (!captureStarted) {
            return;
        }
        captureStarted = false;
        // 先恢复场景目标的绑定通知，再还原实际帧缓冲及光影的全部颜色输出。
        captureSourceTarget.bindWrite(false);
        captureState.restore();
        captureState = null;
    }

    private boolean ensureTargets(int width, int height) {
        if (width <= 0 || height <= 0) {
            return false;
        }
        if (sceneTarget != null && currentTarget != null && maskTarget != null
                && sceneTarget.width == width && sceneTarget.height == height
                && currentTarget.isStencilEnabled() == CEShaderManager.getFrameSource().isStencilEnabled()) {
            return true;
        }

        destroyTargets();
        if (effectGeometry != null) effectGeometry.release();
        effectGeometry = null;
        captured = false;
        sceneTarget = new TextureTarget(width, height, false, false);
        sceneTarget.setFilterMode(GL11C.GL_LINEAR);
        currentTarget = new TextureTarget(width, height, true, false);
        if (CEShaderManager.getFrameSource().isStencilEnabled()) currentTarget.enableStencil();
        currentTarget.setFilterMode(GL11C.GL_LINEAR);
        currentTarget.setClearColor(0.0F, 0.0F, 0.0F, 0.0F);
        maskTarget = new TextureTarget(width, height, false, false);
        maskTarget.setFilterMode(GL11C.GL_NEAREST);
        maskTarget.setClearColor(0.0F, 0.0F, 0.0F, 0.0F);
        return true;
    }

    private void destroyTargets() {
        if (sceneTarget != null) {
            sceneTarget.destroyBuffers();
        }
        if (currentTarget != null) {
            currentTarget.destroyBuffers();
        }
        if (maskTarget != null) {
            maskTarget.destroyBuffers();
        }
        sceneTarget = null;
        currentTarget = null;
        maskTarget = null;
    }

    private void renderMask() {
        CEShaderManager.RenderState previous = CEShaderManager.RenderState.capture();
        try {
            maskTarget.bindWrite(false);
            RenderSystem.viewport(0, 0, maskTarget.width, maskTarget.height);
            RenderSystem.disableBlend();
            RenderSystem.disableDepthTest();
            RenderSystem.disableCull();
            RenderSystem.disableScissor();
            RenderSystem.disableColorLogicOp();
            GL11C.glDisable(GL11C.GL_STENCIL_TEST);
            RenderSystem.colorMask(true, true, true, true);
            RenderSystem.depthMask(false);
            RenderSystem.setShaderColor(1F, 1F, 1F, 1F);
            RenderSystem.setShader(() -> CEClientShaders.particleMask);
            BufferBuilder.RenderedBuffer submitted = blurGeometry;
            blurGeometry = null;
            CEShaderBuffers.drawWithShader(submitted, captureModelView, captureProjection, CEClientShaders.particleMask);
        } finally {
            previous.restore();
        }
    }
}
