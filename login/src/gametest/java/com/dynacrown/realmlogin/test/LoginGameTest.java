package com.dynacrown.realmlogin.test;

import java.io.IOException;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;

import com.dynacrown.realmlogin.Guard;
import com.dynacrown.realmlogin.RealmLogin;
import com.dynacrown.realmlogin.client.RealmLoginClient;
import com.dynacrown.realmlogin.ui.LoginForm;

import com.mojang.blaze3d.platform.InputConstants;

import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;

import net.minecraft.client.Minecraft;
import net.minecraft.server.level.ServerPlayer;

/**
 * The sign-in, tried in the real game: a world is entered, the screen must come up and stay up,
 * the server must take nothing from the player, and a password must open the gate. A picture is
 * kept of every step.
 *
 * <p>Only what all supported versions of the game have in common is used here.
 */
public class LoginGameTest implements FabricClientGameTest {
	private static final String GOOD = "lava-bucket9";
	// The game's own numbers for keys and buttons: they are not the same in every version.
	private static final int KEY_ESCAPE = number("KEY_ESCAPE", 256), KEY_TAB = number("KEY_TAB", 258), KEY_BACKSPACE = number("KEY_BACKSPACE", 259);
	private static final int KEY_ENTER = number("KEY_RETURN", number("KEY_ENTER", 257));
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
		System.out.println("[sign-in test] " + report.get(report.size() - 1));
	}

	private void note(String what) {
		report.add("     " + what);
		System.out.println("[sign-in test] " + what);
	}

	private static void picture(ClientGameTestContext context, String name) {
		try {
			context.takeScreenshot(name);
		} catch (RuntimeException | Error e) {
			System.out.println("[sign-in test] no picture " + name + ": " + e);
		}
	}

	private static boolean showing(ClientGameTestContext context) {
		return context.computeOnClient(RealmLoginClient::showing);
	}

	/** Waits, at most so many ticks, for something to be so on the player's side. */
	private static boolean waitFor(ClientGameTestContext context, int ticks, Predicate<Minecraft> what) {
		for (int i = 0; i < ticks; i++) {
			if (context.computeOnClient(what::test)) return true;
			context.waitTicks(1);
		}
		return context.computeOnClient(what::test);
	}

	private static boolean held(TestSingleplayerContext world) {
		return world.getServer().computeOnServer(server -> {
			for (ServerPlayer p : server.getPlayerList().getPlayers()) if (RealmLogin.held(p.getUUID())) return true;
			return false;
		});
	}

	/** Where the server has the player, and their health: x, y, z, health. */
	private static double[] onServer(TestSingleplayerContext world) {
		return world.getServer().computeOnServer(server -> {
			for (ServerPlayer p : server.getPlayerList().getPlayers()) return new double[] {p.getX(), p.getY(), p.getZ(), p.getHealth()};
			return new double[4];
		});
	}

	private static double moved(double[] a, double[] b) {
		return Math.abs(a[0] - b[0]) + Math.abs(a[1] - b[1]) + Math.abs(a[2] - b[2]);
	}

	/** Has the player's game send a chat line or a command, as typing it would. "" when sent, else why not. */
	private static String say(ClientGameTestContext context, boolean command, String text) {
		return context.computeOnClient(mc -> {
			try {
				Object connection = mc.getConnection();
				Method m = connection.getClass().getMethod(command ? "sendCommand" : "sendChat", String.class);
				m.invoke(connection, text);
				return "";
			} catch (ReflectiveOperationException | RuntimeException e) {
				return e.toString();
			}
		});
	}

	private static void poke(ClientGameTestContext context) {
		context.computeOnClient(mc -> {
			ClientPlayNetworking.send(new Poke.Word("hello"));
			return 0;
		});
	}

	/** A click on a part of the sign-in screen, with the real mouse. */
	private static boolean click(ClientGameTestContext context, String part) {
		int[] at = context.computeOnClient(mc -> {
			LoginForm f = RealmLoginClient.form();
			int[] box = f == null ? null : f.place(part);
			if (box == null) return null;
			int scale = Math.max(1, mc.getWindow().getGuiScale());
			return new int[] {(box[0] + box[2] / 2) * scale + scale / 2, (box[1] + box[3] / 2) * scale + scale / 2};
		});
		if (at == null) return false;
		context.getInput().setCursorPos(at[0], at[1]);
		context.waitTicks(2);
		context.getInput().pressMouse(LEFT_BUTTON);
		context.waitTicks(3);
		return true;
	}

	private static String message(ClientGameTestContext context) {
		return context.computeOnClient(mc -> {
			LoginForm f = RealmLoginClient.form();
			return f == null ? "(no form)" : f.message();
		});
	}

	private static int typed(ClientGameTestContext context) {
		return context.computeOnClient(mc -> {
			LoginForm f = RealmLoginClient.form();
			return f == null ? -1 : f.typed();
		});
	}

	@Override
	public void runTest(ClientGameTestContext context) {
		// A world of one's own asks nobody; for this test it does, as a server would.
		System.setProperty(RealmLogin.EVERYWHERE, "true");
		try {
			Files.deleteIfExists(Path.of("config", "dynarealm-login", "passwords.txt"));
		} catch (IOException e) {
			System.out.println("[sign-in test] old passwords stay: " + e);
		}
		try (TestSingleplayerContext world = context.worldBuilder().create()) {
			context.waitFor(mc -> mc.player != null && mc.level != null);
			boolean up = waitFor(context, 300, RealmLoginClient::showing);
			check("the sign-in screen comes up on entering the world", up);
			check("the server holds the player", held(world));
			check("a new player is asked to choose a password", "register".equals(context.computeOnClient(mc -> RealmLoginClient.asked())));
			context.waitTicks(20);
			picture(context, "1-new-player");
			note("window " + context.computeOnClient(mc -> mc.getWindow().getWidth() + "x" + mc.getWindow().getHeight() + ", screen " + mc.getWindow().getGuiScaledWidth() + "x" + mc.getWindow().getGuiScaledHeight()));

			// Nothing gets past the screen...
			context.getInput().pressKey(KEY_ESCAPE);
			context.waitTicks(5);
			check("Escape does not close it", showing(context));
			context.getInput().pressKey(options -> options.keyInventory);
			context.waitTicks(5);
			check("nor does the key for the inventory", showing(context));

			// ...and the server takes nothing, whatever the player's game sends.
			world.getServer().runCommand("gamemode survival @a");
			context.waitTicks(5);
			double[] before = onServer(world);
			context.computeOnClient(mc -> {
				mc.player.setPos(mc.player.getX() + 2, mc.player.getY() + 3, mc.player.getZ() + 2);
				return 0;
			});
			String chat = say(context, false, "hello from before the gate");
			String command = say(context, true, "logout");
			check("the test could send chat and a command", chat.isEmpty() && command.isEmpty());
			if (!chat.isEmpty() || !command.isEmpty()) note("chat: " + chat + "; command: " + command);
			int heardBefore = Poke.HEARD.get();
			poke(context);
			world.getServer().runCommand("execute as @a run damage @s 6");
			context.waitTicks(3);
			double soon = onServer(world)[3];
			context.waitTicks(27);
			double[] after = onServer(world);
			after[3] = Math.min(after[3], soon);
			check("the server does not move a player who has not signed in (moved " + String.format(java.util.Locale.ROOT, "%.2f", moved(before, after)) + ")", moved(before, after) < 0.05);
			check("nothing hurts them (health " + before[3] + " -> " + after[3] + ")", after[3] == before[3] && before[3] > 0);
			check("another mod on the server does not hear them", Poke.HEARD.get() == heardBefore);
			check("still held", held(world) && showing(context));
			String dropped = Guard.droppedByKind();
			note("dropped so far: " + dropped);
			check("moving was dropped", dropped.contains("MovePlayer"));
			check("the command was dropped", dropped.contains("ChatCommand"));
			check("chat was dropped", dropped.contains("chat, a command"));
			check("the other mod's word was dropped", dropped.contains("CustomPayload"));

			// Choosing a password.
			// From 26.4 the key for the inventory, pressed above, also arrives as the letter it stands for
			// (as it does for a real keyboard): the box is emptied before the count.
			int stray = typed(context);
			if (stray != 0) note("the keys pressed above left " + stray + " letter(s) in the box");
			context.computeOnClient(mc -> {
				LoginForm f = RealmLoginClient.form();
				for (int i = 0; f != null && i < 40; i++) f.key(LoginForm.Key.BACKSPACE);
				return 0;
			});
			context.getInput().typeChars("abc");
			context.waitTicks(3);
			check("typing reaches the first box", typed(context) == 3);
			context.getInput().pressKey(KEY_ENTER);
			context.getInput().typeChars("abc");
			context.getInput().pressKey(KEY_ENTER);
			context.waitTicks(5);
			check("a short password is refused (" + message(context) + ")", message(context).startsWith("Too short") && showing(context) && held(world));
			picture(context, "2-too-short");
			for (int i = 0; i < 3; i++) context.getInput().pressKey(KEY_BACKSPACE);
			context.getInput().pressKey(KEY_TAB);
			for (int i = 0; i < 3; i++) context.getInput().pressKey(KEY_BACKSPACE);
			context.getInput().pressKey(KEY_TAB);
			context.waitTicks(3);
			note("after Backspace and Tab: " + context.computeOnClient(mc -> {
				LoginForm f = RealmLoginClient.form();
				return f == null ? "(no form)" : f.typed() + " and " + f.typedAgain() + " letters, box " + f.focus();
			}));
			context.computeOnClient(mc -> {
				// Whatever the keys above left: start from two empty boxes, the first one chosen.
				LoginForm f = RealmLoginClient.form();
				for (int box = 0; f != null && box < 2; box++) {
					if (f.focus() != box) f.key(LoginForm.Key.TAB);
					for (int i = 0; i < 40; i++) f.key(LoginForm.Key.BACKSPACE);
				}
				if (f != null && f.focus() != 0) f.key(LoginForm.Key.TAB);
				return 0;
			});
			context.getInput().typeChars(GOOD);
			context.getInput().pressKey(KEY_TAB);
			context.getInput().typeChars(GOOD);
			context.waitTicks(5);
			picture(context, "3-typed-twice");
			context.getInput().pressKey(KEY_ENTER);
			boolean in = waitFor(context, 200, mc -> !RealmLoginClient.showing(mc) && RealmLoginClient.asked().isEmpty());
			check("a good password, typed twice, opens the gate (" + message(context) + ")", in && !held(world));
			context.waitTicks(20);
			picture(context, "4-in-the-world");
			check("the password is written down, and not as it was typed", world.getServer().computeOnServer(server -> {
				try {
					String file = Files.readString(Path.of("config", "dynarealm-login", "passwords.txt"));
					return RealmLogin.gate() != null && RealmLogin.gate().accounts().size() == 1 && file.contains("\t") && !file.contains(GOOD);
				} catch (IOException e) {
					return false;
				}
			}));
			double[] back = onServer(world);
			check("the player stands where the server kept them (off by " + String.format(java.util.Locale.ROOT, "%.2f", moved(before, back)) + ")", moved(before, back) < 0.05);

			// Once in, the server listens again.
			poke(context);
			// Looked at right away: a well-fed player heals two points within a second.
			world.getServer().runCommand("execute as @a run damage @s 6");
			context.waitTicks(3);
			double hurt = onServer(world)[3];
			check("and they can be hurt again (health " + before[3] + " -> " + hurt + ")", hurt < before[3]);
			context.waitTicks(17);
			check("another mod hears the player once they are in", Poke.HEARD.get() == heardBefore + 1);

			// The owner's command is for the console: a player in the game cannot forget somebody's password.
			say(context, true, "realmlogin reset Player0");
			context.waitTicks(10);
			check("a player cannot use the owner's command", world.getServer().computeOnServer(server -> RealmLogin.gate() != null && RealmLogin.gate().accounts().size() == 1));

			// Coming again: /logout puts the player back before the gate, as joining does.
			say(context, true, "logout");
			boolean again = waitFor(context, 200, RealmLoginClient::showing);
			check("/logout brings the screen back", again && held(world));
			check("a known player is asked for their password", "login".equals(context.computeOnClient(mc -> RealmLoginClient.asked())));
			context.waitTicks(10);
			picture(context, "5-known-player");
			context.getInput().typeChars("lava-bucket8");
			context.getInput().pressKey(KEY_ENTER);
			boolean wrong = waitFor(context, 200, mc -> RealmLoginClient.form() != null && RealmLoginClient.form().message().startsWith("Wrong password"));
			check("a wrong password stays out (" + message(context) + ")", wrong && held(world) && showing(context));
			context.waitTicks(5);
			picture(context, "6-wrong-password");
			context.waitTicks(30);
			context.getInput().typeChars(GOOD);
			context.waitTicks(3);
			check("the button is found for the mouse", click(context, "go"));
			boolean back2 = waitFor(context, 200, mc -> !RealmLoginClient.showing(mc) && RealmLoginClient.asked().isEmpty());
			check("the right password, and a click on the button, opens the gate (" + message(context) + ")", back2 && !held(world));
			context.waitTicks(10);
			picture(context, "7-in-again");
			note("dropped in all: " + Guard.dropped() + " " + Guard.droppedByKind());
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
				Files.write(Path.of("login-test.txt"), report);
			} catch (IOException e) {
				System.out.println("[sign-in test] the report could not be written: " + e);
			}
		}
		if (failed > 0) throw new AssertionError("The sign-in failed in the game: " + report);
	}
}
