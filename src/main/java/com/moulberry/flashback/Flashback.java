package com.moulberry.flashback;

import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.brigadier.arguments.BoolArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.realmsclient.RealmsMainScreen;
import com.mojang.serialization.Lifecycle;
import com.moulberry.flashback.action.*;
import com.moulberry.flashback.combo_options.MarkerColour;
import com.moulberry.flashback.command.BetterColorArgument;
import com.moulberry.flashback.compat.DistantHorizonsSupport;
import com.moulberry.flashback.compat.simple_voice_chat.SimpleVoiceChatPlayback;
import com.moulberry.flashback.configuration.FlashbackConfigV1;
import com.moulberry.flashback.editor.keybinds.Keybinds;
import com.moulberry.flashback.editor.ui.ReplayUI;
import com.moulberry.flashback.exporting.ExportJob;
import com.moulberry.flashback.exporting.taskbar.TaskbarManager;
import com.moulberry.flashback.ext.MinecraftExt;
import com.moulberry.flashback.ext.PlayerPovAuxExt;
import com.moulberry.flashback.keyframe.KeyframeRegistry;
import com.moulberry.flashback.keyframe.types.*;
import com.moulberry.flashback.packet.FlashbackAccurateEntityPosition;
import com.moulberry.flashback.packet.FlashbackClearEntities;
import com.moulberry.flashback.packet.FlashbackClearParticles;
import com.moulberry.flashback.packet.FinishedServerTick;
import com.moulberry.flashback.packet.FlashbackClientPovChanges;
import com.moulberry.flashback.packet.FlashbackForceClientTick;
import com.moulberry.flashback.packet.FlashbackInstantlyLerp;
import com.moulberry.flashback.packet.FlashbackRawCustomPayload;
import com.moulberry.flashback.packet.FlashbackSetBorderLerpStartTime;
import com.moulberry.flashback.packet.FlashbackSetPovContainer;
import com.moulberry.flashback.packet.FlashbackSetPovMouseOffset;
import com.moulberry.flashback.packet.FlashbackSetPovScreen;
import com.moulberry.flashback.packet.FlashbackVoiceChatSound;
import com.moulberry.flashback.playback.EmptyLevelSource;
import com.moulberry.flashback.playback.ReplayServer;
import com.moulberry.flashback.povstate.PlayerPovAuxiliaryData;
import com.moulberry.flashback.povstate.PovPlayerState;
import com.moulberry.flashback.povstate.PovScreenType;
import com.moulberry.flashback.record.FlashbackMeta;
import com.moulberry.flashback.record.Recorder;
import com.moulberry.flashback.record.ReplayExporter;
import com.moulberry.flashback.record.ReplayMarker;
import com.moulberry.flashback.screen.FakeScreenHudElement;
import com.moulberry.flashback.screen.RecoverRecordingsScreen;
import com.moulberry.flashback.screen.SaveReplayScreen;
import com.moulberry.flashback.screen.UnsupportedLoaderScreen;
import com.moulberry.flashback.state.EditorState;
import com.moulberry.flashback.state.EditorStateManager;
import com.moulberry.flashback.utils.AsyncFileDialogs;
import com.moulberry.flashback.visuals.AccurateEntityPositionHandler;
import com.moulberry.lattice.Lattice;
import com.moulberry.lattice.element.LatticeElements;
import com.seibel.distanthorizons.api.DhApi;
import io.netty.buffer.Unpooled;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommands;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.ChatFormatting;
import net.minecraft.client.core.registries.ClientRegistries;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.components.Renderable;
import net.minecraft.client.gui.components.inventory.SlotWidget;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.HorseInventoryScreen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.gui.screens.inventory.NautilusInventoryScreen;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.protocol.common.ClientCommonPacketListener;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.network.protocol.configuration.ClientConfigurationPacketListener;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.permissions.PermissionSet;
import net.minecraft.util.FileUtil;
import net.minecraft.util.Util;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.debug.*;
import net.minecraft.client.gui.components.toasts.SystemToast;
import net.minecraft.client.gui.screens.*;
import net.minecraft.client.gui.screens.multiplayer.JoinMultiplayerScreen;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.client.server.IntegratedServer;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.core.*;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.Identifier;
import net.minecraft.server.*;
import net.minecraft.server.packs.repository.PackRepository;
import net.minecraft.server.packs.repository.ServerPacksSource;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.animal.equine.AbstractHorse;
import net.minecraft.world.entity.animal.nautilus.AbstractNautilus;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.flag.FeatureFlagSet;
import net.minecraft.world.flag.FeatureFlags;
import net.minecraft.world.inventory.AbstractMountInventoryMenu;
import net.minecraft.world.inventory.HorseInventoryMenu;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.inventory.NautilusInventoryMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.level.*;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.dimension.BuiltinDimensionTypes;
import net.minecraft.world.level.dimension.DimensionType;
import net.minecraft.world.level.dimension.LevelStem;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.level.levelgen.WorldDimensions;
import net.minecraft.world.level.levelgen.WorldGenSettings;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.storage.LevelDataAndDimensions;
import net.minecraft.world.level.storage.LevelStorageSource;
import net.minecraft.world.level.storage.PrimaryLevelData;
import org.apache.commons.io.FileUtils;
import org.apache.commons.lang3.StringUtils;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.file.DirectoryStream;
import java.nio.file.FileSystem;
import java.nio.file.FileSystems;
import java.nio.file.FileVisitResult;
import java.nio.file.FileVisitor;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.BasicFileAttributeView;
import java.nio.file.attribute.BasicFileAttributes;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.concurrent.locks.LockSupport;

public class Flashback implements ModInitializer, ClientModInitializer {
    public static final Logger LOGGER = LoggerFactory.getLogger("flashback");

    public static final int MAGIC = 0xD780E884;
    public static volatile Recorder RECORDER = null;
    public static ExportJob EXPORT_JOB = null;
    private static FlashbackConfigV1 config;
    public static LatticeElements configElements = null;
    private static Path configDirectory = null;

    private static int delayedStartRecording = 0;
    private static boolean delayedOpenConfig = false;
    private static volatile boolean isInReplay = false;

    public static boolean supportsDistantHorizons = false;

    public static boolean isBobbyLoaded = false;

    private static final List<Path> pendingReplaySave = new ArrayList<>();
    private static final List<Path> pendingReplayRecovery = new ArrayList<>();
    private static List<String> pendingUnsupportedModsForRecording = null;

    private static boolean isOpeningReplay = false;

    public static long worldBorderLerpStartTime = -1L;

    private static final KeyMapping.Category category = KeyMapping.Category.register(createIdentifier("keybind"));
    public static KeyMapping createMarker1KeyBind = null;
    public static KeyMapping createMarker2KeyBind = null;
    public static KeyMapping createMarker3KeyBind = null;
    public static KeyMapping createMarker4KeyBind = null;

    private static final Identifier RECORDING_INFO_DEBUG_SCREEN_ID = createIdentifier("recording_info");
    public static final ResourceKey<DebugScreenEntry> RECORDING_INFO_DEBUG_SCREEN_KEY = ResourceKey.create(ClientRegistries.DEBUG_SCREEN_ENTRY, RECORDING_INFO_DEBUG_SCREEN_ID);

    public static Identifier createIdentifier(String value) {
        return Identifier.fromNamespaceAndPath("flashback", value);
    }

    public static Path getDataDirectory() {
        return FabricLoader.getInstance().getGameDir().resolve("flashback");
    }

    public static Path getReplayFolder() {
        return Flashback.getDataDirectory().resolve("replays");
    }

