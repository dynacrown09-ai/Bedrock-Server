package com.dynacrown.pocketphone.preview;

import java.awt.image.BufferedImage;
import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.ByteArrayOutputStream;
import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.SocketTimeoutException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Base64;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import javax.imageio.ImageIO;

import com.dynacrown.pocketphone.phone.Key;

/**
 * Interactive preview in a web browser: the real phone code runs here, and the page shows its
 * picture and sends back clicks and keys. Start with {@code preview/run.sh}.
 *
 * <p>The picture is drawn 60 times a second at the phone's own resolution and only the pixels
 * that changed are sent, over one WebSocket that also carries the input. Browsers or proxies
 * without WebSockets fall back to plain requests ({@code /poll} and {@code /ev}).
 */
public final class PreviewServer {
	private static final int FPS = 60;
	/** Pixels of the page's picture for each pixel the phone counts with: what lets photos and videos show finer than the phone's own drawing. */
	static final int SCALE = 2;
	private static final long FRAME_NS = 1_000_000_000L / FPS;
	/** However bad the line, a browser gets a picture this often. */
	private static final long SLOWEST_NS = 250_000_000L;
	/** Frames sent but not yet confirmed by a browser; more than this and we wait, so a slow line cannot pile up a backlog. */
	private static final int WINDOW = 40;
	private static final Object LOCK = new Object();
	private static final List<Client> CLIENTS = new ArrayList<>();
	private static Sim sim;
	private static int mouseX = -100;
	private static int mouseY = -100;
	/** The newest picture and its number. Guarded by LOCK. */
	private static int[] latest;
	/** Whether {@link #latest} is drawn at twice its size throughout; see {@link FrameCodec#doubled}. */
	private static boolean latestDoubled;
	private static long version;
	private static long frames;
	/** Where the pretend player is and what the world is like, as the page needs it. Guarded by LOCK. */
	private static String world = "";
	private static byte[] worldBytes = new byte[0];
	/** Message to a page: the phone copied something, fetch /clip. */
	private static final byte[] COPIED = {4};
	private static long worldVersion;
	private static long ticks;

	/** Tells the pages about the world when it changed. LOCK must be held. */
	private static void world() {
		// A tenth number for the page: 1 while the display fills the window (the S key).
		String now = sim.host.worldState() + (sim.open && sim.phone.filling() ? " 1" : " 0");
		if (now.equals(world)) return;
		world = now;
		byte[] text = now.getBytes(StandardCharsets.ISO_8859_1);
		worldBytes = new byte[text.length + 1];
		worldBytes[0] = 2;
		System.arraycopy(text, 0, worldBytes, 1, text.length);
		worldVersion++;
		LOCK.notifyAll();
	}

	/** One browser tab. */
	private static final class Client {
		final String id;
		final boolean socket;
		/** The picture this browser has, or null when it has none. */
		int[] has;
		boolean hasDoubled;
		long hasVersion = -1;
		long hasWorld = -1;
		/** How many of the phone's copies this browser has been told about. */
		long hasClip = sim.host.copies;
		final StringBuilder sounds = new StringBuilder();
		/** Sound of a call this browser has not been sent yet. */
		final ByteArrayOutputStream voice = new ByteArrayOutputStream();
		int inFlight;
		long lastSeen = System.nanoTime();
		boolean gone;

		// Pacing. A browser or a line that cannot take 60 pictures a second must get fewer, newer
		// ones, not a growing queue of old ones. The time between sending a picture and hearing that
		// it was shown tells: when it climbs above what this line usually needs, pictures are piling
		// up somewhere. Then we send no faster than the answers come back, and a little slower still
		// until the pile is gone; when all is well again we speed up, halving the gap in about a second.
		final java.util.ArrayDeque<Long> sentAt = new java.util.ArrayDeque<>();
		long interval = FRAME_NS;
		long lastSent;
		long quickest = Long.MAX_VALUE;
		long quickestBefore = Long.MAX_VALUE;
		long quickestSince = System.nanoTime();
		long lastShown;
		/** How far apart the answers come while pictures are waiting: what this browser can take. */
		long answerGap;
		/** No second slow-down before the first one can have had an effect. */
		long slowedUntil;

