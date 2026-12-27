package com.moulberry.flashback.packet;

import com.google.common.cache.CacheBuilder;
import com.google.common.cache.CacheLoader;
import com.google.common.cache.LoadingCache;
import com.moulberry.flashback.Flashback;
import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import net.minecraft.core.RegistryAccess;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.SkipPacketDecoderException;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.GameProtocols;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

public record FlashbackClientPovChanges(UUID playerUuid, List<Packet<? super ClientGamePacketListener>> packets) implements CustomPacketPayload {
    public static final Type<FlashbackClientPovChanges> TYPE = new Type<>(Flashback.createIdentifier("client_pov_changes"));

    public static final StreamCodec<RegistryFriendlyByteBuf, FlashbackClientPovChanges> STREAM_CODEC = new FlashbackClientPovChangesStreamCodec();

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    private static final LoadingCache<RegistryAccess, StreamCodec<ByteBuf, Packet<? super ClientGamePacketListener>>> packetCodecMap =
        CacheBuilder.newBuilder()
            .weakKeys()
            .expireAfterAccess(Duration.ofMinutes(1))
            .build(new CacheLoader<>() {
                @Override
                public StreamCodec<ByteBuf, Packet<? super ClientGamePacketListener>> load(RegistryAccess access) {
                    return GameProtocols.CLIENTBOUND_TEMPLATE.bind(RegistryFriendlyByteBuf.decorator(access)).codec();
                }
            });

    public static class FlashbackClientPovChangesStreamCodec implements StreamCodec<RegistryFriendlyByteBuf, FlashbackClientPovChanges> {
        @Override
        public FlashbackClientPovChanges decode(RegistryFriendlyByteBuf friendlyByteBuf) {
            if (!(friendlyByteBuf.registries() instanceof RegistryAccess registryAccess)) {
                throw new RuntimeException("Expected friendlyByteBuf to have RegistryAccess");
            }
            var gamePacketCodec = packetCodecMap.getUnchecked(registryAccess);

            UUID playerUuid = friendlyByteBuf.readUUID();
            int packetCount = friendlyByteBuf.readVarInt();

            List<Packet<? super ClientGamePacketListener>> packets = new ArrayList<>();

            for (int i = 0; i < packetCount; i++) {
                int size = friendlyByteBuf.readVarInt();
                var slice = new RegistryFriendlyByteBuf(friendlyByteBuf.readSlice(size), registryAccess);
                try {
                    packets.add(gamePacketCodec.decode(slice));
                } catch (SkipPacketDecoderException ignored) {}
            }

            return new FlashbackClientPovChanges(playerUuid, packets);
        }

        @Override
        public void encode(RegistryFriendlyByteBuf friendlyByteBuf, FlashbackClientPovChanges povChanges) {
            if (!(friendlyByteBuf.registries() instanceof RegistryAccess registryAccess)) {
                throw new RuntimeException("Expected friendlyByteBuf to have RegistryAccess");
            }
            var gamePacketCodec = packetCodecMap.getUnchecked(registryAccess);

            friendlyByteBuf.writeUUID(povChanges.playerUuid);
            friendlyByteBuf.writeVarInt(povChanges.packets.size());

            var tempByteBuf = new RegistryFriendlyByteBuf(Unpooled.buffer(), registryAccess);
            for (Packet<? super ClientGamePacketListener> packet : povChanges.packets) {
                tempByteBuf.clear();
                gamePacketCodec.encode(tempByteBuf, packet);

                friendlyByteBuf.writeVarInt(tempByteBuf.readableBytes());
                friendlyByteBuf.writeBytes(tempByteBuf);
            }
        }
    }

}
