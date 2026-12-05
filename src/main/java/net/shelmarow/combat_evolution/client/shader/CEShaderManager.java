package net.shelmarow.combat_evolution.client.shader;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferUploader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import net.shelmarow.combat_evolution.CombatEvolution;
import net.shelmarow.combat_evolution.client.shader.effects.ExecutionShaderEffect;
import net.shelmarow.combat_evolution.config.CEClientConfig;
import net.shelmarow.combat_evolution.mixins.client.BlendModeAccessor;
import org.lwjgl.opengl.GL11C;
import org.lwjgl.opengl.GL13C;
import org.lwjgl.opengl.GL14C;
import org.lwjgl.opengl.GL15C;
import org.lwjgl.opengl.GL20C;
import org.lwjgl.opengl.GL30C;
import org.lwjgl.opengl.GL40C;
import org.lwjgl.opengl.GL;
import org.lwjgl.opengl.ARBDrawBuffersBlend;
import org.lwjgl.BufferUtils;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Set;
import java.nio.ByteBuffer;
import java.nio.FloatBuffer;
import java.util.function.BooleanSupplier;
import org.joml.Matrix4f;
import org.joml.Matrix3f;
import com.mojang.blaze3d.vertex.VertexSorting;

@OnlyIn(Dist.CLIENT)
public final class CEShaderManager {
    private static final int GL_BLEND_COLOR = 0x8005;
    private static final int RESTORED_TEXTURE_SLOTS = 12;
    @FunctionalInterface
    public interface Effect {
        void render(int tick, float partialTick, RenderTarget source, RenderTarget target);
    }

    private static final Map<ResourceLocation, CEShaderEffect> EFFECTS = new LinkedHashMap<>();
    private static final Map<ResourceLocation, TextureTarget> EFFECT_TARGETS = new LinkedHashMap<>();
    private static final Set<CEShaderEffect> FAILED_EFFECTS = Collections.newSetFromMap(new IdentityHashMap<>());
    private static TextureTarget pipelineSource;
    private static int pipelineWidth;
    private static int pipelineHeight;
    private static boolean frameActive;
    private static boolean particlePhase;

    static {
        register(ExecutionShaderEffect.INSTANCE);
    }

    private CEShaderManager() {
    }

    public static void register(ResourceLocation id, int priority, Effect effect) {
        register(id, priority, () -> true, effect);
    }

    public static void register(ResourceLocation id, int priority,
                                BooleanSupplier active, Effect effect) {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(active, "active");
        Objects.requireNonNull(effect, "effect");
        register(new CEShaderEffect(id, priority) {
            @Override
            public boolean isActive() {
                return active.getAsBoolean();
            }

            @Override
            public void render(CEShaderContext context) {
                effect.render(
                        context.tick(), context.partialTick(),
                        context.source(), context.target()
                );
            }
        });
    }

    public static void register(CEShaderEffect effect) {
        Objects.requireNonNull(effect, "effect");
        CEShaderEffect previous = EFFECTS.put(effect.id(), effect);
        if (previous != null && previous != effect) {
            CEDeferredParticleRenderType.discard(previous);
            CEDeferredEntityRenderType.discard(previous);
            closeEffect(previous);
        }
        FAILED_EFFECTS.remove(effect);
    }

    public static boolean unregister(ResourceLocation id) {
        CEShaderEffect removedEffect = EFFECTS.remove(id);
        if (removedEffect != null) {
            CEDeferredParticleRenderType.discard(removedEffect);
            CEDeferredEntityRenderType.discard(removedEffect);
            closeEffect(removedEffect);
        }
        TextureTarget target = EFFECT_TARGETS.remove(id);
        if (target != null) {
            RenderState state = RenderState.capture();
            try {
                target.destroyBuffers();
            } finally {
                Minecraft.getInstance().getMainRenderTarget().bindWrite(false);
                state.restore();
            }
        }
        return removedEffect != null;
    }

    public static void beginFrame() {
        frameActive = isEnabled();
        particlePhase = frameActive;
    }

    public static void finishParticlePhase() {
        particlePhase = false;
    }

    public static boolean isParticlePhase() {
        return isEnabled() && frameActive && particlePhase;
    }

    public static boolean isEnabled() {
        return CEClientConfig.ENABLE_SHADER_RENDERING.get();
    }