		void sent(long now) {
			sentAt.add(now);
			lastSent = now;
			inFlight++;
		}

		void shown(long now) {
			if (inFlight > 0) inFlight--;
			Long at = sentAt.poll();
			if (at == null) return;
			long took = now - at;
			long gap = lastShown == 0 ? 0 : now - lastShown;
			lastShown = now;
			if (gap > 0 && gap < 1_000_000_000L && inFlight > 0) answerGap = answerGap == 0 ? gap : (answerGap * 3 + gap) / 4;
			// "Usual" is the quickest answer of the last five to ten seconds.
			if (now - quickestSince > 5_000_000_000L) {
				quickestBefore = quickest;
				quickest = Long.MAX_VALUE;
				quickestSince = now;
			}
			quickest = Math.min(quickest, took);
			long usual = Math.min(quickest, quickestBefore);
			long slack = Math.max(60_000_000L, usual / 2);
			if (took > usual + slack) {
				if (now >= slowedUntil) {
					interval = Math.min(SLOWEST_NS, Math.max(interval * 9 / 8, answerGap * 9 / 8));
					slowedUntil = now + took;
				}
			} else {
				long step = interval * Math.min(gap, 250_000_000L) / 1_500_000_000L;
				interval = Math.max(FRAME_NS, interval - step);
			}
		}

		Client(String id, boolean socket) {
			this.id = id;
			this.socket = socket;
		}

		boolean news() {
			return hasVersion != version || sounds.length() > 0;
		}

		/** Packs what this browser is missing. Call with LOCK held and only when {@link #news()}. */
		byte[] take() {
			// Most screens are the phone's own coarse pixels, each drawn four times: those travel at half the size.
			// Only a photo, a video or a call picture needs every pixel.
			int w = Sim.VW * SCALE, h = Sim.VH * SCALE;
			byte[] out = latestDoubled && (has == null || hasDoubled)
					? FrameCodec.encodeDoubled(latest, has, w, h, sounds.toString())
					: FrameCodec.encode(latest, has, w, h, sounds.toString());
			hasDoubled = latestDoubled;
			if (has == null) has = new int[latest.length];
			System.arraycopy(latest, 0, has, 0, latest.length);
			hasVersion = version;
			sounds.setLength(0);
			return out;
		}
	}

	public static void main(String[] args) throws IOException {
		int port = args.length > 0 ? Integer.parseInt(args[0]) : 8080;
		Path data = Path.of(args.length > 1 ? args[1] : "preview/out/data-live");
		sim = new Sim(data, SCALE, true);
		// As a real microphone does: the Voice Recorder runs on also while nobody speaks.
		sim.host.quietRoom = true;
		sim.host.demoSongs();
		sim.phone.motion = true;
		sim.demoData();
		// The pretend player strolls about. The page draws the world itself from a few numbers
		// (see world()), so a moving world costs no pictures on the line.
		sim.openPhone();
		latest = new int[Sim.VW * SCALE * Sim.VH * SCALE];
		synchronized (LOCK) {
			publish();
		}

		Thread loop = new Thread(PreviewServer::loop, "frames");
		loop.setDaemon(true);
		loop.start();

		ExecutorService pool = Executors.newCachedThreadPool(r -> {
			Thread t = new Thread(r, "connection");
			t.setDaemon(true);
			return t;
		});
		try (ServerSocket server = new ServerSocket()) {
			server.setReuseAddress(true);
			// Every network card unless told otherwise; preview/start.py asks for this computer only.
			server.bind(new InetSocketAddress(System.getProperty("pocketphone.preview.host", "0.0.0.0"), port), 64);
			System.out.println("Pocket Phone preview listening on port " + port);
			while (true) {
				Socket s = server.accept();
				pool.execute(() -> connection(s));
			}
		}
	}

	// ---------------------------------------------------------------- the frame loop

