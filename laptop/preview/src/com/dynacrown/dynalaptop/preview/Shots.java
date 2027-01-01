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
		online(dir);
	}

	private static void say(Sim sim, String who, String... parts) {
		sim.desks.received(Sim.id(who), who, Wire.join(parts));
	}

	/** The router and what it brings: the network, Trails, the browser, the chat and the board, the cloud. */
	private static void online(File dir) throws Exception {
		Sim sim = new Sim(Files.createTempDirectory("dynalaptop-shots"));
		sim.cloud();
		sim.accounts.put("Dynacrown", "crown-jewels");
		sim.router("Dynacrown", Sim.at(3, 0));
		sim.router("Steve", Sim.at(0, 14));
		String home = sim.desks.routers().at(Sim.at(3, 0)).key(), other = sim.desks.routers().at(Sim.at(0, 14)).key();
		Os os = sim.sit("Dynacrown", Sim.at(0, 0));
		sim.sit("Steve", Sim.at(2, 2));
		sim.sit("Alex", Sim.at(4, 1));
		say(sim, "Dynacrown", Wire.RNAME, home, "Castle Net");
		say(sim, "Dynacrown", Wire.RPASS, home, "moat");
		say(sim, "Steve", Wire.RPASS, other, "cobblestone");
		for (String who : new String[] {"Dynacrown", "Steve", "Alex"}) {
			say(sim, who, Wire.JOIN, home, "moat");
			for (String app : Desk.OPTIONAL) say(sim, who, Wire.INSTALL, app);
		}
		Sim.click(os, "app:net");
		save(os, dir, "network");
		Sim.click(os, "x");

		Sim.click(os, "app:trails");
		say(sim, "Dynacrown", Wire.SEAT);
		say(sim, "Steve", Wire.SEAT);
		say(sim, "Alex", Wire.SEAT);
		say(sim, "Dynacrown", Wire.BOT, "+");
		save(os, dir, "trails-lobby");
		say(sim, "Dynacrown", Wire.GO);
		sim.tick(com.dynacrown.dynalaptop.core.Arena.READY_TICKS + 3 * 5);
		say(sim, "Dynacrown", Wire.TURN, "2");
		say(sim, "Steve", Wire.TURN, "0");
		sim.tick(3 * 7);
		say(sim, "Dynacrown", Wire.TURN, "1");
		say(sim, "Alex", Wire.TURN, "3");
		sim.tick(3 * 9);
		save(os, dir, "trails");
		Sim.click(os, "x");

		Sim.click(os, "app:browser");
		save(os, dir, "browser");
		Sim.click(os, "l:1");
		Sim.click(os, "max");
		save(os, dir, "browser-full");
		Sim.click(os, "x");

		say(sim, "Steve", Wire.CHAT, "Anybody for a round of Trails?");
		sim.time += 1000;
		say(sim, "Alex", Wire.CHAT, "Me. I will win this time.");
		sim.time += 1000;
		say(sim, "Dynacrown", Wire.CHAT, "Two minutes, I am drawing the castle on the board.");
		String[] castle = {"................................", "................................", "....b.......................b...", "....b.......................b...", "...666.....................666..", "...666.....................666..",
			"..22222...................22222.", "..2.2.2...................2.2.2.", "..22222...2.2.2.2.2.2.2...22222.", "..22222...2222222222222...22222.", "..22322...2222222222222...22322.", "..22322...2222222222222...22322.",
			"..22222222222222222222222222222.", "..22222222222222222222222222222.", "..22222222222244444222222222222.", "..22222222222444444422222222222.", "..22222222222444444422222222222.", "..22222222222444444422222222222.",
			"9999999999999444444499999999999.", "9999999999999999999999999999999.", "bbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb", "bbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb", "................................", "................................"};
		for (int r = 0; r < castle.length; r++) for (int c = 0; c < 32; c++) if (castle[r].charAt(c) != '.') say(sim, r % 2 == 0 ? "Dynacrown" : "Steve", Wire.DOT, "" + c, "" + (r + 4), "" + castle[r].charAt(c));
		Sim.click(os, "app:board");
		save(os, dir, "board");
		Sim.click(os, "x");
		Sim.click(os, "app:chat");
		save(os, dir, "chat");
		Sim.click(os, "x");

		Sim.click(os, "app:cloud");
		Sim.click(os, "f:pass");
		os.typed("crown-jewels");
		save(os, dir, "cloud");
		Sim.click(os, "in");
		Sim.click(os, "x");
		say(sim, "Dynacrown", Wire.SAVE, Desk.PICTURE, "Heart", heart());
		Sim.click(os, "app:term");
		for (String line : new String[] {"neofetch", "cat heart", "cowsay dig straight down"}) {
			os.typed(line);
			os.key(Os.Key.ENTER);
		}
		Sim.click(os, "max");
		save(os, dir, "terminal");
		Sim.click(os, "x");
		Sim.click(os, "app:sweeper");
		Sim.click(os, "s:40");
		Sim.click(os, "app:slide");
		for (Os.Key k : new Os.Key[] {Os.Key.LEFT, Os.Key.DOWN, Os.Key.LEFT, Os.Key.DOWN, Os.Key.RIGHT, Os.Key.DOWN, Os.Key.LEFT, Os.Key.DOWN}) os.key(k);
		save(os, dir, "games");
	}
}