    static boolean isAvailable(CEShaderEffect effect) {
        return !FAILED_EFFECTS.contains(effect);
    }

    static boolean shouldCapture(CEShaderEffect effect) {
        return isEnabled() || effect.rendersWhenDisabled();
    }

    public static RenderTarget getFrameSource() {
        return Minecraft.getInstance().getMainRenderTarget();
    }

    static void resetFrame() {
        for (CEShaderEffect effect : new ArrayList<>(EFFECTS.values())) {
            if (!isAvailable(effect)) continue;
            try {
                effect.resetFrame();
            } catch (RuntimeException exception) {
                failEffect(effect, "frame reset", exception);
            }
        }
    }

    public static void reload() {
        CEDeferredParticleRenderType.clearPending();
        CEDeferredEntityRenderType.clearPending();
        RenderState state = RenderState.capture();
        try {
            // 一次重载允许故障效果重试；每个回调独立处理，不能阻止公共资源回收。
            FAILED_EFFECTS.clear();
            resetFrame();
            for (CEShaderEffect effect : new ArrayList<>(EFFECTS.values())) {
                try {
                    effect.reload();
                } catch (RuntimeException exception) {
                    failEffect(effect, "reload", exception);
                }
            }
        } finally {
            try {
                CEShaderBuffers.close();
            } finally {
                try {
                    destroyTargets();
                } finally {
                    Minecraft.getInstance().getMainRenderTarget().bindWrite(false);
                    state.restore();
                    frameActive = false;
                    particlePhase = false;
                }
            }
        }
    }

    private static void failEffect(CEShaderEffect effect, String operation, RuntimeException exception) {
        FAILED_EFFECTS.add(effect);
        CEDeferredParticleRenderType.discard(effect);
        CEDeferredEntityRenderType.discard(effect);
        CombatEvolution.LOGGER.error("Shader effect {} {} failed; disabled until reload", effect.id(), operation, exception);
    }

    private static void closeEffect(CEShaderEffect effect) {
        try {
            effect.close();
        } catch (RuntimeException exception) {
            CombatEvolution.LOGGER.error("Shader effect {} close failed", effect.id(), exception);
        } finally {
            FAILED_EFFECTS.remove(effect);
        }
    }

    public static void render(int tick, float partialTick) {
        List<CEShaderEffect> effects = new ArrayList<>(EFFECTS.values());
        effects.removeIf(effect -> !isAvailable(effect)
                || (!isEnabled() && !effect.rendersWhenDisabled()) || !isActive(effect));
        if (effects.isEmpty()) {
            frameActive = false;
            particlePhase = false;
            return;
        }

        Minecraft minecraft = Minecraft.getInstance();
        RenderTarget mainTarget = minecraft.getMainRenderTarget();
        // 此时 Fabulous 的透明分层已合成到主目标，不能用单独的粒子层覆盖整个场景。
        RenderTarget inputTarget = mainTarget;
        effects.sort(Comparator
                .comparingInt(CEShaderEffect::priority)
                .thenComparing(effect -> effect.id().toString()));

        int width = mainTarget.width;
        int height = mainTarget.height;
        RenderState frameState = RenderState.capture();
        try {
            if (!ensureTargets(width, height, effects)) return;
            GlStateManager._disableScissorTest();
            RenderSystem.colorMask(true, true, true, true);
            copyFramebuffer(
                    inputTarget.frameBufferId,
                    GL30C.GL_COLOR_ATTACHMENT0,
                    pipelineSource.frameBufferId,
                    GL30C.GL_COLOR_ATTACHMENT0,
                    inputTarget.width,
                    inputTarget.height,
                    width,
                    height
            );

            RenderTarget source = pipelineSource;
            for (CEShaderEffect registered : effects) {
                TextureTarget target = EFFECT_TARGETS.get(registered.id());
                copyFramebuffer(
                        source.frameBufferId,
                        GL30C.GL_COLOR_ATTACHMENT0,
                        target.frameBufferId,
                        GL30C.GL_COLOR_ATTACHMENT0,
                        width,
                        height,
                        width,
                        height
                );

                RenderState state = RenderState.capture();
                try {
                    registered.render(new CEShaderContext(tick, partialTick, source, target));
                    source = target;
                } catch (RuntimeException exception) {
                    CombatEvolution.LOGGER.error("Shader effect {} failed", registered.id(), exception);
                } finally {
                    state.restore();
                }
            }

            copyFramebuffer(
                    source.frameBufferId,
                    GL30C.GL_COLOR_ATTACHMENT0,
                    mainTarget.frameBufferId,
                    GL30C.GL_COLOR_ATTACHMENT0,
                    width,
                    height,
                    mainTarget.width,
                    mainTarget.height
            );
        } finally {
            mainTarget.bindWrite(false);
            frameState.restore();
            frameActive = false;
            particlePhase = false;
        }
    }

