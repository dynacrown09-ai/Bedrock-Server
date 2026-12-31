package com.dynacrown.pocketphone;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;

import net.minecraft.commands.Commands;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.Item;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Pocket Phone, by Dynacrown.
 *
 * <p>This side runs wherever the world runs: on a server, and inside the game for a
 * single-player world. It knows the phone as an item, hands one to everybody who comes in, and
 * passes the phones' packets on. The phone itself, its screen and its apps, is on the client side.
 */
public class PocketPhone implements ModInitializer {
	public static final String MOD_ID = "pocketphone";
	public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);
	/** Who made this. Shown where the game shows text; the phone's own screen draws its crown. */
	public static final String CREDIT = "by Dynacrown\uD83D\uDC51";

	public static final ResourceKey<Item> PHONE_KEY = ResourceKey.create(Registries.ITEM, id("phone"));
	/** The phone as an item; set when the mod starts. */
	public static Item PHONE;

	/** What a right click with the phone does on the player's own computer. The client side sets it; a server has none. */
	public static volatile Runnable openOnClient;

	/** For the test in the game: how the server finds its admins, and whether this player is one. Asked on the server's thread. */
	public static String adminState(java.util.UUID player) {
		return ServerSide.adminState(player);
	}

	/** For the test in the game: how many locks and how many streams the server has. Asked on the server's thread. */
	public static int[] serverCounts() {
		return ServerSide.counts();
	}

	/** For the test in the game: which of DynaLock's guards are not in the game's code; empty when all are. */
	public static String lockGuardsMissing() {
		return McLocks.missingGuards();
	}

	@Override
	public void onInitialize() {
		PHONE = Registry.register(BuiltInRegistries.ITEM, PHONE_KEY, new PhoneItem(new Item.Properties().setId(PHONE_KEY).stacksTo(1)));
		PayloadTypeRegistry.serverboundPlay().register(PhonePackets.ToServer.TYPE, PhonePackets.ToServer.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(PhonePackets.ToClient.TYPE, PhonePackets.ToClient.CODEC);
		ServerSide.start();
		// "/phone" hands out another one, for whoever lost theirs.
		CommandRegistrationCallback.EVENT.register((dispatcher, context, selection) -> dispatcher.register(Commands.literal("phone").executes(c -> {
			ServerSide.give(c.getSource().getPlayerOrException(), true);
			return 1;
		})));
		LOGGER.info("Pocket Phone {} loaded", CREDIT);
	}

	public static Identifier id(String path) {
		return Identifier.fromNamespaceAndPath(MOD_ID, path);
	}
}
