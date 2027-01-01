package com.dynacrown.dynalaptop.preview;

import java.io.File;
import java.nio.file.Files;

import javax.imageio.ImageIO;

import com.dynacrown.dynalaptop.core.Desk;
import com.dynacrown.dynalaptop.core.Wire;
import com.dynacrown.dynalaptop.ui.Os;

/** Pictures of the laptop's screen for the docs, as the game shows it in a window of 854 by 480. Usage: Shots the-folder. */
public final class Shots {
	private Shots() {
	}

	private static void save(Os os, File dir, String name) throws Exception {
		File out = new File(dir, name + ".png");
		ImageIO.write(Sim.draw(os, 427, 240, 300, 200, Sim.clock).image(2), "png", out);
		System.out.println(out);
		// Half a minute to the next picture: what the laptop said for this one is gone by then.
		Sim.clock += 30_000;
	}

	private static String heart() {
		String[] rows = {"................", "................", "..555....555....", ".55555..55555...", ".555555555555...", ".555555555555...", ".555555555555...", "..5555555555....", "...55555555.....", "....555555......", ".....5555.......", "......55........", "................", "................", "................", "................"};
		return "16:" + String.join("", rows).replace('.', '0');
	}

	public static void main(String[] args) throws Exception {
		File dir = new File(args.length > 0 ? args[0] : "docs");
		dir.mkdirs();
		Sim sim = new Sim(Files.createTempDirectory("dynalaptop-shots"));
		sim.join("Steve");
		Os os = sim.sit("Dynacrown");
		save(os, dir, "desktop");
		Sim.click(os, "app:notes");
		Sim.click(os, "f:name");
		os.typed("Castle plan");
		Sim.click(os, "f:body");
		os.typed("Things to build this week:\n- a gate with two towers\n- the market hall\n- a dock for the boats\n\nAsk Steve for 3 stacks of stone bricks.");
		Sim.click(os, "save");
		save(os, dir, "notes");
		Sim.click(os, "x");
		sim.desks.received(Sim.id("Dynacrown"), "Dynacrown", Wire.join(Wire.SAVE, Desk.PICTURE, "Heart", heart()));
		Sim.click(os, "app:files");
		Sim.click(os, "row:1");
		Sim.click(os, "row:1");
		save(os, dir, "paint");
		Sim.click(os, "x");
		Sim.click(os, "x");
		Os steve = sim.sit("Steve");
		sim.desks.received(Sim.id("Steve"), "Steve", Wire.join(Wire.SEND, "Dynacrown", "Stone bricks", "I left three stacks in the chest by the gate.\nCan I have a laptop too?", ""));
		sim.desks.received(Sim.id("Steve"), "Steve", Wire.join(Wire.SEND, "Dynacrown", "Look at this", "My first picture.", ""));
		Sim.click(os, "app:mail");
		save(os, dir, "mail");
		Sim.click(os, "m:1");
		save(os, dir, "mail-letter");
		Sim.click(os, "x");
		Sim.click(os, "app:market");
		Sim.click(os, "get:calc");
		Sim.click(os, "get:snake");
		Sim.click(os, "app:settings");
		Sim.click(os, "w:4");
		Sim.click(os, "a:1");
		save(os, dir, "market-settings");
		Sim.click(os, "x");
		Sim.click(os, "x");
		Sim.click(os, "app:snake");
		Sim.click(os, "app:calc");
		Sim.click(os, "menu");
		save(os, dir, "menu");
		if (steve.off()) System.out.println("unexpected: Steve's screen went");
	}
}