    private static boolean isActive(CEShaderEffect effect) {
        try {
            return effect.isActive();
        } catch (RuntimeException exception) {
            CombatEvolution.LOGGER.error("Shader effect {} activity check failed", effect.id(), exception);
            return false;
        }
    }

    private static boolean ensureTargets(int width, int height, List<CEShaderEffect> effects) {
        if (width <= 0 || height <= 0) {
            return false;
        }
        if (pipelineSource == null || pipelineWidth != width || pipelineHeight != height) {
            destroyTargets();
            pipelineWidth = width;
            pipelineHeight = height;
            pipelineSource = createTarget(width, height);
        }

        for (CEShaderEffect effect : effects) {
            TextureTarget target = EFFECT_TARGETS.get(effect.id());
            if (target == null || target.width != width || target.height != height) {
                if (target != null) {
                    target.destroyBuffers();
                }
                EFFECT_TARGETS.put(effect.id(), createTarget(width, height));
            }
        }
        EFFECT_TARGETS.entrySet().removeIf(entry -> {
            boolean keep = effects.stream().anyMatch(effect -> effect.id().equals(entry.getKey()));
            if (!keep) {
                entry.getValue().destroyBuffers();
            }
            return !keep;
        });
        return true;
    }

    private static TextureTarget createTarget(int width, int height) {
        TextureTarget target = new TextureTarget(width, height, false, Minecraft.ON_OSX);
        target.setFilterMode(GL11C.GL_LINEAR);
        return target;
    }

    private static void destroyTargets() {
        if (pipelineSource != null) {
            pipelineSource.destroyBuffers();
            pipelineSource = null;
        }
        for (TextureTarget target : EFFECT_TARGETS.values()) {
            target.destroyBuffers();
        }
        EFFECT_TARGETS.clear();
    }

    static void copyFramebuffer(int sourceFramebuffer, int sourceReadBuffer,
                                int destinationFramebuffer, int destinationDrawBuffer,
                                int sourceWidth, int sourceHeight,
                                int destinationWidth, int destinationHeight) {
        CEFramebufferState previousFramebuffer = CEFramebufferState.capture();
        boolean previousScissor = GL11C.glIsEnabled(GL11C.GL_SCISSOR_TEST);
        int[] previousScissorBox = new int[4];
        GL11C.glGetIntegerv(GL11C.GL_SCISSOR_BOX, previousScissorBox);
        boolean[] previousColorMask = new boolean[4];
        ByteBuffer colorMaskBuffer = BufferUtils.createByteBuffer(4);
        GL11C.glGetBooleanv(GL11C.GL_COLOR_WRITEMASK, colorMaskBuffer);
        for (int index = 0; index < previousColorMask.length; index++) {
            previousColorMask[index] = colorMaskBuffer.get(index) != 0;
        }

        try {
            GlStateManager._disableScissorTest();
            RenderSystem.colorMask(true, true, true, true);
            GlStateManager._glBindFramebuffer(GL30C.GL_READ_FRAMEBUFFER, sourceFramebuffer);
            GL11C.glReadBuffer(sourceReadBuffer);
            GlStateManager._glBindFramebuffer(GL30C.GL_DRAW_FRAMEBUFFER, destinationFramebuffer);
            GL11C.glDrawBuffer(destinationDrawBuffer);
            GlStateManager._glBlitFrameBuffer(
                    0, 0, sourceWidth, sourceHeight,
                    0, 0, destinationWidth, destinationHeight,
                    GL11C.GL_COLOR_BUFFER_BIT,
                    GL11C.GL_NEAREST
            );
        } finally {
            previousFramebuffer.restore();
            RenderSystem.colorMask(previousColorMask[0], previousColorMask[1], previousColorMask[2], previousColorMask[3]);
            if (previousScissor) {
                GlStateManager._enableScissorTest();
            } else {
                GlStateManager._disableScissorTest();
            }
            GlStateManager._scissorBox(previousScissorBox[0], previousScissorBox[1], previousScissorBox[2], previousScissorBox[3]);
        }
    }

