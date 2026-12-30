package com.dynacrown.pocketphone.preview;

import java.nio.file.Files;
import java.nio.file.Path;

import com.dynacrown.pocketphone.core.Json;
import com.dynacrown.pocketphone.core.LockBook;
import com.dynacrown.pocketphone.core.PhoneServer;
import com.dynacrown.pocketphone.core.Protocol;
import com.dynacrown.pocketphone.phone.Locks;
import com.dynacrown.pocketphone.phone.Phone;
import com.dynacrown.pocketphone.phone.apps.LockApp;
import com.dynacrown.pocketphone.phone.apps.LockItemApp;
import com.dynacrown.pocketphone.phone.apps.NameApp;

/** Checks of DynaLock, against a pretend world with a door, a gate, a chest and a barrel. Run by {@link SelfTest}. */
final class LockTest {
	private static final String ME = FakeHost.ME, ALEX = FakeHost.ALEX, STEVE = FakeHost.STEVE;

	private LockTest() {
	}

	private static void eq(String what, Object expected, Object actual) {
		SelfTest.check(what, expected, actual);
	}

	private static void ticks(Sim sim, int n) {
		for (int i = 0; i < n; i++) {
			sim.host.manualNow += 50;
			sim.tick();
			sim.renderPixels(-100, -100);
		}
	}

	private static void tap(Sim sim, int x, int y) {
		sim.renderPixels(x, y);
		sim.phone.mouseDown(x, y);
		sim.phone.mouseUp(x, y);
		ticks(sim, 1);
	}

	private static void say(Sim sim, String bot, String type, Object... kv) {
		java.util.Map<String, Object> m = Json.map(kv);
		m.put("t", type);
		sim.host.book.handle(bot, Json.write(m));
	}

