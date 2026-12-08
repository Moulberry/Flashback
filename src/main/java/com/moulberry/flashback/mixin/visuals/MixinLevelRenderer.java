package com.moulberry.flashback.mixin.visuals;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.blaze3d.resource.GraphicsResourceAllocator;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import com.moulberry.flashback.Flashback;
import com.moulberry.flashback.state.EditorState;
import com.moulberry.flashback.state.EditorStateManager;
import com.moulberry.flashback.visuals.ReplayVisuals;
import com.moulberry.flashback.visuals.WorldRenderHook;
import net.minecraft.client.renderer.*;
import net.minecraft.client.renderer.fog.FogData;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import org.joml.Vector4f;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(LevelRenderer.class)
public class MixinLevelRenderer {

    @Inject(method = "render", at = @At("RETURN"))
    public void renderLevelLast(GraphicsResourceAllocator resourceAllocator, boolean renderOutline, CameraRenderState cameraState, GpuBufferSlice fogBuffer, boolean consistentDepthRequired, CallbackInfo ci) {
        if (!Flashback.isInReplay()) {
            return;
        }

        PoseStack poseStack = new PoseStack();
        poseStack.mulPose(cameraState.viewRotationMatrix);

        // Set model view stack to identity
        var modelViewStack = RenderSystem.getModelViewStack();
        modelViewStack.pushMatrix();
        modelViewStack.identity();

        WorldRenderHook.renderHook(poseStack, cameraState);

        // Pop model view stack
        modelViewStack.popMatrix();
    }

    @WrapOperation(method = {"lambda$addSkyPass$0", "lambda$addMainPass$0"}, at = @At(value = "FIELD", target = "Lnet/minecraft/client/renderer/fog/FogData;color:Lorg/joml/Vector4f;", opcode = Opcodes.GETFIELD))
    public Vector4f getFogColourForSky(FogData instance, Operation<Vector4f> original) {
        EditorState editorState = EditorStateManager.getCurrent();
        if (editorState != null) {
            ReplayVisuals visuals = editorState.replayVisuals;

            if (!visuals.renderSky) {
                if (Flashback.isExporting() && Flashback.EXPORT_JOB.getSettings().transparent()) {
                    return new Vector4f(0f);
                } else {
                    float[] skyColour = visuals.skyColour;
                    return new Vector4f(skyColour[0], skyColour[1], skyColour[2], 1f);
                }
            }
        }
        return original.call(instance);
    }

}
