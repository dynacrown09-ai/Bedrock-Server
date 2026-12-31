package com.dynacrown.pocketphone.phone;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.stream.Stream;
import java.util.zip.DeflaterOutputStream;
import java.util.zip.InflaterInputStream;

import com.dynacrown.pocketphone.core.Jpg;
import com.dynacrown.pocketphone.core.Protocol;

/**
 * A short video filmed with the phone's camera: small pictures, a few a second, kept in one
 * file in the {@code videos} folder of the phone's data.
 *
 * <p>File layout since 0.5.0: {@code "PPV2"}, width and height (2 bytes each), pictures a second
 * (1 byte), number of pictures (2 bytes), time of filming (8 bytes), then each picture as its
 * length (4 bytes) and a JPEG. The camera films upright, {@link #PW} by {@link #PH}: the shape of
 * the phone's screen, twice as wide and twice as high as the screen counts. Pictures are unpacked
 * as they are shown, so a video of twenty seconds takes a few megabytes of memory, not hundreds.
 *
 * <p>Since 0.8.0 a video can have sound: what the microphone heard while it was filmed. It stands
 * after the last picture, as {@link Protocol#CLIP_SOUND_MAGIC} says; a video filmed with the
 * microphone off for all of its length, or on a computer without one, ends with its last picture
 * as before. And an admin's camera films a minute, {@link #ADMIN_FRAMES} pictures: they are
 * packed rougher, so that a minute takes no more room than twenty seconds can.
 *
 * <p>Files from before begin with {@code "PPV1"}: the same head, then the pictures deflated, two
 * bytes a pixel, each as its difference from the one before. They were as fine as the screen
 * counts ({@link #W} by {@link #H}); before that videos lay on their side ({@link #OLD_W} by
 * {@link #OLD_H}), and at first they were half and a quarter as wide and high. All of them still
 * play. {@link #w} and {@link #h} say which shape a video has.
 */
public final class Clip {
	/** What the camera films: four pixels of the video for one the phone's screen counts. */
	public static final int PW = Protocol.CLIP_HD_W;
	public static final int PH = Protocol.CLIP_HD_H;
	/** The room a video takes on the phone's screen: the whole of it. */
	public static final int W = Protocol.CLIP_TALL_W;
	public static final int H = Protocol.CLIP_TALL_H;
	/** How hard a video's pictures are squeezed at first, and the size in bytes one of them should keep under. */
	private static final float QUALITY = 0.82f;
	private static final int AIM_BYTES = 30_000;
	private static final byte[] MAGIC_HD = {'P', 'P', 'V', '2'};
	/** The shape videos had before they were upright. */
	public static final int OLD_W = Protocol.CLIP_W;
	public static final int OLD_H = Protocol.CLIP_H;
	/** Pictures a second: one for every tick of the game. Older videos have 10 and say so in the file. */
	public static final int FPS = Protocol.CLIP_FPS;
	public static final int MAX_SECONDS = 20;
	public static final int MAX_FRAMES = FPS * MAX_SECONDS;
	/** What an admin's camera films: a minute. */
	public static final int ADMIN_FRAMES = Protocol.CLIP_ADMIN_FRAMES;
	private static final byte[] MAGIC_SOUND = {'P', 'P', 'S', '1'};
	private static final byte[] MAGIC = {'P', 'P', 'V', '1'};
	private static final String EXT = ".ppv";

	public final int w;
	public final int h;
	public final int fps;
	public final long created;
	/** 0xFFRRGGBB pixels, {@code w*h} for each picture. */
	public final List<int[]> frames;
	/** The video's sound, packet after packet as {@link Voice#decode} takes them; empty when it has none. */
	public List<byte[]> sound = List.of();

	public boolean hasSound() {
		return !sound.isEmpty();
	}

	private Clip(int w, int h, int fps, long created, List<int[]> frames) {
		this.w = w;
		this.h = h;
		this.fps = fps;
		this.created = created;
		this.frames = frames;
	}

	public int millis() {
		return frames.size() * 1000 / fps;
	}

	public static Path dir(Host host) {
		return host.dataDir().resolve("videos");
	}