	/** Ticks the phone 20 times a second like the game does, and draws it 60 times a second. */
	private static void loop() {
		long frame = 1_000_000_000L / FPS;
		long next = System.nanoTime();
		long nextTick = next;
		while (true) {
			synchronized (LOCK) {
				try {
					long now = System.nanoTime();
					if (now - nextTick > 500_000_000L) nextTick = now;
					while (now - nextTick >= 0) {
						sim.tick();
						voiceOut();
						nextTick += 50_000_000L;
						// Five times a second is enough: the page walks on by itself in between.
						if (++ticks % 4 == 0) world();
					}
					dropStale(now);
					if (CLIENTS.isEmpty()) sim.host.events.clear();
					else publish();
				} catch (RuntimeException e) {
					e.printStackTrace();
				}
			}
			next += frame;
			long sleep = next - System.nanoTime();
			if (sleep < -200_000_000L) next = System.nanoTime();
			if (sleep > 0) {
				try {
					Thread.sleep(sleep / 1_000_000L, (int) (sleep % 1_000_000L));
				} catch (InterruptedException e) {
					return;
				}
			}
		}
	}

	/** Draws the phone and, when the picture changed, wakes everybody who is waiting for one. LOCK must be held. */
	private static void publish() {
		int[] px = sim.renderPixels(mouseX, mouseY);
		frames++;
		if (!sim.host.events.isEmpty()) {
			for (String e : sim.host.events) {
				for (Client c : CLIENTS) {
					if (c.sounds.length() < 200) c.sounds.append(c.sounds.length() > 0 ? "," : "").append(e.replace("sound:", ""));
				}
			}
			sim.host.events.clear();
			LOCK.notifyAll();
		}
		if (!Arrays.equals(px, latest)) {
			System.arraycopy(px, 0, latest, 0, px.length);
			latestDoubled = SCALE == 2 && FrameCodec.doubled(latest, Sim.VW * SCALE, Sim.VH * SCALE);
			version++;
			LOCK.notifyAll();
		}
	}

	/** What the phone's speaker played in this tick goes to every browser that can take it. LOCK must be held. */
	private static void voiceOut() {
		byte[] pcm = sim.host.speakerTake();
		if (pcm.length == 0) return;
		for (Client c : CLIENTS) {
			// A browser that has stopped listening gets no more than a second piled up.
			if (c.socket && c.voice.size() < 32_000) c.voice.write(pcm, 0, pcm.length);
		}
		LOCK.notifyAll();
	}

	private static void dropStale(long now) {
		for (Iterator<Client> it = CLIENTS.iterator(); it.hasNext();) {
			Client c = it.next();
			if (c.gone || (!c.socket && now - c.lastSeen > 10_000_000_000L)) it.remove();
		}
	}

	// ---------------------------------------------------------------- connections

	private record Request(String method, String path, String query, Map<String, String> headers, byte[] body) {
		String param(String name) {
			if (query == null) return null;
			for (String kv : query.split("&")) {
				int eq = kv.indexOf('=');
				if (eq > 0 && kv.substring(0, eq).equals(name)) return kv.substring(eq + 1);
			}
			return null;
		}
	}

	private static void connection(Socket s) {
		try (s) {
			s.setTcpNoDelay(true);
			s.setSoTimeout(30_000);
			InputStream in = new BufferedInputStream(s.getInputStream(), 8192);
			OutputStream out = new BufferedOutputStream(s.getOutputStream(), 32768);
			while (true) {
				Request rq = read(in);
				if (rq == null) return;
				boolean close = "close".equalsIgnoreCase(rq.headers.get("connection"));
				if (rq.path.equals("/ws") && "websocket".equalsIgnoreCase(rq.headers.get("upgrade"))) {
					webSocket(s, in, out, rq);
					return;
				}
				respond(rq, out, close);
				out.flush();
				if (close) return;
			}
		} catch (IOException | RuntimeException e) {
			// The browser went away or sent something we do not understand: drop the connection.
		}
	}

	private static String line(InputStream in) throws IOException {
		ByteArrayOutputStream b = new ByteArrayOutputStream(128);
		while (true) {
			int c = in.read();
			if (c < 0) return b.size() == 0 ? null : b.toString(StandardCharsets.ISO_8859_1);
			if (c == '\n') break;
			if (c != '\r') b.write(c);
			if (b.size() > 8192) throw new IOException("line too long");
		}
		return b.toString(StandardCharsets.ISO_8859_1);
	}

