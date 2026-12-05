package net.shelmarow.combat_evolution.client.camera;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.VertexSorting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraftforge.client.ForgeHooksClient;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL11;

public final class CameraScreenEffects {
    private CameraScreenEffects() {}

    public static void render(float partialTick) {
        CameraPose pose = ClientCameraPlayback.pose(partialTick);
        if (pose == null || pose.fade() == 0 && pose.letterbox() == 0) return;

        Minecraft mc = Minecraft.getInstance();
        int width = mc.getWindow().getGuiScaledWidth();
        int height = mc.getWindow().getGuiScaledHeight();
        int bars = Math.round(pose.letterbox() * height);
        var modelView = RenderSystem.getModelViewStack();
        boolean depth = GL11.glIsEnabled(GL11.GL_DEPTH_TEST);
        boolean depthMask = GL11.glGetBoolean(GL11.GL_DEPTH_WRITEMASK);
        float[] color = RenderSystem.getShaderColor().clone();
        RenderSystem.backupProjectionMatrix();
        modelView.pushPose();
        try {
            float far = ForgeHooksClient.getGuiFarPlane();
            RenderSystem.setProjectionMatrix(new Matrix4f().setOrtho(0, width, height, 0, 1000, far), VertexSorting.ORTHOGRAPHIC_Z);
            modelView.setIdentity();
            modelView.translate(0, 0, 1000 - far);
            RenderSystem.applyModelViewMatrix();
            RenderSystem.disableDepthTest();
            RenderSystem.depthMask(false);
            RenderSystem.setShaderColor(1, 1, 1, 1);

            GuiGraphics graphics = new GuiGraphics(mc, mc.renderBuffers().bufferSource());
            if (bars > 0) {
                graphics.fill(0, 0, width, bars, 0xFF000000);
                graphics.fill(0, height - bars, width, height, 0xFF000000);
            }
            if (pose.fade() > 0) graphics.fill(0, 0, width, height, Math.round(pose.fade() * 255) << 24);
            graphics.flush();
        } finally {
            RenderSystem.depthMask(depthMask);
            if (depth) RenderSystem.enableDepthTest();
            else RenderSystem.disableDepthTest();
            RenderSystem.setShaderColor(color[0], color[1], color[2], color[3]);
            modelView.popPose();
            RenderSystem.applyModelViewMatrix();
            RenderSystem.restoreProjectionMatrix();
        }
    }
}
