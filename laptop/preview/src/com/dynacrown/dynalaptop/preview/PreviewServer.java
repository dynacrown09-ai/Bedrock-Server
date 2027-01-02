package com.dynacrown.dynalaptop.preview;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Executors;

import javax.imageio.ImageIO;

import com.dynacrown.dynalaptop.core.Desk;
import com.dynacrown.dynalaptop.core.Desks;
import com.dynacrown.dynalaptop.core.Gear;
import com.dynacrown.dynalaptop.core.Wire;
import com.dynacrown.dynalaptop.ui.Os;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

/**
 * DynaOS in a browser, without Minecraft: the real screen and the real desks, drawn into pictures.
 * Every visitor has a server of their own, with one more player on it, Steve, who answers mail.
 * Usage: PreviewServer [port].
 */
public final class PreviewServer {
	private static final int W = 427, H = 240, SCALE = 2, MOST = 40;

	/** One visitor: their server, their screen, and where their mouse is. */
	private static final class Visit {
		final Sim sim;
		Os os;
		int mx = -1, my = -1;

		Visit() throws IOException {
			sim = new Sim(Files.createTempDirectory("dynalaptop-preview"));
			Sim.clock = System.currentTimeMillis();
			sim.world = List.of("Day 12 of this little world", "Clear sky, a light wind from the east", "On the server: Steve, You");
			// The Pocket Phone's cloud, with an account for the visitor; a router of their own, and Steve's with a password.
			sim.cloud();
			sim.accounts.put("You", "dynacloud");
			sim.router("You", Sim.at(3, 0));
			sim.router("Steve", Sim.at(0, 12));
			String home = sim.desks.routers().at(Sim.at(3, 0)).key();
			sim.sit("Steve", Sim.at(2, 2));
			sim.desks.received(Sim.id("Steve"), "Steve", Wire.join(Wire.RPASS, sim.desks.routers().at(Sim.at(0, 12)).key(), "creeper"));
			sim.desks.received(Sim.id("Steve"), "Steve", Wire.join(Wire.JOIN, home, ""));
			// The things around the router, and a world to use them on: chests, a sky, a pocket, a drive in the hand.
			sim.admins.add("You");
			sim.gear("You", Gear.SWITCH, Sim.at(6, -2));
			sim.gear("You", Gear.SWITCH, Sim.at(-4, 3));
			sim.gear("You", Gear.PRINTER, Sim.at(1, 2));
			sim.gear("You", Gear.SPEAKER, Sim.at(5, 5));
			sim.gear("Steve", Gear.SPEAKER, Sim.at(-5, 5));
			sim.paper.put("You", 16);
			sim.chests.add(new Desks.Box(Sim.at(6, 1), "Chest", new java.util.LinkedHashMap<>(java.util.Map.of("Iron Ingot", 87, "Oak Planks", 64, "Bread", 12))));
			sim.chests.add(new Desks.Box(Sim.at(-3, 7), "Barrel", new java.util.LinkedHashMap<>(java.util.Map.of("Iron Pickaxe", 2, "Torch", 40, "Cobblestone", 192))));
			sim.chests.add(new Desks.Box(Sim.at(10, -8), "Chest", new java.util.LinkedHashMap<>(java.util.Map.of("Raw Iron", 31, "Coal", 50))));
			sim.chests.add(new Desks.Box(Sim.at(2, -9), "Shulker Box", new java.util.LinkedHashMap<>(java.util.Map.of("Diamond", 9, "Emerald", 22))));
			sim.sky = new long[] {24000L * 11 + 7300, 0, 0, 9600, 40000};
			sim.pockets.put("You/diamond", 14);
			sim.pockets.put("You/emerald", 40);
			sim.drives.put("You", new java.util.ArrayList<>());
			os = sim.sit("You", HERE);
			sim.desks.received(Sim.id("You"), "You", Wire.join(Wire.RNAME, home, "Home Wi-Fi"));
			steve("Welcome", "Hello! I am Steve, the other player on this little server.\nWrite to me and I will answer.\n\nYour router is two blocks from this laptop: join \"Home Wi-Fi\" in Network, then try the Browser, Trails, and the Chat from the Market. I am on it, too.");
			lastTick = System.currentTimeMillis();
		}