    public static Path getConfigDirectory() {
        if (configDirectory == null) {
            configDirectory = FabricLoader.getInstance().getConfigDir().resolve("flashback");
            try {
                Files.createDirectories(configDirectory);
            } catch (Exception e) {
                LOGGER.error("Unable to create directories for config folder", e);
            }
        }
        return configDirectory;
    }

    @Override
    public void onInitialize() {
        PayloadTypeRegistry.clientboundPlay().register(FinishedServerTick.TYPE,
                StreamCodec.unit(FinishedServerTick.INSTANCE));

        PayloadTypeRegistry.clientboundPlay().register(FlashbackForceClientTick.TYPE, StreamCodec.unit(FlashbackForceClientTick.INSTANCE));
        PayloadTypeRegistry.clientboundPlay().register(FlashbackClearParticles.TYPE, StreamCodec.unit(FlashbackClearParticles.INSTANCE));
        PayloadTypeRegistry.clientboundPlay().register(FlashbackClearEntities.TYPE, StreamCodec.unit(FlashbackClearEntities.INSTANCE));
        PayloadTypeRegistry.clientboundPlay().register(FlashbackInstantlyLerp.TYPE, StreamCodec.unit(FlashbackInstantlyLerp.INSTANCE));
        PayloadTypeRegistry.clientboundPlay().register(FlashbackClientPovChanges.TYPE, FlashbackClientPovChanges.STREAM_CODEC);
        PayloadTypeRegistry.clientboundPlay().register(FlashbackSetPovScreen.TYPE, FlashbackSetPovScreen.STREAM_CODEC);
        PayloadTypeRegistry.clientboundPlay().register(FlashbackSetPovContainer.TYPE, FlashbackSetPovContainer.STREAM_CODEC);
        PayloadTypeRegistry.clientboundPlay().register(FlashbackSetPovMouseOffset.TYPE, FlashbackSetPovMouseOffset.STREAM_CODEC);
        PayloadTypeRegistry.clientboundPlay().register(FlashbackVoiceChatSound.TYPE, FlashbackVoiceChatSound.STREAM_CODEC);
        PayloadTypeRegistry.clientboundPlay().register(FlashbackAccurateEntityPosition.TYPE, FlashbackAccurateEntityPosition.STREAM_CODEC);
        PayloadTypeRegistry.clientboundPlay().register(FlashbackSetBorderLerpStartTime.TYPE, FlashbackSetBorderLerpStartTime.STREAM_CODEC);
        PayloadTypeRegistry.clientboundPlay().register(FlashbackRawCustomPayload.TYPE, FlashbackRawCustomPayload.STREAM_CODEC);
    }

