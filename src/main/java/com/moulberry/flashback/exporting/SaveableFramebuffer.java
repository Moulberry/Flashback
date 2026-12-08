package com.moulberry.flashback.exporting;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import com.mojang.renderpearl.api.commands.CommandEncoder;
import com.mojang.renderpearl.api.textures.GpuTexture;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.system.MemoryUtil;

import java.nio.FloatBuffer;

public class SaveableFramebuffer implements AutoCloseable {
    public @Nullable FloatBuffer audioBuffer;
    private ImageFrame downloaded = null;
    private final int width;
    private final int height;
    private GpuBuffer pbo;

    private boolean isDownloading = false;

    public static boolean fixDepthDownload = false;

    public SaveableFramebuffer(int width, int height) {
        this.width = width;
        this.height = height;
        this.pbo = RenderSystem.getDevice().createBuffer(() -> "Flashback texture output buffer",
            GpuBuffer.USAGE_COPY_DST | GpuBuffer.USAGE_MAP_READ, 4L*width*height);
    }

    public void startDownload(GpuTexture gpuTexture) {
        if (this.isDownloading) {
            throw new IllegalStateException("Can't start downloading while already downloading");
        }
        this.isDownloading = true;

        if (this.pbo == null) {
            throw new IllegalStateException();
        }

        ImageFrame.Format format = switch (gpuTexture.getFormat()) {
            case RGBA8_UNORM -> ImageFrame.Format.RGBA_U8;
            case R32_FLOAT, D32_FLOAT -> ImageFrame.Format.GRAY_F32;
            default -> throw new IllegalStateException("Don't know how to download format " + gpuTexture.getFormat());
        };

        CommandEncoder commandEncoder = RenderSystem.getDevice().createCommandEncoder();

        try {
            // todo after 26.4 this can be removed (on 26.3 as well)
            fixDepthDownload = true;
            commandEncoder.copyTextureToBuffer(gpuTexture, this.pbo, 0, 0);
            RenderSystem.queueFencedTask(() -> {
                try (GpuBufferSlice.MappedView mappedView = this.pbo.map(true, false)) {
                    this.downloaded = new ImageFrame(MemoryUtil.memAddress(mappedView.data()), width, height, format);
                }
            });
        } finally {
            fixDepthDownload = false;
        }
    }

    public boolean canFinishDownload() {
        if (!this.isDownloading) {
            throw new IllegalStateException("Can't finish downloading before download has started");
        }
        return this.downloaded != null;
    }

    public ImageFrame finishDownload() {
        if (!this.isDownloading) {
            throw new IllegalStateException("Can't finish downloading before download has started");
        }
        if (this.downloaded == null) {
            return null;
        }

        this.isDownloading = false;
        ImageFrame downloaded = this.downloaded;
        this.downloaded = null;
        return downloaded;
    }

    public void close() {
        if (this.pbo != null) {
            this.pbo.close();
            this.pbo = null;
        }
        if (this.downloaded != null) {
            this.downloaded.close();
            this.downloaded = null;
        }
    }

}