	private static Request read(InputStream in) throws IOException {
		String first = line(in);
		if (first == null) return null;
		String[] parts = first.split(" ");
		if (parts.length < 2) throw new IOException("bad request");
		Map<String, String> headers = new HashMap<>();
		for (int i = 0; i < 100; i++) {
			String l = line(in);
			if (l == null || l.isEmpty()) break;
			int colon = l.indexOf(':');
			if (colon > 0) headers.put(l.substring(0, colon).trim().toLowerCase(Locale.ROOT), l.substring(colon + 1).trim());
		}
		int len = 0;
		try {
			len = Integer.parseInt(headers.getOrDefault("content-length", "0"));
		} catch (NumberFormatException e) {
			throw new IOException("bad length");
		}
		if (len < 0 || len > 64 * 1024) throw new IOException("body too large");
		byte[] body = in.readNBytes(len);
		String target = parts[1];
		int q = target.indexOf('?');
		return new Request(parts[0], q < 0 ? target : target.substring(0, q), q < 0 ? null : target.substring(q + 1), headers, body);
	}

	private static void send(OutputStream out, int status, String type, byte[] body, boolean close, String... extra) throws IOException {
		StringBuilder h = new StringBuilder(160);
		h.append("HTTP/1.1 ").append(status).append(status == 200 ? " OK" : status == 204 ? " No Content" : " Error").append("\r\n");
		if (type != null) h.append("Content-Type: ").append(type).append("\r\n");
		h.append("Content-Length: ").append(body.length).append("\r\n");
		h.append("Cache-Control: no-store\r\n");
		h.append("Connection: ").append(close ? "close" : "keep-alive").append("\r\n");
		for (int i = 0; i + 1 < extra.length; i += 2) h.append(extra[i]).append(": ").append(extra[i + 1]).append("\r\n");
		h.append("\r\n");
		out.write(h.toString().getBytes(StandardCharsets.ISO_8859_1));
		out.write(body);
	}

	private static final byte[] NONE = new byte[0];

