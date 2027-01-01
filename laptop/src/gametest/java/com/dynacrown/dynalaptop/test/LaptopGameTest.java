package com.dynacrown.dynalaptop.test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;

import com.dynacrown.dynalaptop.DynaLaptop;
import com.dynacrown.dynalaptop.LaptopBlock;
import com.dynacrown.dynalaptop.client.DynaLaptopClient;
import com.dynacrown.dynalaptop.core.Desk;
import com.dynacrown.dynalaptop.core.Desks;
import com.dynacrown.dynalaptop.core.Routers;
import com.dynacrown.dynalaptop.ui.Os;

import com.mojang.blaze3d.platform.InputConstants;

import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;

import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.state.BlockState;

/**
 * The laptop, tried in the real game: a world is entered, a laptop is put down, and it is used
 * with the real mouse and the real keys. A picture is kept of every step.
 *
 * <p>Only what all supported versions of the game have in common is used here.
 */
public class LaptopGameTest implements FabricClientGameTest {
	// The game's own numbers for keys and buttons: they are not the same in every version.
	private static final int KEY_ESCAPE = number("KEY_ESCAPE", 256), KEY_TAB = number("KEY_TAB", 258), KEY_BACKSPACE = number("KEY_BACKSPACE", 259);
	private static final int KEY_ENTER = number("KEY_RETURN", number("KEY_ENTER", 257));
	private static final int KEY_DOWN = number("KEY_DOWN", 264);
	private static final int LEFT_BUTTON = number("MOUSE_BUTTON_LEFT", 0);

	private static int number(String name, int otherwise) {
		try {
			return InputConstants.class.getField(name).getInt(null);
		} catch (ReflectiveOperationException | RuntimeException e) {
			return otherwise;
		}
	}

	private final List<String> report = new ArrayList<>();
	private int failed;

	private void check(String what, boolean ok) {
		report.add((ok ? "ok   " : "FAIL ") + what);
		if (!ok) failed++;
		System.out.println("[laptop test] " + report.get(report.size() - 1));
	}

	private void note(String what) {
		report.add("     " + what);
		System.out.println("[laptop test] " + what);
	}

	private static void picture(ClientGameTestContext context, String name) {
		try {
			context.takeScreenshot(name);
		} catch (RuntimeException | Error e) {
			System.out.println("[laptop test] no picture " + name + ": " + e);
		}
	}

	/** Waits, at most so many ticks, for something to be so on the player's side. */
	private static boolean waitFor(ClientGameTestContext context, int ticks, Predicate<Minecraft> what) {
		for (int i = 0; i < ticks; i++) {
			if (context.computeOnClient(what::test)) return true;
			context.waitTicks(1);
		}
		return context.computeOnClient(what::test);
	}

	private static boolean showing(ClientGameTestContext context) {
		return context.computeOnClient(mc -> DynaLaptopClient.os() != null && !DynaLaptopClient.screenName(mc).isEmpty());
	}

	private static String screenName(ClientGameTestContext context) {
		return context.computeOnClient(mc -> DynaLaptopClient.screenName(mc).isEmpty() ? "(none)" : DynaLaptopClient.screenName(mc));
	}

	/** Something about the screen, asked on the game's own thread; "" when the laptop does not show. */
	private static String os(ClientGameTestContext context, java.util.function.Function<Os, String> what) {
		return context.computeOnClient(mc -> {
			Os os = DynaLaptopClient.os();
			return os == null ? "" : String.valueOf(what.apply(os));
		});
	}

	/** A click on a part of the laptop's screen, with the real mouse. */
	private static boolean click(ClientGameTestContext context, String part) {
		// With a window open the icons of the desktop may lie under it: the app is then taken from the menu.
		if (part.startsWith("app:") && context.computeOnClient(mc -> DynaLaptopClient.os() != null && !DynaLaptopClient.os().windows().isEmpty() && !DynaLaptopClient.os().menuOpen())) click(context, "menu");
		int[] at = context.computeOnClient(mc -> {
			Os os = DynaLaptopClient.os();
			int[] middle = os == null ? null : os.place(part);
			if (middle == null) return null;
			int scale = Math.max(1, mc.getWindow().getGuiScale());
			return new int[] {middle[0] * scale + scale / 2, middle[1] * scale + scale / 2};
		});
		if (at == null) return false;
		context.getInput().setCursorPos(at[0], at[1]);
		context.waitTicks(2);
		context.getInput().pressMouse(LEFT_BUTTON);
		context.waitTicks(3);
		return true;
	}

