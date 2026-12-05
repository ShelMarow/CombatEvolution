package net.shelmarow.combat_evolution.client.shader;

import com.mojang.blaze3d.platform.GlStateManager;
import org.lwjgl.opengl.GL11C;
import org.lwjgl.opengl.GL20C;
import org.lwjgl.opengl.GL30C;

final class CEFramebufferState {
    private final int readFramebuffer;
    private final int drawFramebuffer;
    private final int readBuffer;
    private final int[] drawBuffers;

    private CEFramebufferState() {
        readFramebuffer = GL11C.glGetInteger(GL30C.GL_READ_FRAMEBUFFER_BINDING);
        drawFramebuffer = GL11C.glGetInteger(GL30C.GL_DRAW_FRAMEBUFFER_BINDING);
        readBuffer = GL11C.glGetInteger(GL11C.GL_READ_BUFFER);
        int count = drawFramebuffer == 0 ? 1 : GL11C.glGetInteger(GL20C.GL_MAX_DRAW_BUFFERS);
        drawBuffers = new int[count];
        for (int index = 0; index < count; index++) {
            drawBuffers[index] = GL11C.glGetInteger(GL20C.GL_DRAW_BUFFER0 + index);
        }
    }

    static CEFramebufferState capture() {
        return new CEFramebufferState();
    }

    void restore() {
        GlStateManager._glBindFramebuffer(GL30C.GL_READ_FRAMEBUFFER, readFramebuffer);
        GL11C.glReadBuffer(readBuffer);
        GlStateManager._glBindFramebuffer(GL30C.GL_DRAW_FRAMEBUFFER, drawFramebuffer);
        // 光影可能同时写入多个颜色附件，不能使用单输出恢复覆盖其余输出。
        if (drawFramebuffer == 0) {
            GL11C.glDrawBuffer(drawBuffers[0]);
        } else {
            GL20C.glDrawBuffers(drawBuffers);
        }
    }
}
