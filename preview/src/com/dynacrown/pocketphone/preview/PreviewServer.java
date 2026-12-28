package com.dynacrown.pocketphone.preview;

import java.awt.image.BufferedImage;
import java.awt.image.DataBufferInt;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.Arrays;

import javax.imageio.ImageIO;

import com.dynacrown.pocketphone.phone.Key;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

/**
 * Interactive preview in a web browser: the real phone code runs here and the page shows its
 * picture and sends back clicks and typing. Start with {@code preview/run.sh}.
 */
public final class PreviewServer {
	private static final Object LOCK = new Object();
	private static Sim sim;
	private static int mouseX = -100;
	private static int mouseY = -100;

	public static void main(String[] args) throws IOException {
		int port = args.length > 0 ? Integer.parseInt(args[0]) : 8080;
		Path data = Path.of(args.length > 1 ? args[1] : "preview/out/data-live");
		sim = new Sim(data, 3);
		sim.demoData();
		// Standing still keeps the picture unchanged between polls, which saves data.
		sim.host.moving = false;
		sim.openPhone();

		Thread ticker = new Thread(() -> {
			long next = System.nanoTime();
			while (true) {
				synchronized (LOCK) {
					try {
						sim.tick();
					} catch (RuntimeException e) {
						e.printStackTrace();
					}
				}
				next += 50_000_000L;
				long sleep = next - System.nanoTime();
				if (sleep < -1_000_000_000L) next = System.nanoTime();
				if (sleep > 0) {
					try {
						Thread.sleep(sleep / 1_000_000L, (int) (sleep % 1_000_000L));
					} catch (InterruptedException e) {
						return;
					}
				}
			}
		}, "ticker");
		ticker.setDaemon(true);
		ticker.start();

		HttpServer server = HttpServer.create(new InetSocketAddress("0.0.0.0", port), 0);
		server.createContext("/", PreviewServer::page);
		server.createContext("/frame", PreviewServer::frame);
		server.createContext("/ev", PreviewServer::event);
		server.setExecutor(java.util.concurrent.Executors.newFixedThreadPool(4));
		server.start();
		System.out.println("Pocket Phone preview listening on port " + port);
	}

	private static void page(HttpExchange ex) throws IOException {
		if (!ex.getRequestURI().getPath().equals("/")) {
			ex.sendResponseHeaders(404, -1);
			ex.close();
			return;
		}
		byte[] body;
		try (InputStream in = PreviewServer.class.getResourceAsStream("page.html")) {
			body = in == null ? "page.html missing".getBytes(StandardCharsets.UTF_8) : in.readAllBytes();
		}
		ex.getResponseHeaders().set("Content-Type", "text/html; charset=utf-8");
		ex.getResponseHeaders().set("Cache-Control", "no-store");
		ex.sendResponseHeaders(200, body.length);
		ex.getResponseBody().write(body);
		ex.close();
	}

	private static void frame(HttpExchange ex) throws IOException {
		String query = ex.getRequestURI().getQuery();
		String have = query != null && query.startsWith("h=") ? query.substring(2) : "";
		BufferedImage img;
		String sounds;
		String info;
		synchronized (LOCK) {
			img = sim.render(mouseX, mouseY);
			sounds = String.join(",", sim.host.events);
			sim.host.events.clear();
			info = sim.lastRects + ";" + (sim.open ? "open" : "closed");
		}
		String hash = Integer.toHexString(Arrays.hashCode(((DataBufferInt) img.getRaster().getDataBuffer()).getData()));
		ex.getResponseHeaders().set("Cache-Control", "no-store");
		ex.getResponseHeaders().set("X-Frame", hash);
		ex.getResponseHeaders().set("X-Sounds", sounds);
		ex.getResponseHeaders().set("X-Info", info);
		if (hash.equals(have)) {
			ex.sendResponseHeaders(204, -1);
			ex.close();
			return;
		}
		ByteArrayOutputStream out = new ByteArrayOutputStream(64 * 1024);
		ImageIO.write(img, "png", out);
		ex.getResponseHeaders().set("Content-Type", "image/png");
		ex.sendResponseHeaders(200, out.size());
		out.writeTo(ex.getResponseBody());
		ex.close();
	}

	private static void event(HttpExchange ex) throws IOException {
		String body = new String(ex.getRequestBody().readNBytes(16 * 1024), StandardCharsets.UTF_8);
		synchronized (LOCK) {
			for (String line : body.split("\n")) {
				try {
					handle(line);
				} catch (RuntimeException e) {
					e.printStackTrace();
				}
			}
		}
		ex.sendResponseHeaders(204, -1);
		ex.close();
	}

	private static void handle(String line) {
		int sp = line.indexOf(' ');
		String cmd = sp < 0 ? line : line.substring(0, sp);
		String arg = sp < 0 ? "" : line.substring(sp + 1);
		switch (cmd) {
			case "down", "move", "up", "wheel" -> {
				String[] p = arg.split(" ");
				int x = sim.px(Double.parseDouble(p[0]));
				int y = sim.py(Double.parseDouble(p[1]));
				mouseX = x;
				mouseY = y;
				if (!sim.open) {
					if (cmd.equals("down") && sim.reopenIn < 0) sim.openPhone();
					return;
				}
				switch (cmd) {
					case "down" -> sim.phone.mouseDown(x, y);
					case "move" -> sim.phone.mouseMove(x, y);
					case "up" -> {
						// Tap targets come from the last drawn frame; make sure it is current.
						sim.render(x, y);
						sim.phone.mouseUp(x, y);
					}
					default -> sim.phone.scroll(x, y, Double.parseDouble(p[2]));
				}
			}
			case "leave" -> {
				mouseX = -100;
				mouseY = -100;
			}
			case "key" -> {
				if (sim.open) sim.phone.key(Key.valueOf(arg));
			}
			case "text" -> {
				if (sim.open) sim.phone.typed(arg);
			}
			case "paste" -> {
				if (sim.open && sim.phone.wantsText()) sim.phone.typed(arg);
			}
			case "time" -> {
				long day = sim.host.clock / 24000;
				sim.host.clock = day * 24000 + Long.parseLong(arg);
			}
			case "weather" -> {
				sim.host.rain = arg.equals("rain");
				sim.host.thunder = arg.equals("thunder");
			}
			case "dim" -> sim.host.dim = arg;
			case "message" -> sim.host.incoming(FakeHost.STEVE, switch ((int) (sim.host.tick % 4)) {
				case 0 -> "want to go mining later?";
				case 1 -> "I'm at the village, come over";
				case 2 -> "found a stronghold!!";
				default -> "do you have spare iron?";
			});
			case "post" -> sim.host.friendPosts();
			case "close" -> {
				if (sim.open) sim.closePhone();
				else sim.openPhone();
			}
			case "signal" -> {
				sim.host.serverMod = !sim.host.serverMod;
				if (sim.host.serverMod) sim.phone.connected();
			}
			case "walk" -> sim.host.moving = !sim.host.moving;
			default -> {
				// unknown command from the page: ignore
			}
		}
	}
}
