import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.InputStreamReader;
import java.io.PrintWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Properties;
import java.util.TreeSet;

/**
 * A stand-in for a Minecraft server, for DynaHost's preview and its own tests: it starts, says what
 * a real server says, takes the usual commands, and stops. No world, no players, no network.
 * It is never part of a server a person plays on.
 */
public final class FakeServer {
	private static final TreeSet<String> online = new TreeSet<String>();
	private static final TreeSet<String> ops = new TreeSet<String>();
	private static final TreeSet<String> allowed = new TreeSet<String>();
	private static final TreeSet<String> banned = new TreeSet<String>();
	private static boolean whitelist;
	private static int max = 20;

	private static synchronized void say(String text) {
		System.out.println("[" + new SimpleDateFormat("HH:mm:ss").format(new Date()) + " INFO]: " + text);
		System.out.flush();
	}

	private static void write(String file, TreeSet<String> names, String extra) throws Exception {
		StringBuilder b = new StringBuilder("[");
		int i = 0;
		for (String n : names) {
			if (i++ > 0) b.append(',');
			b.append("\n  {\"uuid\": \"00000000-0000-0000-0000-").append(String.format("%012d", Math.abs(n.hashCode()))).append("\", \"name\": \"").append(n).append("\"").append(extra).append("}");
		}
		b.append(i > 0 ? "\n]" : "]");
		Files.write(new File(file).toPath(), b.toString().getBytes(StandardCharsets.UTF_8));
	}

	private static void save() throws Exception {
		write("ops.json", ops, ", \"level\": 4, \"bypassesPlayerLimit\": false");
		write("whitelist.json", allowed, "");
		write("banned-players.json", banned, ", \"source\": \"Server\", \"reason\": \"Banned by an operator.\"");
	}

	private static void join(String name) {
		if (banned.contains(name) || (whitelist && !allowed.contains(name)) || !online.add(name)) return;
		say(name + "[/127.0.0.1:50000] logged in with entity id " + (100 + online.size()) + " at ([world]0.5, 64.0, 0.5)");
		say(name + " joined the game");
	}