    public static void copy(RenderTarget source, RenderTarget destination) {
        Objects.requireNonNull(source, "source");
        Objects.requireNonNull(destination, "destination");
        copyFramebuffer(
                source.frameBufferId,
                GL30C.GL_COLOR_ATTACHMENT0,
                destination.frameBufferId,
                GL30C.GL_COLOR_ATTACHMENT0,
                source.width,
                source.height,
                destination.width,
                destination.height
        );
    }

    static final class RenderState {
        private final CEFramebufferState framebuffer;
        private final int[] viewport = new int[4];
        private final int activeTexture;
        private final int[] shaderTextures = new int[RESTORED_TEXTURE_SLOTS];
        private final int[] boundTextures = new int[RESTORED_TEXTURE_SLOTS];
        private final int currentProgram;
        private final ShaderInstance currentShader;
        private final int vertexArray;
        private final int arrayBuffer;
        private final int elementArrayBuffer;
        private final boolean depthTest;
        private final int depthFunc;
        private final boolean blend;
        private final int blendSrcRgb;
        private final int blendDstRgb;
        private final int blendSrcAlpha;
        private final int blendDstAlpha;
        private final int blendEquationRgb;
        private final int blendEquationAlpha;
        private final float[] blendColor = new float[4];
        private final boolean indexedBlend = GL.getCapabilities().OpenGL40 || GL.getCapabilities().GL_ARB_draw_buffers_blend;
        private final int[][] attachmentBlend;
        private final boolean[][] attachmentColorMask;
        private final int[] backStencil = new int[7];
        private final boolean cull;
        private final boolean stencil;
        private final boolean depthMask;
        private final boolean[] colorMask = new boolean[4];
        private final boolean scissor;
        private final int[] scissorBox = new int[4];
        private final boolean polygonOffsetFill;
        private final float polygonOffsetFactor;
        private final float polygonOffsetUnits;
        private final int stencilFunc;
        private final int stencilRef;
        private final int stencilValueMask;
        private final int stencilWriteMask;
        private final int stencilFail;
        private final int stencilDepthFail;
        private final int stencilDepthPass;
        private final float[] shaderColor;
        private final float lineWidth;
        private final boolean logicOp;
        private final int logicOpMode;
        private final float[] depthRange = new float[2];
        private final float[] clearColor = new float[4];
        private final Matrix4f projection = new Matrix4f(RenderSystem.getProjectionMatrix());
        private final Matrix4f modelView = new Matrix4f(RenderSystem.getModelViewMatrix());
        private final Matrix4f modelViewPose = new Matrix4f(RenderSystem.getModelViewStack().last().pose());
        private final Matrix3f modelViewNormal = new Matrix3f(RenderSystem.getModelViewStack().last().normal());
        private final Matrix4f textureMatrix = new Matrix4f(RenderSystem.getTextureMatrix());
        private final VertexSorting sorting = RenderSystem.getVertexSorting();

