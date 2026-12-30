package com.dynacrown.realmlogin.mixin;

import com.dynacrown.realmlogin.Guard;

import net.minecraft.network.protocol.common.ServerboundCustomPayloadPacket;
import net.minecraft.network.protocol.game.ServerboundChatCommandPacket;
import net.minecraft.network.protocol.game.ServerboundChatCommandSignedPacket;
import net.minecraft.network.protocol.game.ServerboundChatPacket;
import net.minecraft.network.protocol.game.ServerboundCommandSuggestionPacket;
import net.minecraft.network.protocol.game.ServerboundEditBookPacket;
import net.minecraft.network.protocol.game.ServerboundSignUpdatePacket;
import net.minecraft.server.network.ServerGamePacketListenerImpl;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * The few packets that do not go through the common door (see {@link PacketUtilsMixin}): chat,
 * commands, and the texts of books and signs, which the game first reads on the network's thread.
 * Of a player who has not signed in they are dropped here; of the commands only the two that
 * sign in get through.
 */
@Mixin(value = ServerGamePacketListenerImpl.class, priority = 500)
public abstract class GameListenerMixin {
	@Inject(method = "handleChat", at = @At("HEAD"), cancellable = true, require = 0)
	private void realmlogin$chat(ServerboundChatPacket packet, CallbackInfo info) {
		if (Guard.drops(this, null)) info.cancel();
	}

	@Inject(method = "handleChatCommand", at = @At("HEAD"), cancellable = true, require = 0)
	private void realmlogin$command(ServerboundChatCommandPacket packet, CallbackInfo info) {
		if (Guard.drops(this, packet)) info.cancel();
	}

	@Inject(method = "handleSignedChatCommand", at = @At("HEAD"), cancellable = true, require = 0)
	private void realmlogin$signedCommand(ServerboundChatCommandSignedPacket packet, CallbackInfo info) {
		if (Guard.drops(this, null)) info.cancel();
	}

	@Inject(method = "handleCustomCommandSuggestions", at = @At("HEAD"), cancellable = true, require = 0)
	private void realmlogin$suggestions(ServerboundCommandSuggestionPacket packet, CallbackInfo info) {
		if (Guard.drops(this, null)) info.cancel();
	}

	@Inject(method = "handleEditBook", at = @At("HEAD"), cancellable = true, require = 0)
	private void realmlogin$book(ServerboundEditBookPacket packet, CallbackInfo info) {
		if (Guard.drops(this, null)) info.cancel();
	}

	@Inject(method = "handleSignUpdate", at = @At("HEAD"), cancellable = true, require = 0)
	private void realmlogin$sign(ServerboundSignUpdatePacket packet, CallbackInfo info) {
		if (Guard.drops(this, null)) info.cancel();
	}

	/** Some versions of the game answer what mods send here, others one class up (see {@link CommonListenerMixin}). */
	@Inject(method = "handleCustomPayload", at = @At("HEAD"), cancellable = true, require = 0)
	private void realmlogin$fromMods(ServerboundCustomPayloadPacket packet, CallbackInfo info) {
		if (Guard.drops(this, packet)) info.cancel();
	}
}