		private static final com.dynacrown.dynalaptop.core.Place HERE = Sim.at(0, 0);
		private static final String[] CHATTER = {"Hello! Nice router you have.", "Add a bot in the Arcade and I will watch you win.", "Have you seen the board in the Market? We can draw on it together.",
			"Type dynatok.com in the Browser some time.", "I am mining. Back in a minute.", "Ha!"};
		private long lastTick;
		private int answered, chatter;

		private void steve(String subject, String body) {
			sim.desks.received(Sim.id("Steve"), "Steve", Wire.join(Wire.SEND, "You", subject, body, ""));
		}

		/** Steve reads his mail and answers it. */
		void steveAnswers() {
			for (Desk.Mail m : sim.desks.desk(Sim.id("Steve")).mails.toArray(new Desk.Mail[0])) {
				if (m.read()) continue;
				sim.desks.received(Sim.id("Steve"), "Steve", Wire.join(Wire.READ, "" + m.id()));
				String about = m.attachment() == null ? "" : "\nThank you for \"" + m.attachment().name() + "\", I saved it.";
				steve(m.subject().startsWith("Re: ") ? m.subject() : "Re: " + m.subject(), "Got your letter (" + m.body().length() + " letters long)." + about + "\nSee you at the castle!");
				sim.desks.received(Sim.id("Steve"), "Steve", Wire.join(Wire.UNMAIL, "" + m.id()));
			}
			// And he says something to every line the visitor writes in the chat.
			com.dynacrown.dynalaptop.core.Routers.Router r = sim.desks.routers().at(Sim.at(3, 0));
			if (r != null && r.online.containsKey(Sim.id("You")) && r.online.containsKey(Sim.id("Steve"))) {
				int said = os.state().startsWith("lines=") ? Wire.number(os.state().substring(6).split(" ")[0], answered) : answered;
				if (said < answered) answered = said;
				if (said > answered && os.state().contains(" last=You: ")) {
					sim.time += 400;
					sim.desks.received(Sim.id("Steve"), "Steve", Wire.join(Wire.CHAT, CHATTER[chatter++ % CHATTER.length]));
					answered = said + 1;
				}
			}
		}

		int[] frame() {
			long now = System.currentTimeMillis();
			Sim.clock = now;
			sim.time = now;
			// The server's ticks, twenty a second, as many as are due (a visitor who was away does not get them all at once).
			int due = (int) Math.min(12, (now - lastTick) / 50);
			lastTick = due == 12 ? now : lastTick + due * 50L;
			for (int i = 0; i < due; i++) sim.desks.tick();
			if (os.off()) {
				ImageSurface s = new ImageSurface(W, H, 0xFF101218);
				String one = "You got up from the laptop.", two = "Click to sit down again.";
				s.text(one, (W - s.textWidth(one)) / 2, H / 2 - 12, 0xFFFFFFFF);
				s.text(two, (W - s.textWidth(two)) / 2, H / 2 + 2, 0xFFFFC94A);
				return s.px;
			}
			return Sim.draw(os, W, H, mx, my, now).px;
		}

		void input(String line) {
			String[] p = line.split(" ", 2);
			String rest = p.length > 1 ? p[1] : "";
			String[] n = rest.split(" ");
			switch (p[0]) {
				case "move", "down" -> {
					mx = Wire.number(n[0], -1);
					my = n.length > 1 ? Wire.number(n[1], -1) : -1;
					if (p[0].equals("down")) {
						if (os.off()) os = sim.sit("You", HERE);
						else {
							// The places are those of the last drawing; draw once so that they are of now.
							frame();
							os.mouseDown(mx, my);
						}
					}
				}
				case "up" -> os.mouseUp();
				case "scroll" -> os.scroll(mx, my, Wire.number(n[0], 0) > 0 ? 1 : -1);
				case "key" -> {
					try {
						os.key(Os.Key.valueOf(rest.trim()));
					} catch (IllegalArgumentException e) {
						// A key the laptop has no use for.
					}
				}
				case "text" -> os.typed(Wire.split("x\t" + rest)[1]);
				case "keyup" -> os.keyUp(rest.trim().isEmpty() ? " " : rest.trim());
				default -> {
				}
			}
			steveAnswers();
		}
	}

