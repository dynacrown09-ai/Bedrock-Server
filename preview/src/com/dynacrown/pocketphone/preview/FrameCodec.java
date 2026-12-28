package com.dynacrown.pocketphone.preview;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;

/**
 * Packs a picture for the browser as the difference from the picture the browser already has.
 * Most frames change a handful of pixels, so most frames are a few dozen bytes instead of a
 * whole image. The page decodes this in a few lines of script.
 *
 * <p>Layout: kind (0 = whole picture, 1 = changes), width and height (16 bit, low byte first),
 * length of the sound list and the list itself, then operations over the pixels in reading
 * order: {@code 0 n} skip n pixels, {@code 1 n r g b} n pixels of one colour, {@code 2 n rgb…}
 * n different pixels. Counts are 7 bits per byte, low bits first. Pixels after the last
 * operation are unchanged.
 */
final class FrameCodec {
	private FrameCodec() {
	}

	static byte[] encode(int[] cur, int[] prev, int w, int h, String sounds) {
		ByteArrayOutputStream out = new ByteArrayOutputStream(prev == null ? 16384 : 256);
		byte[] snd = sounds == null ? new byte[0] : sounds.getBytes(StandardCharsets.US_ASCII);
		int sl = Math.min(255, snd.length);
		out.write(prev == null ? 0 : 1);
		out.write(w & 255);
		out.write(w >> 8 & 255);
		out.write(h & 255);
		out.write(h >> 8 & 255);
		out.write(sl);
		out.write(snd, 0, sl);

		int n = w * h;
		int i = 0;
		while (i < n) {
			if (prev != null && cur[i] == prev[i]) {
				int j = i + 1;
				while (j < n && cur[j] == prev[j]) j++;
				if (j == n) break;
				op(out, 0, j - i);
				i = j;
				continue;
			}
			int run = runLength(cur, i, n);
			if (run >= 3) {
				op(out, 1, run);
				rgb(out, cur[i]);
				i += run;
				continue;
			}
			// Different pixels in a row: stop where a run of one colour or an unchanged stretch begins.
			int j = i + 1;
			while (j < n) {
				if (runLength(cur, j, Math.min(n, j + 3)) >= 3) break;
				if (prev != null && j + 3 < n && cur[j] == prev[j] && cur[j + 1] == prev[j + 1] && cur[j + 2] == prev[j + 2] && cur[j + 3] == prev[j + 3]) break;
				j++;
			}
			op(out, 2, j - i);
			for (int k = i; k < j; k++) rgb(out, cur[k]);
			i = j;
		}
		return out.toByteArray();
	}

	private static int runLength(int[] a, int from, int to) {
		int c = a[from];
		int j = from + 1;
		while (j < to && a[j] == c) j++;
		return j - from;
	}

	private static void op(ByteArrayOutputStream out, int code, int count) {
		out.write(code);
		while (count >= 128) {
			out.write(count & 127 | 128);
			count >>>= 7;
		}
		out.write(count);
	}

	private static void rgb(ByteArrayOutputStream out, int c) {
		out.write(c >> 16 & 255);
		out.write(c >> 8 & 255);
		out.write(c & 255);
	}

	/** The decoder, as the page does it. Used by the tests. */
	static void decode(byte[] b, int[] px) {
		int p = 6 + (b[5] & 255);
		if (b[0] == 0) java.util.Arrays.fill(px, 0xFF000000);
		int i = 0;
		while (p < b.length) {
			int code = b[p++];
			int count = 0, shift = 0, v;
			do {
				v = b[p++] & 255;
				count |= (v & 127) << shift;
				shift += 7;
			} while ((v & 128) != 0);
			if (code == 0) {
				i += count;
			} else if (code == 1) {
				int c = 0xFF000000 | (b[p] & 255) << 16 | (b[p + 1] & 255) << 8 | (b[p + 2] & 255);
				p += 3;
				java.util.Arrays.fill(px, i, i + count, c);
				i += count;
			} else {
				for (int k = 0; k < count; k++, p += 3) {
					px[i++] = 0xFF000000 | (b[p] & 255) << 16 | (b[p + 1] & 255) << 8 | (b[p + 2] & 255);
				}
			}
		}
	}
}
