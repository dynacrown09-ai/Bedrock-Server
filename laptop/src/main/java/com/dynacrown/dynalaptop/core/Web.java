package com.dynacrown.dynalaptop.core;

import java.util.List;
import java.util.Locale;

/**
 * The web a router gives its laptops: a handful of sites, written by the server. A page is plain
 * lines: "# " a heading, "[words](address)" a link on a line of its own, "---" a rule, anything
 * else text. A page that begins with "@" is not text but a program the screen has (DynaTok).
 */
public final class Web {
	public static final String HOME = "home.dyna", TOK = "dynatok.com", TOK_PAGE = "@dynatok";
	/** The photos and videos of the reader's Pocket Phone: shown by that mod, to a desk that is signed in to Dyna Cloud. */
	public static final String PHOTOS = "photos.dyna", PHOTOS_PAGE = "@photos";

	/** What photos.dyna says instead of the photos: to a desk that is not signed in, or on a server without the phones. */
	public static String[] noPhotos(boolean phones) {
		return new String[] {"Photos", phones
				? "# Sign in to Dyna Cloud first\nThis page shows the photos and videos of your Pocket Phone. Open the Cloud app of this laptop and sign in with the password of your phone's Dyna Cloud account; then come back.\n---\n[Try again](photos.dyna)\n[Home](home.dyna)"
				: "# No photos here\nThis page shows the photos and videos of a Pocket Phone, and this server has no Pocket Phone mod.\n---\n[Home](home.dyna)"};
	}
	private static final String[] JOKES = {
		"Why did the creeper cross the road? To get to the other ssssside.",
		"A skeleton walks into a tavern. It orders a milk and a mop.",
		"What is a miner's favourite music? Bedrock.",
		"Why are there no cars in the Overworld? The roads are all blocked.",
		"How does Steve stay fit? He runs around the block.",
		"What did the chicken say to the crafting table? Nothing. It was egg-shausted.",
		"Why did the enderman leave the party? Everybody kept staring.",
		"My laptop has one block of memory. It is a sheep.",
	};

	private Web() {
	}

	/** An address as it is looked up: small letters, no "http://", no "www.", no stroke at the end. */
	public static String address(String typed) {
		String a = typed == null ? "" : typed.trim().toLowerCase(Locale.ROOT);
		if (a.startsWith("https://")) a = a.substring(8);
		else if (a.startsWith("http://")) a = a.substring(7);
		if (a.startsWith("www.")) a = a.substring(4);
		while (a.endsWith("/")) a = a.substring(0, a.length() - 1);
		if (a.length() > Wire.URL) a = a.substring(0, Wire.URL);
		return a.isEmpty() ? HOME : a;
	}

	/** The title and the lines of the page at that address. {@code world} is what the server knows of its world just now. */
	public static String[] page(String address, String reader, String router, List<String> world, long now) {
		return page(address, reader, router, world, now, List.of());
	}

