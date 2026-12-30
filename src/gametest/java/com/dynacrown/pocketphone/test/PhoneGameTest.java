package com.dynacrown.pocketphone.test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

import com.dynacrown.pocketphone.PocketPhone;
import com.dynacrown.pocketphone.client.PocketPhoneClient;

import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;

import com.mojang.blaze3d.platform.InputConstants;

import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.server.level.ServerPlayer;

/**
 * The phone, tried in the real game: a world is entered, the phone must be in the hand, a right
 * click must show it, and it must answer clicks and keys. A picture is kept of every step.
 *
 * <p>Only what all supported versions of the game have in common is used here.
 */
public class PhoneGameTest implements FabricClientGameTest {
	private static final int W = 126, H = 224, BEZEL = 5;
	// The game's own numbers for keys and buttons: they are not the same in every version
	// (26.1 counts as GLFW does, 26.4 as SDL does), and the phone must work with each.
	private static final int KEY_ESCAPE = number("KEY_ESCAPE", 256), KEY_TAB = number("KEY_TAB", 258);
	private static final int KEY_ENTER = number("KEY_RETURN", number("KEY_ENTER", 257));
	private static final int LEFT_BUTTON = number("MOUSE_BUTTON_LEFT", 0), RIGHT_BUTTON = number("MOUSE_BUTTON_RIGHT", 1);

	private static int number(String name, int otherwise) {
		try {
			return InputConstants.class.getField(name).getInt(null);
		} catch (ReflectiveOperationException | RuntimeException e) {
			return otherwise;
		}
	}

	/** How long the game takes for one of its steps (a tick and a picture) just now, as text. */
	private static String pace(ClientGameTestContext context) {
		long began = System.nanoTime();
		context.waitTicks(60);
		return String.format(java.util.Locale.ROOT, "%.1f ms a step", (System.nanoTime() - began) / 60e6);
	}

	private static String state(ClientGameTestContext context) {
		return context.computeOnClient(mc -> PocketPhoneClient.state());
	}

	private final List<String> report = new ArrayList<>();
	private int failed;

	private void check(String what, boolean ok) {
		report.add((ok ? "ok   " : "FAIL ") + what);
		if (!ok) failed++;
		System.out.println("[phone test] " + report.get(report.size() - 1));
	}

	/** The name of the screen the game shows, or "" for none. The place it is kept differs by version. */
	private static String screenName(Minecraft mc) {
		Object screen = null;
		try {
			screen = Minecraft.class.getField("screen").get(mc);
		} catch (ReflectiveOperationException e) {
			try {
				Object gui = Minecraft.class.getField("gui").get(mc);
				screen = gui.getClass().getMethod("screen").invoke(gui);
			} catch (ReflectiveOperationException e2) {
				return "?";
			}
		}
		return screen == null ? "" : screen.getClass().getSimpleName();
	}

	private static boolean phoneShown(ClientGameTestContext context) {
		return "PhoneScreen".equals(context.computeOnClient(PhoneGameTest::screenName));
	}

	/** A click on the phone's display at its own pixel (x, y); a place off the display is beside the phone. */
	private static void tap(ClientGameTestContext context, int x, int y) {
		tap(context, x, y, LEFT_BUTTON);
	}

	private static void tap(ClientGameTestContext context, int x, int y, int button) {
		int[] size = context.computeOnClient(mc -> new int[] {mc.getWindow().getWidth(), mc.getWindow().getHeight()});
		int real = Math.max(1, Math.min((size[1] - 8) / (H + 2 * BEZEL), (size[0] - 8) / (W + 2 * BEZEL)));
		double left = (size[0] - W * real) / 2.0, top = (size[1] - H * real) / 2.0;
		context.getInput().setCursorPos(left + (x + 0.5) * real, top + (y + 0.5) * real);
		context.waitTicks(2);
		context.getInput().pressMouse(button);
		context.waitTicks(8);
	}

