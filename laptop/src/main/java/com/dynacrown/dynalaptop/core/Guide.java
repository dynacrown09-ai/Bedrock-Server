package com.dynacrown.dynalaptop.core;

/**
 * CraftApp: what a player looks up again and again. Brewing, the trades of the villagers and the
 * cost of an anvil, as the game (Java Edition) has them. A page is written as the web's pages are.
 */
public final class Guide {
	public static final String[] PAGES = {"brewing", "trades", "anvil"};
	public static final String[] TITLES = {"Brewing", "Trades", "Anvil"};
	/** At this many levels an anvil says "Too Expensive!". */
	public static final int TOO_DEAR = 40;

	private Guide() {
	}

	/** The lines of a page, or null when there is none of that name. */
	public static String page(String name) {
		return switch (name) {
			case "brewing" -> "# Brewing\nA brewing stand burns blaze powder: one powder brews twenty times.\n"
					+ "Begin with water bottles and nether wart: that is the Awkward potion, the start of nearly all.\n---\n"
					+ "# Awkward potion and..\nSugar: Swiftness 3:00\nRabbit's foot: Leaping 3:00\nBlaze powder: Strength 3:00\nGlistering melon: Healing\nSpider eye: Poison 0:45\nGhast tear: Regeneration 0:45\n"
					+ "Magma cream: Fire Resistance 3:00\nGolden carrot: Night Vision 3:00\nPufferfish: Water Breathing 3:00\nPhantom membrane: Slow Falling 1:30\nTurtle shell: Turtle Master 0:20\n"
					+ "Breeze rod: Wind Charged 3:00\nSlime block: Oozing 3:00\nStone: Infested 3:00\nCobweb: Weaving 3:00\n---\n"
					+ "# Turned by a fermented spider eye\nWater bottle: Weakness 1:30\nNight Vision: Invisibility 3:00\nSwiftness or Leaping: Slowness 1:30\nHealing or Poison: Harming\n---\n"
					+ "# Then, one of these\nRedstone: lasts longer (3:00 becomes 8:00)\nGlowstone: level II, but shorter\nNot both on one potion. Healing and Harming cannot last longer; Fire Resistance, Night Vision, "
					+ "Invisibility, Water Breathing, Slow Falling and Weakness have no level II.\n---\n"
					+ "# To throw it\nGunpowder: a splash potion\nDragon's breath on a splash potion: a lingering one";
			case "trades" -> "# Villager trades\nA villager takes the job of the work block near it, and trades more as it rises: Novice, Apprentice, Journeyman, Expert, Master.\n"
					+ "Nitwits (green coats) never trade. Trades fill up again twice a day at the work block.\nA cured zombie villager and the Hero of the Village effect both make prices lower.\n---\n"
					+ "# For one emerald, a novice takes\nFarmer (composter): 20 wheat, 26 potatoes, 22 carrots or 15 beetroots\nFletcher (fletching table): 32 sticks\nLibrarian (lectern): 24 paper\n"
					+ "Cartographer (cartography table): 24 paper\nCleric (brewing stand): 32 rotten flesh\nMason (stonecutter): 10 clay balls\nFisherman (barrel): 20 string or 10 coal\n"
					+ "Shepherd (loom): 18 wool of one colour\nLeatherworker (cauldron): 6 leather\nButcher (smoker): 14 raw chicken, 7 raw porkchops or 4 raw rabbits\n"
					+ "Armorer (blast furnace), Toolsmith (smithing table), Weaponsmith (grindstone): 15 coal\n---\n"
					+ "# Worth the emeralds\nLibrarian: enchanted books (Mending among them), bookshelves, name tags\nCleric: ender pearls, redstone, lapis, glowstone, bottles o' enchanting\n"
					+ "Farmer: golden carrots, glistering melon slices\nFletcher: arrows, enchanted bows and crossbows\nCartographer: explorer maps to monuments, mansions and trial chambers\n"
					+ "Armorer, Toolsmith, Weaponsmith: enchanted diamond armor, tools and weapons from a master\nMason: quartz, terracotta\nWandering trader: saplings, dyes, and plants from far away";
			case "anvil" -> "# The anvil\nWhat it asks in levels is the sum of these:\nThe work done before on each of the two things: 0, 1, 3, 7, 15, 31 levels for a thing used 0 to 5 times on an anvil.\n"
					+ "Each enchantment that moves over: its level times its weight. From a book the weight is half.\nA new name: 1 level.\nMending with its material: 1 level for each piece; each piece gives back a quarter.\n---\n"
					+ "At " + TOO_DEAR + " levels or more the anvil says \"Too Expensive!\" (not in Creative).\nEvery use doubles what a thing asks for next time: join books with books first, then put the one book on the tool.\n---\n"
					+ "# Weights on a tool (a book has half)\n1: Protection, Sharpness, Efficiency, Power, Piercing, Loyalty\n"
					+ "2: Fire, Blast and Projectile Protection, Feather Falling, Smite, Bane of Arthropods, Knockback, Unbreaking, Quick Charge\n"
					+ "4: Respiration, Depth Strider, Aqua Affinity, Fire Aspect, Looting, Sweeping Edge, Fortune, Punch, Flame, Luck of the Sea, Lure, Frost Walker, Mending, Impaling, Riptide, Multishot\n"
					+ "8: Thorns, Silk Touch, Infinity, Channeling, Soul Speed, Swift Sneak, and the curses";
			default -> null;
		};
	}

	/** What the anvil takes for work done that often before on a thing: it doubles with every use. */
	public static int penalty(int uses) {
		return (1 << Math.max(0, Math.min(6, uses))) - 1;
	}

	/**
	 * The levels an anvil asks for joining two things: each was on an anvil that often before,
	 * the enchantments that move over weigh that much together (level times weight, each), and
	 * the thing may get a name.
	 */
	public static int anvil(int usesOfFirst, int usesOfSecond, int enchantments, boolean renamed) {
		return penalty(usesOfFirst) + penalty(usesOfSecond) + Math.max(0, enchantments) + (renamed ? 1 : 0);
	}
}
