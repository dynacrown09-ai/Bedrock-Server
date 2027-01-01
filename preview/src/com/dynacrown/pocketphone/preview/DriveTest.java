package com.dynacrown.pocketphone.preview;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.dynacrown.pocketphone.core.Doorway;
import com.dynacrown.pocketphone.core.Json;
import com.dynacrown.pocketphone.core.PhoneServer;
import com.dynacrown.pocketphone.core.Protocol;
import com.dynacrown.pocketphone.phone.Key;
import com.dynacrown.pocketphone.phone.Phone;
import com.dynacrown.pocketphone.phone.apps.DriveApp;
import com.dynacrown.pocketphone.phone.apps.DriveFileApp;

/**
 * Checks of the door for the laptop mod: the password check a laptop asks for, and Dyna Drive, the
 * laptop's files on the phone. The laptop here is a pretend one; the real one is tried against the
 * real phones in the laptop's own tests. Run by {@link SelfTest}.
 */
final class DriveTest {
	private DriveTest() {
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

	/** A laptop's drive as the door sees it: files by name, and whether the owner signed in on a laptop. */
	private static final class Laptop {
		final Map<String, String[]> files = new LinkedHashMap<>();
		boolean on;

		List<String[]> answer(UUID player, String[] words) {
			List<String[]> rows = new ArrayList<>();
			switch (words[0]) {
				case "on" -> {
					if (on) rows.add(new String[] {"on"});
				}
				case "list" -> rows.addAll(files.values());
				case "save" -> {
					if (!on) rows.add(new String[] {"Sign in on a laptop first."});
					else if (files.size() >= 3 && !files.containsKey(words[2])) rows.add(new String[] {"The drive is full."});
					else files.put(words[2], new String[] {words[1], words[2], words[3]});
				}
				case "delete" -> {
					if (files.remove(words[1]) != null) rows.add(new String[] {"deleted"});
				}
				default -> {
				}
			}
			return rows;
		}
	}

	static void run(Path tmp) throws Exception {
		try {
			password();
			app(tmp);
		} finally {
			Doorway.drive(null);
			Doorway.open(null);
		}
	}

	private static String last(List<String> out, String type) {
		for (int i = out.size() - 1; i >= 0; i--) if (out.get(i).contains("\"" + type + "\"")) return out.get(i);
		return "";
	}

	/** The laptop asks whether a password is the player's. */
	private static void password() {
		List<String> out = new ArrayList<>();
		long[] now = {9_000_000};
		PhoneServer srv = new PhoneServer((id, json) -> out.add(id + " " + json), () -> now[0]);
		UUID ann = UUID.randomUUID(), bob = UUID.randomUUID();
		eq("door: closed, nobody has an account", false, Doorway.account(ann));
		eq("door: closed, no password is right", true, Doorway.check(ann, "lava-bucket9") != null);
		Doorway.open(srv);
		srv.join(ann.toString(), "Ann");
		srv.join(bob.toString(), "Bob");
		eq("door: no account before one is made", false, Doorway.account(ann));
		eq("door: and the laptop is told to make one on the phone", true, Doorway.check(ann, "lava-bucket9").contains("Pocket Phone"));
		now[0] += 2000;
		srv.handle(ann.toString(), Json.write(Json.map("t", Protocol.CLOUD_NEW, "pass", "lava-bucket9")));
		eq("door: the account made on the phone is seen", true, Doorway.account(ann) && !Doorway.account(bob));
		now[0] += 2000;
		eq("door: the right password", null, Doorway.check(ann, "lava-bucket9"));
		now[0] += 2000;
		eq("door: a wrong one is counted", true, Doorway.check(ann, "lava-bucket8").contains("4 tries left"));
		eq("door: and no second try at once", "Slow down a little", Doorway.check(ann, "lava-bucket9"));
		now[0] += 2000;
		eq("door: nothing at all is not a password", true, Doorway.check(ann, null).contains("3 tries left"));
		for (int i = 0; i < 3; i++) {
			now[0] += 2000;
			Doorway.check(ann, "wrong" + i);
		}
		now[0] += 2000;
		eq("door: after five wrong ones even the right one waits", true, Doorway.check(ann, "lava-bucket9").startsWith("Too many tries"));
		// The phone of the same player is held back by the same count.
		srv.cloud.dismiss(ann.toString());
		out.clear();
		srv.handle(ann.toString(), Json.write(Json.map("t", Protocol.CLOUD_IN, "pass", "lava-bucket9")));
		eq("door: and so does the phone", true, last(out, Protocol.CLOUD_ERR).contains("Too many tries"));
		now[0] += 61_000;
		eq("door: after the wait the right one is right again", null, Doorway.check(ann, "lava-bucket9"));
		eq("door: checking signs nobody in on the phone", false, srv.cloud.signedIn(ann.toString()));

		// The drive's packets, with nothing behind the door, then with a laptop.
		srv.cloud.admit(bob.toString());
		out.clear();
		srv.handle(bob.toString(), Json.write(Json.map("t", Protocol.DRIVE_LIST)));
		eq("drive: no laptop mod, no drive", true, last(out, Protocol.DRIVE_FILES).contains("\"state\":\"none\""));
		Laptop laptop = new Laptop();
		Doorway.drive(laptop::answer);
		out.clear();
		srv.handle(bob.toString(), Json.write(Json.map("t", Protocol.DRIVE_SAVE, "kind", "note", "name", "A", "body", "x")));
		eq("drive: nothing is written before signing in on a laptop", true, last(out, Protocol.DRIVE_FILES).contains("\"state\":\"off\"") && last(out, Protocol.DRIVE_FILES).contains("Sign in on a laptop") && laptop.files.isEmpty());
		laptop.on = true;
		laptop.files.clear();
		out.clear();
		srv.handle(ann.toString(), Json.write(Json.map("t", Protocol.DRIVE_LIST)));
		eq("drive: a phone that is not signed in gets no files", "", last(out, Protocol.DRIVE_FILES));
		srv.handle(bob.toString(), Json.write(Json.map("t", Protocol.DRIVE_SAVE, "kind", "note", "name", "A", "body", "x".repeat(Protocol.DRIVE_BODY + 1))));
		eq("drive: too long a note is refused", true, laptop.files.isEmpty() && last(out, Protocol.DRIVE_FILES).contains("too long"));
		Doorway.drive((id, words) -> {
			throw new IllegalStateException("broken laptop");
		});
		out.clear();
		srv.handle(bob.toString(), Json.write(Json.map("t", Protocol.DRIVE_LIST)));
		eq("drive: a laptop that fails is no drive, and no harm", true, last(out, Protocol.DRIVE_FILES).contains("\"state\":\"none\""));
	}

	/** The app on the phone. */
	private static void app(Path tmp) throws Exception {
		Laptop laptop = new Laptop();
		Sim sim = new Sim(Files.createTempDirectory(tmp, "drive-none"), 1);
		sim.host.manualNow = 1_800_000_000_000L;
		sim.host.emptyWorld = true;
		sim.host.moving = false;
		sim.openPhone();
		sim.phone.unlock();
		ticks(sim, 6);
		eq("drive: no app on a server without laptops", null, sim.phone.home().slotOf(DriveApp.NAME));
		int pages = sim.phone.home().pages();

		Doorway.open(sim.host.book);
		Doorway.drive(laptop::answer);
		sim = new Sim(Files.createTempDirectory(tmp, "drive"), 1);
		sim.host.manualNow = 1_800_000_000_000L;
		sim.host.emptyWorld = true;
		sim.host.moving = false;
		Doorway.open(sim.host.book);
		sim.openPhone();
		Phone p = sim.phone;
		p.unlock();
		p.drive.sync();
		ticks(sim, 6);
		eq("drive: with laptops on the server the app is on the home screen", true, p.home().slotOf(DriveApp.NAME) != null);
		eq("drive: on a page of its own after the last full one", pages + 1, p.home().pages());

		DriveApp app = new DriveApp();
		p.launch(app);
		ticks(sim, 4);
		eq("drive: not signed in on a laptop, it says how", true, sim.textDrawn("Not shared yet") && app.action() == null);

		laptop.on = true;
		laptop.files.put("Shopping", new String[] {"note", "Shopping", "12 torches\n3 beds"});
		laptop.files.put("Heart", new String[] {"picture", "Heart", "16:" + "0".repeat(100) + "5".repeat(56) + "0".repeat(100)});
		p.pop();
		app = new DriveApp();
		p.launch(app);
		ticks(sim, 4);
		eq("drive: the laptop's files are listed", true, sim.textDrawn("Shopping") && sim.textDrawn("12 torches") && sim.textDrawn("Heart") && sim.textDrawn("Picture 16 x 16"));
		eq("drive: and a note can be added", "plus", app.action());

		// A picture is shown in the laptop's colours.
		p.launch(new DriveFileApp(p.drive.file("Heart"), false));
		ticks(sim, 2);
		int[] px = sim.renderPixels(-100, -100);
		int red = 0;
		for (int c : px) if (c == 0xFFB02E26) red++;
		eq("drive: the picture is drawn, six phone pixels a dot", 56 * 36, red);
		eq("drive: with its size", true, sim.textDrawn("16 by 16 dots"));
		p.pop();
		ticks(sim, 2);

		// A note is changed on the phone and is changed on the laptop.
		p.launch(new DriveFileApp(p.drive.file("Shopping"), false));
		ticks(sim, 2);
		eq("drive: the note is shown", true, sim.textDrawn("12 torches") && sim.textDrawn("On your laptop"));
		p.key(Key.ENTER);
		p.typed("1 cake");
		ticks(sim, 2);
		p.pop();
		ticks(sim, 4);
		eq("drive: what was written is on the laptop", "12 torches\n3 beds\n1 cake", laptop.files.get("Shopping")[2]);
		eq("drive: and the phone has it back from there", "12 torches\n3 beds\n1 cake", p.drive.file("Shopping").body());

		// Read without a change: nothing is sent.
		int before = p.drive.answers();
		p.launch(new DriveFileApp(p.drive.file("Shopping"), false));
		ticks(sim, 2);
		p.pop();
		ticks(sim, 2);
		eq("drive: reading writes nothing", before, p.drive.answers());

		// A new note from the phone.
		app.onAction();
		ticks(sim, 2);
		eq("drive: + opens a new note", "Phone note", p.current().title());
		p.pop();
		ticks(sim, 2);
		eq("drive: left empty, it is not kept", false, laptop.files.containsKey("Phone note"));
		app.onAction();
		p.typed("Meet at the castle");
		ticks(sim, 2);
		p.pop();
		ticks(sim, 4);
		eq("drive: written, it is on the laptop", "Meet at the castle", laptop.files.get("Phone note")[2]);
		app.onAction();
		eq("drive: the next one gets a name of its own", "Phone note 2", p.current().title());
		p.typed("One too many");
		p.pop();
		ticks(sim, 4);
		eq("drive: a full drive says so", true, !laptop.files.containsKey("Phone note 2") && sim.textDrawn("The drive is full."));

		// Deleting asks first.
		DriveFileApp heart = new DriveFileApp(p.drive.file("Heart"), false);
		p.launch(heart);
		ticks(sim, 2);
		heart.onAction();
		ticks(sim, 2);
		eq("drive: deleting asks first", true, "Delete it?".equals(heart.title()) && laptop.files.containsKey("Heart"));
		p.back();
		ticks(sim, 2);
		eq("drive: back keeps the file", true, p.current() == heart && "Heart".equals(heart.title()));
		heart.onAction();
		heart.onAction();
		ticks(sim, 4);
		eq("drive: deleted on the phone, gone from the laptop", false, laptop.files.containsKey("Heart"));
		eq("drive: and from the list", false, sim.textDrawn("Heart"));

		// The owner signs out on the laptop: the phone sees no files any more.
		laptop.on = false;
		p.pop();
		app = new DriveApp();
		p.launch(app);
		ticks(sim, 4);
		eq("drive: signed out on the laptop, nothing is shown", true, sim.textDrawn("Not shared yet") && !sim.textDrawn("Shopping") && p.drive.files().isEmpty());
	}
}
