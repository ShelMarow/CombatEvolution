package net.shelmarow.combat_evolution.client.shader;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import java.util.Collections;
import java.util.Set;
import java.util.WeakHashMap;
import net.minecraft.client.particle.ParticleRenderType;
import net.minecraft.client.renderer.texture.TextureManager;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.shelmarow.combat_evolution.CombatEvolution;
import org.joml.Matrix4f;

@Mod.EventBusSubscriber(modid = CombatEvolution.MOD_ID, value = Dist.CLIENT)
public abstract class CEDeferredParticleRenderType implements ParticleRenderType {
    private static final Set<CEDeferredParticleRenderType> BATCHES = Collections.newSetFromMap(new WeakHashMap<>());
    private final CEShaderEffect effect;
    private BufferBuilder.RenderedBuffer geometry;
    private final Matrix4f modelView = new Matrix4f();
    private final Matrix4f projection = new Matrix4f();

    protected CEDeferredParticleRenderType(CEShaderEffect effect) {
        this.effect = effect;
        BATCHES.add(this);
    }

    @SubscribeEvent
    public static void beginFrame(TickEvent.RenderTickEvent event) {
        if (event.phase == TickEvent.Phase.START) {
            clearPending();
        }
    }

    static void clearPending() {
        for (CEDeferredParticleRenderType batch : BATCHES) batch.release();
    }

    static void discard(CEShaderEffect effect) {
        for (CEDeferredParticleRenderType batch : BATCHES) {
            if (batch.effect == effect) batch.release();
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void drawParticles(RenderLevelStageEvent event) {
        // 主场景开始后不再保留阴影阶段提交的粒子。
        if (event.getStage() == RenderLevelStageEvent.Stage.AFTER_SOLID_BLOCKS) clearPending();
        if (event.getStage() == RenderLevelStageEvent.Stage.AFTER_PARTICLES) {
            for (CEDeferredParticleRenderType batch : BATCHES) batch.draw();
        }
    }

    @Override
    public final void begin(BufferBuilder builder, TextureManager textureManager) {
        builder.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.PARTICLE);
    }

    @Override
    public final void end(Tesselator tesselator) {
        // 光影可能重复提交同一批粒子，后续空批次不能覆盖主场景的有效数据。
        BufferBuilder.RenderedBuffer next = tesselator.getBuilder().end();
        if (next.isEmpty()) {
            next.release();
            return;
        }
        release();
        geometry = next;
        modelView.set(RenderSystem.getModelViewMatrix());
        projection.set(RenderSystem.getProjectionMatrix());
    }

    private void release() {
        if (geometry != null) geometry.release();
        geometry = null;
    }

    private void draw() {
        if (geometry == null) return;
        if (!CEShaderManager.isAvailable(effect) || geometry.isEmpty()) {
            release();
            return;
        }
        boolean capturing = CEShaderManager.shouldCapture(effect);
        boolean started = false;
        CEShaderManager.RenderState state = CEShaderManager.RenderState.capture();
        try {
            if (capturing) {
                effect.beginParticleCapture();
                started = true;
            }
            setupRenderState(capturing);
            // 粒子颜色和透明度来自顶点，不能继承其他绘制阶段留下的全局调色。
            RenderSystem.setShaderColor(1F, 1F, 1F, 1F);
            BufferBuilder.RenderedBuffer submitted = geometry;
            geometry = null;
            CEShaderBuffers.drawWithShader(submitted, modelView, projection, RenderSystem.getShader());
        } finally {
            release();
            try {
                if (started) effect.endParticleCapture();
            } finally {
                try {
                    clearRenderState();
                } finally {
                    state.restore();
                }
            }
        }
    }

    protected abstract void setupRenderState(boolean capturing);

    protected abstract void clearRenderState();
}