        private RenderState() {
            framebuffer = CEFramebufferState.capture();
            GL11C.glGetFloatv(GL11C.GL_COLOR_CLEAR_VALUE, clearColor);
            GL11C.glGetIntegerv(GL11C.GL_VIEWPORT, viewport);

            activeTexture = GL11C.glGetInteger(GL13C.GL_ACTIVE_TEXTURE);
            for (int unit = 0; unit < shaderTextures.length; unit++) {
                shaderTextures[unit] = RenderSystem.getShaderTexture(unit);
                boundTextures[unit] = getTextureBinding(GL13C.GL_TEXTURE0 + unit);
            }
            GL13C.glActiveTexture(activeTexture);

            currentProgram = GL11C.glGetInteger(GL20C.GL_CURRENT_PROGRAM);
            currentShader = RenderSystem.getShader();
            vertexArray = GL30C.glGetInteger(GL30C.GL_VERTEX_ARRAY_BINDING);
            arrayBuffer = GL11C.glGetInteger(GL15C.GL_ARRAY_BUFFER_BINDING);
            elementArrayBuffer = GL11C.glGetInteger(GL15C.GL_ELEMENT_ARRAY_BUFFER_BINDING);
            depthTest = GL11C.glIsEnabled(GL11C.GL_DEPTH_TEST);
            depthFunc = GL11C.glGetInteger(GL11C.GL_DEPTH_FUNC);
            blend = GL11C.glIsEnabled(GL11C.GL_BLEND);
            blendSrcRgb = GL11C.glGetInteger(GL14C.GL_BLEND_SRC_RGB);
            blendDstRgb = GL11C.glGetInteger(GL14C.GL_BLEND_DST_RGB);
            blendSrcAlpha = GL11C.glGetInteger(GL14C.GL_BLEND_SRC_ALPHA);
            blendDstAlpha = GL11C.glGetInteger(GL14C.GL_BLEND_DST_ALPHA);
            blendEquationRgb = GL11C.glGetInteger(GL20C.GL_BLEND_EQUATION_RGB);
            blendEquationAlpha = GL11C.glGetInteger(GL20C.GL_BLEND_EQUATION_ALPHA);
            FloatBuffer blendColorBuffer = BufferUtils.createFloatBuffer(4);
            GL11C.glGetFloatv(GL_BLEND_COLOR, blendColorBuffer);
            for (int index = 0; index < blendColor.length; index++) {
                blendColor[index] = blendColorBuffer.get(index);
            }
            cull = GL11C.glIsEnabled(GL11C.GL_CULL_FACE);
            stencil = GL11C.glIsEnabled(GL11C.GL_STENCIL_TEST);
            depthMask = GL11C.glGetBoolean(GL11C.GL_DEPTH_WRITEMASK);
            ByteBuffer colorMaskBuffer = BufferUtils.createByteBuffer(4);
            GL11C.glGetBooleanv(GL11C.GL_COLOR_WRITEMASK, colorMaskBuffer);
            for (int index = 0; index < colorMask.length; index++) {
                colorMask[index] = colorMaskBuffer.get(index) != 0;
            }
            int attachments = GL11C.glGetInteger(GL20C.GL_MAX_DRAW_BUFFERS);
            attachmentBlend = new int[attachments][];
            attachmentColorMask = new boolean[attachments][4];
            for (int index = 0; index < attachments; index++) {
                attachmentBlend[index] = new int[] {
                        GL30C.glIsEnabledi(GL11C.GL_BLEND, index) ? 1 : 0,
                        indexedBlend ? GL30C.glGetIntegeri(GL14C.GL_BLEND_SRC_RGB, index) : blendSrcRgb,
                        indexedBlend ? GL30C.glGetIntegeri(GL14C.GL_BLEND_DST_RGB, index) : blendDstRgb,
                        indexedBlend ? GL30C.glGetIntegeri(GL14C.GL_BLEND_SRC_ALPHA, index) : blendSrcAlpha,
                        indexedBlend ? GL30C.glGetIntegeri(GL14C.GL_BLEND_DST_ALPHA, index) : blendDstAlpha,
                        indexedBlend ? GL30C.glGetIntegeri(GL20C.GL_BLEND_EQUATION_RGB, index) : blendEquationRgb,
                        indexedBlend ? GL30C.glGetIntegeri(GL20C.GL_BLEND_EQUATION_ALPHA, index) : blendEquationAlpha
                };
                colorMaskBuffer.clear();
                GL30C.glGetBooleani_v(GL11C.GL_COLOR_WRITEMASK, index, colorMaskBuffer);
                for (int channel = 0; channel < 4; channel++) attachmentColorMask[index][channel] = colorMaskBuffer.get(channel) != 0;
            }
            scissor = GL11C.glIsEnabled(GL11C.GL_SCISSOR_TEST);
            GL11C.glGetIntegerv(GL11C.GL_SCISSOR_BOX, scissorBox);
            polygonOffsetFill = GL11C.glIsEnabled(GL11C.GL_POLYGON_OFFSET_FILL);
            polygonOffsetFactor = GL11C.glGetFloat(GL11C.GL_POLYGON_OFFSET_FACTOR);
            polygonOffsetUnits = GL11C.glGetFloat(GL11C.GL_POLYGON_OFFSET_UNITS);
            stencilFunc = GL11C.glGetInteger(GL11C.GL_STENCIL_FUNC);
            stencilRef = GL11C.glGetInteger(GL11C.GL_STENCIL_REF);
            stencilValueMask = GL11C.glGetInteger(GL11C.GL_STENCIL_VALUE_MASK);
            stencilWriteMask = GL11C.glGetInteger(GL11C.GL_STENCIL_WRITEMASK);
            stencilFail = GL11C.glGetInteger(GL11C.GL_STENCIL_FAIL);
            stencilDepthFail = GL11C.glGetInteger(GL11C.GL_STENCIL_PASS_DEPTH_FAIL);
            stencilDepthPass = GL11C.glGetInteger(GL11C.GL_STENCIL_PASS_DEPTH_PASS);
            int[] backNames = {GL20C.GL_STENCIL_BACK_FUNC, GL20C.GL_STENCIL_BACK_REF,
                    GL20C.GL_STENCIL_BACK_VALUE_MASK, GL20C.GL_STENCIL_BACK_WRITEMASK,
                    GL20C.GL_STENCIL_BACK_FAIL, GL20C.GL_STENCIL_BACK_PASS_DEPTH_FAIL,
                    GL20C.GL_STENCIL_BACK_PASS_DEPTH_PASS};
            for (int index = 0; index < backNames.length; index++) backStencil[index] = GL11C.glGetInteger(backNames[index]);
            shaderColor = RenderSystem.getShaderColor().clone();
            lineWidth = RenderSystem.getShaderLineWidth();
            logicOp = GL11C.glIsEnabled(GL11C.GL_COLOR_LOGIC_OP);
            logicOpMode = GL11C.glGetInteger(GL11C.GL_LOGIC_OP_MODE);
            FloatBuffer depthRangeBuffer = BufferUtils.createFloatBuffer(2);
            GL11C.glGetFloatv(GL11C.GL_DEPTH_RANGE, depthRangeBuffer);
            for (int index = 0; index < depthRange.length; index++) {
                depthRange[index] = depthRangeBuffer.get(index);
            }
        }