    @Override
    public void onInitializeClient() {
        Path configFolder = FabricLoader.getInstance().getConfigDir().resolve("flashback");

        try {
            Files.createDirectories(configFolder);
        } catch (IOException e) {
            Flashback.LOGGER.error("Failed to create config folder", e);
        }

        config = FlashbackConfigV1.tryLoadFromFolder(configFolder);
        configElements = LatticeElements.fromAnnotations(FlashbackTextComponents.FLASHBACK_OPTIONS, config);

        createMarker1KeyBind = KeyMappingHelper.registerKeyMapping(new KeyMapping("flashback.keybind.create_marker_1",
            InputConstants.Type.KEYBOARD, InputConstants.UNKNOWN.getValue(), category));
        createMarker2KeyBind = KeyMappingHelper.registerKeyMapping(new KeyMapping("flashback.keybind.create_marker_2",
            InputConstants.Type.KEYBOARD, InputConstants.UNKNOWN.getValue(), category));
        createMarker3KeyBind = KeyMappingHelper.registerKeyMapping(new KeyMapping("flashback.keybind.create_marker_3",
            InputConstants.Type.KEYBOARD, InputConstants.UNKNOWN.getValue(), category));
        createMarker4KeyBind = KeyMappingHelper.registerKeyMapping(new KeyMapping("flashback.keybind.create_marker_4",
            InputConstants.Type.KEYBOARD, InputConstants.UNKNOWN.getValue(), category));

        if (config.exporting.useSystemFFmpeg) {
            System.setProperty("org.bytedeco.javacpp.pathsfirst", "true");
        }
        if (config.internal.nfdUsePortal) {
            System.setProperty("org.lwjgl.nfd.linux.portal", "true");
        }

        if (FabricLoader.getInstance().isDevelopmentEnvironment()) {
            Minecraft.getInstance().schedule(() -> Lattice.performTest(configElements));
        }

        Keybinds.load(config);
        TempFolderProvider.tryDeleteStaleFolders(TempFolderProvider.TempFolderType.SERVER);

        Path recordingFolder = TempFolderProvider.getTypedTempFolder(TempFolderProvider.TempFolderType.RECORDING);
        if (Files.exists(recordingFolder)) {
            try (DirectoryStream<Path> directoryStream = Files.newDirectoryStream(recordingFolder)) {
                Iterator<Path> iterator = directoryStream.iterator();
                while (iterator.hasNext()) {
                    Path folder = iterator.next();

                    if (Files.exists(folder.resolve("metadata.json"))) {
                        pendingReplayRecovery.add(folder);
                    }
                }
            } catch (IOException e) {
                throw new RuntimeException(e);
            }
        }

        if (pendingReplayRecovery.isEmpty()) {
            TempFolderProvider.tryDeleteStaleFolders(TempFolderProvider.TempFolderType.RECORDING);
        }

        // Delete partial exports
        try {
            FileUtils.deleteDirectory(Path.of("replay_export_temp").toFile());
        } catch (Exception ignored) {}

        this.deleteUnusedReplayStates();

        ActionRegistry.register(ActionNextTick.INSTANCE);
        ActionRegistry.register(ActionGamePacket.INSTANCE);
        ActionRegistry.register(ActionConfigurationPacket.INSTANCE);
        ActionRegistry.register(ActionCreateLocalPlayer.INSTANCE);
        ActionRegistry.register(ActionMoveEntities.INSTANCE);
        ActionRegistry.register(ActionLevelChunkCached.INSTANCE);
        ActionRegistry.register(ActionAccuratePlayerPosition.INSTANCE);
        ActionRegistry.register(ActionRealTimeClock.INSTANCE);
        ActionRegistry.register(ActionPovChanges.INSTANCE);

        KeyframeRegistry.register(CameraKeyframeType.INSTANCE);
        KeyframeRegistry.register(CameraOrbitKeyframeType.INSTANCE);
        KeyframeRegistry.register(TrackEntityKeyframeType.INSTANCE);
        KeyframeRegistry.register(CameraShakeKeyframeType.INSTANCE);
        KeyframeRegistry.register(FOVKeyframeType.INSTANCE);
        KeyframeRegistry.register(SpeedKeyframeType.INSTANCE);
        KeyframeRegistry.register(TimelapseKeyframeType.INSTANCE);
        KeyframeRegistry.register(TimeOfDayKeyframeType.INSTANCE);
        KeyframeRegistry.register(FreezeKeyframeType.INSTANCE);
        KeyframeRegistry.register(BlockOverrideKeyframeType.INSTANCE);
        KeyframeRegistry.register(AudioKeyframeType.INSTANCE);

        ClientPlayNetworking.registerGlobalReceiver(FlashbackForceClientTick.TYPE, (payload, context) -> {
            if (Flashback.isInReplay()) {
                Minecraft.getInstance().tick();
            }
        });

        ClientPlayNetworking.registerGlobalReceiver(FlashbackClearParticles.TYPE, (payload, context) -> {
            if (Flashback.isInReplay()) {
                Minecraft.getInstance().particleEngine.clearParticles();
            }
        });

        ClientPlayNetworking.registerGlobalReceiver(FlashbackClearEntities.TYPE, (payload, context) -> {
            if (Flashback.isInReplay()) {
                List<Entity> entities = new ArrayList<>();
                for (Entity entity : Minecraft.getInstance().level.entitiesForRendering()) {
                    if (!(entity instanceof Player)) {
                        entities.add(entity);
                    }
                }
                for (Entity entity : entities) {
                    entity.discard();
                }
            }
        });

        ClientPlayNetworking.registerGlobalReceiver(FlashbackInstantlyLerp.TYPE, (payload, context) -> {
            if (Flashback.isInReplay()) {
                for (Entity entity : Minecraft.getInstance().level.entitiesForRendering()) {
                    if (entity.isInterpolating()) {
                        var interpolation = entity.getInterpolation();
                        entity.snapTo(interpolation.target().position(), interpolation.target().yRot(), interpolation.target().xRot());
                        interpolation.cancel();
                    } else {
                        entity.setOldPosAndRot();
                    }
                }
            }
        });

        FakeScreenHudElement fakeScreenHudElement = new FakeScreenHudElement();

        Map<UUID, PovPlayerState> lastPovStates = new HashMap<>();

        ClientPlayNetworking.registerGlobalReceiver(FlashbackClientPovChanges.TYPE, (payload, context) -> {
            Minecraft mc = context.client();
            ClientLevel level = mc.level;
            Player localPlayer = mc.player;
            if (Flashback.isInReplay()) {
                PovPlayerState state = lastPovStates.computeIfAbsent(payload.playerUuid(), k -> new PovPlayerState());
                state.applyChanges(payload.packets());

                if (level != null) {
                    Entity targetEntity = level.getPlayerByUUID(payload.playerUuid());
                    if (targetEntity instanceof Player targetPlayer && targetPlayer != localPlayer) {
                        state.applyToPlayer(targetPlayer);

                        if (mc.getCameraEntity() == targetPlayer) {
                            applyPovStateScreen(fakeScreenHudElement, targetPlayer, false);
                        }
                    }
                }
            }
        });

        HudElementRegistry.addLast(Flashback.createIdentifier("fake_screen"), fakeScreenHudElement);

        if (FabricLoader.getInstance().isModLoaded("voicechat")) {
            ClientPlayNetworking.registerGlobalReceiver(FlashbackVoiceChatSound.TYPE, (payload, context) -> {
                if (Flashback.isInReplay()) {
                    SimpleVoiceChatPlayback.play(payload);
                }
            });
        }

        ClientPlayNetworking.registerGlobalReceiver(FlashbackAccurateEntityPosition.TYPE, (payload, context) -> {
            if (Flashback.isInReplay()) {
                AccurateEntityPositionHandler.update(payload);
            }
        });

        ClientPlayNetworking.registerGlobalReceiver(FlashbackSetBorderLerpStartTime.TYPE, (payload, context) -> {
            if (Flashback.isInReplay()) {
                worldBorderLerpStartTime = payload.time();
            }
        });

        ClientPlayNetworking.registerGlobalReceiver(FlashbackRawCustomPayload.TYPE, (payload, context) -> {
            if (Flashback.isInReplay()) {
                var connection = context.client().getConnection();
                if (connection == null) return;

                Screen previousScreen = context.client().gui.screen();
                if (connection.getConnection().getPacketListener() instanceof ClientCommonPacketListener listener) {
                    var buffer = new RegistryFriendlyByteBuf(Unpooled.wrappedBuffer(payload.packetBytes()), connection.registryAccess());
                    if (payload.configPhase()) {
                        if (listener instanceof ClientConfigurationPacketListener) {
                            var customPayloadPacket = ClientboundCustomPayloadPacket.CONFIG_STREAM_CODEC.decode(buffer);
                            customPayloadPacket.handle(listener);
                        }
                    } else if (listener instanceof ClientPacketListener) {
                        var customPayloadPacket = ClientboundCustomPayloadPacket.GAMEPLAY_STREAM_CODEC.decode(buffer);
                        customPayloadPacket.handle(listener);
                    }
                }
                if (previousScreen != context.client().gui.screen()) {
                    context.client().gui.setScreen(previousScreen);
                }
            }
        });

        // Setup custom debug screen info
        Map<DebugScreenProfile, Map<ResourceKey<DebugScreenEntry>, DebugScreenEntryStatus>> newProfiles = new LinkedHashMap<>();
        for (Map.Entry<DebugScreenProfile, Map<ResourceKey<DebugScreenEntry>, DebugScreenEntryStatus>> entry : DebugScreenEntries.PROFILES.entrySet()) {
            var newMap = new LinkedHashMap<>(entry.getValue());
            newMap.put(RECORDING_INFO_DEBUG_SCREEN_KEY, DebugScreenEntryStatus.IN_OVERLAY);
            newProfiles.put(entry.getKey(), Collections.unmodifiableMap(newMap));
        }
        DebugScreenEntries.PROFILES = Collections.unmodifiableMap(newProfiles);

        ClientCommandRegistrationCallback.EVENT.register((dispatcher, registryAccess) -> {
            var flashback = ClientCommands.literal("flashback");
            flashback.then(ClientCommands.literal("start").executes(this::startRecordingReplay));
            flashback.then(ClientCommands.literal("finish").executes(this::finishRecordingReplay));
            flashback.then(ClientCommands.literal("end").executes(this::finishRecordingReplay));
            flashback.then(ClientCommands.literal("pause").executes(ctx -> {
                pauseRecordingReplay(true);
                return 0;
            }));
            flashback.then(ClientCommands.literal("unpause").executes(ctx -> {
                pauseRecordingReplay(false);
                return 0;
            }));
            flashback.then(ClientCommands.literal("config").executes(this::openFlashbackConfig));
            flashback.then(ClientCommands.literal("mark")
                .executes(command -> {
                    this.addMarker(null, null, null);
                    return 0;
                }).then(ClientCommands.argument("color", BetterColorArgument.color()).executes(command -> {
                    int colour = command.getArgument("color", Integer.class);
                    this.addMarker(colour, null, null);
                    return 0;
                }).then(ClientCommands.argument("savePosition", BoolArgumentType.bool()).executes(command -> {
                    int colour = command.getArgument("color", Integer.class);
                    boolean savePosition = command.getArgument("savePosition", Boolean.class);
                    this.addMarker(colour, savePosition, null);
                    return 0;
                }).then(ClientCommands.argument("description", StringArgumentType.greedyString()).executes(command -> {
                    int colour = command.getArgument("color", Integer.class);
                    boolean savePosition = command.getArgument("savePosition", Boolean.class);
                    String description = command.getArgument("description", String.class);
                    this.addMarker(colour, savePosition, description);
                    return 0;
                })))));
            dispatcher.register(flashback);
        });

        CommandRegistrationCallback.EVENT.register((dispatcher, registryAccess, environment) -> {
            if (!Flashback.isInReplay() && !isOpeningReplay) {
                return;
            }

            String hideName = "hide";
            if (dispatcher.findNode(Collections.singleton("hide")) != null) {
                hideName = "hide_flashback";
            }
            var hideEntity = Commands.literal(hideName).then(Commands.argument("targets", EntityArgument.entities()).executes(command -> {
                EditorState editorState = EditorStateManager.getCurrent();
                if (!Flashback.isInReplay() || editorState == null) {
                    command.getSource().sendFailure(Component.translatable("flashback.command_only_inside_replay", Component.literal("hide")));
                    return 0;
                }
                var entities = EntityArgument.getEntities(command, "targets");

                for (Entity entity : entities) {
                    editorState.hideDuringExport.add(entity.getUUID());
                }

                int count = entities.size();
                command.getSource().sendSuccess(() -> Component.translatable("flashback.hide_command.n_entities_hidden", Component.literal(String.valueOf(count))), false);
                return 0;
            }));
            dispatcher.register(hideEntity);

            String showName = "show";
            if (dispatcher.findNode(Collections.singleton("show")) != null) {
                showName = "show_flashback";
            }
            var showEntity = Commands.literal(showName).then(Commands.argument("targets", EntityArgument.entities()).executes(command -> {
                EditorState editorState = EditorStateManager.getCurrent();
                if (!Flashback.isInReplay() || editorState == null) {
                    command.getSource().sendFailure(Component.translatable("flashback.command_only_inside_replay", Component.literal("show")));
                    return 0;
                }
                var entities = EntityArgument.getEntities(command, "targets");

                for (Entity entity : entities) {
                    editorState.hideDuringExport.remove(entity.getUUID());
                }

                int count = entities.size();
                command.getSource().sendSuccess(() -> Component.translatable("flashback.show_command.n_entities_shown", Component.literal(String.valueOf(count))), false);
                return 0;
            }));
            dispatcher.register(showEntity);
        });

        ClientPlayConnectionEvents.JOIN.register((handler, sender, client) -> {
            if (!Flashback.isInReplay() && Flashback.getConfig().recordingControls.automaticallyStart && RECORDER == null) {
                delayedStartRecording = 20;
            }
            if (FabricLoader.getInstance().isModLoaded("voicechat")) {
                SimpleVoiceChatPlayback.cleanUp();
            }
        });

        AtomicReference<String> unsupportedLoader = new AtomicReference<>(findUnsupportedLoaders());

        AtomicBoolean synchronizeTickingCanTickClient = new AtomicBoolean(true);
        AtomicBoolean synchronizeTickingCanTickServer = new AtomicBoolean(true);

        ClientTickEvents.END_CLIENT_TICK.register(minecraft -> {
            updateIsInReplay();

            boolean fakeScreenOpen = false;
            if (Flashback.isInReplay()) {
                AccurateEntityPositionHandler.tick();

                Entity camera = Minecraft.getInstance().getCameraEntity();
                LocalPlayer player = Minecraft.getInstance().player;
                if (player != null && camera != null && camera != player) {
                    // Fix for camera entity sometimes being incorrect when respawning
                    if (camera.isRemoved()) {
                        Entity other = player.level().getEntity(camera.getId());
                        if (other != null && !other.isRemoved()) {
                            Minecraft.getInstance().setCameraEntity(other);
                        }
                    }

                    // Update screen spectate state
                    if (camera instanceof Player cameraPlayer) {
                        applyPovStateScreen(fakeScreenHudElement, cameraPlayer, true);
                        fakeScreenOpen = true;
                    }
                }
            }
            if (!fakeScreenOpen) {
                fakeScreenHudElement.close();
            }

            Flashback.getConfig().tickDelayedSave();

            synchronizeTickingCanTickServer.set(true);
        });

        HudElementRegistry.addLast(Identifier.fromNamespaceAndPath("flashback", "hud"), graphics -> {
            ReplayServer replayServer = Flashback.getReplayServer();
            if (replayServer == null) {
                return;
            }
            if (Flashback.config.overlay.rtcOverlay) {
                long millis = replayServer.getInterpolatedRtc();
                if (millis != 0) {
                    ZonedDateTime dateTime = Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault());
                    String dateString = DateTimeFormatter.ofPattern("dd/MMM/uuuu HH:mm:ss.SSS zzz").format(dateTime);

                    Font font = Minecraft.getInstance().font;
                    int dateWidth = font.width(dateString);

                    final int outerPadding = 2;
                    final int innerPadding = 2;

                    int dateLeft = graphics.guiWidth() - outerPadding - innerPadding - dateWidth;
                    int fillLeft = dateLeft - innerPadding;

                    int textTop = outerPadding + innerPadding;

                    graphics.fill(fillLeft, outerPadding, graphics.guiWidth() - 2, 4 + font.lineHeight-1 + 2, 0x80000000);
                    graphics.text(font, dateString, dateLeft, textTop, -1, true);
                }
            }
        });