	private static void type(ClientGameTestContext context, String text) {
		context.getInput().typeChars(text);
		context.waitTicks(3);
	}

	/** The block two steps in front of the player (to the south), at the height of the feet. */
	private static BlockPos ahead(ServerPlayer p) {
		return BlockPos.containing(p.getX(), p.getY(), p.getZ() + 2);
	}

	/** What stands in front of the player, as the server has it: "laptop open", "laptop shut", or the block's name. */
	private static String ahead(TestSingleplayerContext world) {
		return world.getServer().computeOnServer(server -> {
			for (ServerPlayer p : server.getPlayerList().getPlayers()) {
				BlockState state = p.level().getBlockState(ahead(p));
				String name = BuiltInRegistries.BLOCK.getKey(state.getBlock()).getPath();
				return state.getBlock() instanceof LaptopBlock ? name + (state.getValue(LaptopBlock.OPEN) ? " open" : " shut") + " " + state.getValue(LaptopBlock.FACING) : name;
			}
			return "(nobody)";
		});
	}

	private static boolean sitting(TestSingleplayerContext world) {
		return world.getServer().computeOnServer(server -> {
			Desks d = DynaLaptop.desks();
			for (ServerPlayer p : server.getPlayerList().getPlayers()) return d != null && d.sitting(p.getUUID()) && DynaLaptop.seated() == 1;
			return false;
		});
	}

	/** The player's desk as the server keeps it: "files=a,b mails=2 unread=1 apps=calc wallpaper=0". */
	private static String desk(TestSingleplayerContext world) {
		return world.getServer().computeOnServer(server -> {
			Desks d = DynaLaptop.desks();
			for (ServerPlayer p : server.getPlayerList().getPlayers()) {
				if (d == null) return "(no desks)";
				Desk desk = d.desk(p.getUUID());
				int unread = 0;
				for (Desk.Mail m : desk.mails) if (!m.read()) unread++;
				StringBuilder files = new StringBuilder();
				for (Desk.File f : desk.files.values()) files.append(files.length() > 0 ? "," : "").append(f.name()).append(':').append(f.kind());
				return "files=" + files + " mails=" + desk.mails.size() + " unread=" + unread + " apps=" + String.join(",", desk.installed) + " wallpaper=" + desk.wallpaper;
			}
			return "(nobody)";
		});
	}

	private static String note(TestSingleplayerContext world, String name) {
		return world.getServer().computeOnServer(server -> {
			Desks d = DynaLaptop.desks();
			for (ServerPlayer p : server.getPlayerList().getPlayers()) {
				Desk.File f = d == null ? null : d.desk(p.getUUID()).files.get(Desk.key(name));
				return f == null ? "(no such file)" : f.body();
			}
			return "(nobody)";
		});
	}

	private boolean useBlock(ClientGameTestContext context) {
		context.getInput().pressKey(options -> options.keyUse);
		return waitFor(context, 60, mc -> DynaLaptopClient.os() != null && !DynaLaptopClient.screenName(mc).isEmpty());
	}