        static RenderState capture() {
            return new RenderState();
        }

        void restore() {
            framebuffer.restore();
            RenderSystem.viewport(viewport[0], viewport[1], viewport[2], viewport[3]);
            RenderSystem.clearColor(clearColor[0], clearColor[1], clearColor[2], clearColor[3]);
            RenderSystem.setProjectionMatrix(new Matrix4f(projection), sorting);
            RenderSystem.getModelViewStack().last().pose().set(modelViewPose);
            RenderSystem.getModelViewStack().last().normal().set(modelViewNormal);
            RenderSystem.applyModelViewMatrix();
            RenderSystem.getModelViewMatrix().set(modelView);
            RenderSystem.setTextureMatrix(new Matrix4f(textureMatrix));

            for (int unit = 0; unit < shaderTextures.length; unit++) {
                RenderSystem.activeTexture(GL13C.GL_TEXTURE0 + unit);
                RenderSystem.bindTexture(boundTextures[unit]);
                RenderSystem.setShaderTexture(unit, shaderTextures[unit]);
            }
            RenderSystem.activeTexture(activeTexture);

            RenderSystem.setShader(() -> currentShader);
            GlStateManager._glUseProgram(currentProgram);
            setEnabled(GL11C.GL_DEPTH_TEST, depthTest);
            RenderSystem.depthFunc(depthFunc);
            setEnabled(GL11C.GL_BLEND, blend);
            RenderSystem.blendFuncSeparate(blendSrcRgb, blendDstRgb, blendSrcAlpha, blendDstAlpha);
            GL20C.glBlendEquationSeparate(blendEquationRgb, blendEquationAlpha);
            GL14C.glBlendColor(blendColor[0], blendColor[1], blendColor[2], blendColor[3]);
            // 原版效果额外缓存混合模式；恢复底层状态后必须让下一次效果重新应用。
            BlendModeAccessor.combatEvolution$setLastApplied(null);
            setEnabled(GL11C.GL_CULL_FACE, cull);
            setEnabled(GL11C.GL_STENCIL_TEST, stencil);
            RenderSystem.depthMask(depthMask);
            RenderSystem.colorMask(colorMask[0], colorMask[1], colorMask[2], colorMask[3]);
            // 先同步游戏的全局缓存，再还原光影各颜色附件独立的状态。
            for (int index = 0; index < attachmentBlend.length; index++) {
                int[] saved = attachmentBlend[index];
                if (saved[0] != 0) GL30C.glEnablei(GL11C.GL_BLEND, index);
                else GL30C.glDisablei(GL11C.GL_BLEND, index);
                if (indexedBlend) {
                    if (GL.getCapabilities().OpenGL40) {
                        GL40C.glBlendFuncSeparatei(index, saved[1], saved[2], saved[3], saved[4]);
                        GL40C.glBlendEquationSeparatei(index, saved[5], saved[6]);
                    } else {
                        ARBDrawBuffersBlend.glBlendFuncSeparateiARB(index, saved[1], saved[2], saved[3], saved[4]);
                        ARBDrawBuffersBlend.glBlendEquationSeparateiARB(index, saved[5], saved[6]);
                    }
                }
                boolean[] mask = attachmentColorMask[index];
                GL30C.glColorMaski(index, mask[0], mask[1], mask[2], mask[3]);
            }
            setEnabled(GL11C.GL_SCISSOR_TEST, scissor);
            GlStateManager._scissorBox(scissorBox[0], scissorBox[1], scissorBox[2], scissorBox[3]);
            setEnabled(GL11C.GL_POLYGON_OFFSET_FILL, polygonOffsetFill);
            RenderSystem.polygonOffset(polygonOffsetFactor, polygonOffsetUnits);
            GlStateManager._stencilFunc(stencilFunc, stencilRef, stencilValueMask);
            GlStateManager._stencilMask(stencilWriteMask);
            GlStateManager._stencilOp(stencilFail, stencilDepthFail, stencilDepthPass);
            GL20C.glStencilFuncSeparate(GL11C.GL_FRONT, stencilFunc, stencilRef, stencilValueMask);
            GL20C.glStencilMaskSeparate(GL11C.GL_FRONT, stencilWriteMask);
            GL20C.glStencilOpSeparate(GL11C.GL_FRONT, stencilFail, stencilDepthFail, stencilDepthPass);
            GL20C.glStencilFuncSeparate(GL11C.GL_BACK, backStencil[0], backStencil[1], backStencil[2]);
            GL20C.glStencilMaskSeparate(GL11C.GL_BACK, backStencil[3]);
            GL20C.glStencilOpSeparate(GL11C.GL_BACK, backStencil[4], backStencil[5], backStencil[6]);
            RenderSystem.setShaderColor(shaderColor[0], shaderColor[1], shaderColor[2], shaderColor[3]);
            RenderSystem.lineWidth(lineWidth);
            setEnabled(GL11C.GL_COLOR_LOGIC_OP, logicOp);
            GlStateManager._logicOp(logicOpMode);
            GL11C.glDepthRange(depthRange[0], depthRange[1]);
            GL30C.glBindVertexArray(vertexArray);
            GL15C.glBindBuffer(GL15C.GL_ARRAY_BUFFER, arrayBuffer);
            if (vertexArray != 0) {
                GL15C.glBindBuffer(GL15C.GL_ELEMENT_ARRAY_BUFFER, elementArrayBuffer);
            }
            BufferUploader.invalidate();
        }

