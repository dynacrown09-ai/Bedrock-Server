package com.dynacrown.dynacore.core;

import java.io.IOException;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import com.dynacrown.dynacore.api.DynaMod;
import com.dynacrown.dynacore.api.DynaServer;

/**
 * Dyna's Core itself, without the server around it: the folder {@code dynacore}, the mods in
 * {@code dyna_mod}, their folders, their channels, and the textures for players who lack a mod.
 * The server (see the package {@code paper}) tells it what happens and does what it asks through
 * {@link Wire}; everything here is called on the server's own thread.
 */
public final class Core {
	/** The server, as far as Dyna's Core needs it. */
	public interface Wire {
		/** Makes a channel known to the server: {@code in} for what players send, {@code out} for what they are sent. */
		void open(String channel, boolean in, boolean out);

		/** False when the player is not there or their game does not listen on that channel. */
		boolean send(UUID player, String channel, byte[] data);

		boolean listens(UUID player, String channel);

		/** Blocks between two players; less than 0 when they are not in the same world, or one is not there. */
		double distance(UUID a, UUID b);

		Collection<UUID> players();

		String name(UUID player);

		/** The name or number the player's game reached the server by; null when that is not known. */
		String address(UUID player);

		/** Asks a player's game to download the textures. */
		void offer(UUID player, String url, byte[] hash, String prompt, boolean required);

		void log(String text);

		void warn(String text);
	}

	public static final String FOLDER = "dynacore", MODS = "dyna_mod", DATA = "data", PACK = "pack";
	/** The largest packet the game carries to a player. */
	public static final int MAX_PACKET = 1_048_576;
	/** Ticks after a player came in until the textures are offered: by then their game has said which mods it has. */
	private static final int OFFER_AFTER = 60;
	/** Ticks after a mod let a player go until they are offered the textures. */
	private static final int OFFER_AFTER_HOLD = 20;

	/** One mod from {@code dyna_mod}, and what Dyna's Core gives it. */
	public final class Loaded implements DynaServer {
		public final ModFile file;
		public final Path folder;
		private final Set<UUID> ready = new HashSet<>();
		/** The players this mod holds back: what they send reaches no other mod. */
		private final Set<UUID> holds = new HashSet<>();
		private DynaMod side;
		private URLClassLoader loader;
		private String state = "";
		private int faults;

		private Loaded(ModFile file, Path folder) {
			this.file = file;
			this.folder = folder;
		}

		/** In words: "running", "a folder and its textures", or what went wrong. */
		public String state() {
			return state;
		}

		public int players() {
			return ready.size();
		}

		@Override
		public String id() {
			return file.id;
		}

		@Override
		public Path folder() {
			return folder;
		}

		@Override
		public boolean send(UUID player, String channel, byte[] data) {
			if (player == null || data == null || data.length > MAX_PACKET || !file.out.contains(channel)) return false;
			return wire.send(player, channel, data);
		}

		@Override
		public boolean has(UUID player) {
			return ready.contains(player);
		}

		@Override
		public void hold(UUID player, boolean held) {
			if (player == null) return;
			if (held) holds.add(player);
			else holds.remove(player);
		}

		@Override
		public void log(String text) {
			wire.log("[" + file.name + "] " + text);
		}

		@Override
		public void warn(String text) {
			wire.warn("[" + file.name + "] " + text);
		}

		/** One mod's mistake is that mod's: it is written down (not endlessly) and the server goes on. */
		private void fault(String doing, Throwable t) {
			if (faults++ < 5) {
				wire.warn("[" + file.name + "] stumbled while " + doing + ": " + t);
				StackTraceElement[] at = t.getStackTrace();
				for (int i = 0; i < Math.min(6, at.length); i++) wire.warn("    at " + at[i]);
				if (faults == 5) wire.warn("[" + file.name + "] more of these are not written down");
			}
		}
	}