	static void run(Path tmp) throws Exception {
		Path dir = Files.createTempDirectory(tmp, "lock");
		Sim sim = new Sim(dir, 1);
		sim.host.manualNow = 1_800_000_000_000L;
		sim.host.emptyWorld = true;
		sim.host.moving = false;
		sim.openPhone();
		Phone p = sim.phone;
		p.unlock();
		ticks(sim, 10);
		FakeHost h = sim.host;
		Locks locks = p.locks;
		FakeHost.FakeBlock door = h.blocks.get("door"), chest = h.blocks.get("chest");

		eq("lock: the app is on the home screen", true, p.home().slotOf(LockApp.NAME) != null);
		LockApp app = new LockApp();
		p.launch(app);
		ticks(sim, 4);
		eq("lock: no locks at first, and how to make one", true, locks.synced() && sim.textDrawn("No locks yet") && sim.textDrawn("crouch and right click."));

		// ---------------------------------------------------------------- putting a lock on
		eq("lock: a plain click uses the door as ever", "used true", h.use(ME, "door", false) + " " + door.open);
		eq("lock: crouch + right click with the phone locks it", "stopped", h.use(ME, "door", true));
		ticks(sim, 3);
		eq("lock: the door is shut by that", false, door.open);
		eq("lock: the game says so", "Locked. Open it from DynaLock on your phone.", h.overlay.get(ME));
		eq("lock: and it is in the app", "1 Oak Door 128 71 -340 true", locks.locks().size() + " " + locks.locks().get(0).title + " " + locks.locks().get(0).x + " " + locks.locks().get(0).y + " "
				+ locks.locks().get(0).z + " " + locks.locks().get(0).swings);
		eq("lock: the list shows it, locked", true, sim.textDrawn("Oak Door") && sim.textDrawn("Locked"));
		long doorId = locks.locks().get(0).id;

		// ---------------------------------------------------------------- it opens for nobody
		eq("lock: the owner cannot open it by hand", "stopped false", h.use(ME, "door", false) + " " + door.open);
		eq("lock: nor can anybody else", "stopped false", h.use(ALEX, "door", false) + " " + door.open);
		eq("lock: who is told whose lock it is", "Locked by Dynacrown", h.overlay.get(ALEX));
		ticks(sim, 3);
		eq("lock: the owner hears that somebody tried", "DynaLock: Alex tried your Oak Door", p.notices.get(0).title() + ": " + p.notices.get(0).body());
		h.use(ALEX, "door", false);
		ticks(sim, 2);
		eq("lock: but not at every rattle of the handle", 1L, p.notices.stream().filter(n -> "DynaLock".equals(n.title())).count());
		// Something else swings it (redstone, a villager): the server shuts it again.
		door.open = true;
		ticks(sim, 2);
		eq("lock: a locked door that is forced open shuts again", false, door.open);
		eq("lock: a locked block is not to be broken", true, h.book.locks.locked(door.dim, door.x, door.y, door.z));
		eq("lock: a locked block is not broken, by the owner neither", "false false", h.book.locks.mayBreak(ALEX, door.dim, door.x, door.y, door.z) + " " + h.book.locks.mayBreak(ME, door.dim, door.x, door.y, door.z));
		eq("lock: the owner is told how", "Locked. Take the lock off in DynaLock first.", h.overlay.get(ME));
		eq("lock: any other block is", true, h.book.locks.mayBreak(ALEX, chest.dim, chest.x, chest.y, chest.z));
		eq("lock: somebody whose phone has no DynaLock locks nothing, and is told", "stopped 1 Finish setting up your phone first, then you can lock this.", h.use(ALEX, "chest", true) + " " + h.book.locks.count() + " "
				+ h.overlay.get(ALEX));

		// ---------------------------------------------------------------- opening from the app
		ticks(sim, 75);
		tap(sim, 40, LockApp.LIST_TOP + 10);
		eq("lock: a tap on the lock opens its page", true, p.current() instanceof LockItemApp && sim.textDrawn("OPEN FOR") && sim.textDrawn("FOR WHOM"));
		LockItemApp item = (LockItemApp) p.current();
		eq("lock: ten seconds for everyone is what it starts with", true, item.seconds() == 10 && sim.textDrawn("Everyone") && sim.textDrawn("Only me") && sim.textDrawn("Alex"));
		tap(sim, Phone.W / 2, LockItemApp.OPEN_Y + 8);
		ticks(sim, 2);
		Locks.Lock l = locks.find(doorId);
		eq("lock: Open opens it for ten seconds", "true 10 true", locks.open(l) + " " + locks.secondsLeft(l) + " " + door.open);
		eq("lock: the page counts down", true, sim.textDrawn("Open for everyone") && sim.textDrawn("Lock now"));
		eq("lock: anybody walks through meanwhile", "used", h.use(ALEX, "door", false));
		ticks(sim, 2);
		eq("lock: and it stands open however it is pushed", true, door.open);
		ticks(sim, 100);
		eq("lock: half way", 5, locks.secondsLeft(locks.find(doorId)));
		ticks(sim, 102);
		eq("lock: after the ten seconds it shuts and is locked again", "false false stopped", locks.open(locks.find(doorId)) + " " + door.open + " " + h.use(ALEX, "door", false));
		eq("lock: the page is back to asking", true, sim.textDrawn("OPEN FOR"));

		// Typed seconds, and one player only.
		p.key(com.dynacrown.pocketphone.phone.Key.BACKSPACE);
		p.key(com.dynacrown.pocketphone.phone.Key.BACKSPACE);
		ticks(sim, 1);
		item.open();
		ticks(sim, 2);
		eq("lock: without seconds nothing opens", "0 false", item.seconds() + " " + locks.open(locks.find(doorId)));
		p.typed("9x");
		ticks(sim, 1);
		eq("lock: the seconds are typed, digits only", 9, item.seconds());
		tap(sim, 48 + 18 + 8, LockItemApp.SECS_Y + 7);
		eq("lock: or picked", 30, item.seconds());
		tap(sim, 40, LockItemApp.WHO_TOP + 3 + 13 * 2 + 6);
		ticks(sim, 1);
		item.open();
		ticks(sim, 3);
		l = locks.find(doorId);
		eq("lock: open for Alex alone", "30 Alex false", locks.secondsLeft(l) + " " + l.whoName + " " + door.open);
		eq("lock: Alex is told", "Dynacrown opened the Oak Door for you: 30 seconds", h.overlay.get(ALEX));
		eq("lock: Steve stays out, the owner too", "stopped stopped", h.use(STEVE, "door", false) + " " + h.use(ME, "door", false));
		eq("lock: Alex goes in", "used true", h.use(ALEX, "door", false) + " " + door.open);
		ticks(sim, 4);
		eq("lock: and may close it behind", "used false", h.use(ALEX, "door", false) + " " + door.open);
		h.use(ALEX, "door", false);
		eq("lock: the page says for whom", true, sim.textDrawn("Open for Alex"));

		// Lock now.
		tap(sim, Phone.W / 2, LockItemApp.OPEN_Y + 8);
		ticks(sim, 3);
		eq("lock: Lock now ends it early, and shuts the door Alex left open", "false false stopped", locks.open(locks.find(doorId)) + " " + door.open + " " + h.use(ALEX, "door", false));

		// "Only me".
		item.who(ME);
		item.seconds(5);
		item.open();
		ticks(sim, 3);
		eq("lock: open for me alone", "used stopped", h.use(ME, "door", false) + " " + h.use(ALEX, "door", false));
		item.shut();
		ticks(sim, 3);

		// Somebody who is not on the server.
		locks.open(doorId, 10, "nobody-here");
		ticks(sim, 3);
		eq("lock: a player who is not here opens nothing", false, locks.open(locks.find(doorId)));

		// ---------------------------------------------------------------- a chest
		p.back();
		ticks(sim, 2);
		eq("lock: a chest is looked into as ever", "used", h.use(STEVE, "chest", false));
		eq("lock: and locked the same way", "stopped", h.use(ME, "chest", true));
		ticks(sim, 3);
		eq("lock: two locks now", 2, locks.locks().size());
		long chestId = locks.locks().get(0).id;
		eq("lock: the newest lock is first", "Chest false", locks.locks().get(0).title + " " + locks.locks().get(0).swings);
		eq("lock: nobody looks into it", "stopped stopped", h.use(ME, "chest", false) + " " + h.use(STEVE, "chest", false));
		locks.open(chestId, 3, "");
		ticks(sim, 3);
		eq("lock: open, Steve looks inside", "used", h.use(STEVE, "chest", false));
		h.screensClosed.clear();
		ticks(sim, 62);
		eq("lock: when the time is up his chest screen is closed", "[" + STEVE + "]", h.screensClosed.toString());
		eq("lock: and it is locked again", "stopped", h.use(STEVE, "chest", false));

		// ---------------------------------------------------------------- a name
		ticks(sim, 75);
		tap(sim, 40, LockApp.LIST_TOP + 10);
		item = (LockItemApp) p.current();
		item.onAction();
		ticks(sim, 2);
		eq("lock: the pencil asks for a name", true, p.current() instanceof NameApp);
		((NameApp) p.current()).set("Treasure");
		((NameApp) p.current()).submit();
		ticks(sim, 3);
		eq("lock: the lock has the name", "Treasure Chest", locks.find(chestId).name + " " + locks.find(chestId).title);
		eq("lock: the page shows it", true, p.current() == item && sim.textDrawn("Treasure"));
		p.back();
		ticks(sim, 2);
		eq("lock: and the list", true, sim.textDrawn("Treasure") && sim.textDrawn("Oak Door"));

		// ---------------------------------------------------------------- pointing at one's own lock
		sim.closePhone();
		ticks(sim, 2);
		eq("lock: crouch + click on a lock of one's own", "stopped", h.use(ME, "door", true));
		ticks(sim, 4);
		eq("lock: takes the phone out", true, sim.open);
		p.unlock();
		ticks(sim, 3);
		eq("lock: on that lock's page", true, p.current() instanceof LockItemApp && sim.textDrawn("Oak Door"));
		p.goHome();

		// Somebody else's phone cannot open my lock.
		say(sim, ALEX, Protocol.LOCK_SYNC, "on", true);
		say(sim, ALEX, Protocol.LOCK_OPEN, "id", doorId, "secs", 60, "who", "");
		ticks(sim, 3);
		eq("lock: another phone cannot open my lock", "false stopped", locks.open(locks.find(doorId)) + " " + h.use(ALEX, "door", false));
		eq("lock: and crouch + click on it gets them nothing", "stopped 2", h.use(ALEX, "door", true) + " " + h.book.locks.count());

		// ---------------------------------------------------------------- kept over a restart
		locks.open(doorId, 600, ALEX);
		ticks(sim, 3);
		Path saved = Files.createTempDirectory(tmp, "lock-save");
		h.book.save(saved);
		eq("lock: the locks are saved", true, Files.isRegularFile(saved.resolve("locks.json")));
		long[] clock = {h.manualNow};
		java.util.List<String> sent = new java.util.ArrayList<>();
		LockBook again = new LockBook((to, json) -> sent.add(to + " " + json), () -> clock[0], LockBook.NOWHERE);
		again.load(saved);
		eq("lock: and are there after a restart", "2 true true", again.count() + " " + again.locked(door.dim, door.x, door.y, door.z) + " " + again.locked(chest.dim, chest.x, chest.y, chest.z));
		again.seen(ALEX, "Alex");
		again.seen(STEVE, "Steve");
		eq("lock: a lock that stood open is still open for who it was", "PASS STOP STOP", again.use(ALEX, door.dim, door.x, door.y, door.z, door.id, door.title, true, false) + " "
				+ again.use(STEVE, door.dim, door.x, door.y, door.z, door.id, door.title, true, false) + " "
				+ again.use(STEVE, chest.dim, chest.x, chest.y, chest.z, chest.id, chest.title, false, false));
		clock[0] += 601_000;
		again.tick();
		eq("lock: until its time is up", "STOP", String.valueOf(again.use(ALEX, door.dim, door.x, door.y, door.z, door.id, door.title, true, false)));
		// A world that is not loaded tells nothing: the locks stay.
		for (int i = 0; i < 100; i++) again.tick();
		eq("lock: a place that is not loaded keeps its lock", 2, again.count());
		Files.writeString(saved.resolve("locks.json"), "{ this is not json");
		LockBook broken = new LockBook((to, json) -> {
		}, () -> clock[0], LockBook.NOWHERE);
		String told = "";
		try {
			broken.load(saved);
		} catch (java.io.IOException e) {
			told = "set aside";
		}
		eq("lock: an unreadable file is set aside, not lost", "set aside true", told + " " + Files.isRegularFile(saved.resolve("locks.json.broken")));
		locks.shut(doorId);
		ticks(sim, 3);

		// ---------------------------------------------------------------- the block is destroyed
		h.destroy("chest");
		ticks(sim, 45);
		eq("lock: a lock whose block is gone goes with it", "1 false", locks.locks().size() + " " + h.book.locks.locked(chest.dim, chest.x, chest.y, chest.z));
		eq("lock: and the owner is told", "Your Treasure is gone: the block was destroyed", p.notices.get(0).body());

		// ---------------------------------------------------------------- taking a lock off
		p.launch(app);
		ticks(sim, 75);
		tap(sim, 40, LockApp.LIST_TOP + 10);
		tap(sim, Phone.W / 2, LockItemApp.FOOT_Y + 6);
		eq("lock: one tap on Take the lock off asks", true, locks.locks().size() == 1 && sim.textDrawn("Tap again to take the lock off"));
		tap(sim, Phone.W / 2, LockItemApp.FOOT_Y + 6);
		ticks(sim, 3);
		eq("lock: the second takes it off", "0 true used", locks.locks().size() + " " + (p.current() == app) + " " + h.use(ALEX, "door", false));

		// ---------------------------------------------------------------- the limit
		PhoneServer server = h.book;
		for (int i = 0; i < Protocol.LOCK_PER_PLAYER + 2; i++) {
			server.locks.use(ME, "minecraft:overworld", 1000 + i, 64, 0, "minecraft:chest", "Chest", false, true);
		}
		ticks(sim, 3);
		eq("lock: a player has only so many locks", Protocol.LOCK_PER_PLAYER + " " + Protocol.LOCK_PER_PLAYER, server.locks.count() + " " + locks.locks().size());
		eq("lock: and is told", true, h.overlay.get(ME).startsWith("You have " + Protocol.LOCK_PER_PLAYER + " locks already"));
		ticks(sim, 3);
		eq("lock: a long list scrolls", true, sim.textDrawn("Chest"));
		p.scroll(Phone.W / 2, 100, -30);
		ticks(sim, 2);

		// The phone signs out: no locking until it is back.
		h.serverMod = false;
		p.launch(new LockApp());
		ticks(sim, 3);
		eq("lock: a server without the mod is told apart", true, sim.textDrawn("No signal"));
	}
}