        ClientTickEvents.START_CLIENT_TICK.register(minecraft -> {
            if (RECORDER != null && Flashback.config.advanced.synchronizeTicking && minecraft.hasSingleplayerServer()) {
                boolean isLevelLoaded = !(minecraft.gui.screen() instanceof LevelLoadingScreen);
                boolean willRecord = minecraft.level != null && (minecraft.gui.overlay() == null || !minecraft.gui.overlay().isPausing()) &&
                    !minecraft.isPaused() && !RECORDER.isPaused() && isLevelLoaded;
                while (willRecord && !synchronizeTickingCanTickClient.compareAndSet(true, false)) {
                    LockSupport.parkNanos("flashback synchronized ticking: waiting for server", 100000L);
                }
            }

            if (canReplaceScreen(minecraft.gui.screen())) {
                openNewScreen(unsupportedLoader, minecraft.gui.screen());
            }

            if (minecraft.level != null && delayedStartRecording > 0) {
                IntegratedServer integratedServer = minecraft.getSingleplayerServer();
                if (integratedServer != null && integratedServer.getClass() != IntegratedServer.class) {
                    delayedStartRecording = 0; // Only allow on actual integrated servers, not replay servers or any other custom server a mod might spin up
                } else if (Flashback.getConfig().recordingControls.automaticallyStart && RECORDER == null) {
                    delayedStartRecording -= 1;
                    if (delayedStartRecording == 0) {
                        startRecordingReplay();
                    }
                } else {
                    delayedStartRecording = 0;
                }
            }

            updateIsInReplay();

            if (RECORDER != null) {
                RECORDER.startTick();
            }

            if (createMarker1KeyBind.consumeClick()) {
                addMarker(Flashback.config.marker.markerOptions1);
            }
            if (createMarker2KeyBind.consumeClick()) {
                addMarker(Flashback.config.marker.markerOptions2);
            }
            if (createMarker3KeyBind.consumeClick()) {
                addMarker(Flashback.config.marker.markerOptions3);
            }
            if (createMarker4KeyBind.consumeClick()) {
                addMarker(Flashback.config.marker.markerOptions4);
            }
        });

        ServerTickEvents.END_SERVER_TICK.register(minecraftServer -> {
            synchronizeTickingCanTickClient.set(true);
        });

        ServerTickEvents.START_SERVER_TICK.register(minecraftServer -> {
            if (RECORDER != null && Flashback.config.advanced.synchronizeTicking) {
                while (!synchronizeTickingCanTickServer.compareAndSet(true, false)) {
                    LockSupport.parkNanos("flashback synchronized ticking: waiting for client", 100000L);
                }
            }
        });

        if (FabricLoader.getInstance().isModLoaded("distanthorizons")) {
            if (DhApi.getApiMajorVersion() >= 4) {
                Flashback.LOGGER.info("DistantHorizons detected. Enabling Flashback+DistantHorizons integration");
                supportsDistantHorizons = true;
                DistantHorizonsSupport.register();
            } else {
                Flashback.LOGGER.error("DistantHorizons is installed, but API version is too low ({}). Disabling integration.", DhApi.getApiMajorVersion());
            }
        }

