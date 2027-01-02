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
import com.dynacrown.dynalaptop.core.Gear;
import com.dynacrown.dynalaptop.core.Routers;
import com.dynacrown.dynalaptop.core.Wire;
import com.dynacrown.dynalaptop.ui.Os;

import com.mojang.blaze3d.platform.InputConstants;

import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;

import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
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
		things(context, world);
	}

	/** A line from the player's laptop, handed to the server as the screen would send it. */
	private static void say(ClientGameTestContext context, TestSingleplayerContext world, String... parts) {
		world.getServer().computeOnServer(server -> {
			Desks d = DynaLaptop.desks();
			for (ServerPlayer p : server.getPlayerList().getPlayers()) if (d != null) d.received(p.getUUID(), p.getScoreboardName(), Wire.join(parts));
			return true;
		});
		context.waitTicks(6);
	}

	/** Whether the game finds what that selector names: a block of gold behind the player says so. */
	private static boolean there(ClientGameTestContext context, TestSingleplayerContext world, String selector) {
		world.getServer().runCommand("execute as @a at @s run setblock ~ ~ ~-2 minecraft:air");
		world.getServer().runCommand("execute as @a at @s if entity " + selector + " run setblock ~ ~ ~-2 minecraft:gold_block");
		context.waitTicks(3);
		boolean found = world.getServer().computeOnServer(server -> {
			for (ServerPlayer p : server.getPlayerList().getPlayers()) return BuiltInRegistries.BLOCK.getKey(p.level().getBlockState(BlockPos.containing(p.getX(), p.getY(), p.getZ() - 2)).getBlock()).getPath().equals("gold_block");
			return false;
		});
		world.getServer().runCommand("execute as @a at @s run setblock ~ ~ ~-2 minecraft:air");
		return found;
	}

	private static boolean dropped(ClientGameTestContext context, TestSingleplayerContext world, String item) {
		return there(context, world, "@e[type=minecraft:item,distance=..14,nbt={Item:{id:\"" + item + "\"}}]");
	}

	/** Takes an app from the market, on whichever of its pages it is. */
	private static boolean get(ClientGameTestContext context, String app) {
		click(context, "app:market");
		context.waitTicks(3);
		if (os(context, o -> o.place("get:" + app) == null ? "no" : "yes").equals("no")) click(context, "next");
		boolean got = click(context, "get:" + app);
		context.waitTicks(10);
		click(context, "x");
		return got && waitFor(context, 40, mc -> DynaLaptopClient.os() != null && DynaLaptopClient.os().place("app:" + app) != null);
	}

	private static void put(ServerPlayer p, BlockPos pos, Block block) {
		BlockState state = block.defaultBlockState();
		p.level().setBlockAndUpdate(pos, state);
		block.setPlacedBy(p.level(), pos, state, p, ItemStack.EMPTY);
	}

	/** What 0.3 brought: the printer, the switch, the speaker and the monitor, the dyed laptops, the USB drive, and the apps that use them. */
	private void things(ClientGameTestContext context, TestSingleplayerContext world) {
		world.getServer().runCommand("clear @a");
		world.getServer().runCommand("kill @e[type=minecraft:item]");
		String names = context.computeOnClient(mc -> {
			StringBuilder b = new StringBuilder();
			for (Block block : new Block[] {DynaLaptop.PRINTER, DynaLaptop.SWITCH, DynaLaptop.SPEAKER, DynaLaptop.MONITOR, DynaLaptop.DYED[14]}) b.append(new ItemStack(block).getHoverName().getString()).append(", ");
			return b.append(new ItemStack(DynaLaptop.USB_DRIVE).getHoverName().getString()).toString();
		});
		check("the new things have their names (" + names + ")", names.equals("Printer, Switch, Speaker, Monitor, Red Laptop, USB Drive"));

		// Each can be made at a crafting table, and drops itself when it is broken.
		String[] made = {"printer", "switch", "speaker", "monitor", "usb_drive", "red_laptop", "black_laptop"};
		List<String> missing = new ArrayList<>();
		for (int i = 0; i < made.length; i++) {
			world.getServer().runCommand("scoreboard players set #thing laptoptest 0");
			world.getServer().runCommand("execute store success score #thing laptoptest run recipe give @a dynalaptop:" + made[i]);
			world.getServer().runCommand("execute as @a at @s run setblock ~ ~ ~-2 minecraft:air");
			world.getServer().runCommand("execute as @a at @s if score #thing laptoptest matches 1 run setblock ~ ~ ~-2 minecraft:gold_block");
			context.waitTicks(3);
			boolean known = world.getServer().computeOnServer(server -> {
				for (ServerPlayer p : server.getPlayerList().getPlayers()) return BuiltInRegistries.BLOCK.getKey(p.level().getBlockState(BlockPos.containing(p.getX(), p.getY(), p.getZ() - 2)).getBlock()).getPath().equals("gold_block");
				return false;
			});
			if (!known) missing.add(made[i]);
		}
		world.getServer().runCommand("execute as @a at @s run setblock ~ ~ ~-2 minecraft:air");
		check("their recipes are in the game (missing: " + missing + ")", missing.isEmpty());
		String[] blocks = {"printer", "switch", "speaker", "monitor", "red_laptop"};
		for (int i = 0; i < blocks.length; i++) world.getServer().runCommand("execute as @a at @s run setblock ~" + (i - 2) + " ~ ~7 dynalaptop:" + blocks[i]);
		context.waitTicks(5);
		for (int i = 0; i < blocks.length; i++) world.getServer().runCommand("execute as @a at @s run setblock ~" + (i - 2) + " ~ ~7 minecraft:air destroy");
		context.waitTicks(4);
		missing.clear();
		for (String block : blocks) if (!dropped(context, world, "dynalaptop:" + block)) missing.add(block);
		check("broken, each drops itself (missing: " + missing + ")", missing.isEmpty());
		world.getServer().runCommand("kill @e[type=minecraft:item]");

		// A red laptop with a monitor behind it, a router, a switch beside a lamp, a printer, a speaker; a chest with iron.
		String name = world.getServer().computeOnServer(server -> {
			for (ServerPlayer p : server.getPlayerList().getPlayers()) {
				BlockPos at = ahead(p), row = at.south(2);
				p.level().setBlockAndUpdate(at, DynaLaptop.DYED[14].defaultBlockState());
				put(p, at.east(2), DynaLaptop.ROUTER);
				put(p, row, DynaLaptop.MONITOR);
				put(p, row.west(1), DynaLaptop.SWITCH);
				p.level().setBlockAndUpdate(row.west(2), Blocks.REDSTONE_LAMP.defaultBlockState());
				put(p, row.east(1), DynaLaptop.PRINTER);
				put(p, row.east(2), DynaLaptop.SPEAKER);
				p.level().setBlockAndUpdate(at.south(1).west(2), DynaLaptop.DYED[11].defaultBlockState().setValue(LaptopBlock.OPEN, true));
				p.level().setBlockAndUpdate(at.south(1).east(2), DynaLaptop.DYED[5].defaultBlockState().setValue(LaptopBlock.OPEN, true));
				return p.getScoreboardName();
			}
			return "";
		});
		world.getServer().runCommand("execute as @a at @s run setblock ~-2 ~ ~2 minecraft:chest{Items:[{Slot:0b,id:\"minecraft:iron_ingot\",count:7}]}");
		context.waitTicks(10);
		String gear = world.getServer().computeOnServer(server -> {
			Desks d = DynaLaptop.desks();
			if (d == null) return "(no desks)";
			StringBuilder b = new StringBuilder();
			for (Gear.Device g : d.gear().all()) b.append(b.length() > 0 ? ", " : "").append(g.name).append(" of ").append(g.ownerName);
			return b.toString();
		});
		check("the things put down are their owner's (" + gear + ")", gear.equals("Monitor 1 of " + name + ", Switch 1 of " + name + ", Printer 1 of " + name + ", Speaker 1 of " + name));
		picture(context, "14-things");

		// The monitor within two blocks: the screen is larger.
		boolean up = useBlock(context);
		context.waitTicks(10);
		check("a dyed laptop is a laptop (" + ahead(world) + "), and beside a monitor its screen is larger (" + os(context, o -> o.size()[0] + " by " + o.size()[1]) + ")", up && ahead(world).equals("red_laptop open north") && os(context, o -> "" + o.big()).equals("true"));
		picture(context, "15-larger-screen");
		if (!up) return;
		String router = world.getServer().computeOnServer(server -> {
			Desks d = DynaLaptop.desks();
			if (d != null) for (Routers.Router r : d.routers().all()) return r.key();
			return "";
		});
		say(context, world, Wire.JOIN, router, "");
		boolean on = waitFor(context, 60, mc -> DynaLaptopClient.os() != null && !DynaLaptopClient.os().network().isEmpty());
		check("the laptop is on the router's network (" + os(context, Os::network) + ")", on);

		// The switch, from the Smart Home app: the lamp beside it lights.
		check("Smart Home comes from the market", get(context, "home"));
		click(context, "app:home");
		boolean listed = waitFor(context, 60, mc -> DynaLaptopClient.os() != null && DynaLaptopClient.os().state().startsWith("things=4"));
		check("Smart Home lists the things around the router (" + os(context, Os::state) + ")", listed);
		String switched = os(context, o -> {
			String[] parts = o.state().split(" (?=[a-z]+:)");
			for (int i = 1; i < parts.length; i++) if (parts[i].startsWith("switch:")) return "sw:" + (i - 1);
			return "";
		});
		click(context, switched);
		context.waitTicks(10);
		String lamp = world.getServer().computeOnServer(server -> {
			for (ServerPlayer p : server.getPlayerList().getPlayers()) {
				BlockPos row = ahead(p).south(2);
				BlockState sw = p.level().getBlockState(row.west(1)), light = p.level().getBlockState(row.west(2));
				return "switch " + (sw.getBlock() == DynaLaptop.SWITCH && sw.getValue(BlockStateProperties.POWERED) ? "on" : "off") + ", lamp " + (light.getBlock() == Blocks.REDSTONE_LAMP && light.getValue(BlockStateProperties.LIT) ? "lit" : "dark");
			}
			return "";
		});
		check("a click in Smart Home turns the switch on, and the lamp beside it lights (" + lamp + "; " + os(context, Os::state) + ")", lamp.equals("switch on, lamp lit"));
		picture(context, "16-smart-home");
		click(context, "x");

		// The printer: a note comes out as a written book, a picture as a map.
		world.getServer().runCommand("give @a dynalaptop:usb_drive");
		world.getServer().runCommand("give @a minecraft:paper 4");
		world.getServer().runCommand("give @a minecraft:diamond 5");
		context.waitTicks(10);
		say(context, world, Wire.SAVE, Desk.NOTE, "Rules", "No griefing.\nBe kind.");
		say(context, world, Wire.SAVE, Desk.PICTURE, "Flag", "16:" + "5".repeat(96) + "3".repeat(64) + "9".repeat(96));
		say(context, world, Wire.PRINT, "Rules");
		boolean book = dropped(context, world, "minecraft:written_book");
		check("the printer gives a note out as a written book (the screen says: " + os(context, Os::toast) + ")", book);
		say(context, world, Wire.PRINT, "Flag");
		boolean map = dropped(context, world, "minecraft:filled_map");
		check("and a picture as a map (the screen says: " + os(context, Os::toast) + ")", map);

		// The USB drive in the hand takes a copy of a file.
		say(context, world, Wire.USB, "out", "Rules");
		String drive = world.getServer().computeOnServer(server -> {
			for (ServerPlayer p : server.getPlayerList().getPlayers()) {
				ItemStack hand = p.getMainHandItem();
				return BuiltInRegistries.ITEM.getKey(hand.getItem()).getPath() + (hand.get(DataComponents.CUSTOM_DATA) != null ? " with files" : " empty") + (hand.get(DataComponents.LORE) != null ? ", named on it" : "");
			}
			return "";
		});
		check("a file is copied to the USB drive in the hand (" + drive + "; the screen says: " + os(context, Os::toast) + ")", drive.equals("usb_drive with files, named on it"));

		// The bank takes real diamonds. (With the Pocket Phone it is an account of Dyna Cloud: only signed in.)
		boolean let = world.getServer().computeOnServer(server -> {
			Desks d = DynaLaptop.desks();
			for (ServerPlayer p : server.getPlayerList().getPlayers()) return d != null && d.bankOpen(p.getUUID());
			return false;
		});
		if (let) {
			say(context, world, Wire.BANK, "put", "diamond", "3");
			String account = world.getServer().computeOnServer(server -> {
				Desks d = DynaLaptop.desks();
				for (ServerPlayer p : server.getPlayerList().getPlayers()) return d == null ? "" : d.bank().of(p.getUUID()).diamonds + " in the account";
				return "";
			});
			boolean two = there(context, world, "@a[nbt={Inventory:[{id:\"minecraft:diamond\",count:2}]}]");
			check("the bank takes three of five diamonds out of the inventory (" + account + ", two carried: " + two + "; the screen says: " + os(context, Os::toast) + ")", account.equals("3 in the account") && two);
			say(context, world, Wire.BANK, "take", "diamond", "1");
			boolean three = there(context, world, "@a[nbt={Inventory:[{id:\"minecraft:diamond\",count:3}]}]");
			check("and gives one back (three carried: " + three + ")", three);
		} else {
			note("the bank is not tried here: with the Pocket Phone it opens only after the Dyna Cloud sign-in");
		}

		// Dynafy, the Radar, the chests.
		say(context, world, Wire.TUNE, "play", "0");
		context.waitTicks(20);
		check("Dynafy plays a tune on the router (tune " + os(context, o -> "" + o.tuneNow()) + ")", os(context, o -> "" + o.tuneNow()).equals("0"));
		say(context, world, Wire.TUNE, "stop");
		check("the Radar comes from the market", get(context, "radar"));
		click(context, "app:radar");
		boolean sky = waitFor(context, 60, mc -> DynaLaptopClient.os() != null && DynaLaptopClient.os().state().startsWith("clock="));
		check("the Radar reads the world's clock and weather (" + os(context, Os::state) + ")", sky);
		click(context, "x");
		// The test's world stands still at six in the morning. Whether the Radar follows the clock and the rain
		// is written down here, not judged: the commands for them are not the same in every version.
		world.getServer().runCommand("time set 18000");
		world.getServer().runCommand("weather rain");
		context.waitTicks(80);
		click(context, "app:radar");
		waitFor(context, 60, mc -> DynaLaptopClient.os() != null && DynaLaptopClient.os().state().startsWith("clock="));
		context.waitTicks(10);
		note("after \"time set 18000\" and \"weather rain\" the Radar says: " + os(context, Os::state));
		picture(context, "17-radar");
		click(context, "x");
		world.getServer().runCommand("time set 6000");
		world.getServer().runCommand("weather clear");
		context.waitTicks(40);
		check("StockApp comes from the market", get(context, "stock"));
		click(context, "app:stock");
		context.waitTicks(25);
		type(context, "iron");
		context.getInput().pressKey(KEY_ENTER);
		boolean found = waitFor(context, 60, mc -> DynaLaptopClient.os() != null && DynaLaptopClient.os().state().contains("found=1"));
		check("StockApp finds the iron in the chest (" + os(context, Os::state) + ")", found);
		picture(context, "18-stock");
		click(context, "x");

		// The news: the owner of a world of their own publishes.
		say(context, world, Wire.NEWS, "post", "Welcome", "Build where you like.");
		String posts = world.getServer().computeOnServer(server -> {
			Desks d = DynaLaptop.desks();
			return d == null ? "" : d.news().posts().size() + " post";
		});
		check("the world's owner publishes news (" + posts + "; the screen says: " + os(context, Os::toast) + ")", posts.equals("1 post"));
		// And without a laptop: the command, as the server's console gives it.
		world.getServer().runCommand("laptop news Restart at noon | Save your things before.");
		context.waitTicks(5);
		String told = world.getServer().computeOnServer(server -> {
			Desks d = DynaLaptop.desks();
			if (d == null || d.news().posts().isEmpty()) return "";
			com.dynacrown.dynalaptop.core.News.Post last = d.news().posts().get(d.news().posts().size() - 1);
			return d.news().posts().size() + " posts, the last: " + last.title() + " / " + last.body() + " / by " + last.author();
		});
		check("\"/laptop news\" publishes a headline without a laptop (" + told + ")", told.equals("2 posts, the last: Restart at noon / Save your things before. / by Server"));

		// The password of a desk, and the command that takes it off.
		say(context, world, Wire.LOCK, "set", "moat-and-bridge");
		boolean locked = world.getServer().computeOnServer(server -> {
			Desks d = DynaLaptop.desks();
			for (ServerPlayer p : server.getPlayerList().getPlayers()) return d != null && d.desk(p.getUUID()).locked();
			return false;
		});
		world.getServer().runCommand("laptop unlock " + name);
		context.waitTicks(5);
		boolean open = world.getServer().computeOnServer(server -> {
			Desks d = DynaLaptop.desks();
			for (ServerPlayer p : server.getPlayerList().getPlayers()) return d != null && !d.desk(p.getUUID()).locked();
			return false;
		});
		check("a desk takes a password, and \"/laptop unlock\" takes it off (" + locked + ", " + open + ")", locked && open);

		// Up from the laptop: the lamp is lit, the book and the map lie by the printer.
		for (int i = 0; i < 6 && showing(context); i++) {
			context.getInput().pressKey(KEY_ESCAPE);
			context.waitTicks(8);
		}
		picture(context, "19-things-on");
		// The printer throws the map out: sometimes it lands at the player's feet and is picked up at once,
		// sometimes it lies beside the printer. Either way it is brought to the player, and then taken into the hand.
		world.getServer().runCommand("execute as @a at @s run tp @e[type=minecraft:item,nbt={Item:{id:\"minecraft:filled_map\"}}] @s");
		context.waitTicks(30);
		for (int i = 0; i < 36; i++) {
			String slot = i < 9 ? "hotbar." + i : "inventory." + (i - 9);
			world.getServer().runCommand("execute as @a if items entity @s " + slot + " minecraft:filled_map run item replace entity @s weapon.mainhand from entity @s " + slot);
		}
		boolean held = waitFor(context, 80, mc -> mc.player != null && BuiltInRegistries.ITEM.getKey(mc.player.getMainHandItem().getItem()).getPath().equals("filled_map"));
		context.waitTicks(20);
		check("the printed map is picked up and held", held);
		picture(context, "20-printed-map");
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

		// The next game of the Arcade: Tank Battle, against the same player of the server's.
		boolean lobby = waitFor(context, 200, mc -> DynaLaptopClient.os() != null && DynaLaptopClient.os().state().startsWith("state=lobby"));
		// The arrow is drawn with the first picture of the table after the round: until then there is nothing to click.
		context.waitTicks(5);
		boolean tanks = false;
		for (int i = 0; i < 5 && !tanks; i++) {
			if (!click(context, "game+")) {
				context.waitTicks(5);
				continue;
			}
			tanks = waitFor(context, 20, mc -> DynaLaptopClient.os() != null && DynaLaptopClient.os().state().contains("game=tanks"));
		}
		check("the arrow beside the game's name chooses Tank Battle (" + os(context, Os::state) + ")", lobby && tanks);
		click(context, "go");
		boolean battle = waitFor(context, 60, mc -> DynaLaptopClient.os() != null && DynaLaptopClient.os().state().startsWith("state=run"));
		context.waitTicks(48);
		// A key that goes down and up again is one step of the tank: from its corner one square down.
		context.getInput().pressKey(KEY_DOWN);
		boolean stepped = waitFor(context, 40, mc -> DynaLaptopClient.os() != null && DynaLaptopClient.os().state().contains("at=1,2"));
		context.waitTicks(20);
		boolean stayed = os(context, Os::state).contains("at=1,2");
		check("a tank goes one square for a key pressed and let go, and then stands (" + os(context, Os::state) + ")", battle && stepped && stayed);
		picture(context, "11g-tanks");
		boolean shotDown = waitFor(context, 3000, mc -> DynaLaptopClient.os() != null && DynaLaptopClient.os().state().startsWith("state=over"));
		check("the server's tank finds the one that stands still: the round ends (" + os(context, Os::state) + ")", shotDown && os(context, Os::state).contains("winner=Bot 1"));
		picture(context, "11h-tanks-over");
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

	/** What the Pocket Phone's door says about the page it shows; it is asked by name, as the laptop asks it. */
	private static String door(ClientGameTestContext context) {
		return context.computeOnClient(mc -> {
			try {
				return String.valueOf(Class.forName("com.dynacrown.pocketphone.client.LaptopDoor").getMethod("state").invoke(null));
			} catch (ReflectiveOperationException | LinkageError e) {
				return "no door: " + e;
			}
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
		// The page is DynaTok alone: the phone's frame, clock and home bar are not there, and nothing leads to the rest of the phone.
		String page = door(context);
		check("the page shows DynaTok alone, not the phone around it (" + page + ")", page.contains("shown=true") && page.contains("guest=true") && page.contains("app=DynaTok") && page.contains("root=true"));
		context.getInput().pressKey(KEY_BACKSPACE);
		context.getInput().pressKey(KEY_ENTER);
		click(context, "guest");
		context.waitTicks(10);
		page = door(context);
		check("keys and a click in the page do not lead out of DynaTok (" + page + "; " + os(context, Os::state) + ")", page.contains("guest=true") && page.contains("app=DynaTok") && os(context, Os::state).contains("guest=true"));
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

		// photos.dyna: the photos and videos of the phone, for the desk that is signed in now.
		String put = album(context);
		check("two photos and a video are put where the phone keeps its own (" + put + ")", put.startsWith("ok"));
		click(context, "f:address");
		for (int i = 0; i < 24; i++) context.getInput().pressKey(KEY_BACKSPACE);
		type(context, "photos.dyna");
		context.getInput().pressKey(KEY_ENTER);
		boolean there = waitFor(context, 60, mc -> DynaLaptopClient.os() != null && DynaLaptopClient.os().state().contains("title=Photos waiting=false"));
		context.waitTicks(20);
		String shows = door(context);
		check("photos.dyna shows the phone's photos, the newest large (" + os(context, Os::state) + "; " + shows + ")",
				there && os(context, Os::state).contains("guest=true") && shows.startsWith("album=true tab=photos count=" + (put.startsWith("ok") ? "2 at=0 shown=2026-12-28_09.30.00.png" : "")));
		picture(context, "11d5-photos-on-the-laptop");
		context.getInput().pressKey(KEY_DOWN);
		context.waitTicks(10);
		shows = door(context);
		check("the arrow keys go through them (" + shows + ")", !put.startsWith("ok") || shows.startsWith("album=true tab=photos count=2 at=1 shown=2026-12-27_10.00.00.png"));
		picture(context, "11d6-photos-the-next");
		context.getInput().pressKey(KEY_TAB);
		context.waitTicks(30);
		shows = door(context);
		check("the tab key goes to the videos, and the video plays (" + shows + ")", shows.startsWith("album=true tab=videos count=" + (put.startsWith("ok") ? "1 at=0" : "")) && (!put.startsWith("ok") || shows.contains("paused=false") && !shows.endsWith("ms=0")));
		picture(context, "11d7-videos-on-the-laptop");
	}

	/**
	 * Puts two photos and a video where the Pocket Phone keeps its own, before its page lists them:
	 * pictures made here, in the shapes the phone's camera makes. The phone is asked by name.
	 */
	private static String album(ClientGameTestContext context) {
		return context.computeOnClient(mc -> {
			try {
				Object folder = Class.forName("com.dynacrown.pocketphone.client.LaptopDoor").getMethod("folder").invoke(null);
				if (folder == null || String.valueOf(folder).isEmpty()) return "failed: the phone names no folder";
				Path dir = Path.of(String.valueOf(folder));
				Files.createDirectories(dir.resolve("photos"));
				Files.createDirectories(dir.resolve("videos"));
				javax.imageio.ImageIO.write(scene(640, 360, 0), "png", dir.resolve("photos").resolve("2026-12-27_10.00.00.png").toFile());
				javax.imageio.ImageIO.write(scene(360, 640, 1), "png", dir.resolve("photos").resolve("2026-12-28_09.30.00.png").toFile());
				Class<?> clip = Class.forName("com.dynacrown.pocketphone.phone.Clip");
				int w = clip.getField("PW").getInt(null), h = clip.getField("PH").getInt(null);
				List<int[]> frames = new ArrayList<>();
				for (int f = 0; f < 24; f++) {
					java.awt.image.BufferedImage img = scene(w, h, 2 + f);
					frames.add(img.getRGB(0, 0, w, h, null, 0, w));
				}
				Object name = clip.getMethod("save", Path.class, long.class, List.class).invoke(null, dir.resolve("videos"), System.currentTimeMillis(), frames);
				return "ok, video " + name;
			} catch (ReflectiveOperationException | IOException | RuntimeException | LinkageError e) {
				Throwable cause = e.getCause() == null ? e : e.getCause();
				return "failed: " + cause;
			}
		});
	}

	/** A sky, a sun that stands further right from one picture to the next, and ground. */
	private static java.awt.image.BufferedImage scene(int w, int h, int step) {
		java.awt.image.BufferedImage img = new java.awt.image.BufferedImage(w, h, java.awt.image.BufferedImage.TYPE_INT_RGB);
		int horizon = h * 2 / 3, sun = Math.max(6, Math.min(w, h) / 9), sx = w / 6 + step * w / 40, sy = h / 4;
		for (int y = 0; y < h; y++) {
			for (int x = 0; x < w; x++) {
				int c;
				if ((x - sx) * (x - sx) + (y - sy) * (y - sy) < sun * sun) c = 0xFFE066;
				else if (y < horizon) c = 0x4060C0 + (y * 90 / Math.max(1, horizon) << 8) + y * 40 / Math.max(1, horizon);
				else c = ((x / Math.max(1, w / 12) + y / Math.max(1, w / 12)) % 2 == 0) ? 0x4C8A2E : 0x457F29;
				img.setRGB(x, y, c);
			}
		}
		return img;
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
