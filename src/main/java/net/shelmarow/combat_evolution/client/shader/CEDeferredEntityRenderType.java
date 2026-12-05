package net.shelmarow.combat_evolution.client.shader;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.blaze3d.vertex.VertexSorting;
import com.mojang.blaze3d.vertex.VertexConsumer;
import java.util.ArrayDeque;
import java.util.Collections;
import java.util.Deque;
import java.util.Set;
import java.util.WeakHashMap;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.shelmarow.combat_evolution.CombatEvolution;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL11C;

@Mod.EventBusSubscriber(modid = CombatEvolution.MOD_ID, value = Dist.CLIENT)
public class CEDeferredEntityRenderType extends RenderType {
    private static final Set<CEDeferredEntityRenderType> TYPES = Collections.newSetFromMap(new WeakHashMap<>());
    private final CEShaderEffect effect;
    private final ResourceLocation texture;
    private final Deque<Batch> pending = new ArrayDeque<>();
    private final BufferBuilder ownedBuilder = new BufferBuilder(256);
    private BuildingBatch building;
    private CEShaderManager.RenderState drawState;
    private boolean captureStarted;
    private record Batch(BufferBuilder.RenderedBuffer geometry, Matrix4f modelView, Matrix4f projection,
                         float[] color) {}
    private record BuildingBatch(BufferBuilder builder, Matrix4f modelView, Matrix4f projection,
                                 float[] color, VertexSorting sorting) {}

    public CEDeferredEntityRenderType(CEShaderEffect effect, ResourceLocation texture) {
        super(effect.id().toString(), DefaultVertexFormat.NEW_ENTITY, VertexFormat.Mode.QUADS,
                256, false, true, () -> {}, () -> {});
        this.effect = effect;
        this.texture = texture;
        TYPES.add(this);
    }

    @SubscribeEvent
    public static void beginFrame(TickEvent.RenderTickEvent event) {
        if (event.phase == TickEvent.Phase.START) clearPending();
    }

    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void renderStage(RenderLevelStageEvent event) {
        // 主场景绘制实体之前，丢弃阴影等更早场景留下的几何数据。
        if (event.getStage() == RenderLevelStageEvent.Stage.AFTER_SOLID_BLOCKS) clearPending();
        if (event.getStage() == RenderLevelStageEvent.Stage.AFTER_PARTICLES) {
            for (CEDeferredEntityRenderType type : TYPES) type.draw();
        }
    }

    static void clearPending() {
        for (CEDeferredEntityRenderType type : TYPES) type.release();
    }

    static void discard(CEShaderEffect effect) {
        for (CEDeferredEntityRenderType type : TYPES) {
            if (type.effect == effect) type.release();
        }
    }

    public VertexConsumer buffer() {
        finishBuilding();
        ownedBuilder.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.NEW_ENTITY);
        building = new BuildingBatch(ownedBuilder, new Matrix4f(RenderSystem.getModelViewMatrix()),
                new Matrix4f(RenderSystem.getProjectionMatrix()), RenderSystem.getShaderColor().clone(),
                RenderSystem.getVertexSorting());
        return ownedBuilder;
    }

    @Override
    public void end(BufferBuilder builder, VertexSorting sorting) {
        if (!builder.building()) return;
        builder.setQuadSorting(sorting);
        BufferBuilder.RenderedBuffer geometry = builder.end();
        if (geometry.isEmpty()) geometry.release();
        else pending.addLast(new Batch(geometry, new Matrix4f(RenderSystem.getModelViewMatrix()),
                new Matrix4f(RenderSystem.getProjectionMatrix()), RenderSystem.getShaderColor().clone()));
    }

    private void release() {
        if (building != null) {
            building.builder().end().release();
            building = null;
        }
        for (Batch batch : pending) batch.geometry().release();
        pending.clear();
    }

    @Override
    public void setupRenderState() {
        drawState = CEShaderManager.RenderState.capture();
        try {
            if (CEShaderManager.shouldCapture(effect)) {
                effect.beginParticleCapture();
                captureStarted = true;
            }
            RenderSystem.enableBlend();
            RenderSystem.blendFuncSeparate(GL11C.GL_SRC_ALPHA, GL11C.GL_ONE_MINUS_SRC_ALPHA,
                    GL11C.GL_ONE, GL11C.GL_ONE_MINUS_SRC_ALPHA);
            RenderSystem.enableDepthTest();
            RenderSystem.depthFunc(GL11C.GL_LEQUAL);
            RenderSystem.depthMask(false);
            RenderSystem.disableCull();
            RenderSystem.setShader(() -> CEClientShaders.emissionEntity);
            RenderSystem.setShaderTexture(0, texture);
        } catch (RuntimeException | Error failure) {
            clearRenderState();
            throw failure;
        }
    }

    @Override
    public void clearRenderState() {
        try {
            if (captureStarted) effect.endParticleCapture();
        } finally {
            captureStarted = false;
            if (drawState != null) drawState.restore();
            drawState = null;
        }
    }

    private void finishBuilding() {
        if (building != null) {
            BuildingBatch batch = building;
            building = null;
            batch.builder().setQuadSorting(batch.sorting());
            BufferBuilder.RenderedBuffer geometry = batch.builder().end();
            if (geometry.isEmpty()) geometry.release();
            else pending.addLast(new Batch(geometry, batch.modelView(), batch.projection(), batch.color()));
        }
    }

    private void draw() {
        finishBuilding();
        if (!CEShaderManager.isAvailable(effect)) {
            release();
            return;
        }
        if (pending.isEmpty()) return;
        try {
            setupRenderState();
            while (!pending.isEmpty()) {
                Batch batch = pending.removeFirst();
                float[] color = batch.color();
                RenderSystem.setShaderColor(color[0], color[1], color[2], color[3]);
                CEShaderBuffers.drawWithShader(batch.geometry(), batch.modelView(), batch.projection(), RenderSystem.getShader());
            }
        } finally {
            release();
            clearRenderState();
        }
    }
}