	/** As above, with what the operators have announced, for servertrends.com. */
	public static String[] page(String address, String reader, String router, List<String> world, long now, List<News.Post> news) {
		String a = address(address);
		if (a.equals("craftapp.com") || a.equals("craftapp") || a.equals("craft.dyna")) {
			return new String[] {"CraftApp", "# CraftApp\nWhat a player looks up again and again.\n---\n[Brewing: every potion and what makes it](craftapp.com/brewing)\n"
					+ "[Trades: what the villagers take and give](craftapp.com/trades)\n[Anvil: what it costs, and why](craftapp.com/anvil)\n---\nThe CraftApp in the DynaOS Store has these pages and a calculator for the anvil.\n[Home](home.dyna)"};
		}
		if (a.startsWith("craftapp.com/")) {
			String text = Guide.page(a.substring("craftapp.com/".length()));
			if (text != null) return new String[] {"CraftApp: " + a.substring("craftapp.com/".length()), text + "\n---\n[All of CraftApp](craftapp.com)\n[Home](home.dyna)"};
		}
		if (a.equals("servertrends.com") || a.equals("servertrends") || a.equals("news.dyna")) {
			StringBuilder b = new StringBuilder("# Server Trends\nNews from the operators of this server.\n---\n");
			if (news == null || news.isEmpty()) b.append("Nothing has been announced yet.\n");
			else {
				java.time.format.DateTimeFormatter when = java.time.format.DateTimeFormatter.ofPattern("d MMM", Locale.ENGLISH);
				for (int i = news.size() - 1; i >= 0; i--) {
					News.Post post = news.get(i);
					b.append("# ").append(post.title()).append('\n').append(post.body().isEmpty() ? "" : post.body() + "\n")
							.append("By ").append(post.author()).append(", ").append(when.format(java.time.Instant.ofEpochMilli(post.time()).atZone(java.time.ZoneId.systemDefault()))).append("\n---\n");
				}
			}
			b.append("[Read it again](servertrends.com)\n[Home](home.dyna)");
			return new String[] {"Server Trends", b.toString()};
		}
		switch (a) {
			case HOME, "home", "dyna" -> {
				return new String[] {"Home", "# Welcome, " + reader + "\nYou are on the web through the router \"" + router + "\".\n---\n"
						+ "[DynaTok: videos by the players of this server](dynatok.com)\n[World: the day, the weather and who is on](world.dyna)\n[Server Trends: news of this server](servertrends.com)\n[CraftApp: brewing, trades, the anvil](craftapp.com)\n"
						+ "[Photos: the photos and videos of your phone](photos.dyna)\n[Wiki: how the laptop, the router and the cloud work](wiki.dyna)\n[Jokes: one at a time](jokes.dyna)\n[About this browser](about.dyna)"};
			}
			case TOK, "dynatok", "dynatok.dyna", "tok.dyna" -> {
				return new String[] {"DynaTok", TOK_PAGE};
			}
			case PHOTOS, "photos", "photos.com", "dynacloud.com", "dynacloud.com/photos", "cloud.dyna" -> {
				return new String[] {"Photos", PHOTOS_PAGE};
			}
			case "world.dyna", "world" -> {
				StringBuilder b = new StringBuilder("# The world right now\n");
				if (world == null || world.isEmpty()) b.append("The server says nothing about its world.\n");
				else for (String line : world) b.append(line).append('\n');
				b.append("---\n[Read it again](world.dyna)\n[Home](home.dyna)");
				return new String[] {"World", b.toString()};
			}
			case "jokes.dyna", "jokes" -> {
				String joke = JOKES[(int) Math.floorMod(now / 1000 + reader.hashCode(), (long) JOKES.length)];
				return new String[] {"Jokes", "# Joke of the moment\n" + joke + "\n---\n[Another one](jokes.dyna)\n[Home](home.dyna)"};
			}
			case "wiki.dyna", "wiki" -> {
				return new String[] {"Wiki", "# Dyna Wiki\n[The laptop](wiki.dyna/laptop)\n[The router](wiki.dyna/router)\n[The Arcade: five games](wiki.dyna/trails)\n[Dyna Cloud](wiki.dyna/cloud)\n[Printer, switch, speaker, monitor, USB drive](wiki.dyna/gear)\n---\n[Home](home.dyna)"};
			}
			case "wiki.dyna/laptop" -> {
				return new String[] {"Wiki: the laptop", "# The laptop\nCraft it with a glass pane on top, iron, redstone, iron in the middle and three iron ingots below. Right click sits you down; sneak and right click only moves the lid.\n"
						+ "Your desk is yours: the same files, mail and apps on every laptop of this server.\nThe three buttons of a window hide it, make it fill the screen, and close it.\n---\n[Back to the wiki](wiki.dyna)"};
			}
			case "wiki.dyna/router" -> {
				return new String[] {"Wiki: the router", "# The router\nCraft it with two redstone torches over iron, redstone, iron. Put it down and it is yours. Every laptop within " + Routers.RANGE + " blocks finds it in the Network app.\n"
						+ "As its owner you name it, give it a password or take the password away, and send players off it, all from the Network app of a laptop near it.\n"
						+ "On a router you get the web, the five games of the Arcade, the chat and the shared board.\n---\n[Back to the wiki](wiki.dyna)"};
			}
			case "wiki.dyna/trails" -> {
				return new String[] {"Wiki: the Arcade", "# The Arcade\nFive games for two to four players of one router. Sit down, choose the game with the arrows beside its name, press Start. Alone? Add a bot, or three.\n"
						+ "# Trails\nYour light never stops and leaves a wall behind it. Steer with the arrows or WASD. Whoever hits a wall, a trail or the edge is out.\n"
						+ "# Tank Battle\nDrive with the arrows or WASD, shoot with the space bar. A shot breaks a brick and takes one of a tank's three lives.\n"
						+ "# Ping Pong\nA bat on each side of the table, moved with the mouse or the arrows. Let the ball past three times and you are out; a side without a player is a wall.\n"
						+ "# Snakes\nApples make you longer. Whoever runs into a snake or the edge is out; after two minutes the longest wins.\n"
						+ "# Painters\nEvery square you walk on takes your colour. After 45 seconds the most squares win.\n---\n[Back to the wiki](wiki.dyna)"};
			}
			case "wiki.dyna/cloud" -> {
				return new String[] {"Wiki: Dyna Cloud", "# Dyna Cloud\nThe account of your Pocket Phone. Sign in with its password in the Cloud app of a laptop, and your laptop's files are on your phone as well, in the app Dyna Drive.\n"
						+ "Signed in, the browser of the laptop shows the photos and videos of your phone:\n[Photos](photos.dyna)\n"
						+ "What you write there is on the laptop the same moment.\n---\n[Back to the wiki](wiki.dyna)"};
			}
			case "wiki.dyna/gear" -> {
				return new String[] {"Wiki: the things around a router", "# Around a router\nEach of these works within " + Routers.RANGE + " blocks of a router, for every laptop on it.\n"
						+ "Printer: prints a saved note as a written book and a saved picture as a map. Either costs a sheet of paper; the print drops out of the printer.\n"
						+ "Switch: gives redstone beside it a signal. Turn it in the Smart Home app or with \"switch\" in the Terminal.\n"
						+ "Speaker: plays what Dynafy plays. With no speaker the laptops play it themselves.\n"
						+ "Monitor: a laptop within two blocks of one has a larger screen.\n"
						+ "USB drive: hold it when you sit down and Files shows it. It carries eight files to any laptop, on any server, and can be given away.\n---\n[Back to the wiki](wiki.dyna)"};
			}
			case "about.dyna", "about" -> {
				return new String[] {"About", "# Dyna Browser\nA small browser for a small web. Its sites live on this server; the router carries them.\nType an address above and press Enter.\n---\n[Home](home.dyna)"};
			}
			default -> {
				return new String[] {"Not found", "# This site cannot be reached\nNothing answers at \"" + a + "\".\nLook at the spelling, or begin at home.\n---\n[Home](home.dyna)"};
			}
		}
	}
}