	private void laptop(ClientGameTestContext context, TestSingleplayerContext world) {
		// A floor of its own high up, so that nothing of the land is in the way; the player looks south and down, at the laptop.
		world.getServer().runCommand("execute as @a at @s run fill ~-3 200 ~-2 ~3 200 ~9 minecraft:smooth_stone");
		world.getServer().runCommand("execute as @a at @s align xyz run tp @s ~0.5 201 ~0.5 0 37");
		context.waitTicks(20);
		world.getServer().runCommand("clear @a");
		world.getServer().runCommand("give @a dynalaptop:laptop");
		context.waitTicks(10);
		String inHand = context.computeOnClient(mc -> BuiltInRegistries.ITEM.getKey(mc.player.getMainHandItem().getItem()) + " \"" + mc.player.getMainHandItem().getHoverName().getString() + "\"");
		check("the laptop is an item of the game, with its name (" + inHand + ")", inHand.equals("dynalaptop:laptop \"Laptop\""));
		picture(context, "1-in-the-hand");

		// Put down with the real right click, on the floor two steps ahead.
		context.getInput().pressKey(options -> options.keyUse);
		context.waitTicks(10);
		String placed = ahead(world);
		note("after a right click with the laptop in the hand: " + placed);
		if (!placed.startsWith("laptop")) {
			// Not where the test looks: put there by command, so that the rest can be tried.
			world.getServer().runCommand("execute as @a at @s run setblock ~ ~ ~2 dynalaptop:laptop[facing=north,open=false]");
			context.waitTicks(10);
		}
		check("a right click puts it down, shut, its keys towards the player (" + placed + ")", placed.equals("laptop shut north"));
		world.getServer().runCommand("clear @a");
		context.waitTicks(10);
		picture(context, "2-put-down");

		// Sitting down.
		boolean up = useBlock(context);
		context.waitTicks(10);
		String name = context.computeOnClient(mc -> mc.player.getScoreboardName());
		check("a right click on it opens the lid (" + ahead(world) + ")", ahead(world).equals("laptop open north"));
		check("and DynaOS comes up, as the player's own desk (" + screenName(context) + ", owner \"" + os(context, Os::owner) + "\")", up && sitting(world) && os(context, Os::owner).equals(name));
		picture(context, "3-desktop");
		if (!up) return;

		// Notes: typed with the real keys, kept by the server.
		check("an icon opens its app", click(context, "app:notes") && os(context, o -> String.join(",", o.windows())).equals("notes"));
		click(context, "f:name");
		type(context, "Plan");
		context.getInput().pressKey(KEY_TAB);
		type(context, "Build a castle");
		context.getInput().pressKey(KEY_ENTER);
		type(context, "with a moatt");
		context.getInput().pressKey(KEY_BACKSPACE);
		context.waitTicks(3);
		picture(context, "4-notes");
		click(context, "save");
		boolean saved = waitFor(context, 60, mc -> DynaLaptopClient.os() != null && DynaLaptopClient.os().toast().startsWith("Saved"));
		check("the real keys write a note and the server keeps it (\"" + note(world, "Plan").replace("\n", "\\n") + "\", the screen says: " + os(context, Os::toast) + ")", saved && note(world, "Plan").equals("Build a castle\nwith a moat"));
		click(context, "x");

		// Paint: a click on the sheet, saved as a picture.
		click(context, "app:paint");
		click(context, "c:5");
		click(context, "bucket");
		click(context, "canvas");
		click(context, "f:name");
		type(context, "Red");
		click(context, "save");
		context.waitTicks(10);
		picture(context, "5-paint");
		check("a picture is painted and kept (" + desk(world) + ")", desk(world).contains("Red:picture"));
		click(context, "x");

		// The market, and an app from it.
		click(context, "app:market");
		click(context, "get:calc");
		context.waitTicks(10);
		check("the market puts the calculator on the desk (" + desk(world) + ")", desk(world).contains("apps=calc") && os(context, o -> o.place("app:calc") == null ? "no" : "yes").equals("yes"));
		click(context, "app:calc");
		type(context, "12*12=");
		check("and it counts (12 * 12 = " + os(context, Os::state) + ")", os(context, Os::state).equals("144"));
		picture(context, "6-market-calculator");
		click(context, "x");
		click(context, "x");

		// Mail, to oneself: the only player there is.
		click(context, "app:mail");
		click(context, "new");
		type(context, name);
		click(context, "f:subject");
		type(context, "Hello");
		click(context, "f:body");
		type(context, "To me, from me.");
		click(context, "attach");
		picture(context, "7-mail-written");
		click(context, "send");
		boolean sent = waitFor(context, 60, mc -> DynaLaptopClient.os() != null && DynaLaptopClient.os().mails().size() == 1);
		context.waitTicks(5);
		check("a letter is sent and arrives, unread (" + desk(world) + ", the screen says: " + os(context, Os::toast) + ")", sent && desk(world).contains("mails=1 unread=1"));
		click(context, "m:" + os(context, o -> o.mails().isEmpty() ? "-1" : "" + o.mails().get(0).id()));
		context.waitTicks(10);
		check("opening it marks it read on the server (" + desk(world) + ")", desk(world).contains("mails=1 unread=0"));
		picture(context, "8-mail-read");
		click(context, "x");

		// Settings.
		click(context, "app:settings");
		click(context, "w:4");
		context.waitTicks(10);
		check("the wallpaper is changed and kept (" + desk(world) + ")", desk(world).contains("wallpaper=4"));
		picture(context, "9-settings");

		// Escape: first the window, then the laptop. The lid stays open.
		context.getInput().pressKey(KEY_ESCAPE);
		context.waitTicks(5);
		check("Escape closes a window first", showing(context) && os(context, o -> "" + o.windows().size()).equals("0"));
		context.getInput().pressKey(KEY_ESCAPE);
		boolean gone = waitFor(context, 60, mc -> DynaLaptopClient.screenName(mc).isEmpty());
		context.waitTicks(10);
		check("Escape on the bare desktop leaves the laptop (" + screenName(context) + "), and the server knows", gone && !sitting(world) && ahead(world).equals("laptop open north"));
		picture(context, "10-left-open");

		// Again, and everything is still there; then Shut down.
		boolean again = useBlock(context);
		context.waitTicks(10);
		String kept = os(context, o -> o.files().size() + " files, " + o.mails().size() + " letter, wallpaper " + o.wallpaper() + ", calc " + (o.place("app:calc") != null));
		check("sitting down again shows the same desk (" + kept + ")", again && kept.equals("2 files, 1 letter, wallpaper 4, calc true"));
		windows(context);
		network(context, world, name);
		click(context, "menu");
		context.waitTicks(3);
		picture(context, "11-menu");
		click(context, "power");
		boolean off = waitFor(context, 60, mc -> DynaLaptopClient.screenName(mc).isEmpty());
		context.waitTicks(10);
		check("Shut down closes the screen and the lid (" + ahead(world) + ")", off && !sitting(world) && ahead(world).equals("laptop shut north"));
		picture(context, "12-shut");

		// Sneaking moves only the lid. (Somebody who sneaks has their eyes lower: the test looks less far down for it.)
		world.getServer().runCommand("execute as @a at @s run tp @s ~ ~ ~ 0 30");
		context.getInput().holdKey(options -> options.keyShift);
		context.waitTicks(10);
		context.getInput().pressKey(options -> options.keyUse);
		context.waitTicks(10);
		context.getInput().releaseKey(options -> options.keyShift);
		world.getServer().runCommand("execute as @a at @s run tp @s ~ ~ ~ 0 37");
		context.waitTicks(10);
		check("a right click while sneaking opens the lid and no screen (" + ahead(world) + ", " + screenName(context) + ")", ahead(world).equals("laptop open north") && !showing(context) && !sitting(world));

		// The laptop is taken away under the player's hands.
		boolean third = useBlock(context);
		world.getServer().runCommand("execute as @a at @s run setblock ~ ~ ~2 minecraft:air");
		boolean closed = waitFor(context, 60, mc -> DynaLaptopClient.screenName(mc).isEmpty());
		context.waitTicks(5);
		check("when the laptop is taken away the screen goes (" + screenName(context) + ")", third && closed && !sitting(world));

		// Broken, it drops itself: the item on the floor turns a block to gold. (Farther off, so that the player does not pick it up first.)
		world.getServer().runCommand("execute as @a at @s run setblock ~ ~ ~6 dynalaptop:laptop[facing=north,open=true]");
		context.waitTicks(5);
		world.getServer().runCommand("execute as @a at @s run setblock ~ ~ ~6 minecraft:air destroy");
		context.waitTicks(4);
		world.getServer().runCommand("execute as @a at @s if entity @e[type=minecraft:item,distance=..12,nbt={Item:{id:\"dynalaptop:laptop\"}}] run setblock ~ ~ ~2 minecraft:gold_block");
		context.waitTicks(5);
		check("a broken laptop drops itself (" + ahead(world) + ")", ahead(world).equals("gold_block"));

		// And it can be made at a crafting table: the game can teach the recipe, so it has it.
		world.getServer().runCommand("scoreboard objectives add laptoptest dummy");
		world.getServer().runCommand("execute store success score #recipe laptoptest run recipe give @a dynalaptop:laptop");
		world.getServer().runCommand("execute as @a at @s if score #recipe laptoptest matches 1 run setblock ~ ~ ~2 minecraft:emerald_block");
		context.waitTicks(5);
		check("the recipe is in the game (" + ahead(world) + ")", ahead(world).equals("emerald_block"));
		world.getServer().runCommand("execute store success score #router laptoptest run recipe give @a dynalaptop:router");
		world.getServer().runCommand("execute as @a at @s if score #router laptoptest matches 1 run setblock ~ ~ ~2 minecraft:diamond_block");
		context.waitTicks(5);
		check("and so is the router's (" + ahead(world) + ")", ahead(world).equals("diamond_block"));
		world.getServer().runCommand("clear @a");
		world.getServer().runCommand("give @a dynalaptop:router");
		context.waitTicks(10);
		String router = context.computeOnClient(mc -> BuiltInRegistries.ITEM.getKey(mc.player.getMainHandItem().getItem()) + " \"" + mc.player.getMainHandItem().getHoverName().getString() + "\"");
		check("the router is an item of the game, with its name (" + router + ")", router.equals("dynalaptop:router \"Router\""));
		world.getServer().runCommand("execute as @a at @s run setblock ~ ~ ~2 dynalaptop:router");
		context.waitTicks(10);
		picture(context, "13-router");
	}

