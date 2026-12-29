package com.dynacrown.pocketphone;

import com.dynacrown.pocketphone.core.PhoneServer;
import com.dynacrown.pocketphone.core.Protocol;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LightBlock;
import net.minecraft.world.level.block.state.BlockState;

/**
 * The phone's torch, in the world: while a player's torch is on, an unseen light block stands
 * where their head is and moves along with them. It is only ever put into air or still water, and
 * only a light this class put there is ever taken away again.
 */
final class Lamps {
	/** Tells the clients, without waking the blocks next to it. */
	private static final int QUIET = 2;

	private record Lamp(ServerLevel level, BlockPos pos, boolean water) {
	}

	private static final Map<UUID, Lamp> LIT = new HashMap<>();

	private Lamps() {
	}

	/** Once a tick: every light follows its player; lights of torches that went out are removed. */
	static void tick(MinecraftServer server, PhoneServer phones) {
		if (LIT.isEmpty() && !phones.anyLamp()) return;
		for (Iterator<Map.Entry<UUID, Lamp>> it = LIT.entrySet().iterator(); it.hasNext();) {
			Map.Entry<UUID, Lamp> e = it.next();
			ServerPlayer player = server.getPlayerList().getPlayer(e.getKey());
			if (player != null && player.isAlive() && phones.lampOn(e.getKey().toString()) && here(player, e.getValue())) continue;
			remove(e.getValue());
			it.remove();
		}
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			UUID id = player.getUUID();
			if (LIT.containsKey(id) || !player.isAlive() || !phones.lampOn(id.toString())) continue;
			Lamp lamp = place(player);
			if (lamp != null) LIT.put(id, lamp);
		}
	}

	/** Takes every light away: the world is closing. */
	static void clear() {
		for (Lamp lamp : LIT.values()) remove(lamp);
		LIT.clear();
	}

	private static BlockPos head(ServerPlayer player) {
		return BlockPos.containing(player.getX(), player.getEyeY(), player.getZ());
	}

	/** True when the light still stands where the player's head is. */
	private static boolean here(ServerPlayer player, Lamp lamp) {
		if (player.level() != lamp.level()) return false;
		BlockPos head = head(player);
		if (!lamp.pos().equals(head) && !(lamp.pos().equals(head.below()) && !free(lamp.level(), head))) return false;
		return lamp.level().getBlockState(lamp.pos()).getBlock() == Blocks.LIGHT;
	}

	private static boolean free(ServerLevel level, BlockPos pos) {
		if (!level.isLoaded(pos)) return false;
		BlockState state = level.getBlockState(pos);
		return state.isAir() || state.getBlock() == Blocks.WATER && state.getFluidState().isSource();
	}

	/** Puts the light at the player's head, or at their feet when the head is inside something. */
	private static Lamp place(ServerPlayer player) {
		try {
			ServerLevel level = player.level();
			BlockPos pos = head(player);
			if (!free(level, pos)) pos = pos.below();
			if (!free(level, pos)) return null;
			boolean water = !level.getBlockState(pos).isAir();
			BlockState light = Blocks.LIGHT.defaultBlockState().setValue(LightBlock.LEVEL, Protocol.LAMP_LEVEL).setValue(LightBlock.WATERLOGGED, water);
			if (!level.setBlock(pos, light, QUIET, 0)) return null;
			return new Lamp(level, pos.immutable(), water);
		} catch (RuntimeException e) {
			PocketPhone.LOGGER.warn("A torch could not be lit: {}", e.toString());
			return null;
		}
	}

	private static void remove(Lamp lamp) {
		try {
			if (lamp.level().getBlockState(lamp.pos()).getBlock() != Blocks.LIGHT) return;
			BlockState was = lamp.water() ? Blocks.WATER.defaultBlockState() : Blocks.AIR.defaultBlockState();
			lamp.level().setBlock(lamp.pos(), was, QUIET, 0);
		} catch (RuntimeException e) {
			PocketPhone.LOGGER.warn("A torch's light could not be taken away: {}", e.toString());
		}
	}
}