	public static void main(String[] args) throws Exception {
		String version = args.length > 0 ? args[0] : "1.21";
		String kind = args.length > 1 ? args[1] : "Paper";
		Properties p = new Properties();
		File props = new File("server.properties");
		if (props.exists()) {
			FileInputStream in = new FileInputStream(props);
			p.load(in);
			in.close();
		}
		String port = p.getProperty("server-port", "25565");
		String level = p.getProperty("level-name", "world");
		whitelist = "true".equals(p.getProperty("white-list", "false"));
		try {
			max = Integer.parseInt(p.getProperty("max-players", "20"));
		} catch (NumberFormatException e) {
			max = 20;
		}
		if (!new File("eula.txt").exists() || !new String(Files.readAllBytes(new File("eula.txt").toPath()), StandardCharsets.UTF_8).contains("eula=true")) {
			say("You need to agree to the EULA in order to run the server. Go to eula.txt for more info.");
			System.exit(0);
		}
		if ("1".equals(p.getProperty("server-port"))) {
			say("**** FAILED TO BIND TO PORT!");
			say("The exception was: java.net.BindException: Address already in use");
			System.exit(1);
		}
		long start = System.currentTimeMillis();
		say("Starting minecraft server version " + version);
		say("This is DynaHost's stand-in server (" + kind + "): it shows how the app works. Nobody can join it.");
		say("Loading properties");
		say("Default game type: " + p.getProperty("gamemode", "survival").toUpperCase());
		Thread.sleep(300);
		say("Starting Minecraft server on *:" + port);
		for (String dim : new String[] {level, level + "_nether", level + "_the_end"}) {
			new File(dim, "region").mkdirs();
			File data = new File(dim, "level.dat");
			if (!data.exists()) Files.write(data.toPath(), ("stand-in world " + dim + "\n").getBytes(StandardCharsets.UTF_8));
			File region = new File(new File(dim, "region"), "r.0.0.mca");
			if (!region.exists()) Files.write(region.toPath(), new byte[8192]);
		}
		new File("plugins").mkdirs();
		new File("logs").mkdirs();
		say("Preparing level \"" + level + "\"");
		for (int pc = 0; pc <= 100; pc += 25) {
			Thread.sleep(250);
			say("Preparing spawn area: " + pc + "%");
		}
		if (new File("plugins").list() != null) {
			for (String f : new File("plugins").list()) {
				if (f.endsWith(".jar")) say("[" + f.replaceAll("[-_]?[0-9].*$", "").replace(".jar", "") + "] Enabling " + f.replace(".jar", ""));
			}
		}
		save();
		say("Done (" + String.format("%.3f", (System.currentTimeMillis() - start) / 1000.0) + "s)! For help, type \"help\"");

		final boolean visitors = !"false".equals(System.getProperty("fake.players", "true"));
		Thread guests = new Thread(new Runnable() {
			public void run() {
				try {
					if (!visitors) return;
					Thread.sleep(6000);
					synchronized (FakeServer.class) {
						join("Steve");
					}
					Thread.sleep(7000);
					synchronized (FakeServer.class) {
						join("Alex");
					}
				} catch (InterruptedException e) {
					// The server is stopping.
				}
			}
		});
		guests.setDaemon(true);
		guests.start();

		BufferedReader in = new BufferedReader(new InputStreamReader(System.in, StandardCharsets.UTF_8));
		String line;
		while ((line = in.readLine()) != null) {
			line = line.trim();
			if (line.startsWith("/")) line = line.substring(1);
			if (line.isEmpty()) continue;
			String[] w = line.split("\\s+");
			String who = w.length > 1 ? w[1] : "";
			synchronized (FakeServer.class) {
				if (w[0].equals("stop")) break;
				else if (w[0].equals("list")) {
					List<String> names = new ArrayList<String>(online);
					say("There are " + names.size() + " of a max of " + max + " players online: " + String.join(", ", names));
				} else if (w[0].equals("say")) say("[Server] " + line.substring(3).trim());
				else if (w[0].equals("op") && !who.isEmpty()) {
					ops.add(who);
					save();
					say("Made " + who + " a server operator");
				} else if (w[0].equals("deop") && !who.isEmpty()) {
					ops.remove(who);
					save();
					say("Made " + who + " no longer a server operator");
				} else if (w[0].equals("kick") && !who.isEmpty()) {
					if (online.remove(who)) {
						say(who + " lost connection: Kicked by an operator");
						say(who + " left the game");
						say("Kicked " + who + ": Kicked by an operator");
					} else say("No player was found");
				} else if (w[0].equals("ban") && !who.isEmpty()) {
					banned.add(who);
					save();
					if (online.remove(who)) say(who + " left the game");
					say("Banned " + who + ": Banned by an operator.");
				} else if (w[0].equals("pardon") && !who.isEmpty()) {
					banned.remove(who);
					save();
					say("Unbanned " + who);
				} else if (w[0].equals("whitelist") && w.length > 1) {
					String name = w.length > 2 ? w[2] : "";
					if (w[1].equals("on")) {
						whitelist = true;
						say("Whitelist is now turned on");
					} else if (w[1].equals("off")) {
						whitelist = false;
						say("Whitelist is now turned off");
					} else if (w[1].equals("add") && !name.isEmpty()) {
						allowed.add(name);
						save();
						say("Added " + name + " to the whitelist");
					} else if (w[1].equals("remove") && !name.isEmpty()) {
						allowed.remove(name);
						save();
						say("Removed " + name + " from the whitelist");
					} else if (w[1].equals("list")) say("There are " + allowed.size() + " whitelisted player(s): " + String.join(", ", allowed));
					else say("Unknown or incomplete command, see below for error");
				} else if (w[0].equals("save-all")) {
					say("Saving the game (this may take a moment!)");
					say("Saved the game");
				} else if (w[0].equals("save-off")) say("Automatic saving is now disabled");
				else if (w[0].equals("save-on")) say("Automatic saving is now enabled");
				else if (w[0].equals("help")) say("Commands of the stand-in: list, say, op, deop, kick, ban, pardon, whitelist, save-all, stop");
				else if (w[0].equals("join") && !who.isEmpty()) join(who);
				else if (w[0].equals("crash")) {
					System.err.println("Exception in thread \"Server thread\" java.lang.OutOfMemoryError: Java heap space");
					System.exit(1);
				} else say("Unknown or incomplete command, see below for error\n" + line + "<--[HERE]");
			}
		}
		say("Stopping the server");
		say("Stopping server");
		say("Saving players");
		say("Saving worlds");
		say("Saving chunks for level 'ServerLevel[" + level + "]'/minecraft:overworld");
		Thread.sleep(400);
		say("ThreadedAnvilChunkStorage: All dimensions are saved");
		PrintWriter log = new PrintWriter(new File("logs", "latest.log"), "UTF-8");
		log.println("The stand-in server ran for " + (System.currentTimeMillis() - start) / 1000 + " seconds.");
		log.close();
		System.exit(0);
	}
}
