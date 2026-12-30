package com.dynacrown.realmlogin.mixin;

import com.dynacrown.realmlogin.Guard;

import net.minecraft.network.protocol.common.ServerboundCustomPayloadPacket;
import net.minecraft.server.network.ServerCommonPacketListenerImpl;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * What mods send each other. Of a player who has not signed in, only the sign-in itself gets
 * through: no other mod on the server hears from them. This runs before the mods are asked.
 */
@Mixin(value = ServerCommonPacketListenerImpl.class, priority = 500)
public abstract class CommonListenerMixin {
	@Inject(method = "handleCustomPayload", at = @At("HEAD"), cancellable = true, require = 0)
	private void realmlogin$fromMods(ServerboundCustomPayloadPacket packet, CallbackInfo info) {
		if (Guard.drops(this, packet)) info.cancel();
	}
}
