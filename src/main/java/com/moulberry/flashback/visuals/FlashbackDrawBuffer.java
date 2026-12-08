package com.moulberry.flashback.visuals;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.pipeline.IndexType;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import com.mojang.renderpearl.api.pipeline.RenderPassLayout;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.RenderPassLayouts;
import net.minecraft.client.renderer.StagedVertexBuffer;
import net.minecraft.client.renderer.pipeline.RenderPipelines;
import net.minecraft.client.renderer.pipeline.variant.LineRenderPipelineVariant;
import net.minecraft.client.renderer.rendertype.PreparedRenderType;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Vector4f;

import java.nio.ByteBuffer;
import java.util.Optional;
import java.util.OptionalDouble;

public class FlashbackDrawBuffer implements AutoCloseable {

    int usageFlags;
    GpuBuffer vertexBuffer;
    int indexCount;
    PrimitiveTopology vertexFormatMode;

    public FlashbackDrawBuffer(int usageFlags) {
        this.usageFlags = usageFlags;
    }

    @Override
    public void close() {
        if (this.vertexBuffer != null) {
            this.vertexBuffer.close();
        }
    }

    public void upload(MeshData meshData) {
        try (meshData) {
            MeshData.DrawState drawState = meshData.drawState();
            this.uploadVertexBuffer(meshData.vertexBuffer());
            this.vertexFormatMode = drawState.primitiveTopology();
            this.indexCount = drawState.indexCount();
        }
    }

    private void uploadVertexBuffer(ByteBuffer byteBuffer) {
        if (this.vertexBuffer != null) {
            this.vertexBuffer.close();
        }
        this.vertexBuffer = RenderSystem.getDevice().createBuffer(null, this.usageFlags | GpuBuffer.USAGE_VERTEX, byteBuffer);
    }

    public GpuBuffer getVertexBuffer() {
        return vertexBuffer;
    }

    public void drawRenderType(PreparedRenderType renderType, RenderPass renderPass) {
        RenderSystem.AutoStorageIndexBuffer autoStorageIndexBuffer = RenderSystem.getSequentialBuffer(this.vertexFormatMode);
        GpuBuffer indexBuffer = autoStorageIndexBuffer.getBuffer(this.indexCount);
        IndexType indexType = autoStorageIndexBuffer.type();

        var info = new StagedVertexBuffer.ExecuteInfo(this.vertexBuffer, indexBuffer, indexType, 0, 0, this.indexCount, this.vertexFormatMode);
        renderType.drawFromBuffer(info, renderPass);
    }

    public void draw() {
        RenderTarget renderTarget = Minecraft.getInstance().gameRenderer.mainRenderTarget();

        RenderSystem.AutoStorageIndexBuffer autoStorageIndexBuffer = RenderSystem.getSequentialBuffer(this.vertexFormatMode);
        GpuBuffer indexBuffer = autoStorageIndexBuffer.getBuffer(this.indexCount);
        IndexType indexType = autoStorageIndexBuffer.type();

        GpuBufferSlice gpuBufferSlice = RenderSystem.getDynamicUniforms().writeTransform(
            RenderSystem.getModelViewMatrixCopy(),
            new Vector4f(1.0F, 1.0F, 1.0F, 1.0F),
            new Vector3f(),
            new Matrix4f()
        );

        var commandEncoder = RenderSystem.getDevice().createCommandEncoder();
        try (RenderPass renderPass = commandEncoder.createRenderPass(
            () -> "flashback draw",
            renderTarget.hasDepth() ? RenderPassLayouts.COLOR_DEPTH : RenderPassLayouts.COLOR_ONLY,
            renderTarget.getColorTextureView(),
            Optional.empty(), renderTarget.hasDepth() ? renderTarget.getDepthTextureView() : null,
            OptionalDouble.empty())
        ) {
            var pipeline = RenderPipelines.lines(new RenderPipelines.LinesParameters(LineRenderPipelineVariant.TRANSLUCENT, null));
            renderPass.setPipeline(RenderSystem.getCompiledPipeline(pipeline, renderPass.activeSubpass()));

            RenderSystem.bindDefaultUniforms(renderPass);
            renderPass.setUniform("DynamicTransforms", gpuBufferSlice);
            renderPass.setVertexBuffer(0, this.vertexBuffer.slice());

            renderPass.setIndexBuffer(indexBuffer, indexType);
            renderPass.drawIndexed(this.indexCount, 1, 0, 0, 0);
        }
    }

}
