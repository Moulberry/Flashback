package com.moulberry.flashback.mixin.debug_screen;

import com.moulberry.flashback.Flashback;
import net.minecraft.client.gui.components.debug.DebugColumn;
import net.minecraft.client.gui.components.debug.DebugGroup;
import net.minecraft.client.gui.components.debug.DebugScreenDisplayer;
import net.minecraft.client.gui.components.debug.DebugScreenEntries;
import net.minecraft.client.gui.components.debug.DebugScreenEntry;
import net.minecraft.core.Registry;
import net.minecraft.core.WritableRegistry;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.chunk.LevelChunk;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(DebugScreenEntries.class)
public class MixinDebugScreenEntries {

    @Inject(method = "bootstrap", at = @At("RETURN"))
    private static void bootstrap(WritableRegistry<DebugScreenEntry> registry, CallbackInfo ci) {
        DebugGroup flashbackGroup = DebugGroup.Builder.titled("Flashback")
                                                      .withPreferredColumn(DebugColumn.Side.RIGHT)
                                                      .withAccentColor(0xFFFF0000)
                                                      .build();
        Registry.register(registry, Flashback.RECORDING_INFO_DEBUG_SCREEN_KEY, new DebugScreenEntry() {
            @Override
            public void display(DebugScreenDisplayer debugScreenDisplayer, @Nullable Level level, @Nullable LevelChunk levelChunk, @Nullable LevelChunk levelChunk2) {
                if (Flashback.RECORDER != null) {
                    debugScreenDisplayer.addToGroup(flashbackGroup, Flashback.RECORDER.getDebugString());
                }
            }
        });
    }

}
