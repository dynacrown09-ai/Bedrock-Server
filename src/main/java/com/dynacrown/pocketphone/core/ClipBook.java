package com.dynacrown.pocketphone.core;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Deque;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.LongSupplier;
import java.util.stream.Stream;
import java.util.zip.DataFormatException;
import java.util.zip.Inflater;

/**
 * Server side of DynaTok: the videos players put up, with likes, comments and a count of who watched.
 *
 * <p>Like {@link SocialBook} it trusts nothing a client sends. The author comes from the connection.
 * A video arrives in chunks and is only taken when the whole of it reads as a video of the phone's
 * camera: the right size, no more pictures than the camera can film, and not one byte more.
 */
public final class ClipBook {
	private record Comment(String author, String text, long time) {
	}

	private static final class Video {
		long id;
		String author;
		String text;
		long time;
		byte[] data;
		int frames;
		final Set<String> likes = new LinkedHashSet<>();
		final Set<String> viewers = new LinkedHashSet<>();
		final List<Comment> comments = new ArrayList<>();
		/** True once the pictures are in a file. */
		boolean stored;
	}

	private static final class Upload {
		String text;
		int size;
		int parts;
		int next;
		long started;
		final ByteArrayOutputStream data = new ByteArrayOutputStream();
	}

	private static final int RATE_COUNT = 12;
	private static final int READ_COUNT = 60;
	private static final int CHUNK_COUNT = 120;
	private static final long RATE_WINDOW_MS = 4000;
	private static final long UPLOAD_PATIENCE_MS = 120_000;
	private static final String FILE = "dynatok.json";
	private static final String FOLDER = "dynatok";

	private final MessageBook.Out out;
	private final LongSupplier clock;
	private final Map<String, String> names = new LinkedHashMap<>();
	private final Set<String> online = new LinkedHashSet<>();
	private final List<Video> videos = new ArrayList<>();
	private final Map<String, Upload> uploads = new HashMap<>();
	private final Map<String, Deque<Long>> writes = new HashMap<>();
	private final Map<String, Deque<Long>> reads = new HashMap<>();
	private final Map<String, Deque<Long>> chunks = new HashMap<>();
	private final Map<String, Long> lastVideo = new HashMap<>();
	private long nextId = 1;
	private boolean dirty;
	/** Who may post a video longer than twenty seconds. Nobody, until the world says who its admins are. */
	private java.util.function.Predicate<String> admin = id -> false;

	public ClipBook(MessageBook.Out out, LongSupplier clock) {
		this.out = out;
		this.clock = clock;
	}

	void admins(java.util.function.Predicate<String> admin) {
		this.admin = admin;
	}

	public void join(String id, String name) {
		if (!name.equals(names.put(id, name))) dirty = true;
		online.add(id);
	}

	public void leave(String id) {
		online.remove(id);
		uploads.remove(id);
		writes.remove(id);
		reads.remove(id);
		chunks.remove(id);
	}

	public boolean dirty() {
		return dirty;
	}

	public int count() {
		return videos.size();
	}

	// ---------------------------------------------------------------- packets

	/** Handles one parsed packet. {@code id} must come from the connection, never from the packet. */
	public void handle(String id, Map<String, Object> p) {
		if (!online.contains(id)) return;
		String type = Json.str(p.get("t"), "");
		switch (type) {
			case Protocol.TOK_SYNC, Protocol.TOK_OPEN, Protocol.TOK_GET, Protocol.TOK_VIEW -> {
				// Reading is allowed more often than writing; beyond that it is silently dropped.
				if (tooFast(reads, id, READ_COUNT)) return;
				if (type.equals(Protocol.TOK_SYNC)) out.send(id, Json.write(state(id)));
				else if (type.equals(Protocol.TOK_OPEN)) open(id, Json.num(p.get("id"), 0));
				else if (type.equals(Protocol.TOK_VIEW)) view(id, Json.num(p.get("id"), 0));
				else part(id, Json.num(p.get("id"), 0), Json.num(p.get("i"), -1));
			}
			case Protocol.TOK_CHUNK -> {
				if (tooFast(chunks, id, CHUNK_COUNT)) fail(id, "Slow down a little");
				else chunk(id, p);
			}
			case Protocol.TOK_UP, Protocol.TOK_LIKE, Protocol.TOK_COMMENT, Protocol.TOK_DELETE -> {
				if (tooFast(writes, id, RATE_COUNT)) {
					error(id, "Slow down a little");
					return;
				}
				long video = Json.num(p.get("id"), 0);
				if (type.equals(Protocol.TOK_UP)) begin(id, p);
				else if (type.equals(Protocol.TOK_LIKE)) like(id, video);
				else if (type.equals(Protocol.TOK_COMMENT)) comment(id, video, Json.str(p.get("text"), ""));
				else delete(id, video);
			}
			default -> {
				// ignore unknown packets
			}
		}
	}