	/** The three buttons of a window: hide, fill the screen, close. */
	private void windows(ClientGameTestContext context) {
		click(context, "app:notes");
		String small = os(context, o -> java.util.Arrays.toString(o.windowAt("notes")));
		click(context, "max");
		context.waitTicks(3);
		String big = os(context, o -> java.util.Arrays.toString(o.windowAt("notes")) + " " + o.maximised("notes"));
		check("the middle button of a window makes it fill the screen (" + small + " -> " + big + ")", big.endsWith("true") && !big.startsWith(small));
		picture(context, "11a-window-full");
		click(context, "max");
		context.waitTicks(3);
		check("and again puts it back", os(context, o -> java.util.Arrays.toString(o.windowAt("notes")) + " " + o.maximised("notes")).equals(small + " false"));
		click(context, "min");
		context.waitTicks(3);
		check("the left one hides it; it stays on the bar below", os(context, o -> o.minimised("notes") + " " + o.windows().contains("notes") + " " + (o.place("task:notes") != null)).equals("true true true"));
		click(context, "task:notes");
		context.waitTicks(3);
		check("a click on the bar brings it back", os(context, o -> "" + o.minimised("notes")).equals("false"));
		click(context, "x");
		context.waitTicks(3);
		check("the right one closes it", os(context, o -> "" + o.windows().size()).equals("0"));
	}

