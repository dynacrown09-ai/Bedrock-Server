package com.dynacrown.realmlogin.preview;

import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageWriteParam;
import javax.imageio.ImageWriter;
import javax.imageio.stream.MemoryCacheImageOutputStream;

import com.dynacrown.realmlogin.ui.LoginForm;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

/**
 * The sign-in screen in a browser: the mod's own screen and the mod's own gate, without the game
 * around them. Every visitor has a player and a server of their own.
 *
 * <p>Usage: PreviewServer [port] [the picture]. The page asks for the form as a clear picture and
 * lays it over the background, which it has only to fetch once.
 */
public final class PreviewServer {
	private static final int MAX_VISITS = 200;
	private static final Map<String, Visit> VISITS = new ConcurrentHashMap<>();
	private static final ExecutorService WORK = Executors.newFixedThreadPool(2, r -> {
		Thread t = new Thread(r, "passwords");
		t.setDaemon(true);
		return t;
	});
	private static byte[] art, page;

	private PreviewServer() {
	}

	public static void main(String[] args) throws IOException {
		int port = args.length > 0 ? Integer.parseInt(args[0]) : 8090;
		File picture = new File(args.length > 1 ? args[1] : "login/src/client/resources/assets/realmlogin/textures/gui/background.png");
		art = jpeg(ImageIO.read(picture), 1376, 0.86f);
		try (InputStream in = PreviewServer.class.getResourceAsStream("page.html")) {
			page = in.readAllBytes();
		}
		HttpServer server = HttpServer.create(new InetSocketAddress("0.0.0.0", port), 64);
		server.createContext("/", PreviewServer::handle);
		server.setExecutor(Executors.newFixedThreadPool(8, r -> {
			Thread t = new Thread(r, "http");
			t.setDaemon(true);
			return t;
		}));
		Executors.newSingleThreadScheduledExecutor(r -> {
			Thread t = new Thread(r, "clock");
			t.setDaemon(true);
			return t;
		}).scheduleAtFixedRate(PreviewServer::second, 1, 1, TimeUnit.SECONDS);
		server.start();
		System.out.println("The sign-in preview is on port " + port);
	}

	static byte[] jpeg(BufferedImage src, int width, float quality) throws IOException {
		int w = Math.min(width, src.getWidth()), h = Math.round(src.getHeight() * (w / (float) src.getWidth()));
		BufferedImage out = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
		Graphics2D g = out.createGraphics();
		g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
		g.drawImage(src, 0, 0, w, h, null);
		g.dispose();
		ImageWriter writer = ImageIO.getImageWritersByFormatName("jpeg").next();
		ImageWriteParam param = writer.getDefaultWriteParam();
		param.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
		param.setCompressionQuality(quality);
		ByteArrayOutputStream bytes = new ByteArrayOutputStream();
		try (MemoryCacheImageOutputStream to = new MemoryCacheImageOutputStream(bytes)) {
			writer.setOutput(to);
			writer.write(null, new IIOImage(out, null, null), param);
		} finally {
			writer.dispose();
		}
		return bytes.toByteArray();
	}

	private static void second() {
		long now = System.currentTimeMillis();
		for (Iterator<Visit> it = VISITS.values().iterator(); it.hasNext(); ) {
			Visit v = it.next();
			if (now - v.used > 30 * 60_000L) it.remove();
			else v.second();
		}
	}

	private static Map<String, String> query(HttpExchange ex) {
		Map<String, String> q = new HashMap<>();
		String raw = ex.getRequestURI().getRawQuery();
		if (raw == null) return q;
		for (String part : raw.split("&")) {
			int eq = part.indexOf('=');
			if (eq > 0) q.put(part.substring(0, eq), URLDecoder.decode(part.substring(eq + 1), StandardCharsets.UTF_8));
		}
		return q;
	}

	private static int number(Map<String, String> q, String key, int otherwise, int min, int max) {
		try {
			return Math.max(min, Math.min(max, Integer.parseInt(q.get(key))));
		} catch (RuntimeException e) {
			return otherwise;
		}
	}

	private static String cleanName(String name) {
		if (name == null) return "Dynacrown";
		String clean = name.replaceAll("[^A-Za-z0-9_]", "");
		return clean.length() < 3 ? "Dynacrown" : clean.substring(0, Math.min(16, clean.length()));
	}

