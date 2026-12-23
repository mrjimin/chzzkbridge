package io.github.mrjimin.chzzkbridge.mod

import io.github.mrjimin.chzzkbridge.Protocol
import net.minecraft.network.RegistryFriendlyByteBuf
import net.minecraft.network.codec.StreamCodec
import net.minecraft.network.protocol.common.custom.CustomPacketPayload
import net.minecraft.resources.Identifier

class BridgePayload(val data: ByteArray) : CustomPacketPayload {
    override fun type(): CustomPacketPayload.Type<BridgePayload> = TYPE

    companion object {
        val TYPE = CustomPacketPayload.Type<BridgePayload>(
            Identifier.fromNamespaceAndPath(Protocol.NAMESPACE, Protocol.CLIENT_PATH),
        )
        val CODEC: StreamCodec<RegistryFriendlyByteBuf, BridgePayload> = StreamCodec.of(
            { buffer, payload -> buffer.writeBytes(payload.data) },
            { buffer -> BridgePayload(ByteArray(buffer.readableBytes()).also { buffer.readBytes(it) }) },
        )
    }
}