	private static String routers(TestSingleplayerContext world) {
		return world.getServer().computeOnServer(server -> {
			Desks d = DynaLaptop.desks();
			if (d == null) return "(no desks)";
			StringBuilder b = new StringBuilder();
			for (Routers.Router r : d.routers().all()) b.append(b.length() > 0 ? ", " : "").append(r.name).append(" of ").append(r.ownerName).append(", ").append(r.online.size()).append(" on it, game ").append(r.arena.state());
			return d.routers().count() + (b.length() > 0 ? ": " + b : "");
		});
	}

	/** A router beside the laptop: the network, the web, and a round of Trails against the server's own player. */
	private void network(ClientGameTestContext context, TestSingleplayerContext world, String name) {
		click(context, "app:net");
		context.waitTicks(10);
		check("without a router the laptop finds no network (" + os(context, Os::state) + ")", os(context, Os::state).equals("on= nets=0 picked="));

		// Put down beside the laptop: the block is set and the game is told who placed it, as it is for a block from the hand.
		String put = world.getServer().computeOnServer(server -> {
			for (ServerPlayer p : server.getPlayerList().getPlayers()) {
				BlockPos pos = ahead(p).east(2);
				BlockState state = DynaLaptop.ROUTER.defaultBlockState();
				p.level().setBlockAndUpdate(pos, state);
				DynaLaptop.ROUTER.setPlacedBy(p.level(), pos, state, p, net.minecraft.world.item.ItemStack.EMPTY);
				return BuiltInRegistries.BLOCK.getKey(p.level().getBlockState(pos).getBlock()).toString();
			}
			return "(nobody)";
		});
		context.waitTicks(5);
		check("a router put down is its owner's (" + put + "; " + routers(world) + ")", put.equals("dynalaptop:router") && routers(world).startsWith("1: " + name + "'s Wi-Fi of " + name));
		click(context, "scan");
		boolean found = waitFor(context, 60, mc -> DynaLaptopClient.os() != null && DynaLaptopClient.os().state().startsWith("on= nets=1"));
		check("the laptop finds it (" + os(context, Os::state) + ")", found);
		click(context, "join");
		boolean on = waitFor(context, 60, mc -> DynaLaptopClient.os() != null && !DynaLaptopClient.os().network().isEmpty());
		check("and its owner joins it (\"" + os(context, Os::network) + "\"; " + routers(world) + ")", on && os(context, Os::network).equals(name + "'s Wi-Fi") && routers(world).contains("1 on it"));
		picture(context, "11b-network");
		click(context, "x");

		// The web the router carries.
		click(context, "app:browser");
		boolean home = waitFor(context, 60, mc -> DynaLaptopClient.os() != null && DynaLaptopClient.os().state().contains("title=Home waiting=false"));
		check("the browser opens the home page (" + os(context, Os::state) + ")", home);
		click(context, "l:1");
		boolean page = waitFor(context, 60, mc -> DynaLaptopClient.os() != null && DynaLaptopClient.os().state().contains("title=World waiting=false"));
		check("a link opens the page about this world (" + os(context, Os::state) + ")", page);
		click(context, "max");
		context.waitTicks(5);
		picture(context, "11c-browser-world");
		click(context, "f:address");
		for (int i = 0; i < 12; i++) context.getInput().pressKey(KEY_BACKSPACE);
		type(context, "dynatok.com");
		context.getInput().pressKey(KEY_ENTER);
		boolean tok = waitFor(context, 60, mc -> DynaLaptopClient.os() != null && DynaLaptopClient.os().state().contains("title=DynaTok waiting=false"));
		context.waitTicks(10);
		boolean phone = net.fabricmc.loader.api.FabricLoader.getInstance().isModLoaded("pocketphone");
		note("the Pocket Phone mod is " + (phone ? "here as well" : "not here"));
		check("dynatok.com " + (phone ? "shows the phone's DynaTok" : "says that DynaTok comes with the Pocket Phone") + " (" + os(context, Os::state) + ")", tok && os(context, Os::state).contains("guest=" + phone));
		picture(context, "11d-browser-dynatok");
		if (phone && tok) phone(context, world);
		click(context, "x");
		context.waitTicks(5);

		// Trails, against a player of the server's.
		click(context, "app:trails");
		context.waitTicks(5);
		click(context, "sit");
		click(context, "bot+");
		context.waitTicks(5);
		check("a seat is taken and the server's player joins (" + os(context, Os::state) + ")", os(context, Os::state).startsWith("state=lobby seated=2 me=0"));
		click(context, "go");
		boolean run = waitFor(context, 60, mc -> DynaLaptopClient.os() != null && DynaLaptopClient.os().state().startsWith("state=run"));
		context.waitTicks(55);
		picture(context, "11e-trails");
		context.getInput().pressKey(KEY_DOWN);
		boolean over = waitFor(context, 600, mc -> DynaLaptopClient.os() != null && DynaLaptopClient.os().state().startsWith("state=over"));
		check("a round of Trails is played to its end in the game (" + os(context, Os::state) + "; " + routers(world) + ")", run && over);
		picture(context, "11f-trails-over");
		click(context, "x");

		// The router is taken away: the laptop is on no network any more.
		world.getServer().runCommand("execute as @a at @s run setblock ~2 ~ ~2 minecraft:air");
		boolean dropped = waitFor(context, 160, mc -> DynaLaptopClient.os() != null && DynaLaptopClient.os().network().isEmpty());
		check("when the router is taken away the network is gone (" + routers(world) + ")", dropped && routers(world).equals("0"));
	}