	private static final Map<String, Visit> VISITS = new LinkedHashMap<>(16, 0.75f, true) {
		@Override
		protected boolean removeEldestEntry(Map.Entry<String, Visit> eldest) {
			return size() > MOST;
		}
	};

	private PreviewServer() {
	}

	private static Visit visit(String id) throws IOException {
		synchronized (VISITS) {
			Visit v = VISITS.get(id);
			if (v == null) {
				v = new Visit();
				VISITS.put(id, v);
			}
			return v;
		}
	}

	private static String query(HttpExchange x, String name) {
		String q = x.getRequestURI().getRawQuery();
		if (q == null) return "";
		for (String part : q.split("&")) {
			int eq = part.indexOf('=');
			if (eq > 0 && part.substring(0, eq).equals(name)) return part.substring(eq + 1).replaceAll("[^A-Za-z0-9-]", "");
		}
		return "";
	}

	private static void answer(HttpExchange x, int code, String type, byte[] body) throws IOException {
		x.getResponseHeaders().set("Content-Type", type);
		x.getResponseHeaders().set("Cache-Control", "no-store");
		if (body.length == 0) {
			x.sendResponseHeaders(code, -1);
		} else {
			x.sendResponseHeaders(code, body.length);
			x.getResponseBody().write(body);
		}
		x.close();
	}

	private static void handle(HttpExchange x) throws IOException {
		try {
			String path = x.getRequestURI().getPath();
			String id = query(x, "v");
			if (path.equals("/") || path.equals("/index.html")) {
				try (InputStream in = PreviewServer.class.getResourceAsStream("page.html")) {
					answer(x, 200, "text/html; charset=utf-8", in.readAllBytes());
				}
			} else if (id.isEmpty() || id.length() > 40) {
				answer(x, 400, "text/plain", "no visitor".getBytes(StandardCharsets.UTF_8));
			} else if (path.equals("/frame")) {
				Visit v = visit(id);
				int[] px;
				synchronized (v) {
					px = v.frame().clone();
				}
				String hash = Integer.toHexString(Arrays.hashCode(px));
				if (hash.equals(query(x, "h"))) {
					answer(x, 204, "image/png", new byte[0]);
					return;
				}
				ImageSurface s = new ImageSurface(W, H, 0);
				System.arraycopy(px, 0, s.px, 0, px.length);
				ByteArrayOutputStream out = new ByteArrayOutputStream();
				ImageIO.write(s.image(SCALE), "png", out);
				x.getResponseHeaders().set("X-Frame", hash);
				answer(x, 200, "image/png", out.toByteArray());
			} else if (path.equals("/input") && x.getRequestMethod().equals("POST")) {
				String body = new String(x.getRequestBody().readNBytes(20000), StandardCharsets.UTF_8);
				Visit v = visit(id);
				synchronized (v) {
					for (String line : body.split("\n")) if (!line.isBlank()) v.input(line);
				}
				answer(x, 204, "text/plain", new byte[0]);
			} else {
				answer(x, 404, "text/plain", "not here".getBytes(StandardCharsets.UTF_8));
			}
		} catch (RuntimeException e) {
			e.printStackTrace();
			answer(x, 500, "text/plain", "the preview broke".getBytes(StandardCharsets.UTF_8));
		}
	}

	public static void main(String[] args) throws IOException {
		int port = args.length > 0 ? Integer.parseInt(args[0]) : 8110;
		HttpServer server = HttpServer.create(new InetSocketAddress("0.0.0.0", port), 64);
		server.createContext("/", PreviewServer::handle);
		server.setExecutor(Executors.newFixedThreadPool(8));
		server.start();
		System.out.println("DynaOS preview on http://localhost:" + port + "/");
	}
}
