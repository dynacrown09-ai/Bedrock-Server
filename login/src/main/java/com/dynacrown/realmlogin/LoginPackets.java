package com.dynacrown.realmlogin;

import com.dynacrown.realmlogin.core.Wire;

import io.netty.buffer.ByteBuf;

import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** How the server and the sign-in screen talk through the game: one short text each way (see {@link Wire}). */
public final class LoginPackets {
	private LoginPackets() {
	}

	/** From the screen to the server. */
	public record ToServer(String text) implements CustomPacketPayload {
		public static final CustomPacketPayload.Type<ToServer> TYPE = new CustomPacketPayload.Type<>(RealmLogin.id("up"));
		public static final StreamCodec<ByteBuf, ToServer> CODEC = StreamCodec.composite(ByteBufCodecs.stringUtf8(Wire.MAX_CHARS), ToServer::text, ToServer::new);

		@Override
		public CustomPacketPayload.Type<ToServer> type() {
			return TYPE;
		}
	}

	/** From the server to the screen. */
	public record ToClient(String text) implements CustomPacketPayload {
		public static final CustomPacketPayload.Type<ToClient> TYPE = new CustomPacketPayload.Type<>(RealmLogin.id("down"));
		public static final StreamCodec<ByteBuf, ToClient> CODEC = StreamCodec.composite(ByteBufCodecs.stringUtf8(Wire.MAX_CHARS), ToClient::text, ToClient::new);

		@Override
		public CustomPacketPayload.Type<ToClient> type() {
			return TYPE;
		}
	}
}
