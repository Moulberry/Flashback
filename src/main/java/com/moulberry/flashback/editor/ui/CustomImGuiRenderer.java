package com.moulberry.flashback.editor.ui;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import imgui.moulberry90.ImDrawData;
import imgui.moulberry90.ImGuiIO;

public interface CustomImGuiRenderer {

    void init(ImGuiIO io);
    RenderTarget renderDrawData(final ImDrawData drawData);
    long getTextureId(GpuTextureView gpuTextureView);
    void setSampleLinear(long id);
    void setSampleNearest(long id);
    void updateFontsTexture();

}
