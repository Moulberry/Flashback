package com.moulberry.flashback;

import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.ExternalTextureProvider;
import net.minecraft.client.renderer.texture.TextureResources;
import net.minecraft.client.resources.DefaultPlayerSkin;
import net.minecraft.core.ClientAsset;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.player.PlayerModelType;
import net.minecraft.world.entity.player.PlayerSkin;

import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;

public class FilePlayerSkin {

    private static class CleanState implements Runnable {
        private Identifier skinIdentifier;
        private TextureResources textureResources;

        public CleanState(Identifier skinIdentifier, TextureResources textureResources) {
            this.skinIdentifier = skinIdentifier;
            this.textureResources = textureResources;
        }

        @Override
        public void run() {
            if (this.skinIdentifier != null) {
                Identifier toClean = this.skinIdentifier;
                TextureResources toClose = this.textureResources;

                Minecraft.getInstance().execute(() -> {
                    Flashback.LOGGER.info("Cleaning player skin {} because it's no longer in use!", toClean);
                    Minecraft.getInstance().getTextureManager().release(toClean);

                    toClose.close();
                });

                this.skinIdentifier = null;
                this.textureResources = null;
            }
        }
    }

    private transient PlayerSkin playerSkin = null;
    private final String pathToSkin;

    public FilePlayerSkin(String pathToSkin) {
        this.pathToSkin = pathToSkin;
    }

    public PlayerSkin getSkin() {
        if (this.playerSkin != null) {
            return this.playerSkin;
        }

        Path path = Path.of(this.pathToSkin);
        try (InputStream inputStream = Files.newInputStream(path); NativeImage nativeImage = NativeImage.read(inputStream)) {
            int w = nativeImage.getWidth();
            int h = nativeImage.getHeight();

            // We determine the type using the alpha of the pixel at 54, 20
            int argb = nativeImage.getPixel(54 * w / 64, 20 * h / 64);
            PlayerModelType model = PlayerModelType.WIDE;
            if (((argb >> 24) & 0xFF) < 20) {
                model = PlayerModelType.SLIM;
            }

            Identifier resourceLocation = Identifier.fromNamespaceAndPath("flashback", "skin_from_file/" + UUID.randomUUID());
            TextureResources resources = TextureResources.from2dImage(() -> "flashback skin", nativeImage);

            Minecraft.getInstance().getTextureManager().registerProvider(resourceLocation, new ExternalTextureProvider(resources));
            GlobalCleaner.INSTANCE.register(this, new CleanState(resourceLocation, resources));

            this.playerSkin = PlayerSkin.insecure(new ClientAsset.ResourceTexture(resourceLocation, resourceLocation), null, null, model);
        } catch (Exception e) {
            Flashback.LOGGER.error("Unable to load skin from file", e);
            this.playerSkin = DefaultPlayerSkin.getDefaultSkin();
        }

        return this.playerSkin;
    }

}
