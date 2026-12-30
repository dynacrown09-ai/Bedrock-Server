package com.dynacrown.pocketphone.core;

import java.awt.image.BufferedImage;
import java.awt.image.DataBufferInt;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.Iterator;

import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.ImageWriteParam;
import javax.imageio.ImageWriter;
import javax.imageio.stream.MemoryCacheImageInputStream;
import javax.imageio.stream.MemoryCacheImageOutputStream;

/**
 * Moving pictures as JPEG: what the camera films for a video, a call or a stream. A picture of the
 * world packed this way takes about a tenth of its plain pixels, which is what lets a call show
 * four times as many of them as before over the same line.
 *
 * <p>{@link #size} reads no more than the first bytes, so a server can check what it is handed
 * without unpacking anything.
 */
public final class Jpg {
	/** A picture and its size; pixels are 0xFFRRGGBB. */
	public record Pic(int w, int h, int[] px) {
	}

	private Jpg() {
	}

	/** The picture as a JPEG. {@code quality} runs from 0.05 (small, rough) to 0.95; null when this Java cannot write one. */
	public static byte[] encode(int[] px, int w, int h, float quality) {
		if (px == null || w <= 0 || h <= 0 || px.length < w * h) return null;
		ImageWriter writer = null;
		try {
			Iterator<ImageWriter> writers = ImageIO.getImageWritersByFormatName("jpeg");
			if (!writers.hasNext()) return null;
			writer = writers.next();
			BufferedImage img = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
			System.arraycopy(px, 0, ((DataBufferInt) img.getRaster().getDataBuffer()).getData(), 0, w * h);
			ImageWriteParam how = writer.getDefaultWriteParam();
			how.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
			how.setCompressionQuality(Math.max(0.05f, Math.min(0.95f, quality)));
			ByteArrayOutputStream out = new ByteArrayOutputStream(Math.max(1024, w * h / 6));
			try (MemoryCacheImageOutputStream to = new MemoryCacheImageOutputStream(out)) {
				writer.setOutput(to);
				writer.write(null, new IIOImage(img, null, null), how);
			}
			return out.toByteArray();
		} catch (IOException | RuntimeException | LinkageError e) {
			return null;
		} finally {
			if (writer != null) writer.dispose();
		}
	}

	/** Unpacks a JPEG of at most {@code maxW} by {@code maxH}; null for anything else. */
	public static Pic decode(byte[] data, int maxW, int maxH) {
		int[] size = size(data);
		if (size == null || size[0] > maxW || size[1] > maxH) return null;
		ImageReader reader = null;
		try {
			Iterator<ImageReader> readers = ImageIO.getImageReadersByFormatName("jpeg");
			if (!readers.hasNext()) return null;
			reader = readers.next();
			try (MemoryCacheImageInputStream in = new MemoryCacheImageInputStream(new ByteArrayInputStream(data))) {
				reader.setInput(in, true, true);
				BufferedImage img = reader.read(0);
				int w = img.getWidth(), h = img.getHeight();
				if (w != size[0] || h != size[1]) return null;
				int[] px = img.getRGB(0, 0, w, h, null, 0, w);
				for (int i = 0; i < px.length; i++) px[i] |= 0xFF000000;
				return new Pic(w, h, px);
			}
		} catch (IOException | RuntimeException | LinkageError e) {
			return null;
		} finally {
			if (reader != null) reader.dispose();
		}
	}

	/**
	 * Width and height a JPEG says it has, or null when the bytes are not one from start to end:
	 * they must begin and end as a JPEG does and name a size before the picture's data starts.
	 */
	public static int[] size(byte[] d) {
		return d == null ? null : size(d, 0, d.length);
	}

	public static int[] size(byte[] d, int off, int len) {
		if (d == null || len < 16 || off < 0 || off + len > d.length) return null;
		int end = off + len;
		if ((d[off] & 255) != 0xFF || (d[off + 1] & 255) != 0xD8) return null;
		if ((d[end - 2] & 255) != 0xFF || (d[end - 1] & 255) != 0xD9) return null;
		int i = off + 2;
		while (i + 4 <= end) {
			if ((d[i] & 255) != 0xFF) return null;
			int marker = d[i + 1] & 255;
			if (marker == 0xFF) {
				i++;
				continue;
			}
			// The picture's own data begins: no size was named before it.
			if (marker == 0xDA || marker == 0xD9) return null;
			int n = (d[i + 2] & 255) << 8 | d[i + 3] & 255;
			if (n < 2 || i + 2 + n > end) return null;
			boolean frame = marker >= 0xC0 && marker <= 0xCF && marker != 0xC4 && marker != 0xC8 && marker != 0xCC;
			if (frame) {
				if (n < 8) return null;
				int h = (d[i + 5] & 255) << 8 | d[i + 6] & 255, w = (d[i + 7] & 255) << 8 | d[i + 8] & 255;
				return w > 0 && h > 0 ? new int[] {w, h} : null;
			}
			i += 2 + n;
		}
		return null;
	}
}