	private final Path folder;
	private final Wire wire;
	private final ClassLoader parent;
	private final int packFormat;
	private final String version;
	private final Map<String, Loaded> mods = new LinkedHashMap<>();
	/** File names in dyna_mod that were looked at, with their size then; -1 for one that was refused. */
	private final Map<String, Long> seen = new HashMap<>();
	/** A jar that was not there at the last look: it is read once its size has stopped changing. */
	private final Map<String, Long> arriving = new HashMap<>();
	private final Set<String> told = new HashSet<>();
	private final Map<UUID, Long> offerAt = new HashMap<>();
	private final Map<UUID, Integer> relayed = new HashMap<>();
	private Settings settings = new Settings();
	private Pack pack;
	private PackServer web;
	private long tick;
	private boolean running;

	/**
	 * @param folder     where {@code dynacore} is to be, as a rule inside the server's own folder
	 * @param parent     the class loader the mods' own classes see the server through
	 * @param packFormat the number of the game's resource packs, 0 when the server cannot say
	 */
	public Core(Path folder, Wire wire, ClassLoader parent, int packFormat, String version) {
		this.folder = folder;
		this.wire = wire;
		this.parent = parent;
		this.packFormat = packFormat;
		this.version = version;
	}

	public Path folder() {
		return folder;
	}

	public Collection<Loaded> mods() {
		return mods.values();
	}

	public Pack pack() {
		return pack;
	}

	public Settings settings() {
		return settings;
	}

	// ---------------------------------------------------------------- start and stop

	/** Makes the folders, reads the settings, takes in every jar in {@code dyna_mod} and gets the textures ready. */
	public void start() {
		running = true;
		boolean first = !Files.isDirectory(folder.resolve(MODS));
		try {
			Files.createDirectories(folder.resolve(MODS));
			Files.createDirectories(folder.resolve(DATA));
			Files.createDirectories(folder.resolve(PACK));
			Files.writeString(folder.resolve("README.txt"), readme(), StandardCharsets.UTF_8);
		} catch (IOException e) {
			wire.warn("The folder " + folder + " could not be made: " + e.getMessage() + ". Nothing can be done without it.");
			running = false;
			return;
		}
		settings = Settings.load(folder, wire::warn);
		if (first) wire.log("First start: the folder " + folder.toAbsolutePath() + " is made. Put your mods' jars into " + folder.resolve(MODS) + ".");
		scan(true);
		textures();
		if (mods.isEmpty()) wire.log("No mod in " + folder.resolve(MODS) + " yet. Put a mod's jar there; it is taken in within a few seconds.");
	}

	public void stop() {
		for (Loaded m : mods.values()) {
			if (m.side == null) continue;
			try {
				m.side.stop();
			} catch (Throwable t) {
				m.fault("stopping", t);
			}
			close(m);
		}
		mods.clear();
		seen.clear();
		arriving.clear();
		offerAt.clear();
		if (web != null) web.stop();
		web = null;
		running = false;
	}

	/** Reads the settings again and looks into {@code dyna_mod} at once. Returns what it found, in words. */
	public String reload() {
		if (!running) return "Dyna's Core is not running";
		settings = Settings.load(folder, wire::warn);
		int before = mods.size();
		scan(true);
		textures();
		return "settings read again; " + (mods.size() - before) + " new mod(s), " + mods.size() + " in all";
	}

	private void close(Loaded m) {
		m.side = null;
		m.holds.clear();
		if (m.loader != null) {
			try {
				m.loader.close();
			} catch (IOException e) {
				// Nothing to be done about it.
			}
			m.loader = null;
		}
	}

	// ---------------------------------------------------------------- the folder dyna_mod