	private static Visit visit(Map<String, String> q) {
		String sid = q.getOrDefault("s", "");
		if (!sid.matches("[A-Za-z0-9]{6,40}")) return null;
		Visit v = VISITS.get(sid);
		if (v == null) {
			if (VISITS.size() >= MAX_VISITS) {
				// The one unused longest makes room.
				String oldest = null;
				long when = Long.MAX_VALUE;
				for (Map.Entry<String, Visit> e : VISITS.entrySet()) {
					if (e.getValue().used < when) {
						when = e.getValue().used;
						oldest = e.getKey();
					}
				}
				if (oldest != null) VISITS.remove(oldest);
			}
			v = VISITS.computeIfAbsent(sid, k -> new Visit(cleanName(q.get("name")), WORK));
		}
		v.used = System.currentTimeMillis();
		return v;
	}

	private static void send(HttpExchange ex, int status, String type, byte[] body, boolean keep) throws IOException {
		ex.getResponseHeaders().set("Content-Type", type);
		ex.getResponseHeaders().set("Cache-Control", keep ? "public, max-age=3600" : "no-store");
		ex.sendResponseHeaders(status, body.length == 0 ? -1 : body.length);
		if (body.length > 0) ex.getResponseBody().write(body);
		ex.close();
	}

	private static String state(Visit v) {
		LoginForm f = v.form();
		return "{\"where\":\"" + v.where().name().toLowerCase(java.util.Locale.ROOT) + "\",\"register\":" + f.register() + ",\"known\":" + v.known() + ",\"busy\":" + f.busy()
			+ ",\"typed\":" + f.typed() + ",\"again\":" + f.typedAgain() + ",\"focus\":" + f.focus() + ",\"name\":\"" + v.name + "\"}";
	}

	private static void handle(HttpExchange ex) throws IOException {
		try {
			String path = ex.getRequestURI().getPath();
			Map<String, String> q = query(ex);
			switch (path) {
				case "/", "/index.html" -> send(ex, 200, "text/html; charset=utf-8", page, false);
				case "/art.jpg" -> send(ex, 200, "image/jpeg", art, true);
				case "/frame.png" -> {
					Visit v = visit(q);
					if (v == null) {
						send(ex, 400, "text/plain", "no visit".getBytes(StandardCharsets.UTF_8), false);
						return;
					}
					int w = number(q, "w", 427, 180, 640), h = number(q, "h", 240, 200, 400), k = number(q, "k", 2, 1, 3);
					ImageSurface s = new ImageSurface(w, h);
					v.render(s, w, h, number(q, "mx", -1, -1, 9999), number(q, "my", -1, -1, 9999));
					ByteArrayOutputStream bytes = new ByteArrayOutputStream();
					ImageIO.write(s.layer(k), "png", bytes);
					send(ex, 200, "image/png", bytes.toByteArray(), false);
				}
				case "/ev" -> {
					Visit v = visit(q);
					if (v == null) {
						send(ex, 400, "text/plain", "no visit".getBytes(StandardCharsets.UTF_8), false);
						return;
					}
					String body = new String(ex.getRequestBody().readNBytes(4000), StandardCharsets.UTF_8);
					for (String line : body.split("\n")) {
						int sp = line.indexOf(' ');
						String what = sp < 0 ? line : line.substring(0, sp), rest = sp < 0 ? "" : line.substring(sp + 1);
						switch (what) {
							case "click" -> {
								String[] at = rest.split(" ");
								if (at.length == 2) v.click((int) Double.parseDouble(at[0]), (int) Double.parseDouble(at[1]));
							}
							case "text" -> v.typed(rest);
							case "key" -> {
								try {
									v.key(LoginForm.Key.valueOf(rest));
								} catch (IllegalArgumentException e) {
									// Not a key of this screen.
								}
							}
							case "join" -> v.join();
							case "forget" -> v.forget();
							default -> {
							}
						}
					}
					send(ex, 200, "application/json", state(v).getBytes(StandardCharsets.UTF_8), false);
				}
				default -> send(ex, 404, "text/plain", "not here".getBytes(StandardCharsets.UTF_8), false);
			}
		} catch (RuntimeException e) {
			send(ex, 500, "text/plain", "the preview stumbled".getBytes(StandardCharsets.UTF_8), false);
		}
	}
}