        private static int getTextureBinding(int textureUnit) {
            GL13C.glActiveTexture(textureUnit);
            return GL11C.glGetInteger(GL11C.GL_TEXTURE_BINDING_2D);
        }

        private static void setEnabled(int capability, boolean enabled) {
            // 同步更新游戏状态缓存，避免后续模型误判状态已经切换。
            switch (capability) {
                case GL11C.GL_DEPTH_TEST -> { if (enabled) RenderSystem.enableDepthTest(); else RenderSystem.disableDepthTest(); }
                case GL11C.GL_BLEND -> { if (enabled) RenderSystem.enableBlend(); else RenderSystem.disableBlend(); }
                case GL11C.GL_CULL_FACE -> { if (enabled) RenderSystem.enableCull(); else RenderSystem.disableCull(); }
                case GL11C.GL_SCISSOR_TEST -> { if (enabled) GlStateManager._enableScissorTest(); else GlStateManager._disableScissorTest(); }
                case GL11C.GL_POLYGON_OFFSET_FILL -> { if (enabled) RenderSystem.enablePolygonOffset(); else RenderSystem.disablePolygonOffset(); }
                case GL11C.GL_COLOR_LOGIC_OP -> { if (enabled) RenderSystem.enableColorLogicOp(); else RenderSystem.disableColorLogicOp(); }
                default -> { if (enabled) GL11C.glEnable(capability); else GL11C.glDisable(capability); }
            }
        }
    }
}
