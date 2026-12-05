package net.shelmarow.combat_evolution.client.shader;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import org.lwjgl.opengl.GL11C;
import org.lwjgl.opengl.GL13C;

@OnlyIn(Dist.CLIENT)
public abstract class CECapturedShaderEffect extends CEFullscreenShaderEffect {
    private TextureTarget captureTarget;
    private RenderTarget captureSource;
    private CEShaderManager.RenderState state;
    private boolean captured;
    private boolean capturing;

    protected CECapturedShaderEffect(ResourceLocation id, int priority) {
        super(id, priority);
    }

    @Override
    public void resetFrame() {
        if (capturing) endParticleCapture();
        captured = false;
    }

    @Override
    public final boolean isActive() {
        return captured && captureTarget != null;
    }

    protected final int capturedTexture() {
        return captureTarget.getColorTextureId();
    }

    @Override
    public final void beginParticleCapture() {
        if (capturing) throw new IllegalStateException("重复开启着色器捕获: " + id());
        state = CEShaderManager.RenderState.capture();
        int activeTexture = GL11C.glGetInteger(GL13C.GL_ACTIVE_TEXTURE);
        int texture = GL11C.glGetInteger(GL11C.GL_TEXTURE_BINDING_2D);
        captureSource = CEShaderManager.getFrameSource();
        capturing = true;
        try {
            RenderSystem.disableScissor();
            RenderSystem.disableColorLogicOp();
            GL11C.glDisable(GL11C.GL_STENCIL_TEST);
            RenderSystem.colorMask(true, true, true, true);
            RenderSystem.depthMask(true);
            if (captureTarget == null || captureTarget.width != captureSource.width
                    || captureTarget.height != captureSource.height
                    || captureTarget.isStencilEnabled() != captureSource.isStencilEnabled()) {
                if (captureTarget != null) captureTarget.destroyBuffers();
                captureTarget = new TextureTarget(captureSource.width, captureSource.height, true, Minecraft.ON_OSX);
                // Forge 的模板目标使用深度模板格式，普通深度附件不能与其进行深度 blit。
                if (captureSource.isStencilEnabled()) captureTarget.enableStencil();
                captureTarget.setFilterMode(GL11C.GL_LINEAR);
                captureTarget.setClearColor(0F, 0F, 0F, 0F);
                captured = false;
            }
            if (!captured) {
                captureTarget.clear(Minecraft.ON_OSX);
                captured = true;
            }
            // 在实际绘制时复制场景深度；粒子由统一队列延后提交。
            captureTarget.copyDepthFrom(captureSource);
            RenderSystem.activeTexture(activeTexture);
            RenderSystem.bindTexture(texture);
            captureTarget.bindWrite(true);
            RenderSystem.depthMask(false);
        } catch (RuntimeException | Error failure) {
            endParticleCapture();
            captured = false;
            throw failure;
        }
    }

    @Override
    public final void endParticleCapture() {
        if (!capturing) return;
        capturing = false;
        // 先通知光影恢复场景目标，再恢复实际帧缓冲及全部颜色输出。
        captureSource.bindWrite(false);
        state.restore();
        state = null;
    }

    @Override
    public void close() {
        resetFrame();
        CEShaderManager.RenderState previous = CEShaderManager.RenderState.capture();
        try {
            super.close();
            if (captureTarget != null) captureTarget.destroyBuffers();
            captureTarget = null;
            captureSource = null;
            captured = false;
        } finally {
            Minecraft.getInstance().getMainRenderTarget().bindWrite(false);
            previous.restore();
        }
    }
}