	/**
	 * Looks for jars that were not there before. At the start every jar is taken as it is; later
	 * a new jar is taken once its size has stood still for one look, so that one that is still
	 * being copied is not read half.
	 */
	private boolean scan(boolean now) {
		List<Path> jars = new ArrayList<>();
		try (var list = Files.list(folder.resolve(MODS))) {
			list.filter(p -> Files.isRegularFile(p) && p.getFileName().toString().toLowerCase(java.util.Locale.ROOT).endsWith(".jar")).forEach(jars::add);
		} catch (IOException e) {
			tell("list", "The folder " + folder.resolve(MODS) + " could not be looked into: " + e.getMessage());
			return false;
		}
		jars.sort(null);
		boolean added = false;
		Set<String> there = new HashSet<>();
		for (Path jar : jars) {
			String name = jar.getFileName().toString();
			there.add(name);
			long size;
			try {
				size = Files.size(jar);
			} catch (IOException e) {
				continue;
			}
			Long known = seen.get(name);
			if (known != null) {
				if (known >= 0 && known != size) tell("changed " + name, name + " was changed. Restart the server to use the new one.");
				else if (known < 0 && -known - 1 != size) {
					// A jar that was refused and has been replaced: look at it again.
					seen.remove(name);
					arriving.put(name, size);
				}
				continue;
			}
			if (!now) {
				Long before = arriving.put(name, size);
				if (before == null || before != size || size == 0) continue;
			}
			arriving.remove(name);
			added |= take(jar, name, size);
		}
		arriving.keySet().retainAll(there);
		for (Map.Entry<String, Long> e : seen.entrySet()) {
			if (e.getValue() >= 0 && !there.contains(e.getKey())) tell("gone " + e.getKey(), e.getKey() + " was taken out of " + MODS + ". Its mod keeps running until the server restarts; its folder in " + DATA + " stays.");
		}
		return added;
	}

	private void tell(String key, String text) {
		if (told.add(key)) wire.warn(text);
	}

	private boolean take(Path jar, String name, long size) {
		ModFile file;
		try {
			file = ModFile.read(jar);
		} catch (IOException | RuntimeException e) {
			wire.warn(name + " is not taken in: " + e.getMessage());
			seen.put(name, -size - 1);
			return false;
		}
		Loaded other = mods.get(file.id);
		if (other != null) {
			wire.warn(name + " is not taken in: the mod \"" + file.id + "\" is there already, from " + other.file.jar.getFileName() + ". Keep one of the two.");
			seen.put(name, -size - 1);
			return false;
		}
		for (Loaded m : mods.values()) {
			for (String c : file.channels()) {
				if (m.file.channels().contains(c)) {
					wire.warn(name + " is not taken in: its channel " + c + " belongs to " + m.file.name + " already.");
					seen.put(name, -size - 1);
					return false;
				}
			}
		}
		seen.put(name, size);
		Loaded m = new Loaded(file, folder.resolve(DATA).resolve(file.id));
		mods.put(file.id, m);
		try {
			Files.createDirectories(m.folder);
			for (String f : file.folders) {
				Path p = m.folder.resolve(f).normalize();
				if (!p.startsWith(m.folder)) throw new IOException("the folder " + f + " is not inside the mod's own");
				Files.createDirectories(p);
			}
			Files.writeString(m.folder.resolve("about.txt"), about(file), StandardCharsets.UTF_8);
		} catch (IOException e) {
			m.state = "failed: its folder could not be made (" + e.getMessage() + ")";
			wire.warn(file.name + ": " + m.state);
			return true;
		}
		for (String c : file.in) wire.open(c, true, false);
		for (String c : file.out) wire.open(c, false, true);
		for (ModFile.Relay r : file.relay) wire.open(r.channel(), true, true);
		if (file.server.isEmpty()) {
			m.state = file.relay.isEmpty() ? "a folder and its textures" : "passing its packets between players";
			if (!file.made) {
				wire.log(file.name + " " + file.version + " (" + name + ") has no " + ModFile.MANIFEST + ": it gets its folder " + m.folder
						+ (file.assets > 0 ? " and its textures go to the players" : "") + ". Its own half for the server cannot run on Paper.");
			} else {
				wire.log(file.name + " " + file.version + " is taken in: " + m.state + ".");
			}
			return true;
		}
		try {
			m.loader = new URLClassLoader("DynaCore/" + file.id, new URL[] {jar.toUri().toURL()}, parent);
			Class<?> c = Class.forName(file.server, true, m.loader);
			if (!DynaMod.class.isAssignableFrom(c)) throw new IllegalStateException(file.server + " does not implement " + DynaMod.class.getName());
			m.side = (DynaMod) c.getDeclaredConstructor().newInstance();
			m.side.start(m);
			m.state = "running";
			wire.log(file.name + " " + file.version + " is running. Its folder: " + m.folder);
		} catch (Throwable t) {
			Throwable cause = t instanceof java.lang.reflect.InvocationTargetException && t.getCause() != null ? t.getCause() : t;
			m.state = "failed: " + cause;
			m.fault("starting", cause);
			wire.warn(file.name + " does not run on this server. Its folder and its textures are there all the same.");
			close(m);
			return true;
		}
		// A game learns which channels a server has when it joins, and not after.
		if (!wire.players().isEmpty()) wire.log(wire.players().size() + " player(s) are on the server: their games find " + file.name + " when they join again.");
		// Whoever is on the server already is told to the mod, as if they had just come in.
		for (UUID player : wire.players()) {
			try {
				m.side.joined(player, wire.name(player));
			} catch (Throwable t) {
				m.fault("greeting a player", t);
			}
		}
		return true;
	}

