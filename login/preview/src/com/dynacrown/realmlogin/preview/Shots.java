package com.dynacrown.realmlogin.preview;

import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import javax.imageio.ImageIO;

import com.dynacrown.realmlogin.ui.LoginForm;

/**
 * Pictures of the sign-in screen for the docs, made as the game shows it in a window of 1281 by
 * 720: the picture behind, and the form over it. Usage: Shots the-picture the-folder.
 */
public final class Shots {
	private Shots() {
	}

	private static void save(Visit v, BufferedImage art, File dir, String name, int w, int h, int k) throws IOException {
		ImageSurface s = new ImageSurface(w, h);
		v.render(s, w, h, -1, -1);
		File out = new File(dir, name + ".jpg");
		java.nio.file.Files.write(out.toPath(), PreviewServer.jpeg(s.whole(art, k), 4000, 0.9f));
		System.out.println(out + " " + w * k + "x" + h * k);
	}

	private static void settle(Visit v) throws InterruptedException {
		for (int i = 0; i < 200 && v.where() == Visit.Where.GATE && v.form().busy(); i++) Thread.sleep(20);
	}

	private static void click(Visit v, String part) {
		// The places are known after a drawing.
		v.render(new ImageSurface(427, 240), 427, 240, -1, -1);
		int[] box = v.form().place(part);
		v.click(box[0] + box[2] / 2, box[1] + box[3] / 2);
	}

	public static void main(String[] args) throws Exception {
		BufferedImage art = ImageIO.read(new File(args[0]));
		File dir = new File(args[1]);
		dir.mkdirs();
		ExecutorService work = Executors.newSingleThreadExecutor();
		try {
			Visit v = new Visit("Dynacrown", work);
			save(v, art, dir, "1-new-player", 427, 240, 3);
			v.typed("lava");
			v.key(LoginForm.Key.ENTER);
			click(v, "go");
			save(v, art, dir, "2-too-short", 427, 240, 3);
			v.typed("-bucket9");
			v.key(LoginForm.Key.TAB);
			v.typed("lava-bucket9");
			save(v, art, dir, "3-typed-twice", 427, 240, 3);
			click(v, "go");
			settle(v);
			save(v, art, dir, "4-in", 427, 240, 3);
			v.join();
			save(v, art, dir, "5-known-player", 427, 240, 3);
			Thread.sleep(1100);
			v.typed("lava-bucket8");
			v.key(LoginForm.Key.ENTER);
			settle(v);
			save(v, art, dir, "6-wrong-password", 427, 240, 3);
			save(v, art, dir, "7-narrow-window", 320, 240, 3);
			save(v, art, dir, "8-large-window", 480, 270, 4);
			for (int i = 0; i < 4; i++) {
				Thread.sleep(1100);
				v.typed("nope-nope" + i);
				v.key(LoginForm.Key.ENTER);
				settle(v);
			}
			save(v, art, dir, "9-sent-away", 427, 240, 3);
		} finally {
			work.shutdown();
		}
	}
}