	private static void picture(ClientGameTestContext context, String name) {
		try {
			context.takeScreenshot(name);
		} catch (RuntimeException | Error e) {
			System.out.println("[phone test] no picture " + name + ": " + e);
		}
	}

	private static int photos() {
		try (Stream<Path> files = Files.list(Path.of("pocketphone", "photos"))) {
			return (int) files.filter(p -> p.toString().endsWith(".png")).count();
		} catch (IOException e) {
			return 0;
		}
	}

	private static int emeralds(TestSingleplayerContext world) {
		return world.getServer().computeOnServer(server -> {
			int n = 0;
			for (ServerPlayer p : server.getPlayerList().getPlayers()) {
				for (int i = 0; i < p.getInventory().getContainerSize(); i++) {
					net.minecraft.world.item.ItemStack stack = p.getInventory().getItem(i);
					if (stack.getItem() == net.minecraft.world.item.Items.EMERALD) n += stack.getCount();
				}
			}
			return n;
		});
	}

	/** True when a light block stands where the player's head is. */
	private static boolean lit(TestSingleplayerContext world) {
		return world.getServer().computeOnServer(server -> {
			for (ServerPlayer p : server.getPlayerList().getPlayers()) {
				net.minecraft.core.BlockPos head = net.minecraft.core.BlockPos.containing(p.getX(), p.getEyeY(), p.getZ());
				if (p.level().getBlockState(head).getBlock() == net.minecraft.world.level.block.Blocks.LIGHT) return true;
			}
			return false;
		});
	}

	/** Light blocks within a few blocks of the player. */
	private static int lights(TestSingleplayerContext world) {
		return world.getServer().computeOnServer(server -> {
			int n = 0;
			for (ServerPlayer p : server.getPlayerList().getPlayers()) {
				net.minecraft.core.BlockPos at = p.blockPosition();
				for (net.minecraft.core.BlockPos pos : net.minecraft.core.BlockPos.betweenClosed(at.offset(-6, -3, -6), at.offset(6, 4, 6))) {
					if (p.level().getBlockState(pos).getBlock() == net.minecraft.world.level.block.Blocks.LIGHT) n++;
				}
			}
			return n;
		});
	}

	/** The block two steps in front of the player (to the south), {@code up} blocks above the feet. */
	private static net.minecraft.core.BlockPos ahead(ServerPlayer p, int up) {
		return net.minecraft.core.BlockPos.containing(p.getX(), p.getY() + up, p.getZ() + 2);
	}

	/** The name of the block in front of the player, as the server has it. */
	private static String blockAhead(TestSingleplayerContext world, int up) {
		return world.getServer().computeOnServer(server -> {
			for (ServerPlayer p : server.getPlayerList().getPlayers()) {
				return net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(p.level().getBlockState(ahead(p, up)).getBlock()).getPath();
			}
			return "";
		});
	}