	private String about(ModFile f) {
		StringBuilder s = new StringBuilder();
		s.append(f.name).append(' ').append(f.version).append("\n\n");
		s.append("This folder belongs to the mod \"").append(f.id).append("\" (").append(f.jar.getFileName()).append(" in ").append(MODS).append(").\n");
		s.append("Dyna's Core made it; the mod keeps its files here. Back it up with the world.\n");
		s.append("Do not change files in it while the server runs.\n");
		if (!f.channels().isEmpty()) s.append("\nChannels: ").append(String.join(", ", f.channels())).append('\n');
		return s.toString();
	}

	private String readme() {
		return "Dyna's Core " + version + ", by Dynacrown\n"
				+ "\n"
				+ "This folder was made by the plugin Dyna's Core. It lets the server do its part for mods\n"
				+ "the players have in their own game, on a server that runs plugins (Paper) and not mods.\n"
				+ "\n"
				+ "  " + MODS + "/            Put the jar of a mod here: the very same jar the players put into their\n"
				+ "                        mods folder. It is taken in within a few seconds, without a restart.\n"
				+ "  " + DATA + "/<mod>/         What each mod keeps on the server. Made when the mod is taken in.\n"
				+ "  " + PACK + "/                The textures of all mods as one pack, for players without a mod.\n"
				+ "  " + Settings.FILE + "     The settings, with an explanation for each.\n"
				+ "\n"
				+ "In the console: \"dynacore\" lists the mods and what they do.\n"
				+ "\n"
				+ "Changing or removing a jar needs a restart of the server. A mod's folder in " + DATA + " is never deleted.\n";
	}

	// ---------------------------------------------------------------- textures

	private void textures() {
		List<String> notes = new ArrayList<>();
		List<ModFile> files = new ArrayList<>();
		for (Loaded m : mods.values()) files.add(m.file);
		Pack before = pack;
		try {
			pack = Pack.build(files, folder.resolve(PACK), packFormat, "Textures of the mods on this server (Dyna's Core)", notes);
		} catch (IOException | RuntimeException e) {
			wire.warn("The textures could not be put together: " + e.getMessage());
			pack = null;
		}
		for (String n : notes) wire.warn("Textures: " + n);
		boolean serve = pack != null && settings.offer && settings.url.isEmpty() && settings.port > 0;
		if (!serve && web != null) {
			web.stop();
			web = null;
		}
		if (serve && web == null) {
			try {
				web = new PackServer(settings.port);
			} catch (IOException | RuntimeException e) {
				wire.warn("The textures cannot be handed out on port " + settings.port + " (" + e.getMessage() + "). Players without a mod will not get them. "
						+ "Choose another port in " + Settings.FILE + ", or put " + pack.file + " on the web and set textures.url.");
			}
		}
		if (web != null) web.pack(pack);
		if (pack != null && (before == null || !before.hash.equals(pack.hash))) {
			wire.log("Textures: " + pack.files + " files of the mods are one pack, " + pack.file + " (" + pack.size / 1024 + " KB)"
					+ (web != null ? ", handed out on port " + web.port() : settings.url.isEmpty() ? ", not handed out" : ", handed out from " + settings.url) + ".");
		}
	}

	/** The port the textures are handed out on, or 0. */
	public int texturesPort() {
		return web == null ? 0 : web.port();
	}

	public int texturesServed() {
		return web == null ? 0 : web.served();
	}

