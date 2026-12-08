package com.moulberry.flashback.exporting;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.pipeline.RenderPassLayout;
import com.mojang.renderpearl.api.textures.FilterMode;
import com.mojang.renderpearl.api.textures.GpuTexture;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import com.moulberry.flashback.editor.ui.ReplayUI;
import com.moulberry.flashback.visuals.ShaderManager;
import net.minecraft.client.renderer.RenderPassLayouts;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector4f;

import java.nio.FloatBuffer;
import java.util.ArrayDeque;
import java.util.Objects;
import java.util.Optional;

public class SaveableFramebufferQueue implements AutoCloseable {

    private static final Vector4f CLEAR_COLOR = new Vector4f(0.0f);

    private final int width;
    private final int height;

    private final ArrayDeque<SaveableFramebuffer> available = new ArrayDeque<>();
    private final ArrayDeque<SaveableFramebuffer> waiting = new ArrayDeque<>();

    private final GpuTexture flipBuffer;
    private final GpuTextureView flipBufferView;
    private final GpuTexture flipDepthBuffer;
    private final GpuTextureView flipDepthBufferView;

    private final TransformDepthUniform transformDepthUniform = new TransformDepthUniform();
    private static final RenderPassLayout DEPTH_AS_COLOUR_LAYOUT = RenderPassLayout.simple("Flashback Color As Depth", GpuFormat.R32_FLOAT);

    public SaveableFramebufferQueue(int width, int height) {
        this.width = width;
        this.height = height;

        this.flipBuffer = RenderSystem.getDevice().createTexture(() -> "flip buffer", GpuTexture.USAGE_COPY_SRC | GpuTexture.USAGE_RENDER_ATTACHMENT,
            GpuFormat.RGBA8_UNORM, width, height, 1, 1);
        this.flipBufferView = RenderSystem.getDevice().createTextureView(this.flipBuffer);

        this.flipDepthBuffer = RenderSystem.getDevice().createTexture(() -> "flip depth buffer", GpuTexture.USAGE_COPY_SRC | GpuTexture.USAGE_RENDER_ATTACHMENT,
            GpuFormat.R32_FLOAT, width, height, 1, 1);
        this.flipDepthBufferView = RenderSystem.getDevice().createTextureView(this.flipDepthBuffer);
    }

    public SaveableFramebuffer take() {
        if (this.available.isEmpty()) {
            return new SaveableFramebuffer(this.width, this.height);
        } else {
            return this.available.removeFirst();
        }
    }

    private void blitFlip(RenderTarget src, boolean supersampling) {
        FilterMode filterMode = supersampling ? FilterMode.LINEAR : FilterMode.NEAREST;

        try (RenderPass renderPass = RenderSystem.getDevice().createCommandEncoder().createRenderPass(
            () -> "flashback flip pass",
            RenderPassLayouts.COLOR_ONLY,
            this.flipBufferView,
            Optional.of(CLEAR_COLOR))
        ) {
            renderPass.setPipeline(RenderSystem.getCompiledPipeline(ShaderManager.BLIT_SCREEN_FLIP, renderPass.activeSubpass()));
            RenderSystem.bindDefaultUniforms(renderPass);
            renderPass.setUniform("InSampler", src.getColorTextureView(), RenderSystem.getSamplerCache().getClampToEdge(filterMode));
            renderPass.draw(3, 1, 0, 0);
        }
    }

    private void blitTransformDepth(RenderTarget src) {
        var uniforms = this.transformDepthUniform.getOrUpdate(ReplayUI.lastProjectionMatrix);

        try (RenderPass renderPass = RenderSystem.getDevice().createCommandEncoder().createRenderPass(
            () -> "flashback depth flip pass",
            DEPTH_AS_COLOUR_LAYOUT,
            this.flipDepthBufferView,
            Optional.of(CLEAR_COLOR))
        ) {
            renderPass.setPipeline(RenderSystem.getCompiledPipeline(ShaderManager.BLIT_TRANSFORM_DEPTH, renderPass.activeSubpass()));
            RenderSystem.bindDefaultUniforms(renderPass);
            renderPass.setUniform("TransformDepth", uniforms);
            renderPass.setUniform("InSampler", src.getDepthTextureView(), RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST));
            renderPass.draw(3, 1, 0, 0);
        }
    }

    public void startDownload(RenderTarget target, SaveableFramebuffer texture, boolean supersampling) {
        // Do an inline flip
        this.blitFlip(target, supersampling);

        texture.startDownload(this.flipBuffer);
        this.waiting.add(texture);
    }

    public void startDepthDownload(RenderTarget target, SaveableFramebuffer texture) {
        this.blitTransformDepth(target);

        texture.startDownload(this.flipDepthBuffer);
        this.waiting.add(texture);
    }

    public @Nullable ImageFrame finishDownload() {
        SaveableFramebuffer first = this.waiting.peekFirst();
        if (first == null) {
            return null;
        }

        ImageFrame downloaded = first.finishDownload();

        if (downloaded == null) {
            return null;
        }

        downloaded.audioBuffer = first.audioBuffer;

        SaveableFramebuffer popped = this.waiting.removeFirst();
        popped.audioBuffer = null;
        this.available.add(popped);

        return downloaded;
    }


    public @Nullable ImageFrame[] finishDownloadMultiple(int n) {
        if (this.waiting.size() < n) {
            return null;
        }

        var iterator = this.waiting.iterator();
        for (int i = 0; i < n; i++) {
            var saveableFramebuffer = iterator.next();
            if (!saveableFramebuffer.canFinishDownload()) {
                return null;
            }
        }

        ImageFrame[] downloads = new ImageFrame[n];
        for (int i = 0; i < n; i++) {
            SaveableFramebuffer next = Objects.requireNonNull(this.waiting.removeFirst());
            ImageFrame downloaded = Objects.requireNonNull(next.finishDownload());

            downloaded.audioBuffer = next.audioBuffer;

            downloads[i] = downloaded;
            next.audioBuffer = null;
            this.available.add(next);
        }

        return downloads;
    }

    public boolean isEmpty() {
        return this.waiting.isEmpty();
    }

    public int pendingCount() {
        return this.waiting.size();
    }

    @Override
    public void close() {
        for (SaveableFramebuffer texture : this.waiting) {
            texture.close();
        }
        for (SaveableFramebuffer texture : this.available) {
            texture.close();
        }
        this.waiting.clear();
        this.available.clear();
        this.flipBuffer.close();
        this.flipBufferView.close();
        this.flipDepthBuffer.close();
        this.flipDepthBufferView.close();
        this.transformDepthUniform.close();
    }


}