	private static final String PASS = "lava-bucket9";

	/** Asked of the Pocket Phone's server through its door, by name: this test is built without that mod. */
	private static boolean account(TestSingleplayerContext world) {
		return world.getServer().computeOnServer(server -> {
			try {
				java.lang.reflect.Method account = Class.forName("com.dynacrown.pocketphone.core.Doorway").getMethod("account", java.util.UUID.class);
				for (ServerPlayer p : server.getPlayerList().getPlayers()) return Boolean.TRUE.equals(account.invoke(null, p.getUUID()));
			} catch (ReflectiveOperationException | RuntimeException e) {
				System.out.println("[laptop test] the phone's door could not be asked: " + e);
			}
			return false;
		});
	}

	private static boolean shared(TestSingleplayerContext world) {
		return world.getServer().computeOnServer(server -> {
			Desks d = DynaLaptop.desks();
			for (ServerPlayer p : server.getPlayerList().getPlayers()) return d != null && d.driveOn(p.getUUID());
			return false;
		});
	}

	/**
	 * With the Pocket Phone mod in the same game. The browser is open on dynatok.com and shows the phone.
	 * The phone is a new one, so it asks for a Dyna Cloud password first: typed with the real keys, it
	 * makes the account; the laptop's Cloud app then signs in with it.
	 */
	private void phone(ClientGameTestContext context, TestSingleplayerContext world) {
		context.waitTicks(20);
		picture(context, "11d1-phone-in-the-page");
		check("before anything is typed there is no Dyna Cloud account", !account(world));
		type(context, PASS);
		context.getInput().pressKey(KEY_ENTER);
		context.waitTicks(5);
		type(context, PASS);
		context.getInput().pressKey(KEY_ENTER);
		boolean made = false;
		for (int i = 0; i < 100 && !made; i++) {
			made = account(world);
			if (!made) context.waitTicks(2);
		}
		context.waitTicks(40);
		check("the phone inside the page takes the real keys: its Dyna Cloud account is made there", made);
		picture(context, "11d2-dynatok-on-the-laptop");
		click(context, "x");
		context.waitTicks(70);

		// The laptop's own Cloud app, with the same password.
		click(context, "app:cloud");
		context.waitTicks(5);
		click(context, "look");
		boolean asks = waitFor(context, 60, mc -> DynaLaptopClient.os() != null && DynaLaptopClient.os().cloud().equals("off"));
		check("the laptop sees the account and asks for its password (" + os(context, Os::cloud) + ")", asks);
		click(context, "f:pass");
		type(context, "lava-bucket8");
		click(context, "in");
		context.waitTicks(20);
		check("a wrong password does not sign the laptop in (" + os(context, Os::toast) + ")", !shared(world) && os(context, Os::cloud).equals("off"));
		context.waitTicks(60);
		click(context, "f:pass");
		type(context, PASS);
		picture(context, "11d3-cloud-sign-in");
		click(context, "in");
		boolean in = waitFor(context, 100, mc -> DynaLaptopClient.os() != null && DynaLaptopClient.os().cloud().equals("on"));
		check("the right one does, and the drive is open to the phone (" + os(context, Os::toast) + ")", in && shared(world));
		picture(context, "11d4-cloud-signed-in");
		click(context, "x");
		context.waitTicks(5);
		click(context, "app:browser");
		waitFor(context, 60, mc -> DynaLaptopClient.os() != null && DynaLaptopClient.os().state().contains("waiting=false"));
	}