	private boolean tooFast(Map<String, Deque<Long>> log, String id, int limit) {
		long now = clock.getAsLong();
		Deque<Long> times = log.computeIfAbsent(id, k -> new ArrayDeque<>());
		while (!times.isEmpty() && now - times.peekFirst() > RATE_WINDOW_MS) times.pollFirst();
		if (times.size() >= limit) return true;
		times.addLast(now);
		return false;
	}

	private void error(String id, String text) {
		out.send(id, Json.write(Json.map("t", Protocol.TOK_ERROR, "text", text)));
	}

	/** Ends the player's upload and says why. */
	private void fail(String id, String text) {
		uploads.remove(id);
		out.send(id, Json.write(Json.map("t", Protocol.TOK_DONE, "ok", false, "text", text)));
	}

	private Video find(long id) {
		for (Video v : videos) {
			if (v.id == id) return v;
		}
		return null;
	}

	private int owned(String author) {
		int n = 0;
		for (Video v : videos) {
			if (v.author.equals(author)) n++;
		}
		return n;
	}

	// ---------------------------------------------------------------- putting a video up

	private void begin(String author, Map<String, Object> p) {
		long now = clock.getAsLong();
		long size = Json.num(p.get("size"), 0), parts = Json.num(p.get("parts"), 0);
		if (size < 1 || size > Protocol.TOK_MAX_BYTES || parts != (size + Protocol.TOK_CHUNK_BYTES - 1) / Protocol.TOK_CHUNK_BYTES) {
			fail(author, "That video cannot be posted");
			return;
		}
		if (owned(author) >= Protocol.TOK_PER_PLAYER) {
			fail(author, "You have " + Protocol.TOK_PER_PLAYER + " videos up. Delete one first");
			return;
		}
		Long last = lastVideo.get(author);
		if (last != null && now - last < Protocol.TOK_COOLDOWN_MS) {
			fail(author, "Wait a moment before posting again");
			return;
		}
		Upload u = new Upload();
		u.text = MessageBook.clean(Json.str(p.get("text"), ""), Protocol.TOK_MAX_TEXT, false);
		u.size = (int) size;
		u.parts = (int) parts;
		u.started = now;
		// A new upload replaces one that was begun and never finished.
		uploads.put(author, u);
	}

