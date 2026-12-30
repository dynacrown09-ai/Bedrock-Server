package com.dynacrown.realmlogin;

import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

import com.dynacrown.realmlogin.core.Gate;

import net.minecraft.network.protocol.common.ServerboundCustomPayloadPacket;
import net.minecraft.network.protocol.game.ServerboundChatCommandPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;

/**
 * What the server takes from a player who has not signed in: next to nothing.
 *
 * <p>Everything a game sends is asked about here before the server acts on it (see the mixins).
 * Of a held player only what keeps the connection alive is let through, the sign-in itself, and
 * the two commands with which somebody signs in by typing. All else is dropped: moving,
 * digging, building, hitting, chests, chat, commands, and what other mods send. It is a list of
 * what is allowed, so whatever a later version of the game adds is refused until it is put here.
 */
public final class Guard {
	private Guard() {
	}

	/** Packets that keep a connection in order and do nothing in the world. Told by name, since not every version has every one. */
	private static final Set<String> HARMLESS = Set.of(
		"ServerboundKeepAlivePacket", "ServerboundPongPacket", "ServerboundPingRequestPacket",
		"ServerboundClientInformationPacket", "ServerboundAcceptTeleportationPacket", "ServerboundPlayerLoadedPacket",
		"ServerboundChunkBatchReceivedPacket", "ServerboundClientTickEndPacket", "ServerboundChatAckPacket",
		"ServerboundChatSessionUpdatePacket", "ServerboundResourcePackPacket", "ServerboundCookieResponsePacket",
		"ServerboundConfigurationAcknowledgedPacket");
	/** What only a player with no screen open can send: a click, a blow, a slot chosen, a line of chat. */
	private static final Set<String> BY_HAND = Set.of(
		"ServerboundSwingPacket", "ServerboundUseItemPacket", "ServerboundUseItemOnPacket", "ServerboundPlayerActionPacket",
		"ServerboundInteractPacket", "ServerboundSetCarriedItemPacket", "ServerboundContainerClickPacket",
		"ServerboundChatPacket", "ServerboundChatCommandPacket", "ServerboundChatCommandSignedPacket", "ServerboundCommandSuggestionPacket");
	/** What a game says about the channels it listens on; the server needs it to know who has this mod. */
	private static final Set<String> CHANNEL_TALK = Set.of("minecraft:register", "minecraft:unregister", "minecraft:brand");

	private static final AtomicInteger DROPPED = new AtomicInteger();
	private static final Map<String, AtomicInteger> BY_KIND = new ConcurrentHashMap<>();

	/**
	 * True when this packet comes from a player who is held and is not one of the few allowed.
	 * Called on the network's threads for every packet: it never waits.
	 *
	 * @param packet the packet, or null for one that is never allowed
	 */
	public static boolean drops(Object listener, Object packet) {
		if (!(listener instanceof ServerGamePacketListenerImpl game)) return false;
		Gate gate = RealmLogin.gate();
		if (gate == null) return false;
		ServerPlayer player = game.player;
		if (player == null || !gate.held(player.getUUID())) return false;
		String kind = packet == null ? "(chat, a command, a book or a sign)" : kind(packet);
		if (packet != null && allowed(packet)) {
			if (kind.equals("ServerboundPlayerLoadedPacket")) RealmLogin.loaded(player.getUUID());
			return false;
		}
		DROPPED.incrementAndGet();
		BY_KIND.computeIfAbsent(kind, k -> new AtomicInteger()).incrementAndGet();
		// With a dialog open a game cannot click, hit or chat. If it does, the dialog is gone: show it again.
		if (packet == null || BY_HAND.contains(kind)) RealmLogin.nudged(player.getUUID());
		return true;
	}

	/** The packet's kind: its class without the package, as "ServerboundMovePlayerPacket$Pos". */
	private static String kind(Object packet) {
		String name = packet.getClass().getName();
		return name.substring(name.lastIndexOf('.') + 1);
	}

	private static boolean allowed(Object packet) {
		if (packet instanceof ServerboundCustomPayloadPacket custom) {
			String channel = String.valueOf(custom.payload().type().id());
			return channel.equals(LoginPackets.ToServer.TYPE.id().toString()) || CHANNEL_TALK.contains(channel);
		}
		if (packet instanceof ServerboundChatCommandPacket command) return signsIn(command.command());
		return HARMLESS.contains(kind(packet));
	}

	/** Whether a typed command is one of the two with which a player without the mod signs in. */
	public static boolean signsIn(String command) {
		if (command == null) return false;
		String c = command.stripLeading().toLowerCase(Locale.ROOT);
		return c.equals("login") || c.startsWith("login ") || c.equals("register") || c.startsWith("register ");
	}

	/** How many packets of held players were dropped since the game started. */
	public static int dropped() {
		return DROPPED.get();
	}

	/** The same, by kind of packet: for the log and the test. */
	public static String droppedByKind() {
		Map<String, Integer> sorted = new TreeMap<>();
		BY_KIND.forEach((k, v) -> sorted.put(k.replace("Serverbound", "").replace("Packet", ""), v.get()));
		return sorted.toString();
	}
}
