package com.dynacrown.dynalaptop.preview;

import java.io.File;
import java.nio.file.Files;

import javax.imageio.ImageIO;

import com.dynacrown.dynalaptop.core.Desk;
import com.dynacrown.dynalaptop.core.Gear;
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
		com.dynacrown.dynalaptop.core.Arena arena = sim.desks.routers().at(Sim.at(3, 0)).arena;
		// The other four games, each with the same four at the table.
		for (String[] game : new String[][] {{"tanks", "46"}, {"pong", "150"}, {"snakes", "48"}, {"painters", "400"}}) {
			for (int t = 0; t < 8000 && !arena.state().equals(com.dynacrown.dynalaptop.core.Arena.LOBBY); t++) sim.tick(1);
			Sim.click(os, "game+");
			if (game[0].equals("tanks")) save(os, dir, "arcade-lobby");
			say(sim, "Dynacrown", Wire.GO);
			sim.tick(com.dynacrown.dynalaptop.core.Arena.READY_TICKS);
			say(sim, "Dynacrown", Wire.TURN, "1");
			say(sim, "Steve", Wire.TURN, "3");
			say(sim, "Alex", Wire.TURN, "2");
			if (game[0].equals("tanks")) {
				sim.tick(12);
				say(sim, "Dynacrown", Wire.TURN, "" + com.dynacrown.dynalaptop.core.Arena.FIRE);
				say(sim, "Alex", Wire.TURN, "" + com.dynacrown.dynalaptop.core.Arena.FIRE);
			}
			if (game[0].equals("snakes")) {
				sim.tick(24);
				say(sim, "Dynacrown", Wire.TURN, "2");
				say(sim, "Steve", Wire.TURN, "0");
				say(sim, "Alex", Wire.TURN, "3");
			}
			if (game[0].equals("painters")) {
				sim.tick(40);
				say(sim, "Dynacrown", Wire.TURN, "2");
				say(sim, "Steve", Wire.TURN, "0");
				sim.tick(30);
				say(sim, "Dynacrown", Wire.TURN, "3");
			}
			sim.tick(Integer.parseInt(game[1]));
			save(os, dir, game[0]);
		}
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
		things(dir);
	}

	/** What 0.3 brought: the things around a router, the newer apps, the widgets and the lock. */
	private static void things(File dir) throws Exception {
		Sim sim = new Sim(Files.createTempDirectory("dynalaptop-shots"));
		sim.admins.add("Dynacrown");
		sim.router("Dynacrown", Sim.at(3, 0));
		String home = sim.desks.routers().at(Sim.at(3, 0)).key();
		sim.gear("Dynacrown", Gear.SWITCH, Sim.at(6, -2));
		sim.gear("Dynacrown", Gear.SWITCH, Sim.at(-4, 3));
		sim.gear("Steve", Gear.SWITCH, Sim.at(9, 9));
		sim.gear("Dynacrown", Gear.PRINTER, Sim.at(1, 2));
		sim.gear("Dynacrown", Gear.SPEAKER, Sim.at(5, 5));
		sim.gear("Dynacrown", Gear.SPEAKER, Sim.at(-5, 5));
		Os os = sim.sit("Dynacrown", Sim.at(0, 0));
		sim.sit("Steve", Sim.at(2, 2));
		say(sim, "Dynacrown", Wire.RNAME, home, "Castle Net");
		for (String who : new String[] {"Dynacrown", "Steve"}) {
			say(sim, who, Wire.JOIN, home, "");
			for (String app : new String[] {"home", "dynafy", "craft", "stock", "radar", "bank", "news", "skin", "term"}) say(sim, who, Wire.INSTALL, app);
		}
		say(sim, "Dynacrown", Wire.GNAME, sim.desks.gear().at(Sim.at(6, -2)).key(), "Castle gate");
		say(sim, "Dynacrown", Wire.GNAME, sim.desks.gear().at(Sim.at(-4, 3)).key(), "Farm lamps");
		say(sim, "Dynacrown", Wire.SW, sim.desks.gear().at(Sim.at(-4, 3)).key(), "1");
		say(sim, "Dynacrown", Wire.SAVE, Desk.NOTE, "To do", "Feed the cats. Trade paper for emeralds.");
		say(sim, "Dynacrown", Wire.SAVE, Desk.NOTE, "Nether", "Portal at 120, 64, -310");
		say(sim, "Dynacrown", Wire.SAVE, Desk.PICTURE, "Heart", heart());
		say(sim, "Dynacrown", Wire.PIN, "To do", "1");
		say(sim, "Dynacrown", Wire.PIN, "Nether", "1");
		say(sim, "Dynacrown", Wire.WID, "7");
		for (char k : "128*3=".toCharArray()) Sim.click(os, "sum:" + k);
		save(os, dir, "widgets");

		Sim.click(os, "app:home");
		Sim.click(os, "row:0");
		save(os, dir, "home");
		Sim.click(os, "x");
		Sim.click(os, "app:dynafy");
		Sim.click(os, "play:4");
		sim.tick(30);
		save(os, dir, "dynafy");
		Sim.click(os, "x");
		Sim.click(os, "app:craft");
		save(os, dir, "craft");
		Sim.click(os, "tab:3");
		for (String k : new String[] {"first+", "first+", "second+", "weight+", "weight+", "weight+", "weight+", "renamed"}) Sim.click(os, k);
		save(os, dir, "craft-cost");
		Sim.click(os, "x");
		sim.chests.add(new com.dynacrown.dynalaptop.core.Desks.Box(Sim.at(6, 1), "Chest", new java.util.LinkedHashMap<>(java.util.Map.of("Iron Ingot", 87, "Oak Planks", 64))));
		sim.chests.add(new com.dynacrown.dynalaptop.core.Desks.Box(Sim.at(-3, 7), "Barrel", new java.util.LinkedHashMap<>(java.util.Map.of("Iron Pickaxe", 2, "Torch", 40))));
		sim.chests.add(new com.dynacrown.dynalaptop.core.Desks.Box(Sim.at(10, -8), "Chest", new java.util.LinkedHashMap<>(java.util.Map.of("Raw Iron", 31))));
		sim.chests.add(new com.dynacrown.dynalaptop.core.Desks.Box(Sim.at(2, -9), "Shulker Box", new java.util.LinkedHashMap<>(java.util.Map.of("Diamond", 9))));
		Sim.click(os, "app:stock");
		os.typed("iron");
		sim.time += 1000;
		os.key(Os.Key.ENTER);
		save(os, dir, "stock");
		Sim.click(os, "x");
		sim.sky = new long[] {24000L * 11 + 14800, 1, 0, 3100, 9000};
		Sim.click(os, "app:radar");
		Sim.draw(os, 427, 240, -1, -1, Sim.clock);
		save(os, dir, "radar");
		Sim.click(os, "x");
		sim.pockets.put("Dynacrown/diamond", 14);
		sim.pockets.put("Dynacrown/emerald", 40);
		say(sim, "Dynacrown", Wire.BANK, "put", "diamond", "9");
		sim.time += 3_600_000;
		say(sim, "Dynacrown", Wire.BANK, "put", "emerald", "32");
		sim.time += 7_200_000;
		say(sim, "Dynacrown", Wire.BANK, "pay", "Steve", "emerald", "12");
		sim.time += 3_600_000;
		say(sim, "Steve", Wire.BANK, "pay", "Dynacrown", "diamond", "0");
		Sim.click(os, "app:bank");
		Sim.click(os, "f:amount");
		os.typed("5");
		Sim.click(os, "f:to");
		os.typed("Steve");
		save(os, dir, "bank");
		Sim.click(os, "x");
		say(sim, "Dynacrown", Wire.NEWS, "post", "Welcome to the server", "Build where you like, two chunks from your neighbours. Ask before you borrow.");
		say(sim, "Dynacrown", Wire.NEWS, "post", "The market hall is open", "Every Saturday at noon: bring what you have too much of. Stalls are free; a laptop and a printer stand by the door for your price lists.");
		Sim.click(os, "app:news");
		save(os, dir, "news");
		Sim.click(os, "x");
		Sim.click(os, "app:skin");
		save(os, dir, "skin");
		Sim.click(os, "mode:1");
		save(os, dir, "skin-cape");
		Sim.click(os, "mode:2");
		save(os, dir, "skin-banner");
		Sim.click(os, "x");
		sim.drives.put("Dynacrown", new java.util.ArrayList<>());
		say(sim, "Dynacrown", Wire.USB, "out", "Heart");
		say(sim, "Dynacrown", Wire.USB, "out", "Nether");
		Sim.click(os, "app:files");
		save(os, dir, "files");
		Sim.click(os, "drive");
		Sim.click(os, "usb:0");
		save(os, dir, "usb");
		Sim.click(os, "x");
		Sim.click(os, "app:radar");
		Sim.click(os, "app:dynafy");
		Sim.click(os, "app:tasks");
		Sim.clock += 40;
		save(os, dir, "tasks");
		for (int i = 0; i < 3; i++) os.key(Os.Key.ESCAPE);
		Sim.click(os, "app:market");
		Sim.click(os, "next");
		Sim.click(os, "app:settings");
		Sim.click(os, "f:pass");
		os.typed("moat-and-bridge");
		save(os, dir, "market2-settings");
		Sim.click(os, "lock");
		os.key(Os.Key.ESCAPE);
		os.key(Os.Key.ESCAPE);
		os.key(Os.Key.ESCAPE);
		os = sim.sit("Dynacrown", Sim.at(0, 0));
		os.typed("moat");
		save(os, dir, "lock");
		sim.gear("Dynacrown", Gear.MONITOR, Sim.at(1, 0));
		os.typed("-and-bridge");
		os.key(Os.Key.ENTER);
		os.key(Os.Key.ESCAPE);
		os = sim.sit("Dynacrown", Sim.at(0, 0));
		os.typed("moat-and-bridge");
		os.key(Os.Key.ENTER);
		Sim.draw(os, 640, 360, -1, -1, Sim.clock);
		Sim.click(os, "app:files");
		File out = new File(dir, "monitor.png");
		ImageIO.write(Sim.draw(os, 640, 360, 500, 300, Sim.clock).image(2), "png", out);
		System.out.println(out);
	}
}
