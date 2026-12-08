package com.moulberry.flashback.visuals;

import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.renderpearl.api.pipeline.BindGroupLayout;
import com.mojang.renderpearl.api.pipeline.BlendFactor;
import com.mojang.renderpearl.api.pipeline.BlendFunction;
import com.mojang.renderpearl.api.pipeline.ColorTargetState;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import com.mojang.renderpearl.api.pipeline.UniformType;
import net.minecraft.client.renderer.BindGroupLayouts;
import net.minecraft.resources.Identifier;

import java.util.Optional;

public class ShaderManager {

    public static final RenderPipeline BLIT_SCREEN = RenderPipeline.builder()
        .withLocation(Identifier.fromNamespaceAndPath("flashback", "pipeline/blit_screen"))
        .withVertexShader("core/screenquad")
        .withFragmentShader("core/blit_screen")
        .withBindGroupLayout(BindGroupLayouts.IN_SAMPLER)
        .withDepthStencilState(Optional.empty())
        .withColorTargetState(ColorTargetState.DEFAULT)
        .withCull(false)
        .withPrimitiveTopology(PrimitiveTopology.TRIANGLES)
        .build();

    public static final RenderPipeline BLIT_SCREEN_WITH_UV = RenderPipeline.builder()
        .withLocation(Identifier.fromNamespaceAndPath("flashback", "pipeline/blit_screen_with_uv"))
        .withVertexShader(Identifier.fromNamespaceAndPath("flashback", "core/blit_screen_old"))
        .withFragmentShader(Identifier.fromNamespaceAndPath("flashback", "core/blit_screen_old"))
        .withBindGroupLayout(BindGroupLayouts.IN_SAMPLER)
        .withDepthStencilState(Optional.empty())
        .withColorTargetState(new ColorTargetState(new BlendFunction(BlendFactor.ONE, BlendFactor.ONE_MINUS_SRC_ALPHA)))
        .withCull(false)
        .withVertexBinding(0, DefaultVertexFormat.POSITION_TEX)
        .withPrimitiveTopology(PrimitiveTopology.QUADS)
        .build();

    public static final RenderPipeline BLIT_SCREEN_ROUND_ALPHA = RenderPipeline.builder()
        .withLocation(Identifier.fromNamespaceAndPath("flashback", "pipeline/flashback_blit_screen_round_alpha"))
        .withVertexShader("core/screenquad")
        .withFragmentShader(Identifier.fromNamespaceAndPath("flashback", "core/blit_screen_round_alpha"))
        .withBindGroupLayout(BindGroupLayouts.IN_SAMPLER)
        .withDepthStencilState(Optional.empty())
        .withColorTargetState(ColorTargetState.DEFAULT)
        .withCull(false)
        .withPrimitiveTopology(PrimitiveTopology.TRIANGLES)
        .build();

    public static final RenderPipeline BLIT_SCREEN_FLIP = RenderPipeline.builder()
        .withLocation(Identifier.fromNamespaceAndPath("flashback", "pipeline/flashback_blit_screen_flip"))
        .withVertexShader(Identifier.fromNamespaceAndPath("flashback", "core/screenquad_flip"))
        .withFragmentShader("core/blit_screen")
        .withBindGroupLayout(BindGroupLayouts.IN_SAMPLER)
        .withDepthStencilState(Optional.empty())
        .withColorTargetState(ColorTargetState.DEFAULT)
        .withCull(false)
        .withPrimitiveTopology(PrimitiveTopology.TRIANGLES)
        .build();

    public static final RenderPipeline BLIT_TRANSFORM_DEPTH = RenderPipeline.builder()
        .withLocation(Identifier.fromNamespaceAndPath("flashback", "pipeline/flashback_blit_depth"))
        .withVertexShader(Identifier.fromNamespaceAndPath("flashback", "core/screenquad_flip"))
        .withFragmentShader(Identifier.fromNamespaceAndPath("flashback", "core/blit_transform_depth"))
        .withColorTargetState(new ColorTargetState(Optional.empty(), ColorTargetState.WRITE_ALL))
        .withBindGroupLayout(BindGroupLayout.builder().withUniform("InSampler", UniformType.COMBINED_IMAGE_SAMPLER).withUniform("TransformDepth", UniformType.UNIFORM_BUFFER).build())
        .withDepthStencilState(Optional.empty())
        .withCull(false)
        .withPrimitiveTopology(PrimitiveTopology.TRIANGLES)
        .build();

}