	/** What the game's log says about the mod's own files: models, textures, recipes that could not be read. */
	private void log() {
		try {
			List<String> bad = new ArrayList<>();
			for (String line : Files.readAllLines(Path.of("logs", "latest.log"))) {
				if (!line.contains("dynalaptop") || line.contains("[laptop test]")) continue;
				if (line.contains("/WARN]") || line.contains("/ERROR]") || line.contains("Missing") || line.contains("Unable") || line.contains("Couldn't") || line.contains("Failed")) bad.add(line);
			}
			for (String line : bad) note("log: " + (line.length() > 300 ? line.substring(0, 300) : line));
			check("the game's log has no complaint about the laptop's files (" + bad.size() + ")", bad.isEmpty());
		} catch (IOException | RuntimeException e) {
			note("the game's log could not be read: " + e);
		}
	}

	@Override
	public void runTest(ClientGameTestContext context) {
		try {
			try (TestSingleplayerContext world = context.worldBuilder().create()) {
				context.waitFor(mc -> mc.player != null && mc.level != null);
				context.waitTicks(40);
				laptop(context, world);
			}
			log();
		} catch (Throwable t) {
			// Not a check that failed: the game or the test itself broke off. Say so, never "all passed".
			failed++;
			Throwable cause = t;
			while (cause.getCause() != null && cause.getCause() != cause) cause = cause.getCause();
			report.add("FAIL the test broke off: " + cause);
			throw t;
		} finally {
			try {
				report.add(failed == 0 ? "all passed" : failed + " failed");
				Files.write(Path.of("laptop-test.txt"), report);
			} catch (IOException e) {
				System.out.println("[laptop test] the report could not be written: " + e);
			}
		}
		if (failed > 0) throw new AssertionError("The laptop failed in the game: " + report);
	}
}
