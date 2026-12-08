package com.moulberry.flashback.mixin.replay_server;

import com.mojang.serialization.MapCodec;
import com.moulberry.flashback.playback.EmptyLevelSource;
import net.minecraft.core.Registry;
import net.minecraft.core.WritableRegistry;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.chunk.ChunkGenerators;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(ChunkGenerators.class)
public class MixinChunkGenerators {

    @Inject(method = "bootstrap", at = @At("HEAD"))
    private static void bootstrap(WritableRegistry<MapCodec<? extends ChunkGenerator>> registry, CallbackInfo ci) {
        Registry.register(registry, "flashback/empty", EmptyLevelSource.CODEC);
    }

}
