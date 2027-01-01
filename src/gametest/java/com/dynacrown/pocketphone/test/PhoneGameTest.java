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

	private static String size(ClientGameTestContext context) {
		return context.computeOnClient(mc -> PocketPhoneClient.test("size"));
	}

	/**
	 * The S key: a video call goes on small in the corner while the phone is in the pocket, S
	 * brings it up as large as the window and puts it back, and S makes a game large and small.
	 * The other side of the call is pretended by the phone itself; no second player is here.
	 */
	private void largeAndSmall(ClientGameTestContext context) {
		for (int i = 0; i < 4 && phoneShown(context); i++) {
			context.getInput().pressKey(KEY_ESCAPE);
			context.waitTicks(5);
		}
		KeyMapping fillKey = context.computeOnClient(mc -> {
			for (KeyMapping k : mc.options.keyMappings) if (k.getName().equals(PocketPhoneClient.FILL_KEY)) return k;
			return null;
		});
		String on = fillKey == null ? "none" : fillKey.getDefaultKey().getName();
		String back = context.computeOnClient(mc -> mc.options.keyDown.getDefaultKey().getName());
		check("the key for the large picture is S, the key the game walks backwards with (" + on + ", " + back + ")", fillKey != null && on.endsWith(".s") && on.equals(back));
		if (fillKey == null) return;

		// With no call S is the game's: the phone stays in the pocket.
		context.waitTicks(10);
		context.getInput().pressKey(fillKey);
		context.waitTicks(10);
		check("S with no call leaves the phone in the pocket", !phoneShown(context) && "none".equals(size(context)));
		double before = context.computeOnClient(mc -> mc.player.getX() * 1000 + mc.player.getZ());
		context.getInput().holdKey(fillKey);
		context.waitTicks(12);
		context.getInput().releaseKey(fillKey);
		context.waitTicks(4);
		double after = context.computeOnClient(mc -> mc.player.getX() * 1000 + mc.player.getZ());
		check("S still walks backwards", before != after && !phoneShown(context));

		String call = context.computeOnClient(mc -> PocketPhoneClient.test("video call"));
		context.waitTicks(20);
		int drawn = Integer.parseInt(context.computeOnClient(mc -> PocketPhoneClient.test("pocket drawn")));
		context.waitTicks(20);
		int drawnLater = Integer.parseInt(context.computeOnClient(mc -> PocketPhoneClient.test("pocket drawn")));
		String going = context.computeOnClient(mc -> PocketPhoneClient.test("call"));
		check("a video call goes on in the pocket and is drawn small in the corner (" + call + "; " + going + "; drawn " + drawn + ", then " + drawnLater + ")",
				call.startsWith("ACTIVE") && "pocket".equals(size(context)) && !phoneShown(context) && drawn > 0 && drawnLater > drawn && !going.endsWith(", 0 pictures"));
		picture(context, "14-video-call-in-the-pocket");

		context.getInput().pressKey(fillKey);
		context.waitTicks(10);
		check("S brings the call up as large as the window (" + size(context) + ")", phoneShown(context) && "large".equals(size(context)));
		picture(context, "15-video-call-full-screen");
		report.add("     the call as large as the window: " + pace(context) + "; pictures as textures: " + context.computeOnClient(mc -> PocketPhoneClient.textures()));
		context.getInput().pressKey(fillKey);
		context.waitTicks(12);
		check("S again puts it back in the pocket, the call still on (" + size(context) + ")", !phoneShown(context) && "pocket".equals(size(context)));

		// A key that is held is one press: the phone comes out once and stays out.
		context.getInput().holdKey(fillKey);
		context.waitTicks(30);
		boolean stays = phoneShown(context) && "large".equals(size(context));
		context.getInput().releaseKey(fillKey);
		context.waitTicks(5);
		check("S held down brings it up once and it stays (" + size(context) + ")", stays && phoneShown(context) && "large".equals(size(context)));
		context.getInput().pressKey(KEY_ESCAPE);
		context.waitTicks(12);
		check("Escape puts the large call back in the pocket (" + size(context) + ")", !phoneShown(context) && "pocket".equals(size(context)));

		// Taken out the usual way the call is small, and S makes it large and small with the phone staying out.
		KeyMapping phoneKey = context.computeOnClient(mc -> {
			for (KeyMapping k : mc.options.keyMappings) if (k.getName().equals(PocketPhoneClient.OPEN_KEY)) return k;
			return null;
		});
		if (phoneKey != null) context.getInput().pressKey(phoneKey);
		context.waitTicks(10);
		String first = size(context);
		context.getInput().pressKey(fillKey);
		context.waitTicks(6);
		String second = size(context);
		context.getInput().pressKey(fillKey);
		context.waitTicks(6);
		check("with the phone out, S makes the call large and small again (" + first + ", " + second + ", " + size(context) + ")",
				"small".equals(first) && "large".equals(second) && "small".equals(size(context)) && phoneShown(context));
		picture(context, "16-video-call-small");
		context.computeOnClient(mc -> PocketPhoneClient.test("video call end"));
		context.waitTicks(80);
		check("the call over, there is nothing to make large (" + size(context) + ")", "none".equals(size(context)));

		// A game.
		if (!phoneShown(context) && phoneKey != null) {
			context.getInput().pressKey(phoneKey);
			context.waitTicks(10);
		}
		if ("locked".equals(state(context))) {
			context.getInput().pressKey(KEY_ENTER);
			context.waitTicks(5);
		}
		context.computeOnClient(mc -> PocketPhoneClient.test("game"));
		context.waitTicks(10);
		first = size(context);
		picture(context, "17-game-small");
		context.getInput().pressKey(fillKey);
		context.waitTicks(6);
		second = size(context);
		picture(context, "18-game-full-screen");
		context.getInput().pressKey(fillKey);
		context.waitTicks(6);
		check("S makes a game large and small again (" + first + ", " + second + ", " + size(context) + ")",
				"small".equals(first) && "large".equals(second) && "small".equals(size(context)) && phoneShown(context));
		for (int i = 0; i < 4 && phoneShown(context); i++) {
			context.getInput().pressKey(KEY_ESCAPE);
			context.waitTicks(5);
		}
	}

	private static String pocket(ClientGameTestContext context) {
		return context.computeOnClient(mc -> PocketPhoneClient.test("pocket"));
	}

	private static double place(ClientGameTestContext context) {
		return context.computeOnClient(mc -> mc.player.getX() * 1000 + mc.player.getZ());
	}

	/**
	 * Walking and talking: a call rings in the corner while the phone is in the pocket, Y answers
	 * it, M mutes, U ends it, J starts the voice recorder, and the player walks all the while.
	 * The other side is pretended by the phone itself: no second player is here, and this computer
	 * has no microphone and no loudspeaker.
	 */
	private void walkAndTalk(ClientGameTestContext context) {
		for (int i = 0; i < 4 && phoneShown(context); i++) {
			context.getInput().pressKey(KEY_ESCAPE);
			context.waitTicks(5);
		}
		context.waitTicks(80);
		KeyMapping[] keys = context.computeOnClient(mc -> {
			KeyMapping[] found = new KeyMapping[PocketPhoneClient.POCKET_KEYS.length];
			for (KeyMapping k : mc.options.keyMappings) {
				for (int i = 0; i < found.length; i++) if (k.getName().equals(PocketPhoneClient.POCKET_KEYS[i])) found[i] = k;
			}
			return found;
		});
		String shared = context.computeOnClient(mc -> {
			StringBuilder s = new StringBuilder();
			for (KeyMapping mine : keys) {
				if (mine == null) continue;
				for (KeyMapping k : mc.options.keyMappings) {
					if (k != mine && k.getDefaultKey().equals(mine.getDefaultKey())) s.append(k.getName()).append(' ');
				}
			}
			return s.toString().trim();
		});
		StringBuilder on = new StringBuilder();
		boolean all = true;
		for (KeyMapping k : keys) {
			all &= k != null;
			String name = k == null ? "none" : k.getDefaultKey().getName();
			on.append(name.substring(name.lastIndexOf('.') + 1)).append(' ');
		}
		check("the pocket's keys are Y, U, M and J, and the game has nothing else on them (" + on.toString().trim() + "; shared with: " + (shared.isEmpty() ? "nothing" : shared) + ")",
				all && "y u m j".equals(on.toString().trim()) && shared.isEmpty());
		if (!all) return;
		KeyMapping answer = keys[0], hangUp = keys[1], mute = keys[2], record = keys[3];
		// A step forward, a step back, a step forward: short ones, the test world has cliffs.
		KeyMapping forward = context.computeOnClient(mc -> mc.options.keyUp);
		KeyMapping back = context.computeOnClient(mc -> mc.options.keyDown);

		context.getInput().pressKey(answer);
		context.getInput().pressKey(hangUp);
		context.getInput().pressKey(mute);
		context.waitTicks(6);
		check("with no call Y, U and M do nothing (" + pocket(context) + ")", pocket(context).startsWith("empty, IDLE") && !phoneShown(context));

		// Somebody rings.
		String ring = context.computeOnClient(mc -> PocketPhoneClient.test("voice ring"));
		context.waitTicks(10);
		int drawn = Integer.parseInt(context.computeOnClient(mc -> PocketPhoneClient.test("pocket drawn")));
		double from = place(context);
		context.getInput().holdKey(forward);
		context.waitTicks(6);
		context.getInput().releaseKey(forward);
		context.waitTicks(9);
		int drawnLater = Integer.parseInt(context.computeOnClient(mc -> PocketPhoneClient.test("pocket drawn")));
		check("a call rings in the corner while the phone is in the pocket and the player walks (" + ring + "; " + pocket(context) + "; drawn " + drawn + ", then " + drawnLater + ")",
				ring.startsWith("RINGING") && pocket(context).startsWith("shows, RINGING") && !phoneShown(context) && drawnLater > drawn && from != place(context));
		picture(context, "19-call-rings-while-walking");

		// Y. No server knows this pretended call, so the server's "it is on" is pretended too.
		context.getInput().pressKey(answer);
		context.waitTicks(6);
		String answered = pocket(context);
		String state = context.computeOnClient(mc -> PocketPhoneClient.test("voice on"));
		context.waitTicks(20);
		from = place(context);
		context.getInput().holdKey(back);
		context.waitTicks(6);
		context.getInput().releaseKey(back);
		context.waitTicks(6);
		check("Y answers without taking the phone out, and the call goes on while walking (" + answered + "; " + state + "; " + pocket(context) + ")",
				answered.endsWith("last key Y done") && "ACTIVE".equals(state) && pocket(context).startsWith("shows, ACTIVE,") && !phoneShown(context) && from != place(context));
		picture(context, "20-voice-call-while-walking");

		context.getInput().pressKey(mute);
		context.waitTicks(6);
		String muted = pocket(context);
		context.getInput().pressKey(mute);
		context.waitTicks(6);
		check("M mutes and unmutes (" + muted + "; " + pocket(context) + ")",
				muted.startsWith("shows, ACTIVE muted") && pocket(context).startsWith("shows, ACTIVE,") && !phoneShown(context));

		// A key that is held is one press: held M mutes once and stays muted.
		context.getInput().holdKey(mute);
		context.waitTicks(30);
		String held = pocket(context);
		context.getInput().releaseKey(mute);
		context.waitTicks(4);
		check("M held down mutes once (" + held + ")", held.startsWith("shows, ACTIVE muted") && pocket(context).startsWith("shows, ACTIVE muted"));

		context.getInput().pressKey(hangUp);
		context.waitTicks(6);
		String ended = pocket(context);
		context.waitTicks(90);
		check("U ends the call, and a moment later the corner is empty (" + ended + "; " + pocket(context) + ")",
				ended.contains(" OVER") && ended.endsWith("last key U done") && pocket(context).startsWith("empty, IDLE") && !phoneShown(context));

		// U while it rings says no.
		context.computeOnClient(mc -> PocketPhoneClient.test("voice ring"));
		context.waitTicks(10);
		context.getInput().pressKey(hangUp);
		context.waitTicks(6);
		check("U declines a call that rings (" + pocket(context) + ")", pocket(context).contains(" OVER") && !phoneShown(context));
		context.waitTicks(90);
		String screen = context.computeOnClient(PhoneGameTest::screenName);
		report.add("     the game's screen after the calls: " + screen + "; the player is " + context.computeOnClient(mc -> mc.player.isAlive() ? "alive" : "dead"));

		// The voice recorder. With a microphone it records; without one it says so.
		from = place(context);
		context.getInput().holdKey(forward);
		context.getInput().pressKey(record);
		context.waitTicks(5);
		context.getInput().releaseKey(forward);
		context.waitTicks(9);
		String recording = pocket(context);
		boolean runs = recording.contains(", recording");
		if (runs) picture(context, "21-recording-while-walking");
		context.getInput().pressKey(record);
		context.waitTicks(8);
		check("J reaches the voice recorder with the phone in the pocket, walking (" + recording + "; then " + pocket(context) + ")",
				recording.endsWith("last key J done") && !pocket(context).contains(", recording") && !phoneShown(context) && from != place(context));
		report.add("     " + (runs ? "this computer has a microphone: J recorded while walking and J again stopped it"
				: "this computer has no microphone: J only said so (the recording itself is tried outside the game)"));
	}

	private static String ask(ClientGameTestContext context, String what) {
		return context.computeOnClient(mc -> PocketPhoneClient.test(what));
	}

	/**
	 * A video with the voice, and the minute of an admin. The player of this test world owns it,
	 * so the server has to call them an admin: that is how the look-up of admins is tried in the
	 * real game. This computer has no microphone as a rule; then the camera has to say so and film on.
	 */
	private void filmAndTalk(ClientGameTestContext context, TestSingleplayerContext world) {
		// Out of the video that was just watched, back to the camera. The server looks for its admins once a second.
		for (int i = 0; i < 3 && !"CameraApp".equals(ask(context, "app")); i++) {
			context.getInput().pressKey(KEY_ESCAPE);
			context.waitTicks(6);
		}
		context.waitTicks(30);
		String admin = world.getServer().computeOnServer(server -> {
			List<ServerPlayer> players = server.getPlayerList().getPlayers();
			return players.isEmpty() ? "nobody is here" : PocketPhone.adminState(players.get(0).getUUID());
		});
		String cam = ask(context, "film");
		check("the owner of a single player world is an admin, and the phone is told (the server: " + admin + "; the phone: " + cam + ")",
				admin.endsWith("; admin") && cam.endsWith("; admin, up to 1200"));
		if (!cam.startsWith("idle")) {
			check("the camera is there again after the video (" + cam + ")", false);
			return;
		}
		boolean isAdmin = cam.endsWith("; admin, up to 1200");

		// Filming: M is the microphone, also while it films.
		int keyM = number("KEY_M", 77);
		String began = ask(context, "shutter");
		context.waitTicks(10);
		String first = ask(context, "film");
		boolean mic = first.contains("microphone on");
		check("filming asks for the microphone (" + began + "; " + first + ")", began.equals("filming") && first.startsWith("filming") && first.contains(", with the voice")
				&& (mic || first.contains("microphone none")));
		picture(context, "8c-filming-with-the-voice");
		context.getInput().pressKey(keyM);
		context.waitTicks(6);
		String muted = ask(context, "film");
		picture(context, "8d-filming-muted");
		context.getInput().pressKey(keyM);
		context.waitTicks(6);
		String unmuted = ask(context, "film");
		check("M mutes while filming and lets the microphone go, M again brings the voice back (" + muted + "; " + unmuted + ")",
				muted.startsWith("filming") && muted.contains(", muted, microphone off") && unmuted.startsWith("filming") && unmuted.contains(", with the voice")
						&& unmuted.contains(mic ? "microphone on" : "microphone none"));
		// The button at the top right does what M does.
		tap(context, W - 14, 19);
		String tapped = ask(context, "film");
		tap(context, W - 14, 19);
		check("the microphone's button does the same (" + tapped + "; " + ask(context, "film") + ")", tapped.contains(", muted,") && ask(context, "film").contains(", with the voice"));

		// Past twenty seconds: only an admin's camera films on. The player turns, so there is something to film.
		String at = ask(context, "film");
		for (int i = 0; i < 44 && at.startsWith("filming"); i++) {
			world.getServer().runCommand("execute as @a at @s run tp @s ~ ~ ~ ~9 ~");
			context.waitTicks(10);
			at = ask(context, "film");
		}
		int millis = 0;
		try {
			millis = Integer.parseInt(at.replaceAll("^filming (\\d+) ms.*$", "$1"));
		} catch (NumberFormatException e) {
			// It stopped.
		}
		if (isAdmin) check("an admin's camera films on after twenty seconds (" + at + ")", millis > 20_500);
		else check("a player's camera stops at twenty seconds (" + at + ")", at.startsWith("idle"));
		if (at.startsWith("filming")) ask(context, "shutter");
		context.waitTicks(10);
		String saved = ask(context, "video sound");
		int pictures = 0;
		try {
			pictures = Integer.parseInt(saved.replaceAll("^(\\d+) pictures.*$", "$1"));
		} catch (NumberFormatException e) {
			// No video.
		}
		check("the video is kept" + (mic ? ", with its sound" : ", and without a microphone it has no sound") + " (" + saved + ")",
				pictures > (isAdmin ? 410 : 390) && saved.contains(mic ? "packets of sound" : "no sound"));
		report.add("     " + (mic ? "this computer has a microphone: the video was filmed with it"
				: "this computer has no microphone: the camera said so and filmed on (the voice in a video is tried outside the game)"));

		// The real server takes more than twenty seconds from an admin.
		if (isAdmin) {
			String sent = ask(context, "tok up");
			String tok = ask(context, "tok");
			for (int i = 0; i < 200 && tok.startsWith("SENDING"); i++) {
				context.waitTicks(10);
				tok = ask(context, "tok");
			}
			context.waitTicks(20);
			tok = ask(context, "tok");
			check("the server takes an admin's video of more than twenty seconds (" + sent + "; " + tok + ")",
					sent.equals("sending") && tok.startsWith("DONE") && tok.endsWith("the longest " + pictures + " pictures"));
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

	/** Things lying on the ground within a few blocks of a place. */
	private static int lying(net.minecraft.server.level.ServerLevel level, net.minecraft.core.BlockPos at) {
		return level.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class,
				new net.minecraft.world.phys.AABB(at.getX() - 4, at.getY() - 4, at.getZ() - 4, at.getX() + 5, at.getY() + 5, at.getZ() + 5)).size();
	}

	private static String blockName(net.minecraft.server.level.ServerLevel level, net.minecraft.core.BlockPos at) {
		return net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(level.getBlockState(at).getBlock()).getPath();
	}

	/** A small explosion in the middle of a block: enough to blow a chest or a door away, too small to push the player two blocks off. */
	private static void blast(net.minecraft.server.level.ServerLevel level, net.minecraft.core.BlockPos at) {
		level.explode(null, at.getX() + 0.5, at.getY() + 0.5, at.getZ() + 0.5, 1.0f, net.minecraft.world.level.Level.ExplosionInteraction.TNT);
	}

	/**
	 * What a zombie, a wither and TNT do to the block in front of the player, done at once on the server:
	 * the block after each of them, what it holds, and how many things lie on the ground.
	 */
	private static String assaultChest(TestSingleplayerContext world) {
		return world.getServer().computeOnServer(server -> {
			for (ServerPlayer p : server.getPlayerList().getPlayers()) {
				net.minecraft.server.level.ServerLevel level = (net.minecraft.server.level.ServerLevel) p.level();
				net.minecraft.core.BlockPos at = ahead(p, 0);
				StringBuilder out = new StringBuilder();
				// The way a zombie or an ender dragon takes a block away.
				level.removeBlock(at, false);
				out.append(blockName(level, at)).append(' ');
				// The way a wither or a ravager breaks one.
				level.destroyBlock(at, true);
				out.append(blockName(level, at)).append(' ');
				blast(level, at);
				out.append(blockName(level, at)).append(' ');
				int n = -1;
				if (level.getBlockEntity(at) instanceof net.minecraft.world.Container box) {
					n = 0;
					for (int i = 0; i < box.getContainerSize(); i++) n += box.getItem(i).getCount();
				}
				return out.append(n).append(' ').append(lying(level, at)).toString();
			}
			return "no player";
		});
	}

	/**
	 * The same for the door in front of the player, and what opens a door besides: a villager's hand and
	 * redstone. Then the ground under it is taken away. Says whether it stood open after each of the first two,
	 * the two halves at the end, and how many things lie on the ground.
	 */
	private static String assaultDoor(TestSingleplayerContext world) {
		return world.getServer().computeOnServer(server -> {
			for (ServerPlayer p : server.getPlayerList().getPlayers()) {
				net.minecraft.server.level.ServerLevel level = (net.minecraft.server.level.ServerLevel) p.level();
				net.minecraft.core.BlockPos at = ahead(p, 0);
				net.minecraft.world.level.block.state.properties.BooleanProperty open = net.minecraft.world.level.block.state.properties.BlockStateProperties.OPEN;
				StringBuilder out = new StringBuilder();
				net.minecraft.world.level.block.state.BlockState state = level.getBlockState(at);
				if (!(state.getBlock() instanceof net.minecraft.world.level.block.DoorBlock door)) return "no door";
				// A villager, a piglin: this is the call they make.
				door.setOpen(null, level, state, at, true);
				out.append(level.getBlockState(at).getValue(open) || level.getBlockState(at.above()).getValue(open) ? "open " : "shut ");
				// Redstone next to it.
				level.setBlock(at.west(), net.minecraft.world.level.block.Blocks.REDSTONE_BLOCK.defaultBlockState(), 3);
				out.append(level.getBlockState(at).getValue(open) || level.getBlockState(at.above()).getValue(open) ? "open " : "shut ");
				level.setBlock(at.west(), net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), 3);
				// A zombie on hard, a wither.
				level.removeBlock(at, false);
				level.removeBlock(at.above(), false);
				level.destroyBlock(at, true);
				// The ground it stands on is dug away, and put back.
				net.minecraft.world.level.block.state.BlockState ground = level.getBlockState(at.below());
				level.setBlock(at.below(), net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), 3);
				out.append(blockName(level, at)).append('/').append(blockName(level, at.above())).append(' ');
				level.setBlock(at.below(), ground, 3);
				blast(level, at);
				blast(level, at.above());
				out.append(blockName(level, at)).append('/').append(blockName(level, at.above())).append(' ');
				boolean shut = !level.getBlockState(at).getValue(open) && !level.getBlockState(at.above()).getValue(open);
				return out.append(shut ? "shut " : "open ").append(lying(level, at)).toString();
			}
			return "no player";
		});
	}

	/** The door in front of the player after a piston was set at it: its two halves, things on the ground, and whether the piston came out. */
	private static String doorAndPiston(TestSingleplayerContext world) {
		return world.getServer().computeOnServer(server -> {
			for (ServerPlayer p : server.getPlayerList().getPlayers()) {
				net.minecraft.server.level.ServerLevel level = (net.minecraft.server.level.ServerLevel) p.level();
				net.minecraft.core.BlockPos at = ahead(p, 0);
				net.minecraft.world.level.block.state.BlockState piston = level.getBlockState(at.east());
				boolean out = piston.hasProperty(net.minecraft.world.level.block.state.properties.BlockStateProperties.EXTENDED)
						&& piston.getValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.EXTENDED);
				return blockName(level, at) + "/" + blockName(level, at.above()) + " " + lying(level, at) + " " + blockName(level, at.east()) + (out ? " out" : " in");
			}
			return "no player";
		});
	}

	/** How many things the hopper minecart near the player holds; -1 when there is none. */
	private static int cartHolds(TestSingleplayerContext world) {
		return world.getServer().computeOnServer(server -> {
			for (ServerPlayer p : server.getPlayerList().getPlayers()) {
				net.minecraft.core.BlockPos at = ahead(p, 0);
				for (net.minecraft.world.entity.Entity e : p.level().getEntitiesOfClass(net.minecraft.world.entity.Entity.class,
						new net.minecraft.world.phys.AABB(at.getX() - 3, at.getY() - 4, at.getZ() - 3, at.getX() + 4, at.getY() + 3, at.getZ() + 4))) {
					if (!(e instanceof net.minecraft.world.Container box) || e instanceof ServerPlayer) continue;
					int n = 0;
					for (int i = 0; i < box.getContainerSize(); i++) n += box.getItem(i).getCount();
					return n;
				}
			}
			return -1;
		});
	}

	/** Blows up the block in front of the player and says what stands there afterwards. */
	private static String blastAhead(TestSingleplayerContext world) {
		return world.getServer().computeOnServer(server -> {
			for (ServerPlayer p : server.getPlayerList().getPlayers()) {
				net.minecraft.server.level.ServerLevel level = (net.minecraft.server.level.ServerLevel) p.level();
				blast(level, ahead(p, 0));
				return blockName(level, ahead(p, 0));
			}
			return "no player";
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
		String missing = world.getServer().computeOnServer(server -> PocketPhone.lockGuardsMissing());
		check("every guard of DynaLock is in the game's code (missing: " + (missing.isEmpty() ? "none" : missing) + ")", missing.isEmpty());
		String chest = assaultChest(world);
		check("a zombie, a wither and TNT leave the locked chest standing with what is in it, and nothing drops (" + chest + ")", chest.equals("chest chest chest 3 0"));
		// A hopper on top that would fill it, and a hopper minecart in a hole under it that would empty it.
		world.getServer().runCommand("execute as @a at @s run setblock ~ ~1 ~2 minecraft:hopper[facing=down]");
		world.getServer().runCommand("execute as @a at @s run item replace block ~ ~1 ~2 container.0 with minecraft:dirt 5");
		world.getServer().runCommand("execute as @a at @s run setblock ~ ~-2 ~2 minecraft:stone");
		world.getServer().runCommand("execute as @a at @s run setblock ~ ~-1 ~2 minecraft:air");
		world.getServer().runCommand("execute as @a at @s run summon minecraft:hopper_minecart ~ ~-1 ~2");
		context.waitTicks(40);
		int above = held(world, 1), cart = cartHolds(world);
		check("a hopper on top puts nothing into the locked chest, a hopper minecart under it takes nothing out (" + above + " in the hopper, " + cart + " in the cart, " + held(world, 0) + " in the chest)",
				above == 5 && cart == 0 && held(world, 0) == 3);
		world.getServer().runCommand("kill @e[type=minecraft:hopper_minecart]");
		world.getServer().runCommand("execute as @a at @s run item replace block ~ ~1 ~2 container.0 with minecraft:air");
		world.getServer().runCommand("execute as @a at @s run setblock ~ ~1 ~2 minecraft:air");
		world.getServer().runCommand("kill @e[type=minecraft:item]");
		context.waitTicks(5);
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
		world.getServer().runCommand("kill @e[type=minecraft:item]");
		String stood = assaultDoor(world);
		check("a villager's hand and redstone do not open the locked door; a zombie, digging under it and TNT do not break it (" + stood + ")",
				stood.equals("shut shut oak_door/oak_door oak_door/oak_door shut 0"));
		world.getServer().runCommand("execute as @a at @s run setblock ~1 ~ ~2 minecraft:piston[facing=west]");
		world.getServer().runCommand("execute as @a at @s run setblock ~2 ~ ~2 minecraft:redstone_block");
		context.waitTicks(12);
		String pushed = doorAndPiston(world);
		check("a piston set at the locked door does not come out, and the door stays (" + pushed + ")", pushed.equals("oak_door/oak_door 0 piston in"));
		world.getServer().runCommand("execute as @a at @s run setblock ~2 ~ ~2 minecraft:air");
		world.getServer().runCommand("execute as @a at @s run setblock ~1 ~ ~2 minecraft:air");
		context.waitTicks(5);
		door = doorOpen(context, world);
		check("and it is still shut in the player's own game (" + door + ")", door.equals("shut/shut"));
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
		// The same explosion as before, now that the lock is off: this is what the lock held against.
		String gone = blastAhead(world);
		check("with the lock taken off, the same TNT blows the door away (" + gone + " is left)", gone.equals("air"));
		world.getServer().runCommand("execute as @a at @s run setblock ~ ~ ~2 minecraft:air");
		world.getServer().runCommand("kill @e[type=minecraft:item]");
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

	// ---------------------------------------------------------------- a server that runs plugins

	/** The folder of the Paper server this test plays on; it runs on the same computer. */
	private Path paperDir;
	private int consoleLine;

	/** Types a line into the server's console: it is picked up from a folder the console reads (see ci/paper.sh). */
	private void console(String line) {
		try {
			Path dir = paperDir.resolve("console");
			Files.createDirectories(dir);
			Path tmp = dir.resolve(String.format("%04d.tmp", ++consoleLine));
			Files.writeString(tmp, line + "\n");
			Files.move(tmp, dir.resolve(String.format("%04d.cmd", consoleLine)));
		} catch (IOException e) {
			System.out.println("[phone test] the console could not be reached: " + e);
		}
	}

	/** Whether the server's log has a line with all of these in it. */
	private boolean logged(String... parts) {
		try {
			for (String line : Files.readAllLines(paperDir.resolve("logs").resolve("latest.log"))) {
				boolean all = true;
				for (String part : parts) all &= line.contains(part);
				if (all) return true;
			}
		} catch (IOException | RuntimeException e) {
			// Not yet, then.
		}
		return false;
	}

	private boolean waitLogged(ClientGameTestContext context, int seconds, String... parts) {
		for (int i = 0; i < seconds * 2; i++) {
			if (logged(parts)) return true;
			context.waitTicks(10);
		}
		return logged(parts);
	}

	private static int carried(ClientGameTestContext context, net.minecraft.world.item.Item item) {
		return context.computeOnClient(mc -> {
			int n = 0;
			for (int i = 0; i < mc.player.getInventory().getContainerSize(); i++) {
				net.minecraft.world.item.ItemStack stack = mc.player.getInventory().getItem(i);
				if (stack.getItem() == item) n += stack.getCount();
			}
			return n;
		});
	}

	/** Whether the player's own game sees a light where their head is. */
	private static boolean litHere(ClientGameTestContext context) {
		return context.computeOnClient(mc -> {
			net.minecraft.core.BlockPos head = net.minecraft.core.BlockPos.containing(mc.player.getX(), mc.player.getEyeY(), mc.player.getZ());
			return mc.level.getBlockState(head).getBlock() == net.minecraft.world.level.block.Blocks.LIGHT
					|| mc.level.getBlockState(head.below()).getBlock() == net.minecraft.world.level.block.Blocks.LIGHT;
		});
	}

	/**
	 * The phone on a Paper server that has the plugin Dyna's Core and this mod's jar in its folder
	 * dyna_mod. The game joins it as any player would; nothing of the mod is on the server but what
	 * Dyna's Core runs.
	 */
	private void paperTest(ClientGameTestContext context, String address) {
		try {
			check("the server took the mod in from dyna_mod before anybody joined", logged("Pocket Phone", "is running"));
			check("and made the mod's folder with the folder for DynaTok's videos in it", Files.isDirectory(paperDir.resolve("dynacore").resolve("data").resolve("pocketphone").resolve("dynatok")));

			context.runOnClient(mc -> {
				net.minecraft.client.multiplayer.ServerData data = new net.minecraft.client.multiplayer.ServerData("Paper", address, net.minecraft.client.multiplayer.ServerData.Type.OTHER);
				// Textures the server offers are taken without a question, so that the test can go on.
				data.setResourcePackStatus(net.minecraft.client.multiplayer.ServerData.ServerPackStatus.ENABLED);
				net.minecraft.client.gui.screens.ConnectScreen.startConnecting(new net.minecraft.client.gui.screens.TitleScreen(), mc,
						net.minecraft.client.multiplayer.resolver.ServerAddress.parseString(address), data, false, null);
			});
			boolean in = false;
			for (int i = 0; i < 120 && !in; i++) {
				context.waitTicks(20);
				in = context.computeOnClient(mc -> mc.player != null && mc.level != null);
			}
			check("the game with the mod joins the Paper server (the screen: " + context.computeOnClient(PhoneGameTest::screenName) + ")", in);
			if (!in) {
				picture(context, "paper-0-not-in");
				context.setScreen(() -> new net.minecraft.client.gui.screens.TitleScreen());
				context.waitTicks(5);
				return;
			}
			context.waitTicks(100);
			picture(context, "paper-1-joined");

			String signal = ask(context, "signal");
			for (int i = 0; i < 20 && !signal.startsWith("signal"); i++) {
				context.waitTicks(20);
				signal = ask(context, "signal");
			}
			check("the phone finds its server side on Paper (" + signal + ")", signal.startsWith("signal"));
			for (int i = 0; i < 20 && (signal.contains("OFFLINE") || signal.contains("ASKING")); i++) {
				context.waitTicks(20);
				signal = ask(context, "signal");
			}
			check("the server answers the phone: packets go both ways (" + signal + ")", signal.startsWith("signal") && !signal.contains("OFFLINE") && !signal.contains("ASKING"));

			String item = ask(context, "phone item");
			for (int i = 0; i < 10 && !item.contains("1 dressed"); i++) {
				context.waitTicks(20);
				item = ask(context, "phone item");
			}
			check("the server hands out a phone, as a thing a Paper server can have (" + item + ")", item.startsWith("0 of the mod, 1 dressed"));
			int slot = Integer.parseInt(ask(context, "hold phone"));
			if (slot >= 0) {
				int at = slot;
				context.getInput().pressKey(options -> options.keyHotbarSlots[at]);
				context.waitTicks(5);
			}
			item = ask(context, "phone item");
			check("it is in the hand (" + item + ")", item.endsWith("holding a dressed one"));
			picture(context, "paper-2-phone-in-hand");

			context.getInput().pressKey(options -> options.keyUse);
			context.waitTicks(10);
			check("a right click with it shows the phone", phoneShown(context));
			check("the phone starts locked", "locked".equals(state(context)));
			tap(context, 63, 186);
			check("a click on the lock screen unlocks the phone", "set-up".equals(state(context)));
			context.waitTicks(10);
			context.getInput().typeChars("lava-bucket9");
			context.getInput().pressKey(KEY_TAB);
			context.getInput().typeChars("lava-bucket9");
			context.waitTicks(5);
			picture(context, "paper-3-set-up");
			context.getInput().pressKey(KEY_ENTER);
			context.waitTicks(60);
			check("Dyna Cloud on the Paper server makes the account (" + state(context) + ", " + ask(context, "signal") + ")", "open".equals(state(context)));
			picture(context, "paper-4-home-screen");

			// The torch: a light where the player's head is.
			check("no light at the player before the torch is on", !litHere(context));
			ask(context, "torch on");
			context.waitTicks(20);
			check("the torch lights the world at the player", litHere(context));
			ask(context, "torch off");
			context.waitTicks(20);
			check("the torch off: the light is gone", !litHere(context));

			// The bank takes real emeralds and gives them back.
			console("give @a minecraft:emerald 5");
			for (int i = 0; i < 20 && carried(context, net.minecraft.world.item.Items.EMERALD) != 5; i++) context.waitTicks(10);
			check("the console gives emeralds (" + carried(context, net.minecraft.world.item.Items.EMERALD) + " carried)", carried(context, net.minecraft.world.item.Items.EMERALD) == 5);
			ask(context, "pay in");
			context.waitTicks(30);
			String paid = ask(context, "money");
			int left = carried(context, net.minecraft.world.item.Items.EMERALD);
			check("paying in takes the emeralds out of the inventory (" + paid + ", " + left + " carried)", paid.startsWith("$3 ") && left == 2);
			ask(context, "take out");
			context.waitTicks(30);
			paid = ask(context, "money");
			left = carried(context, net.minecraft.world.item.Items.EMERALD);
			check("taking out gives them back (" + paid + ", " + left + " carried)", paid.startsWith("$0 ") && left == 5);

			// A video goes to DynaTok through the Paper server and comes back in the list.
			tap(context, 77, 195);
			context.waitTicks(30);
			String cam = ask(context, "film");
			if (cam.startsWith("no camera")) {
				check("the camera opens (" + cam + ")", false);
			} else {
				String began = ask(context, "shutter");
				context.waitTicks(70);
				String filmed = ask(context, "film");
				ask(context, "shutter");
				context.waitTicks(30);
				picture(context, "paper-5-filmed");
				String sent = ask(context, "tok up");
				String tok = ask(context, "tok");
				for (int i = 0; i < 120 && tok.startsWith("SENDING"); i++) {
					context.waitTicks(10);
					tok = ask(context, "tok");
				}
				check("a video goes up to DynaTok through the Paper server (" + began + "; " + filmed + "; " + ask(context, "video sound") + "; " + sent + "; " + tok + ")", tok.startsWith("DONE"));
				// What is not money is written down once a minute.
				check("the server keeps the video in the folder dynatok", waitFile(context, 80, paperDir.resolve("dynacore").resolve("data").resolve("pocketphone").resolve("dynatok"), ".ppv"));
			}
			for (int i = 0; i < 5 && phoneShown(context); i++) {
				context.getInput().pressKey(KEY_ESCAPE);
				context.waitTicks(5);
			}
			check("Escape puts the phone away", !phoneShown(context));

			// The phone's own key opens it with nothing in the hand.
			console("clear @a");
			for (int i = 0; i < 20 && !ask(context, "phone item").startsWith("0 of the mod, 0 dressed"); i++) context.waitTicks(10);
			KeyMapping phoneKey = context.computeOnClient(mc -> {
				for (KeyMapping k : mc.options.keyMappings) if (k.getName().equals(PocketPhoneClient.OPEN_KEY)) return k;
				return null;
			});
			if (phoneKey != null) {
				context.getInput().pressKey(phoneKey);
				context.waitTicks(10);
				check("with no phone in the inventory, the phone's key opens it (" + ask(context, "phone item") + ")", phoneShown(context));
				context.getInput().pressKey(KEY_ESCAPE);
				context.waitTicks(5);
				if (phoneShown(context)) {
					context.getInput().pressKey(KEY_ESCAPE);
					context.waitTicks(5);
				}
			} else {
				check("the phone's key is among the game's keys", false);
			}
			context.runOnClient(mc -> mc.player.connection.sendCommand("phone"));
			String back = ask(context, "phone item");
			for (int i = 0; i < 20 && !back.contains("1 dressed"); i++) {
				context.waitTicks(10);
				back = ask(context, "phone item");
			}
			check("/phone gives a lost phone back (" + back + ")", back.contains("1 dressed"));

			// The textures: Dyna's Core offers them, the game downloads them from the server and uses them.
			console("dynacore textures *");
			boolean offered = waitLogged(context, 20, "is offered the mods' textures from");
			check("Dyna's Core offers the mods' textures", offered);
			boolean loaded = waitLogged(context, 90, "has the mods' textures now");
			check("the game downloads them from the server and takes them as a resource pack" + (loaded ? "" : logged("could not download") ? " (the download failed)" : logged("could not use them") ? " (the game refused the pack)" : " (no answer)"), loaded);
			context.waitTicks(60);
			picture(context, "paper-6-textures");

			console("dynacore status");
			check("the console's list names the mod and that one player has it", waitLogged(context, 20, "Pocket Phone", "running; 1 player(s) have it"));
			// What is not money is written down once a minute.
			check("the account is kept in the mod's folder on the server", waitFile(context, 80, paperDir.resolve("dynacore").resolve("data").resolve("pocketphone"), "dynacloud"));
			check("nothing went wrong in the mod on the server", !logged("[Pocket Phone]", "stumbled") && !logged("Pocket Phone does not run"));

			// The way out: the server shows the player the door, and the game goes back to its first screen.
			console("kick @a The test is over");
			boolean out = false;
			for (int i = 0; i < 40 && !out; i++) {
				context.waitTicks(10);
				out = context.computeOnClient(mc -> mc.level == null);
			}
			check("the server shows the player out and the game leaves the world", out && waitLogged(context, 10, "lost connection", "The test is over"));
			context.waitTicks(5);
			context.setScreen(() -> new net.minecraft.client.gui.screens.TitleScreen());
			// The server's textures are taken off again, and the game reads all of its own anew: that is
			// let finish before the game is closed.
			context.waitTicks(400);
		} finally {
			try {
				report.add(failed == 0 ? "all passed" : failed + " failed");
				Files.write(Path.of("paper-test.txt"), report);
			} catch (IOException e) {
				System.out.println("[phone test] the report could not be written: " + e);
			}
		}
		if (failed > 0) throw new AssertionError("The phone failed on the Paper server: " + report);
	}

	/** Waits until a folder has a file whose name contains {@code part}. */
	private static boolean waitFile(ClientGameTestContext context, int seconds, Path dir, String part) {
		for (int i = 0; i <= seconds * 2; i++) {
			try (Stream<Path> files = Files.list(dir)) {
				if (files.anyMatch(f -> f.getFileName().toString().contains(part))) return true;
			} catch (IOException | RuntimeException e) {
				// Not yet, then.
			}
			context.waitTicks(10);
		}
		return false;
	}

	@Override
	public void runTest(ClientGameTestContext context) {
		// On GitHub the same test is run a second time against a Paper server (ci/paper.sh).
		String paper = System.getenv("POCKETPHONE_PAPER");
		if (paper != null && !paper.isBlank()) {
			paperDir = Path.of(System.getenv().getOrDefault("POCKETPHONE_PAPER_DIR", "paper-server")).toAbsolutePath();
			paperTest(context, paper.trim());
			return;
		}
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
			String textures = context.computeOnClient(mc -> PocketPhoneClient.textures());
			int drawn = context.computeOnClient(mc -> PocketPhoneClient.texturesDrawn());
			check("the camera's picture goes to the graphics card whole, as a texture (" + textures + ")", drawn > 0);
			tap(context, 63, 188);
			context.waitTicks(40);
			report.add("     " + context.computeOnClient(mc -> PocketPhoneClient.cameraSizes()) + "; the window is " + context.computeOnClient(mc -> mc.getWindow().getWidth() + "x" + mc.getWindow().getHeight()));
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
			check("a video is upright, four pixels for each one the phone's screen counts, and moves with the player (" + film + ")", film.startsWith("252x448") && fresh >= 10);
			context.waitTicks(10);
			picture(context, "8a-video-full-screen");

			try {
				filmAndTalk(context, world);
			} catch (RuntimeException e) {
				check("the camera's microphone and the admin's minute could be tried (" + e + ")", false);
			}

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

			try {
				largeAndSmall(context);
			} catch (RuntimeException e) {
				check("the key for the large picture could be tried (" + e + ")", false);
			}

			try {
				walkAndTalk(context);
			} catch (RuntimeException e) {
				check("calls and the recorder with the phone in the pocket could be tried (" + e + ")", false);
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
