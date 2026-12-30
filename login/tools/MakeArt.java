import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.File;

import javax.imageio.ImageIO;

/**
 * Makes smaller pictures from the background in the jar (textures/gui/background.png): a lighter background, should one be wanted,
 * and the mod's icon (the hero's head and crown).
 * Usage: java MakeArt source.png background.png icon.png
 */
public final class MakeArt {
	public static void main(String[] args) throws Exception {
		BufferedImage src = ImageIO.read(new File(args[0]));
		// The background goes into the jar as it is (copy it); this smaller one is only written where asked.
		int w = 1024, h = Math.round(src.getHeight() * (w / (float) src.getWidth()));
		BufferedImage half = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
		Graphics2D g = half.createGraphics();
		g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
		g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
		g.drawImage(src, 0, 0, w, h, null);
		g.dispose();
		ImageIO.write(half, "png", new File(args[1]));

		// The icon: a square around the head.
		int side = Math.round(src.getHeight() * 0.36f), cx = Math.round(src.getWidth() * 0.672f), cy = Math.round(src.getHeight() * 0.31f);
		BufferedImage icon = new BufferedImage(128, 128, BufferedImage.TYPE_INT_RGB);
		g = icon.createGraphics();
		g.setColor(Color.BLACK);
		g.fillRect(0, 0, 128, 128);
		g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
		g.drawImage(src, 0, 0, 128, 128, cx - side / 2, cy - side / 2, cx + side / 2, cy + side / 2, null);
		g.dispose();
		ImageIO.write(icon, "png", new File(args[2]));
		System.out.println(args[1] + " " + w + "x" + h + ", " + args[2] + " 128x128");
	}
}