	/** Where a player's game gets the textures; null when there are none or there is no way to hand them out. */
	public String texturesUrl(UUID player) {
		if (pack == null) return null;
		if (!settings.url.isEmpty()) return settings.url;
		if (web == null) return null;
		String host = host(settings.address.isEmpty() ? wire.address(player) : settings.address);
		return host == null ? null : "http://" + host + ":" + web.port() + "/" + pack.name;
	}

	/**
	 * The name or number of a server as it can stand in a web address, or null when {@code text} is
	 * none. A dot at the end and the game's port after it are taken off: some games send those.
	 */
	public static String host(String text) {
		if (text == null) return null;
		String host = text.trim();
		if (host.matches("[^:\\[\\]]+:[0-9]{1,5}")) host = host.substring(0, host.lastIndexOf(':'));
		if (host.endsWith(".")) host = host.substring(0, host.length() - 1);
		// A number of the newer kind stands in brackets in a web address.
		if (host.matches("[0-9A-Fa-f]*:[0-9A-Fa-f:.]*") && host.length() <= 45) host = "[" + host + "]";
		return host.matches("[A-Za-z0-9.\\-]{1,255}|\\[[0-9A-Fa-f:.]{2,45}\\]") ? host : null;
	}

	/** Asks a player to download the textures now. Returns what is in the way, or null when the player was asked. */
	public String offer(UUID player) {
		if (pack == null) return "no mod has textures";
		String url = texturesUrl(player);
		if (url == null) return "there is no address to hand the textures out from (see textures.address and textures.url in " + Settings.FILE + ")";
		List<String> names = new ArrayList<>();
		for (Loaded m : mods.values()) if (m.file.assets > 0) names.add(m.file.name);
		String prompt = "This server uses " + String.join(", ", names) + ". These textures make " + (names.size() == 1 ? "its" : "their") + " things look right. (Dyna's Core)";
		wire.offer(player, url, pack.hashBytes, prompt, settings.required);
		return null;
	}

	private boolean lacksTextures(UUID player) {
		for (Loaded m : mods.values()) {
			if (m.file.assets > 0 && !m.ready.contains(player)) return true;
		}
		return false;
	}

	// ---------------------------------------------------------------- what the server tells

	public void tick() {
		if (!running) return;
		tick++;
		for (Loaded m : mods.values()) {
			if (m.side == null) continue;
			try {
				m.side.tick();
			} catch (Throwable t) {
				m.fault("ticking", t);
			}
		}
		if (tick % 20 == 0) relayed.clear();
		// Which mods a player's game has shows a moment after they came in: it is looked for, not waited for.
		if (tick % 10 == 0) {
			for (UUID player : wire.players()) look(player);
		}
		if (!offerAt.isEmpty()) {
			for (var it = offerAt.entrySet().iterator(); it.hasNext();) {
				Map.Entry<UUID, Long> e = it.next();
				if (e.getValue() > tick) continue;
				// Somebody a mod holds back (at a sign-in, say) has other things to look at: asked once let go.
				if (held(e.getKey())) {
					e.setValue(tick + OFFER_AFTER_HOLD);
					continue;
				}
				it.remove();
				look(e.getKey());
				if (settings.offer && pack != null && lacksTextures(e.getKey())) {
					String why = offer(e.getKey());
					if (why != null) tell("offer", "The textures are not offered to players: " + why + ".");
				}
			}
		}
		if (settings.scanSeconds > 0 && tick % (settings.scanSeconds * 20L) == 0 && scan(false)) textures();
	}

	private void look(UUID player) {
		for (Loaded m : mods.values()) {
			if (m.ready.contains(player)) continue;
			boolean has = false;
			for (String c : m.file.out) has |= wire.listens(player, c);
			for (ModFile.Relay r : m.file.relay) has |= wire.listens(player, r.channel());
			if (has) ready(m, player);
		}
	}

	private void ready(Loaded m, UUID player) {
		if (!m.ready.add(player) || m.side == null) return;
		try {
			m.side.ready(player);
		} catch (Throwable t) {
			m.fault("greeting a player's game", t);
		}
	}