	/** Whether the door in front of the player stands open: on the server, then in the player's own game. "?" for no door. */
	private static String doorOpen(ClientGameTestContext context, TestSingleplayerContext world) {
		String server = world.getServer().computeOnServer(s -> {
			for (ServerPlayer p : s.getPlayerList().getPlayers()) {
				net.minecraft.world.level.block.state.BlockState state = p.level().getBlockState(ahead(p, 0));
				if (!state.hasProperty(net.minecraft.world.level.block.state.properties.BlockStateProperties.OPEN)) return "?";
				return state.getValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.OPEN) ? "open" : "shut";
			}
			return "?";
		});
		String client = context.computeOnClient(mc -> {
			net.minecraft.core.BlockPos at = net.minecraft.core.BlockPos.containing(mc.player.getX(), mc.player.getY(), mc.player.getZ() + 2);
			String both = "";
			for (int up = 0; up < 2; up++) {
				net.minecraft.world.level.block.state.BlockState state = mc.level.getBlockState(at.above(up));
				if (!state.hasProperty(net.minecraft.world.level.block.state.properties.BlockStateProperties.OPEN)) return "?";
				both += state.getValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.OPEN) ? "open" : "shut";
			}
			return both.equals("openopen") ? "open" : both.equals("shutshut") ? "shut" : both;
		});
		return server + "/" + client;
	}

	/** How many things lie in the chest, hopper or the like {@code up} blocks above the feet in front of the player; -1 when nothing there holds things. */
	private static int held(TestSingleplayerContext world, int up) {
		return world.getServer().computeOnServer(server -> {
			for (ServerPlayer p : server.getPlayerList().getPlayers()) {
				if (!(p.level().getBlockEntity(ahead(p, up)) instanceof net.minecraft.world.Container box)) return -1;
				int n = 0;
				for (int i = 0; i < box.getContainerSize(); i++) n += box.getItem(i).getCount();
				return n;
			}
			return -1;
		});
	}

	private static int[] serverCounts(TestSingleplayerContext world) {
		return world.getServer().computeOnServer(server -> PocketPhone.serverCounts());
	}

	private static String phone(ClientGameTestContext context, String what) {
		return context.computeOnClient(mc -> PocketPhoneClient.test(what));
	}

	/** Crouches and right clicks: DynaLock's gesture. */
	private static void crouchClick(ClientGameTestContext context) {
		context.getInput().holdKey(options -> options.keyShift);
		context.waitTicks(6);
		context.getInput().pressKey(options -> options.keyUse);
		context.waitTicks(10);
		context.getInput().releaseKey(options -> options.keyShift);
		context.waitTicks(6);
	}

	/** Waits, by the clock on the wall, until the game shows no screen; gives up after {@code seconds}. */
	private static boolean screenGoes(ClientGameTestContext context, int seconds) {
		long until = System.currentTimeMillis() + seconds * 1000L;
		while (System.currentTimeMillis() < until) {
			if (context.computeOnClient(PhoneGameTest::screenName).isEmpty()) return true;
			context.waitTicks(5);
		}
		return context.computeOnClient(PhoneGameTest::screenName).isEmpty();
	}

	/** Music, the recorder, a stream and DynaLock, in the real game. The phone is away and signed in when this begins. */
	private void newerApps(ClientGameTestContext context, TestSingleplayerContext world) {
		// A floor of its own high up, so that nothing of the land is in the way; the player looks south and down.
		world.getServer().runCommand("execute as @a at @s run fill ~-2 200 ~-2 ~2 200 ~4 minecraft:stone");
		world.getServer().runCommand("execute as @a at @s align xyz run tp @s ~0.5 201 ~0.5 0 35");
		context.waitTicks(20);
		world.getServer().runCommand("execute as @a at @s run setblock ~ ~ ~2 minecraft:chest");
		world.getServer().runCommand("execute as @a at @s run item replace block ~ ~ ~2 container.0 with minecraft:diamond 3");
		context.waitTicks(10);
		boolean inHand = context.computeOnClient(mc -> mc.player.getMainHandItem().getItem() == PocketPhone.PHONE);
		String aimed = context.computeOnClient(mc -> mc.hitResult instanceof net.minecraft.world.phys.BlockHitResult hit ? hit.getBlockPos().toShortString() + " " + hit.getType() : String.valueOf(mc.hitResult));
		report.add("     DynaLock: a " + blockAhead(world, 0) + " in front of the player, the phone " + (inHand ? "in the hand" : "NOT in the hand") + ", looking at " + aimed);

		// The chest: locked by crouch and right click, shut to its owner, open for ten seconds from the phone, shut again.
		crouchClick(context);
		int[] counts = serverCounts(world);
		String mine = phone(context, "locks");
		check("crouch and right click with the phone locks the chest (the server has " + counts[0] + " locks, the phone: " + mine + ")", counts[0] == 1 && mine.startsWith("1 ") && mine.endsWith("(locked)"));
		check("and the phone stays in the pocket for it", !phoneShown(context));
		picture(context, "10-chest-locked");
		context.getInput().pressKey(options -> options.keyUse);
		context.waitTicks(10);
		String shown = context.computeOnClient(PhoneGameTest::screenName);
		check("a right click does not open the locked chest, for its owner neither (the game shows: " + (shown.isEmpty() ? "nothing" : shown) + ")", shown.isEmpty());
		boolean broke = world.getServer().computeOnServer(server -> {
			for (ServerPlayer p : server.getPlayerList().getPlayers()) return p.gameMode.destroyBlock(ahead(p, 0));
			return false;
		});
		check("the locked chest cannot be broken", !broke && "chest".equals(blockAhead(world, 0)));
		world.getServer().runCommand("execute as @a at @s run setblock ~ ~-1 ~2 minecraft:hopper");
		context.waitTicks(60);
		int below = held(world, -1);
		check("a hopper under the locked chest takes nothing out of it (" + below + " in the hopper, " + held(world, 0) + " in the chest)", below == 0 && held(world, 0) == 3);

		phone(context, "lock open");
		context.waitTicks(10);
		mine = phone(context, "locks");
		context.getInput().pressKey(options -> options.keyUse);
		context.waitTicks(10);
		shown = context.computeOnClient(PhoneGameTest::screenName);
		check("opened from the phone, the chest opens (the phone: " + mine + ", the game shows: " + (shown.isEmpty() ? "nothing" : shown) + ")", mine.endsWith("(open)") && shown.contains("Container"));
		picture(context, "11-chest-open-for-ten-seconds");
		boolean closed = screenGoes(context, 20);
		context.waitTicks(5);
		mine = phone(context, "locks");
		check("after ten seconds the chest is shut in the player's face and locked again (the phone: " + mine + ")", closed && mine.endsWith("(locked)"));

		// The lock is taken off: now the hopper may have what is in the chest.
		phone(context, "lock remove");
		context.waitTicks(60);
		counts = serverCounts(world);
		below = held(world, -1);
		check("the lock taken off in the phone is gone from the server (" + counts[0] + " locks), and the hopper takes from the chest again (" + below + " in the hopper)", counts[0] == 0 && below > 0);
		world.getServer().runCommand("execute as @a at @s run setblock ~ ~ ~2 minecraft:air");
		world.getServer().runCommand("execute as @a at @s run setblock ~ ~-1 ~2 minecraft:stone");
		world.getServer().runCommand("kill @e[type=minecraft:item]");

		// The door: the player looks at its upper half, the lock is kept for the lower one.
		world.getServer().runCommand("execute as @a at @s run setblock ~ ~ ~2 minecraft:oak_door[half=lower]");
		world.getServer().runCommand("execute as @a at @s run setblock ~ ~1 ~2 minecraft:oak_door[half=upper]");
		world.getServer().runCommand("execute as @a at @s run tp @s ~ ~ ~ 0 10");
		context.waitTicks(20);
		report.add("     DynaLock: a " + blockAhead(world, 0) + " in front of the player, " + doorOpen(context, world));
		crouchClick(context);
		counts = serverCounts(world);
		mine = phone(context, "locks");
		check("crouch and right click locks the door (the server has " + counts[0] + " locks, the phone: " + mine + ")", counts[0] == 1 && mine.startsWith("1 ") && mine.endsWith("(locked)"));
		context.getInput().pressKey(options -> options.keyUse);
		context.waitTicks(10);
		String door = doorOpen(context, world);
		check("a right click does not open the locked door, and the player's game shows it shut as well (" + door + ")", door.equals("shut/shut"));
		phone(context, "lock open");
		context.waitTicks(10);
		door = doorOpen(context, world);
		check("opened from the phone, the door swings open by itself (" + door + ")", door.equals("open/open"));
		picture(context, "12-door-open-from-the-phone");
		long until = System.currentTimeMillis() + 20_000;
		while (System.currentTimeMillis() < until && !doorOpen(context, world).equals("shut/shut")) context.waitTicks(5);
		door = doorOpen(context, world);
		check("after ten seconds it swings shut and is locked again (" + door + ")", door.equals("shut/shut"));

		// The same gesture on a lock of one's own takes the phone out at that lock.
		crouchClick(context);
		check("crouch and right click on one's own lock takes the phone out", phoneShown(context));
		context.getInput().pressKey(KEY_ENTER);
		context.waitTicks(10);
		String app = phone(context, "app");
		check("at that lock's page (the phone shows: " + app + ")", "LockItemApp".equals(app));
		picture(context, "13-dynalock-in-the-phone");
		for (int i = 0; i < 6 && phoneShown(context); i++) {
			context.getInput().pressKey(KEY_ESCAPE);
			context.waitTicks(5);
		}
		phone(context, "lock remove");
		context.waitTicks(10);
		world.getServer().runCommand("execute as @a at @s run setblock ~ ~ ~2 minecraft:air");
		context.waitTicks(5);

		// Music: one of the game's own .ogg sounds is put in the phone's music folder and played.
		String copied = context.computeOnClient(mc -> {
			try {
				Path dir = Path.of("pocketphone", "music");
				Files.createDirectories(dir);
				for (String name : new String[] {"sounds/random/levelup.ogg", "sounds/random/click.ogg"}) {
					java.util.Optional<net.minecraft.server.packs.resources.Resource> found = mc.getResourceManager().getResource(net.minecraft.resources.Identifier.withDefaultNamespace(name));
					if (found.isEmpty()) continue;
					try (java.io.InputStream in = found.get().open()) {
						Files.copy(in, dir.resolve("Game sound.ogg"), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
					}
					return name;
				}
				return "";
			} catch (IOException | RuntimeException e) {
				return "failed: " + e;
			}
		});
		if (copied.isEmpty() || copied.startsWith("failed")) {
			report.add("     Music: the game gave no .ogg file to try (" + copied + "): playing one was not tried");
		} else {
			String found = phone(context, "music");
			String song = "";
			for (int i = 0; i < 40; i++) {
				context.waitTicks(5);
				song = phone(context, "song");
				if (!song.contains("LOADING")) break;
			}
			long ms = 0;
			try {
				ms = Long.parseLong(song.replaceAll(".*, (\\d+) ms long.*", "$1"));
			} catch (NumberFormatException e) {
				// Nothing was read.
			}
			check("Music finds an .ogg file in its folder and reads it (" + copied + ": " + found + "; " + song + ")", song.startsWith("Game sound, READY") && ms > 0);
			phone(context, "music stop");
		}

		// The recorder: this computer may have no microphone, and then it has to say so.
		String rec = phone(context, "record");
		context.waitTicks(20);
		if (rec.equals("recording")) {
			String kept = phone(context, "record stop");
			check("the recorder records and keeps the take (" + kept + ")", kept.equals("kept"));
		} else {
			check("the recorder says why it does not record (" + rec + ")", rec.equals("No microphone found"));
		}

		// A stream: started and ended, as the server sees it.
		String asked = phone(context, "live on");
		context.waitTicks(30);
		String live = phone(context, "live");
		counts = serverCounts(world);
		check("Go live starts a stream on the server (" + asked + "; the phone: " + live + "; the server has " + counts[1] + ")", live.startsWith("live") && counts[1] == 1);
		phone(context, "live off");
		context.waitTicks(30);
		live = phone(context, "live");
		counts = serverCounts(world);
		check("and ending it takes it off again (the phone: " + live + "; the server has " + counts[1] + ")", live.startsWith("not live") && counts[1] == 0);
	}

	@Override
	public void runTest(ClientGameTestContext context) {
		try (TestSingleplayerContext world = context.worldBuilder().create()) {
			context.waitFor(mc -> mc.player != null && mc.level != null);
			context.waitTicks(100);

			boolean given = world.getServer().computeOnServer(server -> {
				for (ServerPlayer p : server.getPlayerList().getPlayers()) {
					if (p.getInventory().contains(stack -> stack.getItem() == PocketPhone.PHONE)) return true;
				}
				return false;
			});
			check("the phone is in the inventory on entering the world", given);
			boolean inHand = context.computeOnClient(mc -> mc.player.getMainHandItem().getItem() == PocketPhone.PHONE);
			check("the phone is in the hand", inHand);
			picture(context, "1-entered-the-world");

			report.add("     the game without the phone: " + pace(context));
			report.add("     the game's numbers: Escape " + KEY_ESCAPE + ", Enter " + KEY_ENTER + ", Tab " + KEY_TAB + ", left button " + LEFT_BUTTON + ", right button " + RIGHT_BUTTON);

			context.getInput().pressKey(options -> options.keyUse);
			context.waitTicks(10);
			check("a right click shows the phone", phoneShown(context));
			check("the phone starts locked", "locked".equals(state(context)));
			picture(context, "2-right-click-lock-screen");
			context.computeOnClient(mc -> PocketPhoneClient.drawing());
			String lockPace = pace(context);
			report.add("     the lock screen: " + lockPace + "; the phone's own part " + context.computeOnClient(mc -> PocketPhoneClient.drawing()));

			// Every way out of the lock screen, then the way on.
			context.getInput().pressKey(KEY_ESCAPE);
			context.waitTicks(5);
			check("Escape on the lock screen puts the phone away", !phoneShown(context));
			context.getInput().pressKey(options -> options.keyUse);
			context.waitTicks(10);
			tap(context, -40, 100, LEFT_BUTTON);
			check("a click beside the phone puts it away", !phoneShown(context));
			context.getInput().pressKey(options -> options.keyUse);
			context.waitTicks(10);
			tap(context, 63, 186, RIGHT_BUTTON);
			check("the right button does not unlock the phone", "locked".equals(state(context)));
			tap(context, 63, 186);
			check("a click on the lock screen unlocks the phone", "set-up".equals(state(context)));

			// Typing. The game hands out text only while it is asked to; the phone has to have asked.
			context.waitTicks(10);
			String textInput = context.computeOnClient(mc -> PocketPhoneClient.textInput());
			check("the game hands out text while the phone is shown (it says: " + textInput + ")", !"off".equals(textInput));
			// Keys alone, as on a computer where the text does not come: the phone makes the letters itself.
			boolean fromKeys = context.computeOnClient(mc -> PocketPhoneClient.lettersFromKeys());
			int keyL = number("KEY_L", -1), keyA = number("KEY_A", -1), key9 = number("KEY_9", -1), back = number("KEY_BACKSPACE", -1);
			if (keyL >= 0 && keyA >= 0 && key9 >= 0 && back >= 0) {
				context.getInput().pressKey(keyL);
				context.getInput().pressKey(keyA);
				context.getInput().pressKey(key9);
				context.waitTicks(10);
				String made = context.computeOnClient(mc -> PocketPhoneClient.typedText());
				if (fromKeys) check("keys alone type letters when the game's text does not come (typed: " + made + ")", "la9".equals(made));
				else check("this version sends text with every key; none is made up (typed: " + made + ")", "".equals(made));
				for (int i = 0; i < 3; i++) context.getInput().pressKey(back);
				context.waitTicks(3);
				check("Backspace takes letters away", "".equals(context.computeOnClient(mc -> PocketPhoneClient.typedText())));
			} else {
				report.add("     the game has no numbers for the keys L, A, 9 and Backspace: typing by keys was not tried");
			}

			// A new phone asks for a Dyna Cloud password first; the world's own server keeps the account.
			context.getInput().typeChars("lava-bucket9");
			check("text from the game is typed once", "lava-bucket9".equals(context.computeOnClient(mc -> PocketPhoneClient.typedText())));
			context.getInput().pressKey(KEY_TAB);
			context.getInput().typeChars("lava-bucket9");
			context.waitTicks(5);
			picture(context, "3-set-up");
			context.getInput().pressKey(KEY_ENTER);
			context.waitTicks(40);
			check("Tab and Enter work on the set-up page", "open".equals(state(context)));
			picture(context, "4-home-screen");
			context.computeOnClient(mc -> PocketPhoneClient.drawing());
			String homePace = pace(context);
			report.add("     the home screen: " + homePace + "; the phone's own part " + context.computeOnClient(mc -> PocketPhoneClient.drawing()));

			tap(context, 62, 144);
			context.waitTicks(10);
			picture(context, "5-settings");
			context.getInput().scroll(-3);
			context.waitTicks(15);
			picture(context, "6-settings-scrolled");

			context.getInput().pressKey(KEY_ESCAPE);
			context.waitTicks(5);
			check("Escape inside an app keeps the phone open", phoneShown(context));

			int before = photos();
			tap(context, 77, 195);
			context.waitTicks(10);
			picture(context, "7-camera");
			context.waitTicks(20);
			int[] seen = context.computeOnClient(mc -> PocketPhoneClient.cameraCounts());
			check("the game shows the camera its picture before the phone is drawn over it (" + seen[1] + " times)", seen[1] > 0);
			check("the camera looks at the world while the phone is shown (" + seen[0] + " pictures in a second)", seen[0] >= 5);
			report.add("     the camera, full screen: " + pace(context) + "; the phone's own part " + context.computeOnClient(mc -> PocketPhoneClient.drawing()));
			tap(context, 63, 188);
			context.waitTicks(40);
			check("the camera keeps a photo", photos() == before + 1);
			check("the phone stays in the hand for the photo", phoneShown(context));
			picture(context, "8-after-the-photo");

			// A video: the player turns while it films, so every picture has to be another one.
			tap(context, 86, 160);
			context.waitTicks(5);
			tap(context, 63, 188);
			for (int i = 0; i < 30; i++) {
				world.getServer().runCommand("execute as @a at @s run tp @s ~ ~ ~ ~6 ~");
				context.waitTicks(1);
			}
			tap(context, 63, 188);
			context.waitTicks(10);
			String film = context.computeOnClient(mc -> PocketPhoneClient.test("video"));
			report.add("     the video: " + film);
			int fresh = 0;
			try {
				fresh = Integer.parseInt(film.replaceAll(".*pictures, (\\d+) of them new", "$1"));
			} catch (NumberFormatException e) {
				// No video.
			}
			check("a video is upright and moves with the player (" + film + ")", film.startsWith("126x224") && fresh >= 10);
			context.waitTicks(10);
			picture(context, "8a-video-full-screen");

			// The shop draws the game's own pictures of the things in the inventory.
			world.getServer().runCommand("give @a minecraft:emerald 5");
			world.getServer().runCommand("give @a minecraft:diamond_sword 1");
			context.waitTicks(10);
			context.computeOnClient(mc -> PocketPhoneClient.test("shop"));
			context.waitTicks(15);
			picture(context, "8b-shop-sell");
			check("the shop shows without the phone going away", phoneShown(context));

			// The bank takes real emeralds and gives them back.
			context.computeOnClient(mc -> PocketPhoneClient.test("pay in"));
			context.waitTicks(15);
			String paid = context.computeOnClient(mc -> PocketPhoneClient.test("money"));
			int left = emeralds(world);
			check("paying in takes the emeralds out of the inventory (" + paid + ", " + left + " carried)", paid.startsWith("$3 ") && left == 2);
			context.computeOnClient(mc -> PocketPhoneClient.test("take out"));
			context.waitTicks(15);
			paid = context.computeOnClient(mc -> PocketPhoneClient.test("money"));
			left = emeralds(world);
			check("taking out gives them back (" + paid + ", " + left + " carried)", paid.startsWith("$0 ") && left == 5);

			// The torch: a light where the player's head is, for as long as it is on.
			check("no light at the player before the torch is on", !lit(world));
			context.computeOnClient(mc -> PocketPhoneClient.test("torch on"));
			context.waitTicks(10);
			check("the torch lights the world at the player", lit(world));
			world.getServer().runCommand("execute as @a at @s run tp @s ~3 ~ ~");
			context.waitTicks(10);
			check("the light comes along when the player moves", lit(world));
			check("and leaves no light behind", lights(world) == 1);
			context.computeOnClient(mc -> PocketPhoneClient.test("torch off"));
			context.waitTicks(10);
			check("the torch off: the light is gone", !lit(world) && lights(world) == 0);

			for (int i = 0; i < 4 && phoneShown(context); i++) {
				context.getInput().pressKey(KEY_ESCAPE);
				context.waitTicks(5);
			}
			check("Escape puts the phone away", !phoneShown(context));
			context.waitTicks(3);
			String textAfter = context.computeOnClient(mc -> PocketPhoneClient.textInput());
			check("the game stops handing out text when the phone is away (it says: " + textAfter + ")", !"on".equals(textAfter));

			// The phone's own key, as the game's controls have it; no other key of the game may be the same one.
			List<String> keys = context.computeOnClient(mc -> {
				List<String> all = new ArrayList<>();
				for (KeyMapping k : mc.options.keyMappings) all.add(k.getName() + "=" + k.getDefaultKey().getName());
				return all;
			});
			String mine = "";
			for (String k : keys) if (k.startsWith(PocketPhoneClient.OPEN_KEY + "=")) mine = k.substring(k.indexOf('=') + 1);
			List<String> shared = new ArrayList<>();
			for (String k : keys) if (!mine.isEmpty() && k.endsWith("=" + mine) && !k.startsWith(PocketPhoneClient.OPEN_KEY + "=")) shared.add(k);
			report.add("     the phone's key: " + mine + "; the game's keys: " + String.join(" ", keys));
			check("the phone has a key of its own" + (shared.isEmpty() ? "" : " (shared with " + shared + ")"), !mine.isEmpty() && !mine.endsWith("unknown") && shared.isEmpty());
			KeyMapping phoneKey = context.computeOnClient(mc -> {
				for (KeyMapping k : mc.options.keyMappings) if (k.getName().equals(PocketPhoneClient.OPEN_KEY)) return k;
				return null;
			});
			if (phoneKey != null) context.getInput().pressKey(phoneKey);
			context.waitTicks(10);
			check("its key shows the phone", phoneShown(context));
			picture(context, "9-opened-with-the-key");
			context.getInput().pressKey(KEY_ENTER);
			context.waitTicks(5);
			check("a key unlocks the phone as well", "open".equals(state(context)));
			for (int i = 0; i < 4 && phoneShown(context); i++) {
				context.getInput().pressKey(KEY_ESCAPE);
				context.waitTicks(5);
			}

			try {
				newerApps(context, world);
			} catch (RuntimeException e) {
				check("Music, the recorder, a stream and DynaLock could be tried (" + e + ")", false);
			}

			world.getServer().runCommand("clear @a");
			context.waitTicks(10);
			world.getServer().runCommand("execute as @a run phone");
			context.waitTicks(10);
			boolean again = world.getServer().computeOnServer(server -> {
				for (ServerPlayer p : server.getPlayerList().getPlayers()) {
					if (p.getInventory().contains(stack -> stack.getItem() == PocketPhone.PHONE)) return true;
				}
				return false;
			});
			check("/phone gives a lost phone back", again);
		} finally {
			try {
				report.add(failed == 0 ? "all passed" : failed + " failed");
				Files.write(Path.of("phone-test.txt"), report);
			} catch (IOException e) {
				System.out.println("[phone test] the report could not be written: " + e);
			}
		}
		if (failed > 0) throw new AssertionError("The phone failed in the game: " + report);
	}
}
