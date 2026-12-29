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

import com.dynacrown.pocketphone.core.Protocol;

/**
 * A short video filmed with the phone's camera: small pictures, a few a second, kept in one
 * file in the {@code videos} folder of the phone's data.
 *
 * <p>File layout: {@code "PPV1"}, width and height (2 bytes each), pictures a second (1 byte),
 * number of pictures (2 bytes), time of filming (8 bytes), then the pictures, deflated. A pixel
 * takes two bytes (5 bits red, 6 green, 5 blue). The first picture is stored as it is, each
 * following one as its difference from the one before, so parts that do not move cost nothing.
 *
 * <p>The camera films upright, {@link #PW} by {@link #PH}: the shape of the phone's screen, which
 * a video fills. Before that videos lay on their side ({@link #OLD_W} by {@link #OLD_H}), and at
 * first they were half and a quarter as wide and high. Such files still play: they are read with
 * every pixel repeated, and shown as large as the screen has room for. {@link #w} and {@link #h}
 * say which shape a video has.
 */
public final class Clip {
	/** What the camera films: one pixel of the video for one of the phone's screen, all of it. */
	public static final int PW = Protocol.CLIP_TALL_W;
	public static final int PH = Protocol.CLIP_TALL_H;
	/** The room a video takes on the phone's screen: the whole of it. */
	public static final int W = PW;
	public static final int H = PH;
	/** The shape videos had before they were upright. */
	public static final int OLD_W = Protocol.CLIP_W;
	public static final int OLD_H = Protocol.CLIP_H;
	/** Pictures a second: one for every tick of the game. Older videos have 10 and say so in the file. */
	public static final int FPS = Protocol.CLIP_FPS;
	public static final int MAX_SECONDS = 20;
	public static final int MAX_FRAMES = FPS * MAX_SECONDS;
	private static final byte[] MAGIC = {'P', 'P', 'V', '1'};
	private static final String EXT = ".ppv";

	public final int w;
	public final int h;
	public final int fps;
	public final long created;
	/** 0xFFRRGGBB pixels, {@code w*h} for each picture. */
	public final List<int[]> frames;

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
		{
			DataOutputStream head = new DataOutputStream(raw);
			head.write(MAGIC);
			head.writeShort(PW);
			head.writeShort(PH);
			head.writeByte(fps);
			head.writeShort(frames.size());
			head.writeLong(now);
			head.flush();
			DeflaterOutputStream z = new DeflaterOutputStream(raw);
			byte[] buf = new byte[PW * PH * 2];
			int[] before = new int[PW * PH];
			for (int[] f : frames) {
				for (int i = 0; i < PW * PH; i++) {
					int v = pack(f[i]);
					int d = v ^ before[i];
					before[i] = v;
					buf[i * 2] = (byte) (d >> 8);
					buf[i * 2 + 1] = (byte) d;
				}
				z.write(buf);
			}
			z.finish();
		}
	}

	/** Reads a whole video, or only its first {@code limit} pictures. Null when the file cannot be read. */
	public static Clip load(Path dir, String name, int limit) {
		try (InputStream raw = Files.newInputStream(dir.resolve(name))) {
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
			if (!java.util.Arrays.equals(magic, MAGIC)) return null;
			int w = head.readUnsignedShort(), h = head.readUnsignedShort(), fps = head.readUnsignedByte();
			int count = head.readUnsignedShort();
			long created = head.readLong();
			// Upright as the camera films now, or lying as before; those used to be half, and before that a quarter, as wide and high.
			boolean tall = w == PW && h == PH;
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