	private static void respond(Request rq, OutputStream out, boolean close) throws IOException {
		switch (rq.path) {
			case "/" -> {
				byte[] body;
				try (InputStream in = PreviewServer.class.getResourceAsStream("page.html")) {
					body = in == null ? "page.html missing".getBytes(StandardCharsets.UTF_8) : in.readAllBytes();
				}
				send(out, 200, "text/html; charset=utf-8", body, close);
			}
			case "/ev" -> {
				events(new String(rq.body, StandardCharsets.UTF_8));
				send(out, 204, null, NONE, close);
			}
			case "/poll" -> poll(rq, out, close);
			case "/doors" -> {
				// The door and the chest of the pretend world, for the page's DynaLock buttons.
				byte[] text;
				synchronized (LOCK) {
					text = sim.host.doorsText().getBytes(StandardCharsets.UTF_8);
				}
				send(out, 200, "text/plain; charset=utf-8", text, close);
			}
			case "/clip" -> {
				// What the phone copied last; the page puts it on the real clipboard.
				byte[] text;
				synchronized (LOCK) {
					text = sim.host.copied.getBytes(StandardCharsets.UTF_8);
				}
				send(out, 200, "text/plain; charset=utf-8", text, close);
			}
			case "/frame.png" -> {
				int[] px;
				String info;
				synchronized (LOCK) {
					publish();
					px = latest.clone();
					info = sim.lastRects + ";" + (sim.open ? "open" : "closed") + ";" + frames;
				}
				int k = 3;
				try {
					k = Math.max(1, Math.min(4, Integer.parseInt(String.valueOf(rq.param("s")))));
				} catch (NumberFormatException e) {
					// keep the default
				}
				// With w=..., the picture is that wide and shows the world behind the phone, as the page does.
				int wide = Sim.VW;
				try {
					if (rq.param("w") != null) wide = Math.max(Sim.VW, Math.min(640, Integer.parseInt(rq.param("w"))));
				} catch (NumberFormatException e) {
					// keep the plain picture
				}
				BufferedImage img;
				if (rq.param("w") != null) {
					// The world is drawn as coarsely as the phone counts, so the phone's picture is thinned to match.
					int[] low = new int[Sim.VW * Sim.VH];
					for (int y = 0; y < Sim.VH; y++) {
						for (int x = 0; x < Sim.VW; x++) low[y * Sim.VW + x] = px[y * SCALE * Sim.VW * SCALE + x * SCALE];
					}
					int[] shown;
					synchronized (LOCK) {
						shown = sim.stage(low, wide);
					}
					img = new BufferedImage(wide * k, Sim.VH * k, BufferedImage.TYPE_INT_RGB);
					for (int y = 0; y < Sim.VH * k; y++) {
						for (int x = 0; x < wide * k; x++) img.setRGB(x, y, shown[y / k * wide + x / k]);
					}
				} else {
					// As fine as it was drawn.
					int pw = Sim.VW * SCALE, ph = Sim.VH * SCALE;
					img = new BufferedImage(pw, ph, BufferedImage.TYPE_INT_RGB);
					img.setRGB(0, 0, pw, ph, px, 0, pw);
				}
				ByteArrayOutputStream png = new ByteArrayOutputStream(32 * 1024);
				ImageIO.write(img, "png", png);
				// The checksum lets a test compare what a browser decoded with what was drawn.
				java.util.zip.CRC32 crc = new java.util.zip.CRC32();
				byte[] rgb = new byte[px.length * 3];
				for (int i = 0; i < px.length; i++) {
					rgb[i * 3] = (byte) (px[i] >> 16);
					rgb[i * 3 + 1] = (byte) (px[i] >> 8);
					rgb[i * 3 + 2] = (byte) px[i];
				}
				crc.update(rgb);
				send(out, 200, "image/png", png.toByteArray(), close, "X-Info", info, "X-Sum", Long.toHexString(crc.getValue()));
			}
			case "/world.rgb" -> {
				// The world as World.java draws it, 3 bytes a pixel: lets a test compare it with the page's copy.
				try {
					int w = Math.max(1, Math.min(640, Integer.parseInt(rq.param("w"))));
					int h = Math.max(1, Math.min(360, Integer.parseInt(rq.param("h"))));
					int[] px = new int[w * h];
					new World().render(px, w, h, Double.parseDouble(rq.param("x")), Double.parseDouble(rq.param("z")), Double.parseDouble(rq.param("yaw")),
							Integer.parseInt(rq.param("dim")), Long.parseLong(rq.param("clock")), "1".equals(rq.param("rain")));
					byte[] rgb = new byte[px.length * 3];
					for (int i = 0; i < px.length; i++) {
						rgb[i * 3] = (byte) (px[i] >> 16);
						rgb[i * 3 + 1] = (byte) (px[i] >> 8);
						rgb[i * 3 + 2] = (byte) px[i];
					}
					send(out, 200, "application/octet-stream", rgb, close);
				} catch (RuntimeException e) {
					send(out, 400, "text/plain", "bad numbers".getBytes(StandardCharsets.UTF_8), close);
				}
			}
			default -> send(out, 404, "text/plain", "not found".getBytes(StandardCharsets.UTF_8), close);
		}
	}

	/** Input from a browser: one command per line. Draws straight away so the answer does not wait for the next frame. */
	private static void events(String text) {
		synchronized (LOCK) {
			for (String line : text.split("\n")) {
				if (line.isEmpty()) continue;
				try {
					handle(line);
				} catch (RuntimeException e) {
					e.printStackTrace();
				}
			}
			try {
				world();
				publish();
			} catch (RuntimeException e) {
				e.printStackTrace();
			}
		}
	}

	/** Fallback for browsers without a WebSocket: answers as soon as the picture changes, or after a second. */
	private static void poll(Request rq, OutputStream out, boolean close) throws IOException {
		String id = String.valueOf(rq.param("c"));
		boolean fresh = "0".equals(rq.param("v"));
		byte[] frame = null;
		String place;
		String clip;
		synchronized (LOCK) {
			Client c = null;
			for (Client x : CLIENTS) {
				if (!x.socket && x.id.equals(id)) c = x;
			}
			if (c == null) {
				c = new Client(id, false);
				CLIENTS.add(c);
			}
			if (fresh) {
				c.has = null;
				c.hasVersion = -1;
			}
			c.lastSeen = System.nanoTime();
			long until = System.nanoTime() + 1_000_000_000L;
			try {
				while (!c.news()) {
					long left = (until - System.nanoTime()) / 1_000_000L;
					if (left <= 0) break;
					LOCK.wait(left);
				}
			} catch (InterruptedException e) {
				Thread.currentThread().interrupt();
			}
			c.lastSeen = System.nanoTime();
			if (c.news()) frame = c.take();
			world();
			place = world;
			clip = String.valueOf(sim.host.copies);
		}
		if (frame == null) send(out, 204, null, NONE, close, "X-World", place, "X-Clip", clip);
		else send(out, 200, "application/octet-stream", frame, close, "X-World", place, "X-Clip", clip);
	}

