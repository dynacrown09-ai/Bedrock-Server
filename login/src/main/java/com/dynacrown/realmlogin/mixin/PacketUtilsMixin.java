package com.dynacrown.realmlogin.mixin;

import com.dynacrown.realmlogin.Guard;

import net.minecraft.network.PacketListener;
import net.minecraft.network.PacketProcessor;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketUtils;
import net.minecraft.server.RunningOnDifferentThreadException;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * The one door nearly every packet goes through: whatever is to happen in the world is first
 * handed from the network's thread to the server's own, here. A packet of a player who has not
 * signed in is turned back at this door, in the way the game itself ends a packet's handling on
 * the network's thread; it is simply never handed on.
 */
@Mixin(value = PacketUtils.class, priority = 500)
public abstract class PacketUtilsMixin {
	@Inject(method = "ensureRunningOnSameThread(Lnet/minecraft/network/protocol/Packet;Lnet/minecraft/network/PacketListener;Lnet/minecraft/network/PacketProcessor;)V", at = @At("HEAD"), require = 0)
	private static void realmlogin$held(Packet<?> packet, PacketListener listener, PacketProcessor processor, CallbackInfo info) {
		// Only on the way in. What is already on the server's thread was let through before.
		if (!processor.isSameThread() && Guard.drops(listener, packet)) throw RunningOnDifferentThreadException.RUNNING_ON_DIFFERENT_THREAD;
	}
}