	private void chunk(String author, Map<String, Object> p) {
		Upload u = uploads.get(author);
		if (u == null) return;
		if (clock.getAsLong() - u.started > UPLOAD_PATIENCE_MS) {
			fail(author, "The upload took too long");
			return;
		}
		String d = Json.str(p.get("d"), "");
		byte[] bytes = null;
		if (Json.num(p.get("i"), -1) == u.next && !d.isEmpty() && d.length() <= Protocol.TOK_CHUNK_BYTES / 3 * 4) {
			try {
				bytes = Base64.getDecoder().decode(d);
			} catch (IllegalArgumentException e) {
				bytes = null;
			}
		}
		if (bytes == null || u.data.size() + bytes.length > u.size) {
			fail(author, "The video arrived damaged");
			return;
		}
		u.data.write(bytes, 0, bytes.length);
		if (++u.next < u.parts) return;

		uploads.remove(author);
		byte[] data = u.data.toByteArray();
		int frames = data.length == u.size ? frames(data) : -1;
		if (frames < 0) {
			fail(author, "That was not a video");
			return;
		}
		// Longer than twenty seconds is for admins: the phone does not film it for others, and the server does not take it from them.
		if (frames * Protocol.CLIP_FPS / Math.max(1, fps(data)) > Protocol.CLIP_MAX_FRAMES && !admin.test(author)) {
			fail(author, "Only admins can post more than 20 seconds");
			return;
		}
		long now = clock.getAsLong();
		lastVideo.put(author, now);
		Video v = new Video();
		v.id = nextId++;
		v.author = author;
		v.text = u.text;
		v.time = now;
		v.data = data;
		v.frames = frames;
		videos.add(v);
		dirty = true;
		out.send(author, Json.write(Json.map("t", Protocol.TOK_DONE, "ok", true, "id", v.id)));
		for (String to : online) {
			Map<String, Object> m = meta(v, to);
			m.put("t", Protocol.TOK_NEW);
			out.send(to, Json.write(m));
		}
		while (videos.size() > Protocol.TOK_KEPT || videos.size() > 1 && bytes() > Protocol.TOK_TOTAL_BYTES) remove(videos.get(0));
	}

	/** What all videos take together. */
	private long bytes() {
		long sum = 0;
		for (Video each : videos) sum += each.data.length;
		return sum;
	}

	/**
	 * The number of pictures in a video file, or -1 when the bytes are not a video the phone's camera
	 * could have made. Unpacks no more than a video of full length can hold, whatever the file claims.
	 */
	/** Pictures a second of a video that {@link #frames} accepted. */
	public static int fps(byte[] data) {
		return data == null || data.length < 9 ? Protocol.CLIP_FPS_OLD : data[8] & 255;
	}

	public static int frames(byte[] data) {
		int head = 19;
		if (data == null || data.length <= head) return -1;
		boolean hd = true;
		for (int i = 0; i < 4; i++) hd &= data[i] == Protocol.CLIP_MAGIC_HD.charAt(i);
		if (hd) return framesHd(data);
		for (int i = 0; i < 4; i++) {
			if (data[i] != Protocol.CLIP_MAGIC.charAt(i)) return -1;
		}
		int w = (data[4] & 255) << 8 | (data[5] & 255), h = (data[6] & 255) << 8 | (data[7] & 255), fps = data[8] & 255;
		int count = (data[9] & 255) << 8 | (data[10] & 255);
		// The camera's size (upright, or lying as it was before), or one of the two before that: half and a quarter as wide and high.
		boolean full = w == Protocol.CLIP_W && h == Protocol.CLIP_H || w == Protocol.CLIP_TALL_W && h == Protocol.CLIP_TALL_H,
				old = w == Protocol.CLIP_W / 2 && h == Protocol.CLIP_H / 2 || w == Protocol.CLIP_W / 4 && h == Protocol.CLIP_H / 4;
		// Twenty seconds at most, at either speed.
		boolean slow = fps == Protocol.CLIP_FPS_OLD;
		int most = slow ? Protocol.CLIP_MAX_FRAMES * Protocol.CLIP_FPS_OLD / Protocol.CLIP_FPS : Protocol.CLIP_MAX_FRAMES;
		if (!full && !old || !slow && fps != Protocol.CLIP_FPS || count < 1 || count > most) return -1;
		long want = (long) count * w * h * 2, got = 0;
		Inflater inf = new Inflater();
		try {
			inf.setInput(data, head, data.length - head);
			byte[] buf = new byte[8192];
			while (!inf.finished()) {
				int n = inf.inflate(buf);
				if (n == 0 && (inf.needsInput() || inf.needsDictionary())) return -1;
				got += n;
				if (got > want) return -1;
			}
			// Exactly the pictures that were announced, and nothing after them.
			return got == want && inf.getRemaining() == 0 ? count : -1;
		} catch (DataFormatException e) {
			return -1;
		} finally {
			inf.end();
		}
	}

