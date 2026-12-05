package net.shelmarow.combat_evolution.client.shader;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.VertexBuffer;
import com.mojang.blaze3d.vertex.VertexFormat;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.client.renderer.ShaderInstance;
import org.joml.Matrix4f;

final class CEShaderBuffers {
    private static final Map<VertexFormat, VertexBuffer> BUFFERS = new HashMap<>();

    private CEShaderBuffers() {
    }

    static void draw(BufferBuilder.RenderedBuffer geometry) {
        draw(geometry, null, null, null);
    }

    static void drawWithShader(BufferBuilder.RenderedBuffer geometry, Matrix4f modelView,
                               Matrix4f projection, ShaderInstance shader) {
        draw(geometry, modelView, projection, shader);
    }

    private static void draw(BufferBuilder.RenderedBuffer geometry, Matrix4f modelView,
                             Matrix4f projection, ShaderInstance shader) {
        RenderSystem.assertOnRenderThread();
        if (geometry.isEmpty()) {
            geometry.release();
            return;
        }
        // 捕获和合成只修改 CE 自己的缓冲，避免外层状态恢复破坏游戏共享缓冲的索引缓存。
        VertexBuffer buffer = BUFFERS.computeIfAbsent(geometry.drawState().format(),
                format -> new VertexBuffer(VertexBuffer.Usage.DYNAMIC));
        buffer.bind();
        try {
            buffer.upload(geometry);
            if (shader == null) buffer.draw();
            else buffer.drawWithShader(modelView, projection, shader);
        } finally {
            VertexBuffer.unbind();
        }
    }

    static void close() {
        for (VertexBuffer buffer : BUFFERS.values()) buffer.close();
        BUFFERS.clear();
    }
}