        if (FabricLoader.getInstance().isModLoaded("bobby")) {
            isBobbyLoaded = true;
        }
    }

    private static void applyPovStateScreen(FakeScreenHudElement fakeScreenHudElement, Player cameraPlayer, boolean tick) {
        PlayerPovAuxiliaryData aux = ((PlayerPovAuxExt)cameraPlayer).flashback$getPlayerPovAuxiliaryData();

        // Try to tick current fake screen
        if (tick && !fakeScreenHudElement.hasScreenFailed(fakeScreenHudElement.fakeScreenType())) {
            try {
                fakeScreenHudElement.tick();
            } catch (Exception e) {
                fakeScreenHudElement.failedScreen = fakeScreenHudElement.fakeScreenType();
                fakeScreenHudElement.close();
            }
        }

        // Try to set new fake screen
        if (!fakeScreenHudElement.hasScreenFailed(aux.screen)) {
            try {
                updateFakeScreen(cameraPlayer, aux, fakeScreenHudElement);

                if (aux.screen instanceof PovScreenType.Container container
                    && fakeScreenHudElement.fakeScreen() instanceof AbstractContainerScreen<?> containerScreen
                ) {
                    List<Slot> menuSlotList = containerScreen.getMenu().slots;
                    Set<SlotWidget> slotWidgets = new HashSet<>();
                    for (Integer slotIndex : container.quickCraftSlots()) {
                        if (slotIndex < menuSlotList.size()) {
                            Slot slot = menuSlotList.get(slotIndex);
                            for (Renderable renderable : containerScreen.renderables) {
                                if (renderable instanceof SlotWidget slotWidget && slotWidget.slot() == slot) {
                                    slotWidgets.add(slotWidget);
                                    break;
                                }
                            }
                        }
                    }

                    if (!Objects.equals(containerScreen.quickCraftSlots, slotWidgets)) {
                        containerScreen.quickCraftSlots.clear();
                        containerScreen.quickCraftSlots.addAll(slotWidgets);
                    }

                    containerScreen.isQuickCrafting = container.isQuickCrafting();
                    containerScreen.quickCraftingType = container.quickCraftingType();
                    containerScreen.recalculateQuickCraftRemaining();
                }
            } catch (Exception e) {
                fakeScreenHudElement.failedScreen = aux.screen;
                fakeScreenHudElement.close();
            }
        }
    }

    private static void updateFakeScreen(Player cameraPlayer, PlayerPovAuxiliaryData aux, FakeScreenHudElement fakeScreenHudElement) {
        if (aux.screen == null) {
            fakeScreenHudElement.close();
        } else {
            fakeScreenHudElement.setMouseScreenOffset(aux.mouseX, aux.mouseY);

            Screen fakeScreen = fakeScreenHudElement.fakeScreen();
            switch (aux.screen) {
                case PovScreenType.Chat chat -> {
                    if (fakeScreen instanceof ChatScreen chatScreen) {
                        if (!chatScreen.input.getValue().equals(chat.text())) {
                            chatScreen.insertText(chat.text(), true);
                        }
                    } else {
                        fakeScreenHudElement.open(new ChatScreen(chat.text(), false), aux.screen);
                    }
                }
                case PovScreenType.Container container -> {
                    if (cameraPlayer.containerMenu == fakeScreenHudElement.failedContainer || aux.failedToCreateMenu) {
                        fakeScreenHudElement.close();
                        return;
                    }
                    try {
                        boolean sameContainer = fakeScreen instanceof AbstractContainerScreen<?> containerScreen
                            && containerScreen.getMenu() == cameraPlayer.containerMenu;
                        switch (cameraPlayer.containerMenu) {
                            case InventoryMenu inventoryMenu -> {
                                if (sameContainer) {
                                    return;
                                }
                                fakeScreenHudElement.open(new InventoryScreen(cameraPlayer), aux.screen);
                            }
                            case HorseInventoryMenu horseMenu -> {
                                if (sameContainer) {
                                    return;
                                }
                                if (horseMenu.mount instanceof AbstractHorse abstractHorse) {
                                    int columns = horseMenu.mountContainer.getContainerSize() / AbstractMountInventoryMenu.INVENTORY_ROWS;
                                    fakeScreenHudElement.open(new HorseInventoryScreen(horseMenu, cameraPlayer.getInventory(), abstractHorse, columns), aux.screen);
                                } else {
                                    fakeScreenHudElement.close();
                                }
                            }
                            case NautilusInventoryMenu horseMenu -> {
                                if (sameContainer) {
                                    return;
                                }
                                if (horseMenu.mount instanceof AbstractNautilus abstractNautilus) {
                                    int columns = horseMenu.mountContainer.getContainerSize() / AbstractMountInventoryMenu.INVENTORY_ROWS;
                                    fakeScreenHudElement.open(new NautilusInventoryScreen(horseMenu, cameraPlayer.getInventory(), abstractNautilus, columns), aux.screen);
                                } else {
                                    fakeScreenHudElement.close();
                                }
                            }
                            default -> {
                                if (sameContainer && Objects.equals(fakeScreen.getTitle(), container.title())) {
                                    return;
                                }

                                MenuType targetMenuType = cameraPlayer.containerMenu.getType();
                                var ctor = MenuScreens.getConstructor(targetMenuType);

                                Screen screen = ctor.create(cameraPlayer.containerMenu, cameraPlayer.getInventory(), container.title());
                                fakeScreenHudElement.open(screen, aux.screen);
                            }
                        }
                    } catch (Exception e) {
                        Flashback.LOGGER.error("Unable to create screen for container", e);
                        fakeScreenHudElement.failedContainer = cameraPlayer.containerMenu;
                        fakeScreenHudElement.close();
                    }
                }
                case PovScreenType.Death death -> {
                    if (fakeScreen instanceof DeathScreen deathScreen
                        && Objects.equals(deathScreen.causeOfDeath, death.causeOfDeath())
                        && deathScreen.hardcore == death.hardcore()
                    ) {
                        return;
                    }
                    LocalPlayer localPlayer = Minecraft.getInstance().player;
                    int oldScore = localPlayer.getScore();
                    localPlayer.setScore(cameraPlayer.getScore());
                    fakeScreenHudElement.open(new DeathScreen(death.causeOfDeath(), death.hardcore(), localPlayer), aux.screen);
                    localPlayer.setScore(oldScore);
                }
            }

        }
    }

    private static void openNewScreen(AtomicReference<String> unsupportedLoader, Screen currentScreen) {
        if (unsupportedLoader.get() != null) {
            String loaderName = unsupportedLoader.get();
            unsupportedLoader.set(null);
            if (System.currentTimeMillis() > Flashback.getConfig().internal.nextUnsupportedModLoaderWarning) {
                Component warning = Component.translatable("flashback.unsupported_loader.message", Component.literal(loaderName));

                Minecraft.getInstance().gui.setScreen(new UnsupportedLoaderScreen(currentScreen,
                        Component.translatable("flashback.screen_unsupported"), warning));
                return;
            }
        }

        if (!pendingReplayRecovery.isEmpty()) {
            Component nl = FlashbackTextComponents.NEWLINE;
            Component title = Component.translatable("flashback.screen_recovery");
            Component description = Component.empty()
                    .append(Component.translatable("flashback.recovery1", Component.translatable("flashback.recovery2").withStyle(ChatFormatting.YELLOW))).append(nl)
                    .append(Component.translatable("flashback.recovery3")).append(nl).append(nl)
                    .append(Component.translatable("flashback.recovery4").withStyle(ChatFormatting.RED)).append(nl).append(nl)
                    .append(Component.translatable("flashback.recovery5").withStyle(ChatFormatting.GREEN));
            Minecraft.getInstance().gui.setScreen(new RecoverRecordingsScreen(currentScreen, title, description, recover -> {
                switch (recover) {
                    case RECOVER -> {
                        pendingReplaySave.addAll(pendingReplayRecovery);
                        pendingReplayRecovery.clear();
                    }
                    case SKIP -> {
                        pendingReplayRecovery.clear();
                    }
                    case DELETE -> {
                        TempFolderProvider.tryDeleteStaleFolders(TempFolderProvider.TempFolderType.RECORDING);
                        pendingReplayRecovery.clear();
                    }
                }
            }));
            return;
        }

        if (!pendingReplaySave.isEmpty()) {
            Path recordFolder = pendingReplaySave.getFirst();

            LocalDateTime dateTime = LocalDateTime.now();
            dateTime = dateTime.withNano(0);
            Minecraft.getInstance().gui.setScreen(new SaveReplayScreen(currentScreen, recordFolder, dateTime.toString()));
            return;
        }

        if (pendingUnsupportedModsForRecording != null) {
            String mods = StringUtils.join(pendingUnsupportedModsForRecording, ", ");
            Component title = Component.translatable("flashback.incompatible_with_recording");
            Component description = Component.translatable("flashback.incompatible_with_recording_description").append(Component.literal(mods).withStyle(ChatFormatting.RED));
            Minecraft.getInstance().gui.setScreen(new AlertScreen(() -> Minecraft.getInstance().gui.setScreen(currentScreen), title, description));
            pendingUnsupportedModsForRecording = null;
            return;
        }

        if (delayedOpenConfig) {
            openConfigScreen(currentScreen);
            delayedOpenConfig = false;
            return;
        }
    }

    public static Screen createConfigScreen(Screen oldScreen) {
        return Lattice.createConfigScreen(configElements, () -> {
            config.saveToDefaultFolder();
            Minecraft.getInstance().options.save();
        }, oldScreen);
    }

    public static void openConfigScreen(Screen oldScreen) {
        Minecraft.getInstance().gui.setScreen(createConfigScreen(oldScreen));
    }

    public static List<String> getReplayIncompatibleMods() {
        List<String> incompatible = new ArrayList<>();
        return incompatible;
    }

    public static List<String> getRecordingIncompatibleMods() {
        List<String> incompatible = new ArrayList<>();
        if (FabricLoader.getInstance().isModLoaded("farsight")) {
            incompatible.add("Farsight");
        }
        if (incompatible.isEmpty()) {
            return null;
        }
        return incompatible;
    }

    private static @Nullable String findUnsupportedLoaders() {
        if (FabricLoader.getInstance().isModLoaded("feather")) {
            return "Feather Client";
        } else {
            return null;
        }
    }

    private static boolean canReplaceScreen(Screen screen) {
        return screen == null || screen instanceof PauseScreen || screen instanceof TitleScreen
            || screen instanceof RealmsMainScreen || screen instanceof JoinMultiplayerScreen;
    }

    private void addMarker(FlashbackConfigV1.SubcategoryMarker.SubcategoryMarkerOptions options) {
        int colour;
        if (options.color == MarkerColour.CUSTOM_RGB) {
            String custom = options.customRGB.replaceAll("[^0-9a-fA-F]", "");
            if (custom.isEmpty()) {
                colour = 0;
            } else {
                colour = Integer.parseInt(custom, 16);
            }
        } else {
            colour = options.color.colour;
        }

        addMarker(colour, options.savePosition, options.description);
    }

    private void addMarker(@Nullable Integer colour, @Nullable Boolean savePosition, @Nullable String description) {
        Minecraft minecraft = Minecraft.getInstance();

        if (RECORDER == null) {
            minecraft.gui.hud.getChat().addClientSystemMessage(Component.translatable("flashback.mark_command.not_recording").withStyle(ChatFormatting.RED));
            return;
        }

        ReplayMarker.MarkerPosition position = null;
        if (savePosition == null || savePosition) {
            Entity camera = Minecraft.getInstance().getCameraEntity();
            if (camera != null) {
                position = new ReplayMarker.MarkerPosition(camera.getEyePosition().toVector3f(),
                    camera.level().dimension().toString());
            }
        }

        if (description != null && description.isBlank()) {
            description = null;
        }

        String feedback;
        if (description != null) {
            feedback = I18n.get("flashback.mark.added_with_description", description);
        } else if (colour != null) {
            feedback = I18n.get("flashback.mark.added_with_color", Integer.toHexString(colour));
        } else {
            feedback = I18n.get("flashback.mark.added");
        }

        if (position != null) {
            feedback += I18n.get("flashback.mark.added_at", position.position().x, position.position().y, position.position().z);
        }

        if (colour == null) {
            colour = 0xFF5555;
        }

        if (description != null) {
            description = description.trim();
            if (description.isEmpty()) {
                description = null;
            }
        }

        minecraft.gui.hud.getChat().addClientSystemMessage(Component.literal(feedback));
        RECORDER.addMarker(new ReplayMarker(colour, position, description));
    }

    private void deleteUnusedReplayStates() {
        Path flashbackDir = Flashback.getDataDirectory();
        Path replayDir = Flashback.getReplayFolder();
        Path replayStatesDir = flashbackDir.resolve("editor_states");

        if (!Files.exists(replayDir) || !Files.isDirectory(replayDir)) {
            return;
        }
        if (!Files.exists(replayStatesDir) || !Files.isDirectory(replayStatesDir)) {
            return;
        }

        List<String> recentReplays = new ArrayList<>(Flashback.config.internal.recentReplays);

        CompletableFuture.runAsync(() -> {
            long currentTime = System.currentTimeMillis();
            Map<UUID, Path> replayStates = new HashMap<>();

            // Find existing replay states
            try (DirectoryStream<Path> directoryStream = Files.newDirectoryStream(replayStatesDir)) {
                for (Path path : directoryStream) {
                    String filename = path.getFileName().toString();

                    String withoutExtension = null;

                    if (filename.endsWith(".json")) {
                        withoutExtension = filename.substring(0, filename.length() - 5);
                    } else if (filename.endsWith(".json.old")) {
                        withoutExtension = filename.substring(0, filename.length() - 9);
                    }

                    try {
                        boolean used = false;

                        JsonObject jsonObject = FlashbackGson.COMPRESSED.fromJson(Files.readString(path), JsonObject.class);
                        if (jsonObject.has("usedByPaths")) {
                            for (JsonElement usedBy : jsonObject.get("usedByPaths").getAsJsonArray()) {
                                String usedByStr = usedBy.getAsString();
                                if (recentReplays.contains(usedByStr)) {
                                    used = true;
                                    break;
                                }

                                Path usedByPath = Path.of(usedBy.getAsString());
                                if (Files.exists(usedByPath)) {
                                    used = true;
                                    break;
                                }
                            }
                        }

                        if (used) {
                            continue;
                        }
                    } catch (Exception ignored) {}

                    BasicFileAttributeView attributeView = Files.getFileAttributeView(path, BasicFileAttributeView.class);
                    BasicFileAttributes basicFileAttributes = attributeView.readAttributes();

                    long lastModified = Math.max(basicFileAttributes.creationTime().toMillis(), basicFileAttributes.lastModifiedTime().toMillis());
                    long timeDifference = Math.abs(currentTime - lastModified);
                    if (timeDifference < Duration.ofDays(30).toMillis()) {
                        continue;
                    }

                    if (withoutExtension != null) {
                        UUID uuid;
                        try {
                            uuid = UUID.fromString(withoutExtension);
                        } catch (Exception ignored) {
                            continue;
                        }

                        replayStates.put(uuid, path);
                    }
                }
            } catch (IOException ignored) {}

            if (replayStates.isEmpty()) {
                return;
            }

            // Find which uuids are still valid because they have replays
            Set<UUID> replayUuids = new HashSet<>();
            Set<Path> checkedReplayPaths = new HashSet<>();

            try {
                for (String recentReplayStr : recentReplays) {
                    Path path = Path.of(recentReplayStr);
                    if (!checkedReplayPaths.add(path)) {
                        continue;
                    }
                    if (!Files.exists(path)) {
                        continue;
                    }
                    readReplayUuidIntoSet(path, replayUuids);
                }
            } catch (IOException e) {
                Flashback.LOGGER.error("Unable read replay uuid", e);
                return;
            }

            try {
                Files.walkFileTree(replayDir, new FileVisitor<>() {
                    @Override
                    public @NotNull FileVisitResult preVisitDirectory(Path path, @NotNull BasicFileAttributes basicFileAttributes) {
                        return FileVisitResult.CONTINUE;
                    }

                    @Override
                    public @NotNull FileVisitResult visitFile(Path path, @NotNull BasicFileAttributes basicFileAttributes) throws IOException {
                        if (!checkedReplayPaths.add(path)) {
                            return FileVisitResult.CONTINUE;
                        }
                        readReplayUuidIntoSet(path, replayUuids);
                        return FileVisitResult.CONTINUE;
                    }

                    @Override
                    public @NotNull FileVisitResult visitFileFailed(Path path, @NotNull IOException e) {
                        return FileVisitResult.CONTINUE;
                    }

                    @Override
                    public @NotNull FileVisitResult postVisitDirectory(Path path, @Nullable IOException e) {
                        return FileVisitResult.CONTINUE;
                    }
                });
            } catch (IOException e) {
                Flashback.LOGGER.error("Unable to iterate replay directory or read replay uuid", e);
                return;
            }

            for (Map.Entry<UUID, Path> entry : replayStates.entrySet()) {
                if (!replayUuids.contains(entry.getKey())) {
                    try {
                        Files.deleteIfExists(entry.getValue());
                    } catch (IOException ignored) {}
                }
            }
        }, Util.backgroundExecutor());
    }

    private static void readReplayUuidIntoSet(Path path, Set<UUID> replayUuids) throws IOException {
        if (!path.toString().endsWith(".zip")) {
            return;
        }

        String metadataString = null;

        try (FileSystem fs = FileSystems.newFileSystem(path)) {
            Path metadataPath = fs.getPath("/metadata.json");
            if (Files.exists(metadataPath)) {
                metadataString = Files.readString(metadataPath);
            }
        }

        if (metadataString != null) {
            JsonObject metadataJson = new Gson().fromJson(metadataString, JsonObject.class);
            FlashbackMeta metadata = FlashbackMeta.fromJson(metadataJson);
            if (metadata != null) {
                replayUuids.add(metadata.replayIdentifier);
            }
        }
    }

    public static FlashbackConfigV1 getConfig() {
        return config;
    }

    @Nullable
    public static ReplayServer getReplayServer() {
        if (Minecraft.getInstance().getSingleplayerServer() instanceof ReplayServer replayServer) {
            return replayServer;
        }
        return null;
    }

    public static void removePendingReplaySave(Path recordFolder) {
        pendingReplaySave.remove(recordFolder);
    }

    public static boolean isExporting() {
        return EXPORT_JOB != null && EXPORT_JOB.isRunning();
    }

    public static void updateIsInReplay() {
        isInReplay = Minecraft.getInstance().getSingleplayerServer() instanceof ReplayServer;
    }

    public static boolean isInReplay() {
        return isInReplay || isOpeningReplay;
    }

    public static long getVisualMillis() {
        ReplayServer replayServer = Flashback.getReplayServer();
        if (replayServer != null) {
            float tick;

            ExportJob exportJob = Flashback.EXPORT_JOB;
            if (exportJob != null) {
                tick = (float) exportJob.getCurrentTickDouble();
            } else {
                tick = (float) replayServer.getPartialReplayTick();
            }

            return (long)(tick * 50L);
        } else {
            return Util.getMillis();
        }
    }

    private int startRecordingReplay(CommandContext<FabricClientCommandSource> command) {
        startRecordingReplay();
        return 0;
    }

    private int finishRecordingReplay(CommandContext<FabricClientCommandSource> command) {
        finishRecordingReplay();
        return 0;
    }

    private int openFlashbackConfig(CommandContext<FabricClientCommandSource> command) {
        delayedOpenConfig = true;
        return 0;
    }

    public static void startRecordingReplay() {
        if (RECORDER != null) {
            SystemToast.add(Minecraft.getInstance().gui.toastManager(), FlashbackSystemToasts.RECORDING_TOAST,
                    Component.translatable("flashback.toast.already_recording"), Component.translatable("flashback.toast.already_recording_description"));
            return;
        }

        List<String> unsupported = getRecordingIncompatibleMods();
        if (unsupported != null && !unsupported.isEmpty()) {
            pendingUnsupportedModsForRecording = unsupported;
            return;
        }

        RECORDER = new Recorder(Minecraft.getInstance().player.registryAccess());
        if (Flashback.getConfig().recordingControls.showRecordingToasts) {
            SystemToast.add(Minecraft.getInstance().gui.toastManager(), FlashbackSystemToasts.RECORDING_TOAST,
                    FlashbackTextComponents.FLASHBACK, Component.translatable("flashback.toast.started_recording"));
        }
    }

    public static void pauseRecordingReplay(boolean pause) {
        RECORDER.setPaused(pause);

        if (Flashback.getConfig().recordingControls.showRecordingToasts) {
            SystemToast.add(Minecraft.getInstance().gui.toastManager(), FlashbackSystemToasts.RECORDING_TOAST,
                    FlashbackTextComponents.FLASHBACK, Component.translatable(pause ? "flashback.toast.paused_recording" : "flashback.toast.unpaused_recording"));
        }
    }

    public static void cancelRecordingReplay() {
        Recorder recorder = RECORDER;
        RECORDER = null;

        Path recordFolder = recorder.finish();
        try {
            FileUtils.deleteDirectory(recordFolder.toFile());
        } catch (Exception e) {
            Flashback.LOGGER.error("Exception deleting record folder", e);
        }

        if (Flashback.getConfig().recordingControls.showRecordingToasts) {
            SystemToast.add(Minecraft.getInstance().gui.toastManager(), FlashbackSystemToasts.RECORDING_TOAST,
                FlashbackTextComponents.FLASHBACK, Component.translatable("flashback.toast.cancelled_recording"));
        }
    }

    public static void finishRecordingReplay() {
        if (RECORDER == null) {
            SystemToast.add(Minecraft.getInstance().gui.toastManager(), FlashbackSystemToasts.RECORDING_TOAST,
                    Component.translatable("flashback.toast.not_recording"), Component.translatable("flashback.toast.cant_finish_when_not_recording"));
            return;
        }

        Recorder recorder = RECORDER;
        RECORDER = null;
        recorder.endTickWithContext(true);

        if (Flashback.getConfig().recordingControls.quicksave) {
            Path replayDir = getReplayFolder();

            if (!Files.exists(replayDir)) {
                try {
                    Files.createDirectories(replayDir);
                } catch (IOException ignored) {}
            }

            String filename;
            try {
                LocalDateTime dateTime = LocalDateTime.now();
                dateTime = dateTime.withNano(0);
                filename = FileUtil.findAvailableName(replayDir, dateTime.toString(), ".zip");
            } catch (IOException e) {
                Flashback.LOGGER.error("Error while trying to determine filename", e);
                filename = UUID.randomUUID() + ".zip";
            }

            Path outputFile = replayDir.resolve(filename);
            ReplayExporter.export(recorder.finish(), outputFile, null);
        } else {
            pendingReplaySave.add(recorder.finish());
        }

        if (Flashback.getConfig().recordingControls.showRecordingToasts) {
            SystemToast.add(Minecraft.getInstance().gui.toastManager(), FlashbackSystemToasts.RECORDING_TOAST,
                FlashbackTextComponents.FLASHBACK, Component.translatable("flashback.toast.finished_recording"));
        }
    }

    @Nullable
    public static AbstractClientPlayer getSpectatingPlayer() {
        if (!isInReplay()) {
            return null;
        }
        if (Minecraft.getInstance().getCameraEntity() instanceof AbstractClientPlayer clientPlayer) {
            if (clientPlayer != Minecraft.getInstance().player) {
                return clientPlayer;
            }
        }
        return null;
    }

    public static void openReplayFromFileBrowser() {
        String defaultFolder = Flashback.getReplayFolder().toString();
        AsyncFileDialogs.openFileDialog(defaultFolder, "Zip File", "zip").thenAccept(pathStr -> {
            if (pathStr != null) {
                Path path = Path.of(pathStr);
                Minecraft.getInstance().submit(() -> {
                    Flashback.openReplayWorld(path);
                });
            }
        });
    }

    public static GameRules createReplayGameRules(FeatureFlagSet featureFlagSet) {
        GameRules gameRules = new GameRules(featureFlagSet);
        gameRules.set(GameRules.SPAWN_MOBS, false, null);
        gameRules.set(GameRules.ENTITY_DROPS, false, null);
        gameRules.set(GameRules.SHOW_ADVANCEMENT_MESSAGES, false, null);
        gameRules.set(GameRules.RAIDS, false, null);
        gameRules.set(GameRules.SPAWN_PATROLS, false, null);
        gameRules.set(GameRules.SPAWN_WARDENS, false, null);
        gameRules.set(GameRules.SPAWN_WANDERING_TRADERS, false, null);
        gameRules.set(GameRules.SPREAD_VINES, false, null);
        gameRules.set(GameRules.FIRE_SPREAD_RADIUS_AROUND_PLAYER, 0, null);
        gameRules.set(GameRules.ADVANCE_WEATHER, false, null);
        gameRules.set(GameRules.RANDOM_TICK_SPEED, 0, null);
        return gameRules;
    }

    public static void openReplayWorld(Path path) {
        // Disconnect
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.level != null) {
            minecraft.level.disconnect(Component.empty());
        }
        minecraft.disconnectWithProgressScreen();
        minecraft.gui.setScreen(new TitleScreen());

        ReplayUI.shownRegistryErrorWarning = false;
        ReplayUI.shownPlayerSpawnErrorWarning = false;

        // Add as recent
        String pathStr = path.toString();
        FlashbackConfigV1 config = Flashback.getConfig();
        config.internal.recentReplays.remove(pathStr);
        config.internal.recentReplays.add(0, pathStr);
        if (config.internal.recentReplays.size() > 32) {
            config.internal.recentReplays.remove(config.internal.recentReplays.size() - 1);
        }
        config.delayedSaveToDefaultFolder();

        // Actually load
        FileSystem playbackFileSystem = null;
        try {
            FlashbackMeta metadata;
            try {
                Flashback.LOGGER.info("Loading replay from {}", path);

                playbackFileSystem = FileSystems.newFileSystem(path);

                // Try load metadata
                Path metadataPath = playbackFileSystem.getPath("/metadata.json");
                String metadataJson = Files.readString(metadataPath);
                metadata = FlashbackMeta.fromJson(FlashbackGson.PRETTY.fromJson(metadataJson, JsonObject.class));
                if (metadata == null) {
                    Flashback.LOGGER.error("Unable to read metadata from {}", path);
                    return;
                }

                // Log any changes to mod list
                if (metadata.modVersions != null) {
                    ModListHelper.calculateChanges(metadata.modVersions).log();
                }

                // Mark that editor state was used by this path so it doesn't get automatically cleaned up
                var editorState = EditorStateManager.get(metadata.replayIdentifier);
                editorState.usedByPaths.add(path.toString());
                editorState.markDirty();
            } catch (Exception e) {
                Flashback.LOGGER.error("Unable to read replay file", e);
                return;
            }

            isOpeningReplay = true;

            UUID replayUuid = UUID.randomUUID();
            Path replayTemp = TempFolderProvider.createTemp(TempFolderProvider.TempFolderType.SERVER, replayUuid);
            FileUtils.deleteDirectory(replayTemp.toFile());

            LevelStorageSource source = new LevelStorageSource(replayTemp.resolve("saves"), replayTemp.resolve("backups"),
                Minecraft.getInstance().directoryValidator(), Minecraft.getInstance().getFixerUpper());
            LevelStorageSource.LevelStorageAccess access = source.createAccess("replay");
            PackRepository packRepository = ServerPacksSource.createPackRepository(access);

            packRepository.reload();

            GameRules gameRules = createReplayGameRules(FeatureFlags.DEFAULT_FLAGS);

            WorldDataConfiguration worldDataConfiguration = new WorldDataConfiguration(new DataPackConfig(List.of(), List.of()), FeatureFlags.DEFAULT_FLAGS);
            LevelSettings levelSettings = new LevelSettings("Replay", GameType.SPECTATOR,
                new LevelSettings.DifficultySettings(Difficulty.NORMAL, false, true), true, worldDataConfiguration);
            WorldLoader.PackConfig packConfig = new WorldLoader.PackConfig(packRepository, worldDataConfiguration, false, true);
            WorldLoader.InitConfig initConfig = new WorldLoader.InitConfig(packConfig, Commands.CommandSelection.DEDICATED, PermissionSet.ALL_PERMISSIONS);

            WorldStem worldStem = Util.blockUntilDone(executor -> WorldLoader.load(initConfig, dataLoadContext -> {
                Registry<LevelStem> registry = new MappedRegistry<>(Registries.LEVEL_STEM, Lifecycle.stable()).freeze();

                Holder.Reference<Biome> plains = dataLoadContext.datapackWorldRegistries().lookupOrThrow(Registries.BIOME).get(Biomes.PLAINS).get();
                Holder.Reference<DimensionType> overworld = dataLoadContext.datapackWorldRegistries().lookupOrThrow(Registries.DIMENSION_TYPE).get(BuiltinDimensionTypes.OVERWORLD).get();

                WorldDimensions worldDimensions = new WorldDimensions(Map.of(LevelStem.OVERWORLD, new LevelStem(overworld, new EmptyLevelSource(plains))));
                WorldDimensions.Complete complete = worldDimensions.bake(registry);

                return new WorldLoader.DataLoadOutput<>(new LevelDataAndDimensions.WorldDataAndGenSettings(
                    new PrimaryLevelData(levelSettings, complete.specialWorldProperty(), complete.lifecycle()),
                    new WorldGenSettings(new WorldOptions(0L, false, false), worldDimensions)
                ), complete.dimensionsRegistryAccess());
            }, WorldStem::new, Util.backgroundExecutor(), executor)).get();

            ((MinecraftExt)Minecraft.getInstance()).flashback$startReplayServer(access, packRepository, worldStem, Optional.of(gameRules), new MinecraftExt.StartReplayServerInfo(replayUuid, playbackFileSystem, metadata));
            playbackFileSystem = null;

            TaskbarManager.launchTaskbarManager();
        } catch (Exception e) {
            throw new RuntimeException(e);
        } finally {
            if (playbackFileSystem != null) {
                try {
                    playbackFileSystem.close();
                } catch (Exception ignored) {}
            }

            isOpeningReplay = false;
        }
    }
}