	/**
	 * The same for a video of JPEG pictures: the head, then picture after picture, each one a JPEG
	 * of the size the head names, and after the last nothing, or the video's sound: no more of it
	 * than the pictures last. A minute at most; who may post more than twenty seconds is the
	 * server's to say. Nothing is unpacked for it.
	 */
	private static int framesHd(byte[] data) {
		int head = 19;
		int w = (data[4] & 255) << 8 | (data[5] & 255), h = (data[6] & 255) << 8 | (data[7] & 255), fps = data[8] & 255;
		int count = (data[9] & 255) << 8 | (data[10] & 255);
		// The screen's shape, one to four times its count.
		int k = w / Protocol.CLIP_TALL_W;
		if (k < 1 || k > 4 || w != Protocol.CLIP_TALL_W * k || h != Protocol.CLIP_TALL_H * k) return -1;
		boolean slow = fps == Protocol.CLIP_FPS_OLD;
		int most = slow ? Protocol.CLIP_ADMIN_FRAMES * Protocol.CLIP_FPS_OLD / Protocol.CLIP_FPS : Protocol.CLIP_ADMIN_FRAMES;
		if (!slow && fps != Protocol.CLIP_FPS || count < 1 || count > most) return -1;
		int at = head;
		for (int i = 0; i < count; i++) {
			if (at + 4 > data.length) return -1;
			int len = (data[at] & 255) << 24 | (data[at + 1] & 255) << 16 | (data[at + 2] & 255) << 8 | data[at + 3] & 255;
			at += 4;
			if (len < 16 || len > Protocol.CLIP_FRAME_BYTES || at + len > data.length) return -1;
			int[] size = Jpg.size(data, at, len);
			if (size == null || size[0] != w || size[1] != h) return -1;
			at += len;
		}
		if (at - head - 4L * count > Protocol.CLIP_PICTURE_BYTES) return -1;
		if (at == data.length) return count;
		// Sound: packets of one size, each beginning as a packet does, and no longer than the pictures (and one packet for the rest).
		if (at + 8 > data.length) return -1;
		for (int i = 0; i < 4; i++) {
			if (data[at + i] != Protocol.CLIP_SOUND_MAGIC.charAt(i)) return -1;
		}
		int packets = (data[at + 4] & 255) << 24 | (data[at + 5] & 255) << 16 | (data[at + 6] & 255) << 8 | data[at + 7] & 255;
		at += 8;
		long samples = (long) count * Protocol.VOICE_RATE / fps;
		if (packets < 1 || packets > samples / Protocol.VOICE_FRAME + 1 || at + (long) packets * Protocol.CLIP_SOUND_PACKET != data.length) return -1;
		for (int i = 0; i < packets; i++) {
			if ((data[at + i * Protocol.CLIP_SOUND_PACKET + 2] & 255) > 88) return -1;
		}
		return count;
	}

	// ---------------------------------------------------------------- watching

	private void open(String id, long video) {
		Video v = find(video);
		if (v == null) {
			out.send(id, Json.write(Json.map("t", Protocol.TOK_GONE, "id", video)));
			return;
		}
		List<Object> cs = new ArrayList<>();
		for (Comment c : v.comments) cs.add(Json.map("a", c.author, "x", c.text, "ts", c.time));
		Map<String, Object> m = meta(v, id);
		m.put("t", Protocol.TOK_DETAIL);
		m.put("comments", cs);
		out.send(id, Json.write(m));
	}

	private void part(String id, long video, long i) {
		Video v = find(video);
		if (v == null) {
			out.send(id, Json.write(Json.map("t", Protocol.TOK_GONE, "id", video)));
			return;
		}
		int n = (v.data.length + Protocol.TOK_PART_BYTES - 1) / Protocol.TOK_PART_BYTES;
		if (i < 0 || i >= n) return;
		int from = (int) i * Protocol.TOK_PART_BYTES, to = Math.min(v.data.length, from + Protocol.TOK_PART_BYTES);
		out.send(id, Json.write(Json.map("t", Protocol.TOK_PART, "id", v.id, "i", i, "n", n, "size", v.data.length,
				"d", Base64.getEncoder().encodeToString(java.util.Arrays.copyOfRange(v.data, from, to)))));
	}