	// ---------------------------------------------------------------- WebSocket

	private static void webSocket(Socket s, InputStream in, OutputStream out, Request rq) throws IOException {
		String key = rq.headers.get("sec-websocket-key");
		if (key == null) throw new IOException("no key");
		String accept;
		try {
			accept = Base64.getEncoder().encodeToString(MessageDigest.getInstance("SHA-1")
					.digest((key + "258EAFA5-E914-47DA-95CA-C5AB0DC85B11").getBytes(StandardCharsets.ISO_8859_1)));
		} catch (java.security.NoSuchAlgorithmException e) {
			throw new IOException(e);
		}
		out.write(("HTTP/1.1 101 Switching Protocols\r\nUpgrade: websocket\r\nConnection: Upgrade\r\nSec-WebSocket-Accept: " + accept + "\r\n\r\n")
				.getBytes(StandardCharsets.ISO_8859_1));
		out.flush();
		s.setSoTimeout(20_000);

		Client c = new Client("ws", true);
		synchronized (LOCK) {
			// Whether the phone is listening right now: the page sends its microphone only then.
			c.sounds.append(sim.host.micOn ? "mic1" : "mic0");
			CLIENTS.add(c);
			publish();
		}
		Thread writer = new Thread(() -> {
			try {
				while (true) {
					byte[] frame = null;
					byte[] place = null;
					byte[] sound = null;
					boolean copied = false;
					synchronized (LOCK) {
						while (!c.gone) {
							if (c.hasWorld != worldVersion || c.hasClip != sim.host.copies || c.voice.size() > 0) break;
							if (c.news() && c.inFlight < WINDOW) {
								// Not before this browser's turn comes; a millisecond early is close enough.
								long wait = (c.lastSent + c.interval - System.nanoTime()) / 1_000_000L;
								if (wait <= 1) break;
								LOCK.wait(Math.min(wait, 1000));
							} else {
								LOCK.wait(1000);
							}
						}
						if (c.gone) return;
						if (c.voice.size() > 0) {
							sound = new byte[c.voice.size() + 1];
							sound[0] = 5;
							System.arraycopy(c.voice.toByteArray(), 0, sound, 1, sound.length - 1);
							c.voice.reset();
						}
						if (c.hasWorld != worldVersion) {
							place = worldBytes;
							c.hasWorld = worldVersion;
						}
						if (c.hasClip != sim.host.copies) {
							copied = true;
							c.hasClip = sim.host.copies;
						}
						long now = System.nanoTime();
						if (c.news() && c.inFlight < WINDOW && (c.lastSent + c.interval - now) / 1_000_000L <= 1) {
							frame = c.take();
							c.sent(now);
						}
					}
					if (sound != null) write(out, 2, sound);
					if (place != null) write(out, 2, place);
					if (copied) write(out, 2, COPIED);
					if (frame != null) write(out, 2, frame);
				}
			} catch (IOException | InterruptedException | RuntimeException e) {
				// handled by the reader below, which notices the closed socket
			} finally {
				try {
					s.close();
				} catch (IOException ignored) {
					// already closed
				}
			}
		}, "frames-out");
		writer.setDaemon(true);
		writer.start();
		try {
			while (true) {
				int b0 = in.read();
				int b1 = in.read();
				if (b0 < 0 || b1 < 0) throw new EOFException();
				int op = b0 & 15;
				long len = b1 & 127;
				if (len == 126) {
					len = (long) (in.read() & 255) << 8 | (in.read() & 255);
				} else if (len == 127) {
					len = 0;
					for (int i = 0; i < 8; i++) len = len << 8 | (in.read() & 255);
				}
				// Browsers always mask and never need more than a few hundred bytes here.
				if ((b0 & 128) == 0 || (b1 & 128) == 0 || len > 64 * 1024) throw new IOException("unsupported frame");
				byte[] mask = in.readNBytes(4);
				byte[] data = in.readNBytes((int) len);
				if (mask.length < 4 || data.length < len) throw new EOFException();
				for (int i = 0; i < data.length; i++) data[i] ^= mask[i & 3];
				if (op == 8) return;
				if (op == 9) {
					write(out, 10, data);
				} else if (op == 2) {
					// The page's microphone: two bytes a sample, low byte first.
					short[] pcm = new short[data.length / 2];
					for (int i = 0; i < pcm.length; i++) pcm[i] = (short) (data[i * 2] & 255 | data[i * 2 + 1] << 8);
					synchronized (LOCK) {
						sim.host.micFeed(pcm, pcm.length);
					}
				} else if (op == 1) {
					String text = new String(data, StandardCharsets.UTF_8);
					if (text.equals("a")) {
						synchronized (LOCK) {
							c.shown(System.nanoTime());
							LOCK.notifyAll();
						}
					} else if (text.startsWith("ping ")) {
						// Answered at once, so the page can show how long the line takes.
						byte[] id = text.substring(5).getBytes(StandardCharsets.ISO_8859_1);
						byte[] pong = new byte[Math.min(id.length, 16) + 1];
						pong[0] = 3;
						System.arraycopy(id, 0, pong, 1, pong.length - 1);
						write(out, 2, pong);
					} else if (!text.equals("k")) {
						events(text);
					}
				}
			}
		} catch (SocketTimeoutException e) {
			// No sign of life for 20 seconds (the page sends a keep-alive every 5): the tab is gone.
		} finally {
			synchronized (LOCK) {
				c.gone = true;
				CLIENTS.remove(c);
				LOCK.notifyAll();
			}
		}
	}

