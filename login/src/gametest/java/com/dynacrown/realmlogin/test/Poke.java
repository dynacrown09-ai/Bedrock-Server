package com.dynacrown.realmlogin.test;

import java.util.concurrent.atomic.AtomicInteger;

import io.netty.buffer.ByteBuf;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;

import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/**
 * Another mod, as far as the server can tell: it sends the server a word and counts how often the
 * server heard it. A player who has not signed in must not be heard.
 */
public final class Poke implements ModInitializer {
	public static final AtomicInteger HEARD = new AtomicInteger();

	public record Word(String text) implements CustomPacketPayload {
		public static final CustomPacketPayload.Type<Word> TYPE = new CustomPacketPayload.Type<>(Identifier.fromNamespaceAndPath("realmlogin-test", "poke"));
		public static final StreamCodec<ByteBuf, Word> CODEC = StreamCodec.composite(ByteBufCodecs.stringUtf8(64), Word::text, Word::new);

		@Override
		public CustomPacketPayload.Type<Word> type() {
			return TYPE;
		}
	}

	@Override
	public void onInitialize() {
		PayloadTypeRegistry.serverboundPlay().register(Word.TYPE, Word.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(Word.TYPE, (word, context) -> HEARD.incrementAndGet());
	}
}