	/** Each player counts once, however often they watch. */
	private void view(String id, long video) {
		Video v = find(video);
		// Watching your own video is not a view.
		if (v != null && !v.author.equals(id) && v.viewers.add(id)) {
			dirty = true;
			update(v, "", false);
		}
	}

	private void update(Video v, String by, boolean on) {
		String json = Json.write(Json.map("t", Protocol.TOK_UPDATE, "id", v.id, "likes", v.likes.size(), "nc", v.comments.size(),
				"views", v.viewers.size(), "by", by, "on", on));
		for (String to : online) out.send(to, json);
	}

	private void like(String id, long video) {
		Video v = find(video);
		if (v == null) return;
		boolean on = v.likes.add(id);
		if (!on) v.likes.remove(id);
		dirty = true;
		update(v, id, on);
		if (on && !v.author.equals(id)) note(v.author, "like", id, v.id);
	}

	private void comment(String id, long video, String raw) {
		Video v = find(video);
		if (v == null) return;
		String text = MessageBook.clean(raw, Protocol.MAX_COMMENT_TEXT, false);
		if (text.isEmpty()) return;
		if (v.comments.size() >= Protocol.MAX_COMMENTS) {
			error(id, "This video has too many comments");
			return;
		}
		Comment c = new Comment(id, text, clock.getAsLong());
		v.comments.add(c);
		dirty = true;
		String json = Json.write(Json.map("t", Protocol.TOK_COMMENTED, "id", v.id, "nc", v.comments.size(), "a", id, "x", text, "ts", c.time));
		for (String to : online) out.send(to, json);
		if (!v.author.equals(id)) note(v.author, "comment", id, v.id);
	}

	private void delete(String id, long video) {
		Video v = find(video);
		if (v == null) return;
		if (!v.author.equals(id)) {
			error(id, "You can only delete your own videos");
			return;
		}
		remove(v);
	}

	private void remove(Video v) {
		videos.remove(v);
		dirty = true;
		String json = Json.write(Json.map("t", Protocol.TOK_GONE, "id", v.id));
		for (String to : online) out.send(to, json);
	}

	private void note(String to, String kind, String from, long video) {
		if (online.contains(to)) out.send(to, Json.write(Json.map("t", Protocol.TOK_NOTE, "kind", kind, "from", from, "id", video)));
	}

	private Map<String, Object> meta(Video v, String viewer) {
		Map<String, Object> m = new LinkedHashMap<>();
		m.put("id", v.id);
		m.put("a", v.author);
		m.put("name", names.getOrDefault(v.author, "?"));
		m.put("x", v.text);
		m.put("ts", v.time);
		m.put("likes", v.likes.size());
		m.put("liked", v.likes.contains(viewer));
		m.put("nc", v.comments.size());
		m.put("views", v.viewers.size());
		m.put("frames", v.frames);
		m.put("fps", fps(v.data));
		m.put("size", v.data.length);
		return m;
	}

	private Map<String, Object> state(String id) {
		List<Object> list = new ArrayList<>();
		for (int i = videos.size() - 1; i >= Math.max(0, videos.size() - Protocol.TOK_SYNCED); i--) list.add(meta(videos.get(i), id));
		return Json.map("t", Protocol.TOK_STATE, "videos", list);
	}

	// ---------------------------------------------------------------- persistence