	private static void write(OutputStream out, int op, byte[] data) throws IOException {
		synchronized (out) {
			out.write(128 | op);
			if (data.length < 126) {
				out.write(data.length);
			} else if (data.length < 65536) {
				out.write(126);
				out.write(data.length >> 8);
				out.write(data.length & 255);
			} else {
				out.write(127);
				for (int i = 7; i >= 0; i--) out.write((int) ((long) data.length >>> (8 * i)) & 255);
			}
			out.write(data);
			out.flush();
		}
	}

	/** The key with this name, or null: a page must not be able to upset the server with a name it made up. */
	private static Key keyNamed(String name) {
		try {
			return Key.valueOf(name);
		} catch (IllegalArgumentException e) {
			return null;
		}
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
						sim.renderPixels(x, y);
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
				Key k = keyNamed(arg);
				if (k != null) sim.key(k);
			}
			case "keyup" -> {
				Key k = keyNamed(arg);
				if (sim.open && k != null) sim.phone.keyUp(k);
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
			case "video" -> sim.host.friendSendsVideo();
			case "call" -> sim.host.friendCalls(FakeHost.STEVE, false);
			case "admin" -> {
				sim.host.admin = !sim.host.admin;
				sim.host.alert("Server", sim.host.admin ? "You are an admin now: videos up to 1:00" : "You are no admin now: videos up to 0:20");
			}
			case "videocall" -> sim.host.friendCalls(FakeHost.ALEX, true);
			case "hangup" -> sim.host.friendHangsUp();
			case "say" -> sim.host.micSpeak();
			case "close" -> {
				if (sim.open) sim.closePhone();
				else sim.openPhone();
			}
			case "signal" -> {
				sim.host.serverMod = !sim.host.serverMod;
				if (sim.host.serverMod) sim.phone.connected();
			}
			case "walk" -> sim.host.moving = !sim.host.moving;
			case "mob" -> sim.host.lurk();
			case "golive" -> sim.host.friendGoesLive(FakeHost.ALEX, "Building my base");
			case "use" -> sim.host.click(FakeHost.ME, arg, false);
			case "lock" -> sim.host.click(FakeHost.ME, arg, true);
			case "alex" -> sim.host.click(FakeHost.ALEX, arg, false);
			default -> {
				// unknown command from the page: ignore
			}
		}
	}
}
