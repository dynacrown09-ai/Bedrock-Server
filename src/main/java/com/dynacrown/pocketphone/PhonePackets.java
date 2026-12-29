package com.dynacrown.pocketphone;

import com.dynacrown.pocketphone.core.Protocol;

import io.netty.buffer.ByteBuf;

import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/**
 * How the phones' packets travel through the game: as one text each, the same text the phone and
 * {@link com.dynacrown.pocketphone.core.PhoneServer} speak everywhere else. The lengths are the
 * protocol's own, which were chosen to fit what the game lets a custom packet carry.
 */
public final class PhonePackets {
	private PhonePackets() {
	}

	/** From a phone to the server. */
	public record ToServer(String json) implements CustomPacketPayload {
		public static final CustomPacketPayload.Type<ToServer> TYPE = new CustomPacketPayload.Type<>(PocketPhone.id("up"));
		public static final StreamCodec<ByteBuf, ToServer> CODEC = StreamCodec.composite(ByteBufCodecs.stringUtf8(Protocol.MAX_C2S_CHARS), ToServer::json, ToServer::new);

		@Override
		public CustomPacketPayload.Type<ToServer> type() {
			return TYPE;
		}
	}

	/** From the server to a phone. */
	public record ToClient(String json) implements CustomPacketPayload {
		public static final CustomPacketPayload.Type<ToClient> TYPE = new CustomPacketPayload.Type<>(PocketPhone.id("down"));
		public static final StreamCodec<ByteBuf, ToClient> CODEC = StreamCodec.composite(ByteBufCodecs.stringUtf8(Protocol.MAX_S2C_CHARS), ToClient::json, ToClient::new);

		@Override
		public CustomPacketPayload.Type<ToClient> type() {
			return TYPE;
		}
	}
}