	public void joined(UUID player, String name) {
		if (!running) return;
		for (Loaded m : mods.values()) {
			m.ready.remove(player);
			if (m.side == null) continue;
			try {
				m.side.joined(player, name);
			} catch (Throwable t) {
				m.fault("greeting a player", t);
			}
		}
		offerAt.put(player, tick + OFFER_AFTER);
	}

	/** A player's game said it listens on a channel. */
	public void registered(UUID player, String channel) {
		if (!running) return;
		for (Loaded m : mods.values()) {
			if (m.file.out.contains(channel)) ready(m, player);
			for (ModFile.Relay r : m.file.relay) if (r.channel().equals(channel)) ready(m, player);
		}
	}

	public void left(UUID player) {
		offerAt.remove(player);
		relayed.remove(player);
		for (Loaded m : mods.values()) {
			m.ready.remove(player);
			m.holds.remove(player);
			if (m.side == null) continue;
			try {
				m.side.left(player);
			} catch (Throwable t) {
				m.fault("seeing a player off", t);
			}
		}
	}

	/** Whether a mod other than {@code but} holds this player back. */
	private boolean heldBack(UUID player, Loaded but) {
		for (Loaded m : mods.values()) {
			if (m != but && m.holds.contains(player)) return true;
		}
		return false;
	}

	/** Whether any mod holds this player back. */
	public boolean held(UUID player) {
		return heldBack(player, null);
	}

	public void received(UUID player, String channel, byte[] data) {
		if (!running || player == null || data == null) return;
		for (Loaded m : mods.values()) {
			if (m.file.in.contains(channel)) {
				if (m.side == null || heldBack(player, m)) return;
				try {
					m.side.received(player, channel, data);
				} catch (Throwable t) {
					m.fault("reading a packet", t);
				}
				return;
			}
			for (ModFile.Relay r : m.file.relay) {
				if (r.channel().equals(channel)) {
					if (!heldBack(player, m)) relay(r, player, data);
					return;
				}
			}
		}
	}

	/**
	 * Passes what one player sent on to the others who listen: all of them, or those within the
	 * channel's reach. Each gets who it is from (16 bytes) and then what was sent.
	 */
	private void relay(ModFile.Relay r, UUID from, byte[] data) {
		if (data.length + 16 > MAX_PACKET) return;
		int used = relayed.merge(from, data.length, Integer::sum);
		if (used > settings.relayBytes) return;
		byte[] out = new byte[16 + data.length];
		long most = from.getMostSignificantBits(), least = from.getLeastSignificantBits();
		for (int i = 0; i < 8; i++) {
			out[i] = (byte) (most >>> (56 - 8 * i));
			out[8 + i] = (byte) (least >>> (56 - 8 * i));
		}
		System.arraycopy(data, 0, out, 16, data.length);
		for (UUID to : wire.players()) {
			if (to.equals(from) || !wire.listens(to, r.channel()) || held(to)) continue;
			if (r.reach() > 0) {
				double d = wire.distance(from, to);
				if (d < 0 || d > r.reach()) continue;
			}
			wire.send(to, r.channel(), out);
		}
	}

	// ---------------------------------------------------------------- for the console

	public List<String> status() {
		List<String> out = new ArrayList<>();
		out.add("Dyna's Core " + version + ": " + mods.size() + " mod(s) from " + folder.resolve(MODS));
		for (Loaded m : mods.values()) {
			out.add("  " + m.file.name + " " + m.file.version + " (" + m.file.id + "): " + m.state
					+ (m.file.channels().isEmpty() ? "" : "; " + m.ready.size() + " player(s) have it")
					+ (m.holds.isEmpty() ? "" : "; it holds " + m.holds.size() + " player(s) back")
					+ (m.file.assets > 0 ? "; " + m.file.assets + " textures and texts" : ""));
		}
		if (pack == null) out.add("  Textures: none");
		else {
			out.add("  Textures: " + pack.name + ", " + pack.files + " files, " + pack.size / 1024 + " KB, "
					+ (!settings.offer ? "not offered (textures.offer=false)"
							: !settings.url.isEmpty() ? "from " + settings.url
									: web != null ? "handed out on port " + web.port() + " (" + web.served() + " times so far)" : "NOT handed out: the port could not be opened"));
		}
		return out;
	}
}