	/** File names of the saved videos, newest first. */
	public static List<String> list(Path dir) {
		List<String> out = new ArrayList<>();
		if (!Files.isDirectory(dir)) return out;
		try (Stream<Path> files = Files.list(dir)) {
			files.forEach(p -> {
				String n = p.getFileName().toString();
				if (n.endsWith(EXT)) out.add(n);
			});
		} catch (IOException e) {
			return out;
		}
		out.sort(Collections.reverseOrder());
		return out;
	}

	/** Writes a video and returns its file name. */
	public static String save(Path dir, long now, List<int[]> frames) throws IOException {
		if (frames.isEmpty()) throw new IOException("nothing was filmed");
		Files.createDirectories(dir);
		String name = String.format("video-%013d%s", now, EXT);
		for (int n = 2; Files.exists(dir.resolve(name)); n++) name = String.format("video-%013d-%d%s", now, n, EXT);
		Path tmp = dir.resolve(name + ".tmp");
		try (OutputStream raw = Files.newOutputStream(tmp)) {
			write(raw, now, frames, FPS);
		}
		Files.move(tmp, dir.resolve(name), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
		return name;
	}

	/** A video as the bytes of its file, without writing one. */
	public static byte[] bytes(long now, List<int[]> frames) {
		return bytes(now, frames, FPS);
	}

	/** The same at another speed: {@link Protocol#CLIP_FPS_OLD} is how videos were filmed at first. */
	public static byte[] bytes(long now, List<int[]> frames, int fps) {
		java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
		try {
			write(out, now, frames, fps);
		} catch (IOException e) {
			throw new java.io.UncheckedIOException(e);
		}
		return out.toByteArray();
	}

	private static void write(OutputStream raw, long now, List<int[]> frames, int fps) throws IOException {
		Maker m = new Maker();
		for (int[] f : frames) {
			// As fine as the camera films, or as fine as the screen counts (a video from before, saved again).
			boolean fine = f.length == PW * PH;
			if (!fine && f.length != W * H) throw new IOException("a picture of another size than the camera's");
			if (!m.add(f, fine ? PW : W, fine ? PH : H)) throw new IOException("a picture could not be packed");
		}
		m.write(raw, now, fps);
	}

	/**
	 * A video while it is being filmed: every picture is packed the moment it comes, so twenty
	 * seconds of filming take a few megabytes, and saving is only writing them out.
	 */
	public static final class Maker {
		private final List<byte[]> packed = new ArrayList<>();
		private final List<byte[]> sound = new ArrayList<>();
		private final int most;
		private float quality = QUALITY;
		private int w, h;
		private long bytes;

		/** A video of twenty seconds at most. */
		public Maker() {
			this(MAX_FRAMES);
		}

		/** A video of {@code most} pictures at most; the more there may be, the rougher each is packed. */
		public Maker(int most) {
			this.most = Math.max(1, Math.min(ADMIN_FRAMES, most));
		}

		/** How many pictures this video may have. */
		public int most() {
			return most;
		}

		/**
		 * The next {@link Voice#FRAME} samples of sound, squeezed. Sound is kept only as long as the
		 * pictures are: what comes too early for that is dropped. True when it was taken.
		 */
		public boolean sound(byte[] packet) {
			if (packet == null || packet.length != Voice.PACKET_BYTES || sound.size() >= soundFor(packed.size() + 2)) return false;
			sound.add(packet);
			return true;
		}

		/** Packets of sound taken so far. */
		public int soundSize() {
			return sound.size();
		}

		/** How many packets of sound go with {@code pictures} pictures. */
		public static int soundFor(int pictures) {
			return (int) ((long) pictures * Voice.RATE / FPS / Voice.FRAME);
		}

		/** Takes the next picture. False when it has another size than the first, or cannot be packed. */
		public boolean add(int[] px, int w, int h) {
			if (packed.isEmpty()) {
				this.w = w;
				this.h = h;
			} else if (w != this.w || h != this.h) {
				return false;
			}
			if (packed.size() >= most) return false;
			// What is left of the room all pictures have together, shared among the pictures still to come.
			// Twenty seconds never get near it; a minute does, and is packed rougher for it.
			// A long video steers a little under its room, so that the last pictures still have theirs.
			boolean longer = most > MAX_FRAMES;
			long room = longer ? Protocol.CLIP_PICTURE_BYTES / 100 * 96 : Protocol.CLIP_PICTURE_BYTES;
			int aim = (int) Math.max(1500, Math.min(AIM_BYTES, (room - bytes) / (most - packed.size())));
			int cap = Math.min(Protocol.CLIP_FRAME_BYTES, Math.max(aim * 2, 6000));
			byte[] jpg = Jpg.encode(px, w, h, quality);
			// A picture too large is packed again, rougher, until it fits; the ones after it start rougher too.
			if (jpg != null && jpg.length > aim) {
				quality = Math.max(longer ? 0.04f : 0.3f, quality - (jpg.length > aim * 3 / 2 ? 0.15f : 0.05f));
				for (float q = 0.3f; jpg != null && jpg.length > cap && q > 0.01f; q -= 0.14f) jpg = Jpg.encode(px, w, h, q);
			} else if (jpg != null && jpg.length < aim * 2 / 3) {
				quality = Math.min(QUALITY, quality + 0.02f);
			}
			if (jpg == null || jpg.length > cap || bytes + jpg.length > Protocol.CLIP_PICTURE_BYTES) return false;
			packed.add(jpg);
			bytes += jpg.length;
			return true;
		}

		/** Pictures taken so far. */
		public int size() {
			return packed.size();
		}

		public String save(Path dir, long now) throws IOException {
			if (packed.isEmpty()) throw new IOException("nothing was filmed");
			Files.createDirectories(dir);
			String name = String.format("video-%013d%s", now, EXT);
			for (int n = 2; Files.exists(dir.resolve(name)); n++) name = String.format("video-%013d-%d%s", now, n, EXT);
			Path tmp = dir.resolve(name + ".tmp");
			try (OutputStream raw = new java.io.BufferedOutputStream(Files.newOutputStream(tmp))) {
				write(raw, now, FPS);
			}
			Files.move(tmp, dir.resolve(name), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
			return name;
		}

		void write(OutputStream raw, long now, int fps) throws IOException {
			if (packed.isEmpty()) throw new IOException("nothing was filmed");
			DataOutputStream out = new DataOutputStream(raw);
			out.write(MAGIC_HD);
			out.writeShort(w);
			out.writeShort(h);
			out.writeByte(fps);
			out.writeShort(packed.size());
			out.writeLong(now);
			for (byte[] jpg : packed) {
				out.writeInt(jpg.length);
				out.write(jpg);
			}
			// The sound, as long as the pictures and no longer; none when the microphone was never on.
			int packets = Math.min(sound.size(), soundFor(packed.size()) + 1);
			if (packets > 0) {
				out.write(MAGIC_SOUND);
				out.writeInt(packets);
				for (int i = 0; i < packets; i++) out.write(sound.get(i));
			}
			out.flush();
		}
	}

	/** Reads a whole video, or only its first {@code limit} pictures. Null when the file cannot be read. */
	public static Clip load(Path dir, String name, int limit) {
		try (InputStream raw = new java.io.BufferedInputStream(Files.newInputStream(dir.resolve(name)))) {
			return read(raw, limit);
		} catch (IOException | RuntimeException e) {
			return null;
		}
	}

	/** Reads a video from the bytes of a file, as it comes from another phone or from DynaTok. Null when they are no video. */
	public static Clip read(byte[] data) {
		return data == null ? null : read(new java.io.ByteArrayInputStream(data), Integer.MAX_VALUE);
	}

	/**
	 * Adds a video that came from somewhere else to the videos of this phone, under a name of its
	 * own. Returns the name, or null when the bytes are no video or cannot be written.
	 */
	public static String keep(Path dir, long now, byte[] data) {
		// Checked before anything is unpacked: exactly the camera's picture size, and no longer than it can film.
		if (com.dynacrown.pocketphone.core.ClipBook.frames(data) < 0) return null;
		try {
			Files.createDirectories(dir);
			String name = String.format("video-%013d%s", now, EXT);
			for (int n = 2; Files.exists(dir.resolve(name)); n++) name = String.format("video-%013d-%d%s", now, n, EXT);
			Path tmp = dir.resolve(name + ".tmp");
			Files.write(tmp, data);
			Files.move(tmp, dir.resolve(name), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
			return name;
		} catch (IOException e) {
			return null;
		}
	}

	private static Clip read(InputStream raw, int limit) {
		try {
			DataInputStream head = new DataInputStream(raw);
			byte[] magic = new byte[4];
			head.readFully(magic);
			if (java.util.Arrays.equals(magic, MAGIC_HD)) return readHd(head, limit);
			if (!java.util.Arrays.equals(magic, MAGIC)) return null;
			int w = head.readUnsignedShort(), h = head.readUnsignedShort(), fps = head.readUnsignedByte();
			int count = head.readUnsignedShort();
			long created = head.readLong();
			// Upright as the camera films now, or lying as before; those used to be half, and before that a quarter, as wide and high.
			boolean tall = w == W && h == H;
			int grow = tall ? 1 : w > 0 && OLD_W % w == 0 ? OLD_W / w : 0;
			if (grow != 1 && grow != 2 && grow != 4 || !tall && h * grow != OLD_H || fps < 1 || count < 1 || count > 2000) return null;
			DataInputStream z = new DataInputStream(new InflaterInputStream(raw));
			byte[] buf = new byte[w * h * 2];
			int[] before = new int[w * h];
			List<int[]> frames = new ArrayList<>();
			int n = Math.min(count, limit);
			for (int k = 0; k < n; k++) {
				z.readFully(buf);
				int[] f = new int[w * h];
				for (int i = 0; i < w * h; i++) {
					int v = ((buf[i * 2] & 255) << 8 | (buf[i * 2 + 1] & 255)) ^ before[i];
					before[i] = v;
					f[i] = unpack(v);
				}
				frames.add(grow == 1 ? f : grown(f, w, h, grow));
			}
			// With a limit, the length still tells how long the whole video is.
			Clip c = new Clip(w * grow, h * grow, fps, created, frames);
			c.total = count;
			return c;
		} catch (IOException | RuntimeException e) {
			return null;
		}
	}

	/** A video of JPEG pictures: they are kept packed and unpacked when somebody looks at one. */
	private static Clip readHd(DataInputStream in, int limit) throws IOException {
		int w = in.readUnsignedShort(), h = in.readUnsignedShort(), fps = in.readUnsignedByte();
		int count = in.readUnsignedShort();
		long created = in.readLong();
		int k = w / W;
		if (k < 1 || k > 4 || w != W * k || h != H * k || fps < 1 || count < 1 || count > 2000) return null;
		int n = Math.min(count, limit);
		List<byte[]> packed = new ArrayList<>(n);
		for (int i = 0; i < n; i++) {
			int len = in.readInt();
			if (len < 16 || len > Protocol.CLIP_FRAME_BYTES) return null;
			byte[] jpg = new byte[len];
			in.readFully(jpg);
			packed.add(jpg);
		}
		Clip c = new Clip(w, h, fps, created, new Packed(packed, w, h));
		c.total = count;
		// The sound follows the last picture; a file read only in part is not asked for it.
		if (n == count) c.sound = readSound(in, count, fps);
		return c;
	}

	/** The sound after the last picture: empty when there is none, or when it is not what sound looks like. */
	private static List<byte[]> readSound(DataInputStream in, int count, int fps) {
		try {
			byte[] magic = new byte[4];
			int got = in.readNBytes(magic, 0, 4);
			if (got < 4 || !java.util.Arrays.equals(magic, MAGIC_SOUND)) return List.of();
			int packets = in.readInt();
			if (packets < 1 || packets > (long) count * Voice.RATE / fps / Voice.FRAME + 1) return List.of();
			List<byte[]> out = new ArrayList<>(packets);
			for (int i = 0; i < packets; i++) {
				byte[] p = new byte[Voice.PACKET_BYTES];
				in.readFully(p);
				out.add(p);
			}
			return out;
		} catch (IOException e) {
			return List.of();
		}
	}

	/** Pictures that stay packed until one is asked for; the last few asked for are kept unpacked. */
	private static final class Packed extends java.util.AbstractList<int[]> {
		private static final int KEPT = 4;
		private final List<byte[]> packed;
		private final int w, h;
		private final int[] which = new int[KEPT];
		private final int[][] kept = new int[KEPT][];
		private int turn;

		Packed(List<byte[]> packed, int w, int h) {
			this.packed = packed;
			this.w = w;
			this.h = h;
			java.util.Arrays.fill(which, -1);
		}

		@Override
		public int size() {
			return packed.size();
		}

		@Override
		public synchronized int[] get(int i) {
			for (int k = 0; k < KEPT; k++) {
				if (which[k] == i && kept[k] != null) return kept[k];
			}
			Jpg.Pic pic = Jpg.decode(packed.get(i), w, h);
			int[] px;
			if (pic != null && pic.w() == w && pic.h() == h) {
				px = pic.px();
			} else {
				// A picture that cannot be read shows black; the video goes on.
				px = new int[w * h];
				java.util.Arrays.fill(px, 0xFF000000);
			}
			which[turn] = i;
			kept[turn] = px;
			turn = (turn + 1) % KEPT;
			return px;
		}
	}

	/** Number of pictures in the file, also when only some of them were read. */
	private int total;

	public int totalMillis() {
		return total * 1000 / fps;
	}

	public static Clip load(Path dir, String name) {
		return load(dir, name, Integer.MAX_VALUE);
	}

	public static boolean delete(Path dir, String name) {
		try {
			return Files.deleteIfExists(dir.resolve(name));
		} catch (IOException e) {
			return false;
		}
	}

	/** Size of the file in bytes, 0 when unknown. */
	public static long size(Path dir, String name) {
		try {
			return Files.size(dir.resolve(name));
		} catch (IOException e) {
			return 0;
		}
	}

	/** A picture with every pixel repeated {@code k} times in both directions. */
	private static int[] grown(int[] px, int w, int h, int k) {
		int[] out = new int[w * h * k * k];
		for (int y = 0; y < h * k; y++) {
			for (int x = 0; x < w * k; x++) out[y * w * k + x] = px[(y / k) * w + x / k];
		}
		return out;
	}

	/**
	 * Where a picture of {@code w} by {@code h} goes in a box so that all of it shows, as large as
	 * the box allows and in its middle: {x, y, width, height}.
	 */
	public static int[] fit(int w, int h, int bx, int by, int bw, int bh) {
		if (w <= 0 || h <= 0) return new int[] {bx, by, bw, bh};
		int dw = bw, dh = (int) Math.round((double) bw * h / w);
		if (dh > bh) {
			dh = bh;
			dw = (int) Math.round((double) bh * w / h);
		}
		dw = Math.max(1, dw);
		dh = Math.max(1, dh);
		return new int[] {bx + (bw - dw) / 2, by + (bh - dh) / 2, dw, dh};
	}

	/** The middle of a picture, cut to the shape {@code tw} by {@code th} and made that small: for lists and grids. */
	public static int[] cut(int[] px, int w, int h, int tw, int th) {
		int[] out = new int[tw * th];
		int cw = w, ch = (int) ((long) w * th / tw);
		if (ch > h) {
			ch = h;
			cw = (int) ((long) h * tw / th);
		}
		cw = Math.max(1, cw);
		ch = Math.max(1, ch);
		int ox = (w - cw) / 2, oy = (h - ch) / 2;
		for (int y = 0; y < th; y++) {
			int sy = Math.min(h - 1, oy + y * ch / th);
			for (int x = 0; x < tw; x++) out[y * tw + x] = px[sy * w + Math.min(w - 1, ox + x * cw / tw)];
		}
		return out;
	}

	/** A smaller copy of a picture, for the grid in Photos. */
	public static int[] shrink(int[] px, int w, int h, int tw, int th) {
		int[] out = new int[tw * th];
		for (int y = 0; y < th; y++) {
			for (int x = 0; x < tw; x++) out[y * tw + x] = px[(y * h / th) * w + x * w / tw];
		}
		return out;
	}

	/** "0:07" */
	public static String time(long millis) {
		long s = millis / 1000;
		return s / 60 + ":" + (s % 60 < 10 ? "0" : "") + s % 60;
	}

	private static int pack(int rgb) {
		return (rgb >> 19 & 31) << 11 | (rgb >> 10 & 63) << 5 | (rgb >> 3 & 31);
	}

	private static int unpack(int v) {
		int r = v >> 11 & 31, g = v >> 5 & 63, b = v & 31;
		return 0xFF000000 | (r << 3 | r >> 2) << 16 | (g << 2 | g >> 4) << 8 | (b << 3 | b >> 2);
	}
}
