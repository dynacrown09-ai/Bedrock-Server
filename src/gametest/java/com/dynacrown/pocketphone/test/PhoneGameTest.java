package com.dynacrown.pocketphone.test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

import com.dynacrown.pocketphone.PocketPhone;

import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;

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
	private static final int KEY_ESCAPE = 256, KEY_O = 79;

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

	/** A click on the phone's display at its own pixel (x, y). */
	private static void tap(ClientGameTestContext context, int x, int y) {
		int[] size = context.computeOnClient(mc -> new int[] {mc.getWindow().getWidth(), mc.getWindow().getHeight()});
		int real = Math.max(1, Math.min((size[1] - 8) / (H + 2 * BEZEL), (size[0] - 8) / (W + 2 * BEZEL)));
		double left = (size[0] - W * real) / 2.0, top = (size[1] - H * real) / 2.0;
		context.getInput().setCursorPos(left + (x + 0.5) * real, top + (y + 0.5) * real);
		context.waitTicks(2);
		context.getInput().pressMouse(0);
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

			context.getInput().pressKey(options -> options.keyUse);
			context.waitTicks(10);
			check("a right click shows the phone", phoneShown(context));
			picture(context, "2-right-click-lock-screen");

			// A new phone asks for a Dyna Cloud password first; the world's own server keeps the account.
			tap(context, 63, 186);
			context.waitTicks(10);
			context.getInput().typeChars("lava-bucket9");
			tap(context, 62, 149);
			context.getInput().typeChars("lava-bucket9");
			context.waitTicks(5);
			picture(context, "3-set-up");
			tap(context, 62, 179);
			context.waitTicks(40);
			picture(context, "4-home-screen");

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
			tap(context, 63, 180);
			context.waitTicks(60);
			check("the camera keeps a photo", photos() == before + 1);
			check("the phone is back after the photo", phoneShown(context));
			picture(context, "8-after-the-photo");

			for (int i = 0; i < 4 && phoneShown(context); i++) {
				context.getInput().pressKey(KEY_ESCAPE);
				context.waitTicks(5);
			}
			check("Escape puts the phone away", !phoneShown(context));

			context.getInput().pressKey(KEY_O);
			context.waitTicks(10);
			check("the key O shows the phone", phoneShown(context));
			picture(context, "9-opened-with-the-key");
			for (int i = 0; i < 4 && phoneShown(context); i++) {
				context.getInput().pressKey(KEY_ESCAPE);
				context.waitTicks(5);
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