	/** Writes the list to {@code dynatok.json} and each video's pictures to a file in {@code dynatok/}. */
	public void save(Path dir) throws IOException {
		Path folder = dir.resolve(FOLDER);
		Files.createDirectories(folder);
		Set<String> keep = new LinkedHashSet<>();
		List<Object> list = new ArrayList<>();
		for (Video v : videos) {
			String file = v.id + ".ppv";
			keep.add(file);
			if (!v.stored) {
				Path tmp = folder.resolve(file + ".tmp");
				Files.write(tmp, v.data);
				Files.move(tmp, folder.resolve(file), StandardCopyOption.REPLACE_EXISTING);
				v.stored = true;
			}
			List<Object> cs = new ArrayList<>();
			for (Comment c : v.comments) cs.add(List.of(c.author, c.text, c.time));
			list.add(Json.map("id", v.id, "a", v.author, "x", v.text, "ts", v.time, "likes", new ArrayList<Object>(v.likes),
					"viewers", new ArrayList<Object>(v.viewers), "comments", cs));
		}
		Path tmp = dir.resolve(FILE + ".tmp");
		Files.writeString(tmp, Json.write(Json.map("version", 1, "nextId", nextId, "names", names, "videos", list)), StandardCharsets.UTF_8);
		Files.move(tmp, dir.resolve(FILE), StandardCopyOption.REPLACE_EXISTING);
		// Pictures of videos that were deleted.
		try (Stream<Path> files = Files.list(folder)) {
			for (Path f : files.toList()) {
				if (!keep.contains(f.getFileName().toString())) Files.deleteIfExists(f);
			}
		}
		dirty = false;
	}

	/** Reads what {@link #save} wrote. A video whose pictures are missing or damaged is left out. */
	public void load(Path dir) throws IOException {
		Path file = dir.resolve(FILE);
		if (!Files.isRegularFile(file)) return;
		Map<String, Object> root;
		try {
			root = Json.obj(Json.read(Files.readString(file, StandardCharsets.UTF_8)));
		} catch (RuntimeException e) {
			Files.move(file, file.resolveSibling(FILE + ".broken"), StandardCopyOption.REPLACE_EXISTING);
			throw new IOException("the saved list of DynaTok videos was unreadable and has been set aside", e);
		}
		videos.clear();
		for (Map.Entry<String, Object> e : Json.obj(root.get("names")).entrySet()) names.put(e.getKey(), Json.str(e.getValue(), "?"));
		long maxId = 0;
		for (Object o : Json.list(root.get("videos"))) {
			Map<String, Object> m = Json.obj(o);
			Video v = new Video();
			v.id = Json.num(m.get("id"), 0);
			v.author = Json.str(m.get("a"), "");
			if (v.id <= 0 || v.author.isEmpty()) continue;
			maxId = Math.max(maxId, v.id);
			Path pictures = dir.resolve(FOLDER).resolve(v.id + ".ppv");
			try {
				if (!Files.isRegularFile(pictures) || Files.size(pictures) > Protocol.TOK_MAX_BYTES) continue;
				v.data = Files.readAllBytes(pictures);
			} catch (IOException e) {
				continue;
			}
			v.frames = frames(v.data);
			if (v.frames < 0) continue;
			v.stored = true;
			v.text = MessageBook.clean(Json.str(m.get("x"), ""), Protocol.TOK_MAX_TEXT, false);
			v.time = Json.num(m.get("ts"), 0);
			for (Object l : Json.list(m.get("likes"))) v.likes.add(Json.str(l, ""));
			for (Object l : Json.list(m.get("viewers"))) v.viewers.add(Json.str(l, ""));
			for (Object c : Json.list(m.get("comments"))) {
				List<Object> t = Json.list(c);
				if (t.size() >= 3 && v.comments.size() < Protocol.MAX_COMMENTS) v.comments.add(new Comment(Json.str(t.get(0), ""), Json.str(t.get(1), ""), Json.num(t.get(2), 0)));
			}
			videos.add(v);
		}
		while (videos.size() > Protocol.TOK_KEPT || videos.size() > 1 && bytes() > Protocol.TOK_TOTAL_BYTES) videos.remove(0);
		nextId = Math.max(Json.num(root.get("nextId"), 1), maxId + 1);
		dirty = false;
	}
}
