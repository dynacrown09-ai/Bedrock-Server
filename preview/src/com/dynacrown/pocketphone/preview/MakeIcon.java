package com.dynacrown.pocketphone.preview;

import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import javax.imageio.ImageIO;

/**
 * Turns the pictures in art/ into the pixel tables the phone draws on the home screen.
 * Run after changing a picture: java -cp preview/out/classes ...MakeIcon
 *
 * <p>With arguments it converts one picture: MakeIcon picture.png Output.java ClassName "what it is".
 * "shrink in.png out.png size" makes a small copy of a large picture to keep in art/.
 */
public final class MakeIcon {
	private static final int SIZE = 26;
	private static final int RADIUS = 7;
	private static final String DIR = "src/client/java/com/dynacrown/pocketphone/phone/";

	public static void main(String[] args) throws IOException {
		if (args.length == 4 && args[0].equals("shrink")) {
			shrink(Path.of(args[1]), Path.of(args[2]), Integer.parseInt(args[3]));
		} else if (args.length >= 3) {
			make(Path.of(args[0]), Path.of(args[1]), args[2], args.length > 3 ? args[3] : args[2]);
		} else {
			make(Path.of("art/dynabook-icon.png"), Path.of(DIR + "DynaBookIcon.java"), "DynaBookIcon", "The DynaBook app icon");
			make(Path.of("art/dynastore-icon.png"), Path.of(DIR + "DynaStoreIcon.java"), "DynaStoreIcon", "The DynaAPP Store icon");
			make(Path.of("art/chatgpt-icon.png"), Path.of(DIR + "GptIcon.java"), "GptIcon", "The ChatGPT app icon");
		}
	}

	private static void shrink(Path src, Path dst, int size) throws IOException {
		BufferedImage im = ImageIO.read(new File(src.toString()));
		if (im == null) throw new IOException("not an image: " + src);
		BufferedImage out = new BufferedImage(size, size, BufferedImage.TYPE_INT_RGB);
		int w = im.getWidth(), h = im.getHeight();
		for (int y = 0; y < size; y++) {
			for (int x = 0; x < size; x++) {
				out.setRGB(x, y, average(im, x * w / (double) size, y * h / (double) size, (x + 1) * w / (double) size, (y + 1) * h / (double) size));
			}
		}
		ImageIO.write(out, "png", new File(dst.toString()));
		System.out.println("wrote " + dst + " (" + size + "x" + size + ") from " + w + "x" + h + " picture");
	}

	private static void make(Path src, Path dst, String name, String what) throws IOException {
		BufferedImage im = ImageIO.read(new File(src.toString()));
		if (im == null) throw new IOException("not an image: " + src);
		int w = im.getWidth(), h = im.getHeight();
		int[] out = new int[SIZE * SIZE];
		for (int y = 0; y < SIZE; y++) {
			for (int x = 0; x < SIZE; x++) {
				if (outsideCorner(x, y)) continue;
				out[y * SIZE + x] = average(im, x * w / (double) SIZE, y * h / (double) SIZE, (x + 1) * w / (double) SIZE, (y + 1) * h / (double) SIZE);
			}
		}
		StringBuilder sb = new StringBuilder();
		sb.append("package com.dynacrown.pocketphone.phone;\n\n");
		sb.append("/**\n * ").append(what).append(" as ").append(SIZE).append("x").append(SIZE).append(" pixels (0 = transparent corner).\n");
		sb.append(" * Generated from ").append(src.toString().replace('\\', '/')).append(" by the preview tool MakeIcon; do not edit by hand.\n */\n");
		sb.append("public final class ").append(name).append(" {\n\tpublic static final int SIZE = ").append(SIZE).append(";\n\n");
		sb.append("\tpublic static final int[] PIXELS = {\n");
		for (int i = 0; i < out.length; i++) {
			if (i % 13 == 0) sb.append("\t\t");
			sb.append(String.format("0x%08X,", out[i]));
			sb.append(i % 13 == 12 ? "\n" : " ");
		}
		sb.append("\t};\n\n\tprivate ").append(name).append("() {\n\t}\n}\n");
		Files.writeString(dst, sb.toString(), StandardCharsets.UTF_8);
		System.out.println("wrote " + dst + " from " + w + "x" + h + " picture");
	}

	/** Same rounded corner as the other app icons, so the picture's own dark corners are cut away. */
	private static boolean outsideCorner(int x, int y) {
		int cx = x < RADIUS ? RADIUS : x >= SIZE - RADIUS ? SIZE - RADIUS - 1 : x;
		int cy = y < RADIUS ? RADIUS : y >= SIZE - RADIUS ? SIZE - RADIUS - 1 : y;
		double dx = x - cx, dy = y - cy;
		return dx * dx + dy * dy > (RADIUS + 0.3) * (RADIUS + 0.3);
	}

	/** Average colour of the source rectangle, weighting partly covered pixels by their overlap. */
	private static int average(BufferedImage im, double x0, double y0, double x1, double y1) {
		double r = 0, g = 0, b = 0, total = 0;
		for (int y = (int) Math.floor(y0); y < Math.ceil(y1) && y < im.getHeight(); y++) {
			double wy = Math.min(y + 1, y1) - Math.max(y, y0);
			for (int x = (int) Math.floor(x0); x < Math.ceil(x1) && x < im.getWidth(); x++) {
				double wgt = wy * (Math.min(x + 1, x1) - Math.max(x, x0));
				int c = im.getRGB(x, y);
				r += (c >> 16 & 255) * wgt;
				g += (c >> 8 & 255) * wgt;
				b += (c & 255) * wgt;
				total += wgt;
			}
		}
		if (total <= 0) return 0;
		return 0xFF000000 | (int) Math.round(r / total) << 16 | (int) Math.round(g / total) << 8 | (int) Math.round(b / total);
	}
}
