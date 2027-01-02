package com.dynacrown.dynalaptop.test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;

import com.dynacrown.dynalaptop.core.Desk;
import com.dynacrown.dynalaptop.core.Arena;
import com.dynacrown.dynalaptop.core.Desks;
import com.dynacrown.dynalaptop.core.Gear;
import com.dynacrown.dynalaptop.core.Guide;
import com.dynacrown.dynalaptop.core.News;
import com.dynacrown.dynalaptop.core.Print;
import com.dynacrown.dynalaptop.core.Sky;
import com.dynacrown.dynalaptop.core.Tunes;
import com.dynacrown.dynalaptop.core.Place;
import com.dynacrown.dynalaptop.core.Routers;
import com.dynacrown.dynalaptop.core.Web;
import com.dynacrown.dynalaptop.ui.Guest;
import com.dynacrown.dynalaptop.ui.Surface;
import com.dynacrown.dynalaptop.core.Wire;
import com.dynacrown.dynalaptop.preview.ImageSurface;
import com.dynacrown.dynalaptop.preview.Sim;
import com.dynacrown.dynalaptop.ui.Os;

/** Tries the desks (the server's side) and DynaOS (the screen) together, without the game. */
public final class DeskTest {
	private static int passed, failed;

	private static void check(String what, boolean ok) {
		if (ok) passed++;
		else failed++;
		System.out.println((ok ? "ok   " : "FAIL ") + what);
	}

	private static void type(Os os, String text) {
		os.typed(text);
	}

	private static boolean click(Os os, String what) {
		return Sim.click(os, what);
	}

	private static String picture(int size, int ink) {
		StringBuilder b = new StringBuilder(size + ":");
		for (int i = 0; i < size * size; i++) b.append(Character.forDigit(ink, 16));
		return b.toString();
	}

	private static void wire() {
		String hard = "a\tb\nc\\d\\n";
		String[] back = Wire.split(Wire.join("x", hard, "", "end"));
		check("wire: tabs, new lines and backslashes come back as they went", back.length == 4 && back[1].equals(hard) && back[2].isEmpty() && back[3].equals("end"));
		check("wire: a missing part reads as nothing", Wire.at(back, 9).isEmpty() && Wire.number("x", 7) == 7);
		Desk d = new Desk();
		d.owner = "Ann";
		d.wallpaper = 4;
		d.accent = 2;
		d.installed.add("snake");
		d.files.put("list", new Desk.File(Desk.NOTE, "List", "bread\n\tmilk"));
		d.files.put("dot", new Desk.File(Desk.PICTURE, "Dot", picture(16, 5)));
		d.mails.add(new Desk.Mail(3, "Bob", "Hi", "line one\nline two", 99L, false, new Desk.File(Desk.NOTE, "N", "x")));
		Desk e = Desk.fromText(d.toText() + "nonsense\nfile\tpicture\tBad\t16:zz\napp\tvirus\n");
		check("desk: a desk comes back from its text", e.owner.equals("Ann") && e.wallpaper == 4 && e.accent == 2 && e.installed.contains("snake") && e.files.size() == 2
				&& e.files.get("list").body().equals("bread\n\tmilk") && e.mails.size() == 1 && e.mails.get(0).attachment().name().equals("N") && e.mails.get(0).body().contains("\n") && e.nextMail == 4);
		check("desk: damaged lines, bad pictures and unknown apps are left out", !e.files.containsKey("bad") && !e.installed.contains("virus"));
		check("desk: a picture is 16 or 32 dots a side, in sixteen colours", Desk.pictureSize(picture(16, 0)) == 16 && Desk.pictureSize(picture(32, 15)) == 32 && Desk.pictureSize("8:" + "0".repeat(64)) == 0 && Desk.pictureSize("16:" + "g".repeat(256)) == 0);
		check("desk: names lose what cannot be seen, and are cut", "a b".equals(Desk.cleanName("  a\u0001 b/ ")) && Desk.cleanName(" \n ") == null && Desk.cleanName("x".repeat(99)).length() == Wire.NAME);
	}

	private static void desktop(Path dir) {
		Sim sim = new Sim(dir);
		Os ann = sim.sit("Ann");
		check("desktop: sitting down tells the screen whose desk it is", ann.owner().equals("Ann") && sim.desks.sitting(Sim.id("Ann")));
		ImageSurface first = Sim.draw(ann, 427, 240, -1, -1, 0);
		check("desktop: it draws, with few enough rectangles for the game (" + first.fills + ")", first.fills > 50 && first.fills < 1500 && first.texts >= 6);
		check("desktop: the six apps every desk has are there, and no more", ann.place("app:files") != null && ann.place("app:settings") != null && ann.place("app:snake") == null);
		check("desktop: a click on an icon opens its window", click(ann, "app:notes") && ann.windows().equals(List.of("notes")));
		click(ann, "menu");
		check("desktop: the crown opens the menu", ann.menuOpen() && ann.place("power") != null);
		click(ann, "app:files");
		check("desktop: the menu opens an app and goes", !ann.menuOpen() && ann.windows().equals(List.of("notes", "files")));
		click(ann, "task:notes");
		check("desktop: the bar brings a window to the front", ann.windows().equals(List.of("files", "notes")));
		int[] before = ann.windowAt("notes"), title = ann.place("title");
		ann.mouseDown(title[0], title[1]);
		Sim.draw(ann, 427, 240, title[0] - 40, title[1] + 20, 0);
		ann.mouseUp();
		int[] after = ann.windowAt("notes");
		check("desktop: a window is moved by its title", after[0] == before[0] - 40 && after[1] == before[1] + 20);
		ann.mouseDown(title[0] - 40, title[1] + 20);
		Sim.draw(ann, 427, 240, -500, 900, 0);
		ann.mouseUp();
		Sim.draw(ann, 427, 240, -1, -1, 0);
		int[] edge = ann.windowAt("notes");
		check("desktop: and cannot be moved off the screen (" + edge[0] + "," + edge[1] + ")", edge[0] >= 0 && edge[1] >= 0 && edge[1] < 240);
		boolean allSizes = true;
		for (int[] size : new int[][] {{320, 240}, {427, 240}, {640, 360}, {960, 540}, {200, 150}}) {
			try {
				Sim.draw(ann, size[0], size[1], 10, 10, 0);
				int[] at = ann.windowAt("notes");
				// The game's screen is never smaller than 320 by 240; a smaller one is only not to break anything.
				allSizes &= size[0] < 320 || (at[0] >= 0 && at[1] >= 0 && at[0] + 222 <= size[0] && at[1] + 173 <= size[1]);
			} catch (RuntimeException e) {
				allSizes = false;
			}
		}
		check("desktop: it draws in windows small and large", allSizes);
		click(ann, "x");
		check("desktop: the cross closes the window in front", ann.windows().equals(List.of("files")));
		ann.key(Os.Key.ESCAPE);
		check("desktop: Escape closes a window", ann.windows().isEmpty() && !ann.off());
		ann.key(Os.Key.ESCAPE);
		check("desktop: and with none open, leaves the laptop", ann.off() && !sim.desks.sitting(Sim.id("Ann")) && sim.lids.isEmpty());
		Os again = sim.sit("Ann");
		click(again, "menu");
		click(again, "power");
		check("desktop: Shut down closes the lid", again.off() && sim.lids.equals(List.of("Ann")) && !sim.desks.sitting(Sim.id("Ann")));
	}

	private static void files(Path dir) throws Exception {
		Sim sim = new Sim(dir);
		Os ann = sim.sit("Ann");
		click(ann, "app:notes");
		click(ann, "save");
		check("notes: a note without a name is not saved (" + ann.toast() + ")", ann.files().isEmpty() && ann.toast().contains("name"));
		click(ann, "f:name");
		type(ann, "Shopping");
		ann.key(Os.Key.TAB);
		type(ann, "bread");
		ann.key(Os.Key.ENTER);
		type(ann, "milkk");
		ann.key(Os.Key.BACKSPACE);
		click(ann, "save");
		Desk.File note = ann.files().get("shopping");
		check("notes: typing, Tab, Enter and Backspace make the note, and Save keeps it (" + ann.toast() + ")", note != null && note.body().equals("bread\nmilk") && ann.toast().startsWith("Saved"));
		String onDisk = Files.readString(dir.resolve(Sim.id("Ann") + ".txt"));
		check("notes: the server wrote it into the player's own file", onDisk.contains("Shopping") && onDisk.contains("bread\\nmilk"));
		type(ann, " and eggs");
		click(ann, "save");
		check("notes: saving under the same name writes over it", ann.files().size() == 1 && ann.files().get("shopping").body().endsWith("eggs"));

		click(ann, "app:paint");
		int[] canvas = ann.place("canvas");
		ann.mouseDown(canvas[0], canvas[1]);
		for (int i = 0; i <= 24; i += 4) Sim.draw(ann, 427, 240, canvas[0] + i, canvas[1], 0);
		ann.mouseUp();
		Sim.draw(ann, 427, 240, canvas[0] + 60, canvas[1] + 60, 0);
		check("paint: holding the mouse down draws a line, and letting go stops it (" + ann.state() + ")", ann.state().contains("inked=4 "));
		click(ann, "c:5");
		click(ann, "bucket");
		ann.mouseDown(canvas[0], canvas[1] + 30);
		ann.mouseUp();
		check("paint: Fill colours all that touches (" + ann.state() + ")", ann.state().contains("colour=5") && ann.state().contains("inked=256 "));
		click(ann, "f:name");
		type(ann, "Flag");
		click(ann, "save");
		Desk.File flag = ann.files().get("flag");
		check("paint: Save keeps the picture", flag != null && flag.kind().equals(Desk.PICTURE) && Desk.pictureSize(flag.body()) == 16 && flag.body().contains("3333") && flag.body().contains("5555"));
		click(ann, "size");
		check("paint: the other size is a clean sheet (" + ann.state() + ")", ann.state().contains("size=32") && ann.state().contains("inked=0 "));
		click(ann, "x");
		click(ann, "x");

		click(ann, "app:files");
		check("files: both files are listed", ann.place("row:0") != null && ann.place("row:1") != null && ann.place("row:2") == null);
		click(ann, "row:1");
		click(ann, "row:1");
		check("files: a second click on a picture opens it in Paint (" + ann.state() + ")", ann.windows().equals(List.of("files", "paint")) && ann.state().contains("size=16") && ann.state().contains("inked=256") && ann.state().contains("name=Flag"));
		click(ann, "task:files");
		click(ann, "row:0");
		click(ann, "ren");
		for (int i = 0; i < 8; i++) ann.key(Os.Key.BACKSPACE);
		type(ann, "Market list");
		ann.key(Os.Key.ENTER);
		check("files: Rename gives the file another name and keeps its place", ann.files().containsKey("market list") && !ann.files().containsKey("shopping") && ann.files().keySet().iterator().next().equals("market list"));
		click(ann, "row:0");
		click(ann, "ren");
		for (int i = 0; i < 20; i++) ann.key(Os.Key.BACKSPACE);
		type(ann, "FLAG");
		click(ann, "ok");
		check("files: a name another file has is refused (" + ann.toast() + ")", ann.files().containsKey("market list") && ann.toast().contains("already"));
		click(ann, "row:0");
		click(ann, "open");
		check("files: Open opens a note in Notes (" + ann.state().replace('\n', ' ') + ")", ann.windows().get(ann.windows().size() - 1).equals("notes") && ann.state().startsWith("Market list|bread"));
		click(ann, "task:files");
		click(ann, "row:1");
		click(ann, "del");
		check("files: Delete takes the file off the desk and off the server", !ann.files().containsKey("flag") && !Files.readString(dir.resolve(Sim.id("Ann") + ".txt")).contains("Flag"));

		Sim later = new Sim(dir);
		Os back = later.sit("Ann");
		check("files: the desk is there again after the server was stopped and started", back.files().size() == 1 && back.files().get("market list").body().startsWith("bread"));
	}

	private static void mail(Path dir) {
		Sim sim = new Sim(dir);
		Os ann = sim.sit("Ann");
		sim.desks.received(Sim.id("Ann"), "Ann", Wire.join(Wire.SAVE, Desk.NOTE, "Plan", "Meet at the castle."));
		click(ann, "app:mail");
		click(ann, "new");
		type(ann, "Nobody");
		click(ann, "f:body");
		type(ann, "hello?");
		click(ann, "send");
		check("mail: a name the server never saw is refused (" + ann.toast() + ")", ann.toast().contains("Nobody") && ann.state().contains("mode=2"));
		sim.join("Bob");
		click(ann, "f:to");
		for (int i = 0; i < 6; i++) ann.key(Os.Key.BACKSPACE);
		type(ann, "bob");
		click(ann, "f:subject");
		type(ann, "The plan");
		click(ann, "attach");
		check("mail: Attach takes a file of the desk (" + ann.state() + ")", ann.state().contains("with=plan"));
		click(ann, "send");
		check("mail: it is sent, whatever capitals the name was typed in (" + ann.toast() + ")", ann.toast().equals("Sent to Bob.") && ann.state().contains("mode=0"));
		check("mail: somebody who is at no laptop is told in chat", sim.told.size() == 1 && sim.told.get(0).startsWith("Bob: You have mail from Ann"));
		Os bob = sim.sit("Bob");
		Sim.draw(bob, 427, 240, -1, -1, 0);
		check("mail: it waits on their desk, and the bar shows it", bob.mails().size() == 1 && !bob.mails().get(0).read() && bob.place("app:mail") != null);
		click(bob, "app:mail");
		click(bob, "m:" + bob.mails().get(0).id());
		check("mail: opening a letter marks it read, on the server too", bob.mails().get(0).read() && sim.desks.desk(Sim.id("Bob")).mails.get(0).read());
		click(bob, "keep");
		check("mail: the file that came with it can be saved (" + bob.toast() + ")", bob.files().containsKey("plan") && bob.files().get("plan").body().equals("Meet at the castle."));
		click(bob, "reply");
		type(bob, "I will be there.");
		click(bob, "send");
		check("mail: a reply goes back at once to somebody who is at a laptop", ann.mails().size() == 1 && ann.mails().get(0).from().equals("Bob") && ann.mails().get(0).subject().equals("Re: The plan") && sim.told.size() == 1);
		click(ann, "m:" + ann.mails().get(0).id());
		click(ann, "del");
		check("mail: Delete throws a letter away", ann.mails().isEmpty() && sim.desks.desk(Sim.id("Ann")).mails.isEmpty());
		UUID bobId = Sim.id("Bob");
		for (int i = 0; i < Wire.MAILS + 5; i++) sim.desks.received(Sim.id("Ann"), "Ann", Wire.join(Wire.SEND, "Bob", "n" + i, "x", ""));
		check("mail: a letter box holds " + Wire.MAILS + " letters: read ones make room, unread ones are never lost (" + ann.toast() + ")",
				sim.desks.desk(bobId).mails.size() == Wire.MAILS && bob.mails().size() == Wire.MAILS && ann.toast().contains("full"));
	}

	private static void market(Path dir) {
		Sim sim = new Sim(dir);
		Os ann = sim.sit("Ann");
		click(ann, "app:market");
		click(ann, "get:calc");
		click(ann, "get:snake");
		check("market: Install puts the apps on the desktop", ann.place("app:calc") != null && ann.place("app:snake") != null && sim.desks.desk(Sim.id("Ann")).installed.size() == 2);
		click(ann, "app:calc");
		for (String k : new String[] {"7", "+", "5", "*", "3", "="}) click(ann, "k:" + k);
		check("calculator: 7 + 5 * 3 = as a pocket calculator does it (" + ann.state() + ")", ann.state().equals("36"));
		type(ann, "c0.1+0.2=");
		check("calculator: the keyboard works too, and 0.1 + 0.2 is 0.3 (" + ann.state() + ")", ann.state().equals("0.3"));
		type(ann, "5/0=");
		check("calculator: nothing is divided by nought (" + ann.state() + ")", ann.state().equals("Cannot"));
		click(ann, "app:snake");
		String start = ann.state();
		long t = 1000;
		Sim.draw(ann, 427, 240, -1, -1, t);
		ann.key(Os.Key.DOWN);
		for (int i = 0; i < 3; i++) Sim.draw(ann, 427, 240, -1, -1, t += 140);
		check("snake: it waits for a key, then moves (" + ann.state() + ")", start.contains("started=false") && start.contains("head=6,7") && ann.state().contains("head=6,10"));
		ann.key(Os.Key.UP);
		Sim.draw(ann, 427, 240, -1, -1, t += 140);
		check("snake: it cannot turn back on itself", ann.state().contains("head=6,11"));
		for (int i = 0; i < 10; i++) Sim.draw(ann, 427, 240, -1, -1, t += 140);
		check("snake: the wall ends the game (" + ann.state() + ")", ann.state().contains("alive=false"));
		ann.key(Os.Key.ENTER);
		check("snake: Enter begins again", ann.state().contains("alive=true") && ann.state().contains("length=3"));
		click(ann, "task:market");
		click(ann, "get:snake");
		check("market: Remove takes an app away, and its window goes", ann.place("app:snake") == null && !ann.windows().contains("snake"));
		click(ann, "app:settings");
		click(ann, "w:4");
		click(ann, "a:2");
		Os back = new Sim(dir).sit("Ann");
		check("settings: the wallpaper and the colour are kept", back.wallpaper() == 4 && back.accentIndex() == 2 && back.place("app:calc") == null);
		Sim.draw(back, 427, 240, -1, -1, 0);
		check("settings: and the apps taken from the market are still on the desk", back.place("app:calc") != null && back.place("app:snake") == null);
	}

	private static void guard(Path dir) throws Exception {
		Sim sim = new Sim(dir);
		UUID eve = Sim.id("Eve");
		sim.join("Eve");
		sim.desks.received(eve, "Eve", Wire.join(Wire.SAVE, Desk.NOTE, "Sneak", "x"));
		check("guard: somebody who sits at no laptop changes nothing", sim.desks.desk(eve).files.isEmpty());
		sim.sit("Eve");
		sim.desks.received(eve, "Eve", Wire.join(Wire.SAVE, Desk.NOTE, "Long", "x".repeat(Wire.BODY + 1)));
		sim.desks.received(eve, "Eve", Wire.join(Wire.SAVE, Desk.PICTURE, "Bad", "16:hello"));
		sim.desks.received(eve, "Eve", Wire.join(Wire.SAVE, "virus", "Bad2", "x"));
		sim.desks.received(eve, "Eve", Wire.join(Wire.INSTALL, "virus"));
		sim.desks.received(eve, "Eve", "x".repeat(Wire.MAX_CHARS + 1));
		sim.desks.received(eve, "Eve", null);
		check("guard: too long, no picture, an unknown kind, an unknown app: all refused", sim.desks.desk(eve).files.isEmpty() && sim.desks.desk(eve).installed.isEmpty());
		for (int i = 0; i < Wire.FILES + 3; i++) sim.desks.received(eve, "Eve", Wire.join(Wire.SAVE, Desk.NOTE, "n" + i, "x"));
		check("guard: a desk holds " + Wire.FILES + " files and not one more", sim.desks.desk(eve).files.size() == Wire.FILES);
		sim.desks.received(eve, "Eve", Wire.join(Wire.SAVE, Desk.PICTURE, "n1", picture(16, 1)));
		check("guard: a note is not written over by a picture of the same name", sim.desks.desk(eve).files.get("n1").kind().equals(Desk.NOTE));
		sim.desks.received(eve, "Eve", Wire.join(Wire.SEND, "Eve", "s".repeat(200), "b".repeat(Wire.LETTER + 1), ""));
		check("guard: a letter that is too long is not sent", sim.desks.desk(eve).mails.isEmpty());
		// The longest things there can be: every sign of them travels as two.
		sim.desks.received(eve, "Eve", Wire.join(Wire.DELETE, "n0"));
		String longest = Wire.join(Wire.SAVE, Desk.NOTE, "W".repeat(Wire.NAME), "\n".repeat(Wire.BODY));
		sim.desks.received(eve, "Eve", longest);
		sim.desks.received(eve, "Eve", Wire.join(Wire.SEND, "Eve", "s".repeat(Wire.SUBJECT), "\t".repeat(Wire.LETTER), "W".repeat(Wire.NAME)));
		int down = 0;
		for (String line : sim.sent) down = Math.max(down, line.length() - "Eve < ".length());
		check("guard: the longest file and the longest letter with it still travel (" + longest.length() + " up, " + down + " down)",
				longest.length() <= Wire.MAX_CHARS && down > 2 * Wire.BODY && down <= Wire.MAX_DOWN && sim.desks.desk(eve).mails.size() == 1 && sim.desks.desk(eve).mails.get(0).attachment().body().length() == Wire.BODY);
		Files.writeString(dir.resolve(Sim.id("Zed") + ".txt"), "desk\tZed\t99\t-3\t0\nfile\tnote\tOk\tfine\n\u0000garbage\tline\n");
		Desk zed = new Sim(dir).desks.desk(Sim.id("Zed"));
		check("guard: a desk file somebody meddled with still opens, with what is good in it", zed.files.size() == 1 && zed.wallpaper >= 0 && zed.wallpaper < Desk.WALLPAPERS && zed.accent >= 0 && zed.accent < Desk.ACCENTS);
		check("guard: nothing was reported as gone wrong", sim.warned.isEmpty());
	}

	private static void key(Os os, Os.Key k) {
		os.key(k);
		Sim.draw(os, 427, 240, -1, -1, Sim.clock);
	}

	private static void windows(Path dir) {
		Sim sim = new Sim(dir);
		Os ann = sim.sit("Ann");
		click(ann, "app:notes");
		int[] at = ann.windowAt("notes");
		check("windows: a window has three buttons: hide, fill the screen, close", ann.place("min") != null && ann.place("max") != null && ann.place("x") != null);
		click(ann, "max");
		int[] body = ann.place("f:body");
		check("windows: the middle button fills the screen, and Notes uses all of it", ann.maximised("notes") && ann.windowAt("notes")[0] < at[0]);
		int[] full = ann.windowAt("notes");
		click(ann, "f:body");
		type(ann, "wide");
		check("windows: the app works as before in a window that fills the screen (" + ann.state() + ")", ann.state().equals("|wide") && body != null);
		int[] title = ann.place("title");
		ann.mouseDown(title[0] - 60, title[1]);
		Sim.draw(ann, 427, 240, title[0], title[1] + 50, Sim.clock);
		ann.mouseUp();
		check("windows: a window that fills the screen is not moved", java.util.Arrays.equals(full, ann.windowAt("notes")));
		click(ann, "max");
		check("windows: the same button puts it back where it was, as large as it was", !ann.maximised("notes") && java.util.Arrays.equals(at, ann.windowAt("notes")));
		click(ann, "min");
		check("windows: the first button hides it in the bar; what was typed stays", ann.minimised("notes") && ann.windows().equals(List.of("notes")) && ann.place("f:body") == null && ann.place("task:notes") != null);
		type(ann, "lost");
		click(ann, "task:notes");
		check("windows: a click on the bar brings it back, and keys went nowhere meanwhile (" + ann.state() + ")", !ann.minimised("notes") && ann.state().equals("|wide"));
		click(ann, "task:notes");
		check("windows: a click on the bar hides the window in front", ann.minimised("notes"));
		click(ann, "app:notes");
		check("windows: opening the app again shows its window", !ann.minimised("notes") && ann.place("f:body") != null);
		click(ann, "app:calc");
		click(ann, "app:market");
		click(ann, "get:calc");
		click(ann, "app:calc");
		click(ann, "max");
		int[] seven = ann.place("k:7");
		click(ann, "k:7");
		check("windows: an app of a fixed size sits in the middle of a full screen and still works (" + ann.state() + ")", ann.maximised("calc") && ann.state().equals("7") && seven[0] > 150 && seven[0] < 280);
		click(ann, "x");
		check("windows: the third button closes", !ann.windows().contains("calc"));
		click(ann, "menu");
		check("windows: the menu holds every app and is not higher than the screen", ann.place("app:files") != null && ann.place("app:settings") != null && ann.place("power") != null && ann.place("app:files")[1] > 10);
	}

	private static void routers(Path dir) {
		Sim sim = new Sim(dir);
		Os ann = sim.sit("Ann", Sim.at(0, 0));
		click(ann, "app:net");
		check("router: without one, the laptop is on no network and says how to get one (" + ann.state() + ")", ann.network().isEmpty() && ann.state().equals("on= nets=0 picked="));
		sim.router("Ann", Sim.at(5, 0));
		sim.router("Bob", Sim.at(0, 20));
		sim.router("Cid", Sim.at(0, 25));
		sim.router("Dan", new Place("nether", 1, 64, 1));
		click(ann, "scan");
		Routers.Router mine = sim.desks.routers().at(Sim.at(5, 0));
		check("router: a laptop finds the routers within 24 blocks in its world, the nearest first (" + ann.state() + ")", ann.state().equals("on= nets=2 picked=Ann's Wi-Fi") && ann.place("n:" + mine.key()) != null);
		click(ann, "join");
		check("router: its owner joins it without a password", ann.network().equals("Ann's Wi-Fi") && mine.online.size() == 1);
		click(ann, "f:name");
		for (int i = 0; i < 12; i++) ann.key(Os.Key.BACKSPACE);
		type(ann, "Castle Net");
		click(ann, "rname");
		click(ann, "f:newpass");
		type(ann, "abc");
		click(ann, "rpass");
		check("router: a password of three letters is refused (" + ann.toast() + ")", !mine.locked() && ann.toast().contains("4 characters"));
		type(ann, "moat");
		click(ann, "rpass");
		check("router: the owner names it and sets a password (" + ann.toast() + ")", mine.name.equals("Castle Net") && mine.locked() && ann.network().equals("Castle Net") && ann.toast().equals("The password is set."));
		String kept = sim.desks.routers().toText();
		check("router: the password is not kept as it was typed", !kept.contains("moat") && kept.contains("Castle Net"));

		Os bob = sim.sit("Bob", Sim.at(2, 2));
		click(bob, "app:net");
		click(bob, "n:" + mine.key());
		click(bob, "join");
		check("router: nobody joins a locked network without its password (" + bob.toast() + ")", bob.network().isEmpty() && bob.toast().equals("This network needs its password."));
		click(bob, "f:pass");
		type(bob, "mote");
		click(bob, "join");
		check("router: a wrong password is refused (" + bob.toast() + ")", bob.network().isEmpty() && bob.toast().equals("That is not the password."));
		type(bob, "moat");
		key(bob, Os.Key.ENTER);
		Sim.draw(ann, 427, 240, -1, -1, Sim.clock);
		check("router: the right one lets the player on; both see who is on it (" + ann.state() + ")", bob.network().equals("Castle Net") && mine.online.size() == 2 && ann.place("kick:Bob") != null && bob.place("kick:Ann") == null);
		bob.key(Os.Key.ESCAPE);
		bob.key(Os.Key.ESCAPE);
		check("router: whoever gets up is off it", bob.off() && mine.online.size() == 1);
		bob = sim.sit("Bob", Sim.at(2, 2));
		check("router: sitting down again, the laptop is on it without asking", bob.network().equals("Castle Net") && mine.online.size() == 2);
		sim.desks.received(Sim.id("Bob"), "Bob", Wire.join(Wire.RNAME, mine.key(), "Bob rules"));
		sim.desks.received(Sim.id("Bob"), "Bob", Wire.join(Wire.RPASS, mine.key(), ""));
		sim.desks.received(Sim.id("Bob"), "Bob", Wire.join(Wire.KICK, mine.key(), "Ann"));
		check("router: only the owner renames it, changes the password, sends players off (" + bob.toast() + ")", mine.name.equals("Castle Net") && mine.locked() && mine.online.size() == 2 && bob.toast().startsWith("Only Ann"));
		click(ann, "kick:Bob");
		check("router: the owner sends a player off, who is told and has to give the password again (" + bob.toast() + ")", bob.network().isEmpty() && mine.online.size() == 1 && bob.toast().contains("took you off"));
		bob = sim.sit("Bob", Sim.at(2, 2));
		check("router: and is not on it by sitting down again", bob.network().isEmpty());
		sim.desks.received(Sim.id("Bob"), "Bob", Wire.join(Wire.JOIN, mine.key(), "moat"));
		check("router: with the password they are on it again", bob.network().equals("Castle Net"));
		click(ann, "f:newpass");
		type(ann, "drawbridge");
		click(ann, "rpass");
		check("router: a new password puts everybody but the owner off (" + bob.toast() + ")", bob.network().isEmpty() && ann.network().equals("Castle Net") && bob.toast().contains("changed"));
		for (int i = 0; i < Routers.TRIES; i++) sim.desks.received(Sim.id("Bob"), "Bob", Wire.join(Wire.JOIN, mine.key(), "guess" + i));
		sim.desks.received(Sim.id("Bob"), "Bob", Wire.join(Wire.JOIN, mine.key(), "drawbridge"));
		check("router: after five wrong passwords even the right one waits (" + bob.toast() + ")", bob.network().isEmpty() && bob.toast().startsWith("Too many wrong passwords"));
		sim.time += Routers.WAIT_MS + 1;
		sim.desks.received(Sim.id("Bob"), "Bob", Wire.join(Wire.JOIN, mine.key(), "drawbridge"));
		check("router: and is taken when the wait is over", bob.network().equals("Castle Net"));
		Os far = sim.sit("Cid", Sim.at(0, 40));
		sim.desks.received(Sim.id("Cid"), "Cid", Wire.join(Wire.JOIN, mine.key(), "drawbridge"));
		check("router: a laptop out of its reach cannot join, whatever it sends (" + far.toast() + ")", far.network().isEmpty() && far.toast().equals("That network is out of reach."));

		Sim again = new Sim(dir);
		Routers.Router same = again.desks.routers().at(Sim.at(5, 0));
		Os bobAgain = again.sit("Bob", Sim.at(2, 2));
		check("router: routers, their names, passwords and who may be on them outlast the server", again.desks.routers().count() == 4 && same.name.equals("Castle Net") && same.locked() && bobAgain.network().equals("Castle Net"));
		again.desks.routerRemoved(Sim.at(5, 0));
		check("router: a router that is broken takes its laptops off the network (" + bobAgain.toast() + ")", bobAgain.network().isEmpty() && bobAgain.toast().contains("is gone") && again.desks.routers().count() == 3);
		check("router: a right click says whose it is and how to use it", again.desks.routerSays(Sim.at(0, 20), Sim.id("Bob")).contains("Name it") && again.desks.routerSays(Sim.at(0, 20), Sim.id("Ann")).contains("Join it") && again.desks.routerSays(Sim.at(9, 9), Sim.id("Ann")) == null);
	}

	private static void trails(Path dir) {
		Sim sim = new Sim(dir);
		sim.router("Ann", Sim.at(0, 0));
		Routers.Router r = sim.desks.routers().at(Sim.at(0, 0));
		Os ann = sim.sit("Ann", Sim.at(1, 0)), bob = sim.sit("Bob", Sim.at(3, 0)), off = sim.sit("Cid", Sim.at(2, 0));
		click(off, "app:trails");
		check("trails: a laptop on no network is sent to the Network app", off.place("net") != null && off.place("sit") == null);
		sim.desks.received(Sim.id("Cid"), "Cid", Wire.SEAT);
		check("trails: and cannot take a seat by sending for one (" + off.toast() + ")", r.arena.seated() == 0 && off.toast().contains("no network"));
		for (Os os : new Os[] {ann, bob, off}) {
			String who = os.owner();
			sim.desks.received(Sim.id(who), who, Wire.join(Wire.JOIN, r.key(), ""));
		}
		click(ann, "app:trails");
		click(bob, "app:trails");
		click(ann, "sit");
		click(ann, "go");
		check("trails: one player cannot start alone (" + ann.toast() + ")", r.arena.state().equals(Arena.LOBBY) && ann.toast().contains("two players"));
		click(bob, "sit");
		check("trails: everybody on the router sees who sits (" + off.state() + ")", ann.state().startsWith("state=lobby seated=2 me=0") && bob.state().startsWith("state=lobby seated=2 me=1") && off.state().startsWith("state=lobby seated=2 me=-1"));
		key(bob, Os.Key.ENTER);
		check("trails: a round begins with a moment to get ready", r.arena.state().equals(Arena.RUN) && ann.state().startsWith("state=run") && r.arena.seats[0].x == 6);
		sim.tick(Arena.READY_TICKS - 1);
		check("trails: nothing moves before the start", r.arena.seats[0].x == 6 && r.arena.seats[1].x == Arena.COLS - 7);
		key(ann, Os.Key.LEFT);
		sim.tick(1 + Arena.STEP_TICKS);
		check("trails: the lights move a square a step; a light never turns straight back", r.arena.seats[0].x == 7 && r.arena.seats[1].x == Arena.COLS - 8 && r.arena.grid().charAt(6 * Arena.COLS + 6) == '0');
		key(ann, Os.Key.DOWN);
		type(bob, "w");
		sim.tick(Arena.STEP_TICKS);
		Sim.draw(ann, 427, 240, -1, -1, Sim.clock);
		check("trails: the arrows and WASD steer (" + ann.state() + ")", r.arena.seats[0].y == 7 && r.arena.seats[0].x == 7 && r.arena.seats[1].y == Arena.ROWS - 8 && ann.state().contains("sent=2"));
		sim.desks.received(Sim.id("Cid"), "Cid", Wire.join(Wire.TURN, "1"));
		sim.desks.received(Sim.id("Cid"), "Cid", Wire.SEAT);
		check("trails: who has no seat steers nothing and cannot sit down in the middle of a round", r.arena.seats[0].next == 2 && r.arena.seated() == 2);
		// Bob turns left again and has far to go; Ann runs down into the edge: 24 rows, she is in row 7.
		key(bob, Os.Key.LEFT);
		int steps = 0;
		while (r.arena.state().equals(Arena.RUN) && steps++ < 40) sim.tick(Arena.STEP_TICKS);
		Sim.draw(bob, 427, 240, -1, -1, Sim.clock);
		check("trails: who hits the edge is out; the last light wins the round (" + bob.state() + ", " + steps + " steps)", r.arena.state().equals(Arena.OVER) && r.arena.winner().equals("Bob") && r.arena.seats[1].score == 1 && steps == Arena.ROWS - 7
				&& bob.state().contains("winner=Bob") && off.state().contains("winner=Bob"));
		sim.tick(Arena.OVER_TICKS);
		check("trails: then the table is free for the next round, and the scores stay", r.arena.state().equals(Arena.LOBBY) && ann.state().startsWith("state=lobby seated=2") && r.arena.seats[1].score == 1);
		click(ann, "go");
		sim.tick(Arena.READY_TICKS);
		// Ann goes round a square and meets her own trail.
		key(ann, Os.Key.DOWN);
		sim.tick(Arena.STEP_TICKS);
		key(ann, Os.Key.LEFT);
		sim.tick(Arena.STEP_TICKS);
		key(ann, Os.Key.UP);
		sim.tick(Arena.STEP_TICKS);
		check("trails: a light goes where it is steered, turn after turn", r.arena.seats[0].alive && r.arena.seats[0].x == 5 && r.arena.seats[0].y == 6 && r.arena.state().equals(Arena.RUN));
		key(ann, Os.Key.RIGHT);
		sim.tick(Arena.STEP_TICKS);
		check("trails: a trail is a wall, one's own as well (" + r.arena.winner() + ")", r.arena.state().equals(Arena.OVER) && !r.arena.seats[0].alive && r.arena.winner().equals("Bob") && r.arena.seats[1].score == 2);
		sim.tick(Arena.OVER_TICKS);
		click(bob, "stand");
		click(ann, "bot+");
		check("trails: a bot takes a seat", r.arena.seated() == 2 && r.arena.seats[1].bot && r.arena.seats[1].name.equals("Bot 1"));
		click(ann, "go");
		int ticks = 0;
		while (!r.arena.state().equals(Arena.OVER) && ticks++ < 3000) sim.tick(1);
		check("trails: a round against the bot comes to an end (" + ticks + " ticks, winner " + r.arena.winner() + ")", r.arena.state().equals(Arena.OVER) && ticks > Arena.READY_TICKS + 30);
		sim.tick(Arena.OVER_TICKS);
		click(ann, "go");
		sim.tick(Arena.READY_TICKS + 6);
		ann.key(Os.Key.ESCAPE);
		ann.key(Os.Key.ESCAPE);
		boolean out = r.arena.seatOf(Sim.id("Ann")) < 0 && r.arena.state().equals(Arena.OVER);
		sim.tick(Arena.OVER_TICKS);
		check("trails: whoever leaves the laptop in a round is out, and an empty table is cleared", out && ann.off() && r.arena.seatOf(Sim.id("Ann")) < 0 && r.arena.seated() == 0 && r.arena.state().equals(Arena.LOBBY));
		ImageSurface shot = Sim.draw(bob, 427, 240, -1, -1, Sim.clock);
		check("trails: the board draws with few enough rectangles for the game (" + shot.fills + ")", shot.fills < 1500);
	}

	private static int count(String grid, char what) {
		int n = 0;
		for (int i = 0; i < grid.length(); i++) if (grid.charAt(i) == what) n++;
		return n;
	}

	/** Plays on until the round is over; the number of ticks it took, or -1 when it never ended. */
	private static int toTheEnd(Sim sim, Routers.Router r, int most) {
		for (int t = 0; t < most; t++) {
			if (r.arena.state().equals(Arena.OVER)) return t;
			sim.tick(1);
		}
		return r.arena.state().equals(Arena.OVER) ? most : -1;
	}

	/** The other games of a router: Tank Battle, Ping Pong, Snakes and Painters, each for two to four with bots. */
	private static void games(Path dir) {
		Sim sim = new Sim(dir);
		sim.router("Ann", Sim.at(0, 0));
		Routers.Router r = sim.desks.routers().at(Sim.at(0, 0));
		Arena a = r.arena;
		Os ann = sim.sit("Ann", Sim.at(1, 0)), bob = sim.sit("Bob", Sim.at(3, 0)), cid = sim.sit("Cid", Sim.at(2, 0));
		for (Os os : new Os[] {ann, bob, cid}) {
			String who = os.owner();
			sim.desks.received(Sim.id(who), who, Wire.join(Wire.JOIN, r.key(), ""));
			click(os, "app:trails");
		}
		check("games: five of them, and the first is Trails (" + ann.state() + ")", Arena.GAMES.length == 5 && a.game().equals(Arena.TRAILS) && ann.state().contains("game=trails"));
		boolean map = Arena.WIDE_COLS * Arena.WIDE_ROWS == 216;
		sim.desks.received(Sim.id("Cid"), "Cid", Wire.join(Wire.GAME, Arena.TANKS));
		check("games: who has no seat does not choose the game (" + cid.toast() + ")", a.game().equals(Arena.TRAILS) && cid.toast().contains("seat"));
		click(ann, "sit");
		click(bob, "sit");
		click(ann, "game+");
		check("games: a player chooses the next game, and all on the router see it (" + bob.state() + ")", map && a.game().equals(Arena.TANKS) && bob.state().contains("game=tanks") && cid.state().contains("game=tanks") && a.gameName().equals("Tank Battle"));
		sim.desks.received(Sim.id("Ann"), "Ann", Wire.join(Wire.GAME, "chess"));
		check("games: a game that is not there is not chosen (" + ann.toast() + ")", a.game().equals(Arena.TANKS) && ann.toast().contains("no such game"));

		// ---- Tank Battle
		click(ann, "go");
		String ground = a.grid();
		check("tanks: the ground has walls and bricks, the tanks stand in the corners with three lives (" + ann.state() + ")", ground.length() == 216 && count(ground, '#') == 20 && count(ground, '+') == 28 && a.seats[0].x == 1 && a.seats[0].y == 1
				&& a.seats[1].x == 16 && a.seats[1].y == 10 && ann.state().contains("hp=3,3,0,0"));
		sim.desks.received(Sim.id("Ann"), "Ann", Wire.join(Wire.GAME, Arena.PONG));
		check("tanks: the game is not changed in the middle of a round", a.game().equals(Arena.TANKS));
		sim.tick(Arena.READY_TICKS);
		key(ann, Os.Key.RIGHT);
		sim.tick(Arena.TANK_TICKS * 2);
		boolean drove = a.seats[0].x == 3 && a.seats[0].y == 1;
		ann.keyUp("RIGHT");
		sim.tick(Arena.TANK_TICKS * 3);
		check("tanks: a tank drives for as long as the key is held, and stops when it is let go (" + a.seats[0].x + ")", drove && a.seats[0].x == 3 && ann.state().contains("sent=-1"));
		type(ann, "s");
		ann.keyUp("s");
		sim.tick(Arena.TANK_TICKS * 2);
		check("tanks: a key that is only tapped is one step (" + a.seats[0].x + "," + a.seats[0].y + ")", a.seats[0].x == 3 && a.seats[0].y == 2 && a.seats[0].dir == 2);
		a.seats[1].x = 3;
		a.seats[1].y = 6;
		type(ann, " ");
		sim.tick(3);
		Sim.draw(ann, 427, 240, -1, -1, Sim.clock);
		boolean flying = a.seats[0].shot && ann.state().contains("shots=1");
		sim.tick(12);
		check("tanks: the space bar shoots, the shot flies, and a hit takes a life (" + ann.state() + ")", flying && !a.seats[0].shot && a.seats[1].hp == 2 && a.seats[1].alive && ann.state().contains("hp=3,2,0,0") && ann.state().contains("shots=0"));
		key(ann, Os.Key.LEFT);
		sim.tick(Arena.TANK_TICKS * 2);
		ann.keyUp("LEFT");
		check("tanks: a wall stops a tank, which still turns to it", a.seats[0].x == 3 && a.seats[0].y == 2 && a.seats[0].dir == 3);
		type(ann, " ");
		sim.tick(8);
		check("tanks: and stops a shot", !a.seats[0].shot && a.grid().charAt(2 * Arena.WIDE_COLS + 2) == '#');
		key(ann, Os.Key.RIGHT);
		ann.keyUp("RIGHT");
		sim.tick(Arena.TANK_TICKS * 2);
		type(ann, " ");
		sim.tick(8);
		check("tanks: a brick stops a tank, and a shot breaks it", a.seats[0].x == 3 && a.grid().charAt(2 * Arena.WIDE_COLS + 4) == '.' && count(a.grid(), '+') == 27);
		a.seats[1].hp = 1;
		key(ann, Os.Key.DOWN);
		ann.keyUp("DOWN");
		sim.tick(Arena.TANK_TICKS * 2);
		type(ann, " ");
		sim.tick(12);
		Sim.draw(bob, 427, 240, -1, -1, Sim.clock);
		check("tanks: the tank that loses its last life is out, and the last tank wins (" + bob.state() + ")", a.state().equals(Arena.OVER) && a.winner().equals("Ann") && a.seats[0].score == 1 && !a.seats[1].alive && bob.state().contains("winner=Ann"));
		sim.tick(Arena.OVER_TICKS);
		click(bob, "stand");
		click(ann, "bot+");
		click(ann, "go");
		sim.tick(Arena.READY_TICKS);
		int took = toTheEnd(sim, r, 8000);
		ImageSurface shot = Sim.draw(ann, 427, 240, -1, -1, Sim.clock);
		check("tanks: a bot finds a tank that stands still and shoots it (" + took + " ticks, winner " + a.winner() + ", " + shot.fills + " rectangles)", took > 20 && a.winner().equals("Bot 1") && a.seats[0].hp == 0 && shot.fills < 1500);
		sim.tick(Arena.OVER_TICKS);
		click(ann, "bot+");
		click(ann, "bot+");
		click(ann, "go");
		// Ann's tank is driven by the server for this round: four bots.
		a.seats[0].bot = true;
		sim.tick(Arena.READY_TICKS);
		took = toTheEnd(sim, r, 20000);
		a.seats[0].bot = false;
		check("tanks: four tanks of bots fight it out (" + took + " ticks, winner " + a.winner() + ")", a.seated() == 4 && took > 20 && !a.winner().isEmpty());
		sim.tick(Arena.OVER_TICKS);
		click(ann, "bot-");
		click(ann, "bot-");
		click(ann, "bot-");
		click(bob, "sit");

		// ---- Ping Pong
		click(bob, "game+");
		check("pong: the third game (" + ann.state() + ")", a.game().equals(Arena.PONG) && a.seated() == 2);
		click(ann, "go");
		sim.tick(Arena.READY_TICKS);
		check("pong: the ball waits in the middle, the bats in the middle of their sides, three lives each (" + a.ballX() + "," + a.ballY() + ")", a.ballX() == Arena.FIELD_W / 2 && a.ballY() == Arena.FIELD_H / 2 && a.seats[0].pad == 48 && a.seats[1].pad == 48
				&& a.seats[0].hp == 3 && a.grid().length() == Arena.COLS * Arena.ROWS);
		key(ann, Os.Key.UP);
		sim.tick(4);
		boolean up = a.seats[0].pad == 36;
		sim.tick(20);
		boolean top = a.seats[0].pad == Arena.PAD_SIDE / 2;
		ann.keyUp("UP");
		type(bob, "s");
		sim.tick(3);
		bob.keyUp("s");
		sim.tick(5);
		check("pong: a bat goes up and down for as long as the key is held, and no further than its side (" + a.seats[0].pad + ", " + a.seats[1].pad + ")", up && top && a.seats[0].pad == 12 && a.seats[1].pad == 57);
		int[] table = ann.place("table");
		Sim.draw(ann, 427, 240, table[0], table[1] + 10, Sim.clock);
		sim.tick(30);
		Sim.draw(ann, 427, 240, table[0], table[1] + 10, Sim.clock);
		int high = table[1] + 10 - (table[1] - Arena.FIELD_H / 2);
		check("pong: the bat follows the mouse over the table (" + a.seats[0].pad + ", mouse at " + high + ")", a.seats[0].aim == high && a.seats[0].pad == high && ann.state().contains("shots=1"));
		took = toTheEnd(sim, r, 40000);
		check("pong: who lets the ball past three times is out, and the other wins (" + took + " ticks, winner " + a.winner() + ", lives " + a.seats[0].hp + " and " + a.seats[1].hp + ")", took > 100 && !a.winner().isEmpty()
				&& (a.seats[0].hp == 0) != (a.seats[1].hp == 0));
		sim.tick(Arena.OVER_TICKS);
		click(ann, "bot+");
		click(ann, "bot+");
		click(ann, "go");
		sim.tick(Arena.READY_TICKS + 40);
		shot = Sim.draw(cid, 427, 240, -1, -1, Sim.clock);
		boolean four = a.seats[2].alive && a.seats[3].alive && a.seats[2].bot && a.seats[2].hp == 3 && cid.state().contains("shots=1");
		int x0 = a.ballX(), y0 = a.ballY();
		sim.tick(5);
		boolean moves = a.ballX() != x0 || a.ballY() != y0;
		took = toTheEnd(sim, r, 60000);
		int lives = 0;
		for (Arena.Seat seat : a.seats) if (seat.hp > 0) lives++;
		check("pong: four play it, a bat on every side, two of them bots (" + took + " ticks, winner " + a.winner() + ", " + shot.fills + " rectangles)", four && moves && took > 100 && lives == 1 && !a.winner().isEmpty() && shot.fills < 1500);
		sim.tick(Arena.OVER_TICKS);

		// ---- Snakes
		click(ann, "game+");
		click(ann, "go");
		check("snakes: the fourth game, with three apples on the board (" + ann.state() + ")", a.game().equals(Arena.SNAKES) && count(a.grid(), '*') == 3 && a.seats[0].hp == 1 && ann.state().contains("time=120"));
		sim.tick(Arena.READY_TICKS + Arena.STEP_TICKS * 6);
		check("snakes: a snake grows to four squares and then drags its tail (" + a.seats[0].hp + ")", a.seats[0].hp == 4 && a.seats[0].x == 12 && count(a.grid(), '0') == 4 && a.grid().charAt(6 * Arena.COLS + 6) == '.');
		key(ann, Os.Key.UP);
		took = toTheEnd(sim, r, 4000);
		shot = Sim.draw(ann, 427, 240, -1, -1, Sim.clock);
		int longest = 0;
		for (Arena.Seat seat : a.seats) longest = Math.max(longest, seat.hp);
		check("snakes: who runs into the edge is out and leaves the board; the bots eat apples until one is left or the time is up (" + took + " ticks, winner " + a.winner() + ", longest " + longest + ")",
				!a.seats[0].alive && count(a.grid(), '0') == 0 && took > 0 && took <= Arena.SNAKE_SECONDS * 20 + 10 && longest > 4 && count(a.grid(), '*') == 3 && shot.fills < 1500);
		sim.tick(Arena.OVER_TICKS);
		click(ann, "bot-");
		click(ann, "bot-");

		// ---- Painters
		click(ann, "game+");
		click(ann, "go");
		sim.tick(Arena.READY_TICKS);
		check("paint: the fifth game; each begins on one square of their colour (" + ann.state() + ")", a.game().equals(Arena.PAINT) && a.grid().length() == 216 && a.grid().charAt(Arena.WIDE_COLS + 1) == '0' && a.seats[1].hp == 1 && ann.state().contains("time=45"));
		key(ann, Os.Key.RIGHT);
		sim.tick(Arena.STEP_TICKS * 3);
		ann.keyUp("RIGHT");
		sim.tick(Arena.STEP_TICKS * 2);
		Sim.draw(ann, 427, 240, -1, -1, Sim.clock);
		check("paint: every square walked on takes the walker's colour (" + ann.state() + ")", a.seats[0].x == 4 && a.seats[0].hp == 4 && count(a.grid(), '0') == 4 && ann.state().contains("hp=4,1,0,0"));
		a.seats[1].x = 5;
		a.seats[1].y = 1;
		key(ann, Os.Key.RIGHT);
		sim.tick(Arena.STEP_TICKS * 3);
		ann.keyUp("RIGHT");
		check("paint: nobody walks through another painter", a.seats[0].x == 4);
		took = toTheEnd(sim, r, 2000);
		check("paint: after 45 seconds the most squares win (" + took + " ticks, winner " + a.winner() + ")", took > 700 && took <= Arena.PAINT_SECONDS * 20 && a.winner().equals("Ann") && a.seats[0].score >= 1);
		sim.tick(Arena.OVER_TICKS);
		click(ann, "bot+");
		click(ann, "bot+");
		click(ann, "go");
		sim.tick(Arena.READY_TICKS);
		took = toTheEnd(sim, r, 2000);
		shot = Sim.draw(ann, 427, 240, -1, -1, Sim.clock);
		int painted = count(a.grid(), '0') + count(a.grid(), '1') + count(a.grid(), '2') + count(a.grid(), '3');
		check("paint: bots paint as well, and better than two who stand still (" + painted + " squares, winner " + a.winner() + ", " + shot.fills + " rectangles)", painted > 150 && a.seats[2].hp + a.seats[3].hp > 100 && a.winner().startsWith("Bot") && shot.fills < 1500);
		sim.tick(Arena.OVER_TICKS);
		click(ann, "game+");
		check("games: after the fifth comes the first again, and the seats and scores stay (" + ann.state() + ")", a.game().equals(Arena.TRAILS) && a.seated() == 4 && a.seats[0].score >= 2);

		// A key pressed in one game must count again in the next: the real game found that it did not.
		click(ann, "go");
		sim.tick(Arena.READY_TICKS + Arena.STEP_TICKS * 2);
		key(ann, Os.Key.DOWN);
		ann.keyUp("DOWN");
		boolean turned = ann.state().contains("sent=2");
		toTheEnd(sim, r, 4000);
		sim.tick(Arena.OVER_TICKS);
		click(ann, "game+");
		click(ann, "go");
		sim.tick(Arena.READY_TICKS + Arena.TANK_TICKS);
		key(ann, Os.Key.DOWN);
		ann.keyUp("DOWN");
		sim.tick(Arena.TANK_TICKS * 2);
		boolean tapped = a.seats[0].x == 1 && a.seats[0].y == 2;
		key(ann, Os.Key.DOWN);
		sim.tick(Arena.TANK_TICKS);
		ann.keyUp("DOWN");
		int reached = a.seats[0].y;
		sim.tick(Arena.TANK_TICKS * 3);
		check("games: the same key as in the round before drives the tank in the next game (" + ann.state() + ")", turned && a.game().equals(Arena.TANKS) && tapped && reached == 3 && a.seats[0].y == 3);
	}

	private static void together(Path dir) {
		Sim sim = new Sim(dir);
		sim.router("Ann", Sim.at(0, 0));
		Routers.Router r = sim.desks.routers().at(Sim.at(0, 0));
		Os ann = sim.sit("Ann", Sim.at(1, 0)), bob = sim.sit("Bob", Sim.at(3, 0));
		for (String app : new String[] {"chat", "board"}) {
			sim.desks.received(Sim.id("Ann"), "Ann", Wire.join(Wire.INSTALL, app));
			sim.desks.received(Sim.id("Bob"), "Bob", Wire.join(Wire.INSTALL, app));
		}
		sim.desks.received(Sim.id("Ann"), "Ann", Wire.join(Wire.JOIN, r.key(), ""));
		click(bob, "app:chat");
		check("chat: off the network there is nobody to talk to", bob.place("net") != null && bob.place("f:say") == null);
		sim.desks.received(Sim.id("Bob"), "Bob", Wire.join(Wire.CHAT, "anybody?"));
		check("chat: and nothing is said by sending it anyway", ann.state().isEmpty() && r.online.size() == 1);
		click(ann, "app:chat");
		type(ann, "Who wants to play Trails?");
		key(ann, Os.Key.ENTER);
		sim.desks.received(Sim.id("Bob"), "Bob", Wire.join(Wire.JOIN, r.key(), ""));
		Sim.draw(bob, 427, 240, -1, -1, Sim.clock);
		check("chat: what was said before is there for who joins later (" + bob.state() + ")", bob.state().equals("lines=1 last=Ann: Who wants to play Trails?"));
		sim.time += 1000;
		type(bob, "Me!");
		click(bob, "send");
		check("chat: everybody on the router reads it (" + ann.state() + ")", ann.state().equals("lines=2 last=Bob: Me!"));
		sim.desks.received(Sim.id("Bob"), "Bob", Wire.join(Wire.CHAT, "x".repeat(500)));
		sim.time += 1000;
		sim.desks.received(Sim.id("Bob"), "Bob", Wire.join(Wire.CHAT, "y".repeat(500)));
		check("chat: lines that come too fast are dropped, long ones are cut", ann.state().equals("lines=3 last=Bob: " + "y".repeat(Wire.SAY_CHARS)));

		click(ann, "app:board");
		click(bob, "app:board");
		click(ann, "c:5");
		int[] at = ann.place("board");
		ann.mouseDown(at[0], at[1]);
		Sim.draw(ann, 427, 240, at[0] + 4, at[1], Sim.clock);
		Sim.draw(ann, 427, 240, at[0] + 8, at[1], Sim.clock);
		ann.mouseUp();
		Sim.draw(ann, 427, 240, at[0] + 12, at[1], Sim.clock);
		Sim.draw(bob, 427, 240, -1, -1, Sim.clock);
		check("board: what one draws the other sees, dot for dot (" + bob.state() + ")", bob.state().equals("dots=3 colour=3") && ann.state().equals("dots=3 colour=5") && r.board().charAt(16 * 32 + 16) == '5');
		sim.desks.received(Sim.id("Bob"), "Bob", Wire.join(Wire.DOT, "40", "2", "5"));
		sim.desks.received(Sim.id("Bob"), "Bob", Wire.join(Wire.DOT, "2", "2", "x"));
		sim.desks.received(Sim.id("Bob"), "Bob", Wire.WIPE);
		check("board: dots off the board and colours that are none are not taken; only the owner wipes it (" + bob.toast() + ")", bob.state().startsWith("dots=3") && bob.toast().startsWith("Only Ann"));
		click(bob, "keep");
		Desk.File copy = sim.desks.desk(Sim.id("Bob")).files.get("board of ann's wi-fi");
		check("board: Keep a copy saves the board as a picture of one's own (" + bob.toast() + ")", copy != null && Desk.pictureSize(copy.body()) == 32 && copy.body().contains("555"));
		sim.desks.flush();
		check("board: the board outlasts the server", new Sim(dir).desks.routers().at(Sim.at(0, 0)).board().charAt(16 * 32 + 17) == '5');
		click(ann, "wipe");
		Sim.draw(bob, 427, 240, -1, -1, Sim.clock);
		check("board: the owner wipes it for everybody", bob.state().startsWith("dots=0") && ann.state().startsWith("dots=0"));
	}

	private static void browser(Path dir) {
		Sim sim = new Sim(dir);
		sim.router("Ann", Sim.at(0, 0));
		Routers.Router r = sim.desks.routers().at(Sim.at(0, 0));
		Os ann = sim.sit("Ann", Sim.at(1, 0));
		click(ann, "app:browser");
		check("browser: without a network it says so (" + ann.state() + ")", ann.state().startsWith("at=home.dyna title=No network waiting=false"));
		sim.desks.received(Sim.id("Ann"), "Ann", Wire.join(Wire.JOIN, r.key(), ""));
		click(ann, "home");
		check("browser: on a router the home page comes, with its links (" + ann.state() + ")", ann.state().equals("at=home.dyna title=Home waiting=false guest=false links=8 back=0"));
		click(ann, "l:1");
		check("browser: a link opens its page; the server writes what it knows of its world (" + ann.state() + ")", ann.state().startsWith("at=world.dyna title=World") && sim.sent.get(sim.sent.size() - 1).contains("Clear sky"));
		click(ann, "back");
		check("browser: the arrow goes back", ann.state().startsWith("at=home.dyna title=Home") && ann.state().endsWith("back=0"));
		click(ann, "f:address");
		for (int i = 0; i < 20; i++) ann.key(Os.Key.BACKSPACE);
		type(ann, "HTTPS://www.Wiki.dyna/Router/");
		key(ann, Os.Key.ENTER);
		check("browser: an address is typed any way and found (" + ann.state() + ")", ann.state().startsWith("at=wiki.dyna/router title=Wiki: the router"));
		for (int i = 0; i < 30; i++) ann.key(Os.Key.BACKSPACE);
		type(ann, "minecraft.net");
		click(ann, "go");
		check("browser: an address nothing answers at says so, with a way home (" + ann.state() + ")", ann.state().startsWith("at=minecraft.net title=Not found") && ann.state().contains("links=1"));
		for (int i = 0; i < 30; i++) ann.key(Os.Key.BACKSPACE);
		type(ann, "dynatok.com");
		key(ann, Os.Key.ENTER);
		check("browser: dynatok.com without the Pocket Phone says what is missing (" + ann.state() + ")", ann.state().startsWith("at=dynatok.com title=DynaTok waiting=false guest=false links=1"));
		List<String> seen = new java.util.ArrayList<>();
		ann.guest("dynatok", new Guest() {
			public void draw(Surface s, int x, int y, int w, int h, int mx, int my) {
				s.fill(x, y, w, h, 0xFF102030);
				if (seen.isEmpty() || !seen.get(seen.size() - 1).startsWith("draw")) seen.add("draw " + w + "x" + h);
			}

			public void down(int px, int py) {
				seen.add("down " + (px > 0 && py > 0));
			}

			public void up(int px, int py) {
				seen.add("up");
			}

			public void scroll(int px, int py, int lines) {
				seen.add("scroll " + lines);
			}

			public boolean key(Os.Key k) {
				seen.add("key " + k);
				return true;
			}

			public void typed(String text) {
				seen.add("typed " + text);
			}

			public void shown(boolean on) {
				seen.add(on ? "shown" : "hidden");
			}
		});
		click(ann, "go");
		check("browser: with it, dynatok.com is DynaTok itself inside the page (" + seen + ")", ann.state().contains("guest=true") && seen.equals(List.of("shown", "draw 258x129")));
		click(ann, "guest");
		type(ann, "nice");
		ann.key(Os.Key.DOWN);
		int[] page = ann.place("guest");
		ann.scroll(page[0], page[1], -1);
		check("browser: the mouse and the keys go to it (" + seen + ")", seen.subList(2, seen.size()).equals(List.of("down true", "up", "draw 258x129", "typed nice", "key DOWN", "scroll -1")));
		click(ann, "max");
		check("browser: in a window that fills the screen it has all the room (" + seen.get(seen.size() - 1) + ")", seen.get(seen.size() - 1).equals("draw 399x168"));
		click(ann, "f:address");
		type(ann, "x");
		check("browser: a click on the address takes the keys back", !seen.contains("typed x"));
		click(ann, "home");
		check("browser: leaving the page tells it (" + ann.state() + ")", seen.get(seen.size() - 1).equals("hidden") && ann.state().contains("title=Home") && ann.state().contains("guest=false"));
		click(ann, "l:0");
		click(ann, "x");
		check("browser: closing the window tells it, too", seen.get(seen.size() - 1).equals("hidden") && seen.get(seen.size() - 3).equals("shown"));
		check("browser: every page of the little web has a way on", Web.page("jokes.dyna", "Ann", "N", List.of(), 5000)[1].contains("](") && Web.page("wiki.dyna/cloud", "Ann", "N", List.of(), 0)[1].contains("Dyna Drive") && Web.address("  ").equals(Web.HOME));
	}

	private static String browse(Os os, String address) {
		click(os, "f:address");
		for (int i = 0; i < 40; i++) os.key(Os.Key.BACKSPACE);
		type(os, address);
		key(os, Os.Key.ENTER);
		return Sim.draw(os, 427, 240, -1, -1, Sim.clock).said.toString();
	}

	/** photos.dyna: the photos and videos of the phone, for a desk that is signed in to Dyna Cloud. */
	private static void photos(Path dir) {
		Sim sim = new Sim(dir);
		UUID annId = Sim.id("Ann");
		sim.router("Ann", Sim.at(0, 0));
		Routers.Router r = sim.desks.routers().at(Sim.at(0, 0));
		Os ann = sim.sit("Ann", Sim.at(1, 0));
		sim.desks.received(annId, "Ann", Wire.join(Wire.JOIN, r.key(), ""));
		List<String> seen = new java.util.ArrayList<>();
		ann.guest("photos", new Guest() {
			public void draw(Surface s, int x, int y, int w, int h, int mx, int my) {
				if (seen.isEmpty() || !seen.get(seen.size() - 1).startsWith("draw")) seen.add("draw " + w + "x" + h);
			}

			public void down(int px, int py) {
				seen.add("down");
			}

			public void up(int px, int py) {
				seen.add("up");
			}

			public void scroll(int px, int py, int lines) {
			}

			public boolean key(Os.Key k) {
				seen.add("key " + k);
				return true;
			}

			public void typed(String text) {
				seen.add("typed " + text);
			}

			public void shown(boolean on) {
				seen.add(on ? "shown" : "hidden");
			}
		});
		click(ann, "app:browser");
		String said = Sim.draw(ann, 427, 240, -1, -1, Sim.clock).said.toString();
		check("photos: the home page has a link to them", said.contains("Photos: the photos and videos of your phone"));
		said = browse(ann, "photos.dyna");
		check("photos: on a server without the Pocket Phone the page says so (" + ann.state() + ")", ann.state().startsWith("at=photos.dyna title=Photos waiting=false guest=false") && said.contains("No photos here") && seen.isEmpty());
		sim.cloud();
		sim.accounts.put("Ann", "secret-pass");
		said = browse(ann, "dynacloud.com");
		check("photos: a desk that is not signed in to Dyna Cloud is sent to the Cloud app (" + ann.state() + ")", ann.state().contains("guest=false") && said.contains("Sign in to Dyna Cloud first") && seen.isEmpty());
		sim.desks.received(annId, "Ann", Wire.join(Wire.CLOUD, "in", "secret-pass"));
		check("photos: signing in (" + ann.cloud() + ")", ann.cloud().equals("on"));
		browse(ann, "photos.dyna");
		check("photos: signed in, the page is the phone's photos and videos (" + ann.state() + " " + seen + ")", ann.state().startsWith("at=photos.dyna title=Photos waiting=false guest=true") && seen.equals(List.of("shown", "draw 258x129")));
		click(ann, "guest");
		type(ann, "m");
		ann.key(Os.Key.RIGHT);
		check("photos: the mouse and the keys go to the page (" + seen + ")", seen.subList(2, seen.size()).equals(List.of("down", "up", "draw 258x129", "typed m", "key RIGHT")));
		browse(ann, "dynatok.com");
		check("photos: another address ends the page (" + seen.get(seen.size() - 1) + ")", seen.get(seen.size() - 1).equals("hidden"));
		sim.desks.received(annId, "Ann", Wire.join(Wire.CLOUD, "out"));
		said = browse(ann, "photos.dyna");
		check("photos: signed out, they are not shown any more (" + ann.cloud() + " " + ann.state() + ")", ann.cloud().equals("off") && ann.state().contains("guest=false") && said.contains("Sign in to Dyna Cloud first"));
		// Without the mod in the player's game (no guest), a signed-in desk is told what is missing.
		Sim other = new Sim(dir.resolve("b"));
		other.router("Bob", Sim.at(0, 0));
		Os bob = other.sit("Bob", Sim.at(1, 0));
		other.desks.received(Sim.id("Bob"), "Bob", Wire.join(Wire.JOIN, other.desks.routers().at(Sim.at(0, 0)).key(), ""));
		other.cloud();
		other.accounts.put("Bob", "secret-pass");
		other.desks.received(Sim.id("Bob"), "Bob", Wire.join(Wire.CLOUD, "in", "secret-pass"));
		click(bob, "app:browser");
		said = browse(bob, "photos.dyna");
		check("photos: with a Pocket Phone too old for it, the page says what is needed (" + bob.state() + ")", bob.state().contains("guest=false") && said.contains("Your photos cannot be shown here"));
	}

	private static void cloud(Path dir) {
		Sim sim = new Sim(dir);
		Os ann = sim.sit("Ann");
		click(ann, "app:cloud");
		check("cloud: on a server without the Pocket Phone it says so (" + ann.state() + ")", ann.state().equals("cloud=none") && ann.place("in") == null);
		sim.desks.received(Sim.id("Ann"), "Ann", Wire.join(Wire.CLOUD, "in", "anything"));
		check("cloud: and nobody signs in by sending a password anyway (" + ann.toast() + ")", !sim.desks.desk(Sim.id("Ann")).cloud && ann.toast().contains("Pocket Phone"));
		sim.cloud();
		click(ann, "look");
		check("cloud: without an account it sends the player to their phone (" + ann.state() + ")", ann.state().equals("cloud=new"));
		sim.accounts.put("Ann", "secret-pass");
		click(ann, "look");
		click(ann, "f:pass");
		type(ann, "wrong-pass");
		click(ann, "in");
		check("cloud: the phone's cloud says whether the password is right; a wrong one is refused (" + ann.toast() + ")", ann.state().equals("cloud=off") && sim.wrongPasswords == 1 && ann.toast().equals("That is not the password."));
		check("cloud: not signed in, the phone sees none of the files", !sim.desks.driveOn(Sim.id("Ann")) && sim.desks.driveFiles(Sim.id("Ann")).isEmpty() && sim.desks.driveSave(Sim.id("Ann"), Desk.NOTE, "N", "x") != null);
		type(ann, "secret-pass");
		key(ann, Os.Key.ENTER);
		check("cloud: the right password signs in (" + ann.toast() + ")", ann.state().equals("cloud=on") && ann.cloud().equals("on") && sim.desks.driveOn(Sim.id("Ann")) && ann.place("out") != null);
		sim.desks.received(Sim.id("Ann"), "Ann", Wire.join(Wire.SAVE, Desk.NOTE, "Plan", "a gate"));
		check("cloud: signed in, the phone sees the laptop's files", sim.desks.driveFiles(Sim.id("Ann")).size() == 1 && sim.desks.driveFiles(Sim.id("Ann")).get(0).body().equals("a gate"));
		String problem = sim.desks.driveSave(Sim.id("Ann"), Desk.NOTE, "Plan", "a gate and a moat");
		String second = sim.desks.driveSave(Sim.id("Ann"), Desk.NOTE, "From the phone", "hello laptop");
		check("cloud: what the phone writes is on the laptop's screen the same moment", problem == null && second == null && ann.files().get("plan").body().equals("a gate and a moat") && ann.files().containsKey("from the phone"));
		check("cloud: the phone's files obey the laptop's rules", sim.desks.driveSave(Sim.id("Ann"), Desk.PICTURE, "Bad", "16:zz") != null && sim.desks.driveSave(Sim.id("Ann"), Desk.NOTE, " ", "x") != null
				&& sim.desks.driveSave(Sim.id("Ann"), Desk.PICTURE, "Plan", picture(16, 2)) != null);
		check("cloud: the phone deletes a file, and it is gone from the screen", sim.desks.driveDelete(Sim.id("Ann"), "From the phone") && !ann.files().containsKey("from the phone") && !sim.desks.driveDelete(Sim.id("Ann"), "No such"));
		ann.key(Os.Key.ESCAPE);
		ann.key(Os.Key.ESCAPE);
		check("cloud: the phone writes while nobody sits at a laptop, too", sim.desks.driveSave(Sim.id("Ann"), Desk.NOTE, "Later", "written on the way") == null);
		Sim again = new Sim(dir);
		again.cloud();
		again.accounts.put("Ann", "secret-pass");
		ann = again.sit("Ann");
		check("cloud: the sign-in outlasts the server, and the files with it", ann.cloud().equals("on") && ann.files().containsKey("later") && again.desks.driveOn(Sim.id("Ann")));
		click(ann, "app:cloud");
		click(ann, "out");
		check("cloud: Sign out takes the files off the phone again (" + ann.state() + ")", ann.state().equals("cloud=off") && !again.desks.driveOn(Sim.id("Ann")) && again.desks.driveFiles(Sim.id("Ann")).isEmpty());
		Sim none = new Sim(dir);
		check("cloud: signed in, but the Pocket Phone is gone from the server: nothing is shared", !none.desks.driveOn(Sim.id("Ann")));
	}

	private static void more(Path dir) {
		Sim sim = new Sim(dir);
		Os ann = sim.sit("Ann");
		click(ann, "app:market");
		check("market: fifteen apps, eight to a page (" + ann.state() + ")", ann.state().equals("page=1 of 2") && ann.place("get:calc") != null && ann.place("get:home") != null && ann.place("get:dynafy") == null);
		for (String app : Desk.OPTIONAL) {
			if (ann.place("get:" + app) == null) click(ann, "next");
			click(ann, "get:" + app);
		}
		check("market: all fifteen apps can be taken (" + sim.desks.desk(Sim.id("Ann")).installed + ")", sim.desks.desk(Sim.id("Ann")).installed.size() == 15 && Desk.OPTIONAL.size() == 15 && ann.state().equals("page=2 of 2"));
		click(ann, "next");
		check("market: after the last page the first comes again (" + ann.state() + ")", ann.state().equals("page=1 of 2"));
		click(ann, "x");
		ImageSurface full = Sim.draw(ann, 427, 240, -1, -1, Sim.clock);
		check("desktop: twenty-six icons fit, with few enough rectangles for the game (" + full.fills + ")", ann.place("app:skin") != null && ann.place("app:skin")[1] < 220 && ann.place("app:skin")[0] < 330 && full.fills < 1500);
		sim.desks.received(Sim.id("Ann"), "Ann", Wire.join(Wire.SAVE, Desk.NOTE, "List", "bread\nmilk"));
		sim.desks.received(Sim.id("Ann"), "Ann", Wire.join(Wire.SAVE, Desk.PICTURE, "Dot", picture(16, 3)));
		click(ann, "app:term");
		type(ann, "ls");
		key(ann, Os.Key.ENTER);
		check("terminal: ls lists the files (" + ann.state() + ")", ann.state().equals("pic  Dot  16x16"));
		type(ann, "cat list");
		key(ann, Os.Key.ENTER);
		check("terminal: cat reads a note (" + ann.state() + ")", ann.state().equals("milk"));
		type(ann, "cat Dot");
		key(ann, Os.Key.ENTER);
		check("terminal: and shows a picture in letters (" + ann.state() + ")", ann.state().equals("%".repeat(16)));
		type(ann, "echo dig straight down > Advice");
		key(ann, Os.Key.ENTER);
		check("terminal: echo with > writes a note", sim.desks.desk(Sim.id("Ann")).files.get("advice").body().equals("dig straight down"));
		type(ann, "rm list");
		key(ann, Os.Key.ENTER);
		check("terminal: rm deletes a file (" + ann.state() + ")", !ann.files().containsKey("list") && ann.state().equals("removed List"));
		type(ann, "cowsay hi");
		key(ann, Os.Key.ENTER);
		type(ann, "sudo");
		key(ann, Os.Key.ENTER);
		check("terminal: what it does not know it says (" + ann.state() + ")", ann.state().equals("sudo: no such command. Try: help"));
		type(ann, "open calculator");
		key(ann, Os.Key.ENTER);
		check("terminal: open starts an app", ann.windows().equals(List.of("term", "calc")));
		click(ann, "x");
		click(ann, "x");

		Sim.clock += 1234;
		click(ann, "app:sweeper");
		click(ann, "s:40");
		String first = ann.state();
		check("sweeper: the first square is never a creeper, and opens the free ones around it (" + first + ")", first.contains("dead=false") && !first.startsWith("open=0 ") && !first.startsWith("open=1 "));
		click(ann, "flag");
		click(ann, "s:0");
		boolean flagged = ann.state().contains("flags=1") || first.equals(ann.state());
		click(ann, "flag");
		click(ann, "s:0");
		check("sweeper: a flagged square is not opened by a click (" + ann.state() + ")", flagged && ann.state().contains("dead=false"));
		boolean boom = false;
		for (int i = 0; i < 108 && !boom; i++) {
			click(ann, "s:" + i);
			boom = ann.state().contains("dead=true") || ann.state().contains("won=true");
		}
		String end = ann.state();
		click(ann, "s:107");
		check("sweeper: the game ends with a creeper or a cleared field, and then nothing opens (" + end + ")", boom && end.equals(ann.state()));
		click(ann, "new");
		check("sweeper: New begins again", ann.state().equals("open=0 dead=false won=false flags=0 flagging=false"));
		click(ann, "x");

		click(ann, "app:slide");
		String begun = ann.state();
		check("slide: it begins with two tiles (" + begun + ")", begun.startsWith("score=0 over=false tiles=") && begun.replace(".", "").length() == begun.length() - 14);
		for (int i = 0; i < 400 && ann.state().contains("over=false"); i++) key(ann, new Os.Key[] {Os.Key.LEFT, Os.Key.DOWN, Os.Key.RIGHT, Os.Key.UP}[i % 4]);
		String played = ann.state();
		int score = Wire.number(played.substring(6, played.indexOf(' ')), 0);
		check("slide: tiles join and the score grows until no move is left (" + played + ")", score > 50 && played.contains("over=true"));
		key(ann, Os.Key.ENTER);
		check("slide: Enter begins again", ann.state().startsWith("score=0 over=false"));
	}

	private static void lock(Path dir) {
		Sim sim = new Sim(dir);
		UUID annId = Sim.id("Ann");
		Os ann = sim.sit("Ann");
		sim.desks.received(annId, "Ann", Wire.join(Wire.SAVE, Desk.NOTE, "Secret", "the diamonds are under the bed"));
		click(ann, "app:settings");
		click(ann, "f:pass");
		type(ann, "abc");
		click(ann, "lock");
		check("lock: a password of three letters is refused (" + ann.toast() + ")", !ann.hasLock() && ann.toast().contains("4 characters"));
		type(ann, "hunter2");
		key(ann, Os.Key.ENTER);
		check("lock: the desk gets a password (" + ann.toast() + " / " + ann.state() + ")", ann.hasLock() && sim.desks.desk(annId).locked() && ann.state().equals("widgets=3 lock=true"));
		String kept = sim.desks.desk(annId).toText();
		check("lock: the password is not kept as it was typed", !kept.contains("hunter2") && kept.contains("lock\t"));
		ann.key(Os.Key.ESCAPE);
		ann.key(Os.Key.ESCAPE);

		Sim again = new Sim(dir);
		ann = again.sit("Ann");
		Sim.draw(ann, 427, 240, -1, -1, Sim.clock);
		check("lock: the next time the desk shows only its lock: no files, no apps, no mail", ann.locked() && ann.files().isEmpty() && ann.place("app:files") == null && ann.place("unlock") != null && ann.owner().equals("Ann"));
		boolean leaked = false;
		for (String line : again.sent) if (line.contains("diamonds")) leaked = true;
		check("lock: nothing of the desk was sent to the screen", !leaked);
		again.desks.received(annId, "Ann", Wire.join(Wire.SAVE, Desk.NOTE, "Sneak", "x"));
		again.desks.received(annId, "Ann", Wire.join(Wire.INSTALL, "snake"));
		again.desks.received(annId, "Ann", Wire.join(Wire.LOCK, "set", ""));
		check("lock: a screen that asks for more than the lock gets nothing done", !again.desks.desk(annId).files.containsKey("sneak") && again.desks.desk(annId).installed.isEmpty() && again.desks.desk(annId).locked());
		type(ann, "hunter3");
		key(ann, Os.Key.ENTER);
		check("lock: a wrong password does not open it (" + ann.toast() + ")", ann.locked() && ann.toast().equals("That is not the password. 4 tries left."));
		type(ann, "hunter2");
		click(ann, "unlock");
		check("lock: the right one does, and the desk is all there", !ann.locked() && ann.files().containsKey("secret") && ann.place("app:files") != null);
		ann.key(Os.Key.ESCAPE);

		ann = again.sit("Ann");
		for (int i = 0; i < 5; i++) {
			type(ann, "wrong" + i);
			key(ann, Os.Key.ENTER);
		}
		check("lock: five wrong passwords and it waits (" + ann.toast() + ")", ann.toast().equals("Too many wrong passwords. Wait 30 seconds."));
		type(ann, "hunter2");
		key(ann, Os.Key.ENTER);
		check("lock: while it waits even the right one is not looked at (" + ann.toast() + ")", ann.locked() && ann.toast().startsWith("Too many wrong passwords. Wait "));
		again.time += 31_000;
		type(ann, "hunter2");
		key(ann, Os.Key.ENTER);
		check("lock: after the wait the right one opens it", !ann.locked());
		ann.key(Os.Key.ESCAPE);

		// Bob has his own desk at the same laptop: no lock, his own files.
		Os bob = again.sit("Bob");
		check("lock: another player at the same laptop has a desk of their own, unlocked", !bob.locked() && bob.files().isEmpty() && bob.owner().equals("Bob"));
		again.desks.received(Sim.id("Bob"), "Bob", Wire.join(Wire.LOCK, "reset", "Ann"));
		check("lock: only an operator takes somebody's password away (" + bob.toast() + ")", again.desks.desk(annId).locked() && bob.toast().contains("operator"));
		again.admins.add("Bob");
		again.desks.received(Sim.id("Bob"), "Bob", Wire.join(Wire.LOCK, "reset", "Ann"));
		check("lock: an operator does (" + bob.toast() + ")", !again.desks.desk(annId).locked() && bob.toast().equals("Ann's desk has no password now."));
		again.desks.received(annId, "Ann", Wire.join(Wire.CLOSE));
		ann = again.sit("Ann");
		check("lock: and the desk opens at once again", !ann.locked() && !ann.hasLock());
		click(ann, "app:settings");
		click(ann, "f:pass");
		type(ann, "moat");
		click(ann, "lock");
		check("lock: the command of the server takes it off as well", ann.hasLock() && again.desks.unlockDesk("ann") && !again.desks.desk(annId).locked() && !again.desks.unlockDesk("nobody"));
	}

	private static void widgets(Path dir) {
		Sim sim = new Sim(dir);
		UUID annId = Sim.id("Ann");
		Os ann = sim.sit("Ann");
		Sim.draw(ann, 427, 240, -1, -1, Sim.clock);
		check("widgets: a new desk shows the clock, and no calculator", ann.widgets() == 3 && ann.place("wid:clock") != null && ann.place("sum:7") == null);
		click(ann, "app:notes");
		click(ann, "f:name");
		type(ann, "Shopping");
		click(ann, "f:body");
		type(ann, "bread, milk and a saddle");
		click(ann, "pin");
		check("widgets: Pin in Notes saves the note and pins it (" + ann.toast() + ")", ann.pins().equals(List.of("shopping")) && ann.files().containsKey("shopping") && ann.toast().contains("pinned"));
		ann.key(Os.Key.ESCAPE);
		ImageSurface desk = Sim.draw(ann, 427, 240, -1, -1, Sim.clock);
		check("widgets: the note is on the wallpaper, with its words", ann.place("note:shopping") != null && desk.said.contains("Shopping") && desk.said.toString().contains("bread, milk"));
		click(ann, "note:shopping");
		check("widgets: a click on it opens it in Notes (" + ann.state() + ")", ann.windows().equals(List.of("notes")) && ann.state().equals("Shopping|bread, milk and a saddle"));
		ann.key(Os.Key.ESCAPE);
		for (String n : new String[] {"B", "C", "D"}) {
			sim.desks.received(annId, "Ann", Wire.join(Wire.SAVE, Desk.NOTE, n, "x"));
			sim.desks.received(annId, "Ann", Wire.join(Wire.PIN, n, "1"));
		}
		check("widgets: three notes can be pinned, not four (" + ann.toast() + ")", ann.pins().size() == 3 && ann.toast().startsWith("Three notes"));
		sim.desks.received(annId, "Ann", Wire.join(Wire.SAVE, Desk.PICTURE, "Dot", picture(16, 3)));
		sim.desks.received(annId, "Ann", Wire.join(Wire.PIN, "C", "0"));
		sim.desks.received(annId, "Ann", Wire.join(Wire.PIN, "Dot", "1"));
		check("widgets: a picture is not pinned (" + ann.toast() + ")", ann.pins().equals(List.of("shopping", "b")));
		sim.desks.received(annId, "Ann", Wire.join(Wire.DELETE, "B"));
		Sim.draw(ann, 427, 240, -1, -1, Sim.clock);
		check("widgets: a pinned note that is deleted is gone from the wallpaper", ann.place("note:b") == null && ann.place("note:shopping") != null);
		click(ann, "app:settings");
		click(ann, "wid:" + Desk.SUMS);
		click(ann, "wid:" + Desk.CLOCK);
		ann.key(Os.Key.ESCAPE);
		Sim.draw(ann, 427, 240, -1, -1, Sim.clock);
		check("widgets: Settings turns them on and off (" + ann.widgets() + ")", ann.widgets() == (Desk.STICKIES | Desk.SUMS) && ann.place("wid:clock") == null && ann.place("sum:7") != null);
		for (String k : new String[] {"1", "2", "*", "1", "2", "-", "4", "="}) click(ann, "sum:" + k);
		check("widgets: the small calculator counts (" + ann.sums() + ")", ann.sums().equals("140"));
		for (String k : new String[] {"/", "0", "="}) click(ann, "sum:" + k);
		check("widgets: and divides nothing by nought (" + ann.sums() + ")", ann.sums().equals("Cannot"));
		click(ann, "unpin:shopping");
		check("widgets: the x on a note takes it off the wallpaper; the file stays", ann.pins().isEmpty() && ann.files().containsKey("shopping"));
		sim.desks.received(annId, "Ann", Wire.join(Wire.PIN, "Shopping", "1"));
		sim.desks.flush();
		Os later = new Sim(dir).sit("Ann");
		check("widgets: the desk remembers them", later.widgets() == (Desk.STICKIES | Desk.SUMS) && later.pins().equals(List.of("shopping")));
	}

	private static void gear(Path dir) {
		Sim sim = new Sim(dir);
		UUID annId = Sim.id("Ann");
		sim.router("Ann", Sim.at(0, 0));
		Routers.Router r = sim.desks.routers().at(Sim.at(0, 0));
		Os ann = sim.sit("Ann", Sim.at(1, 0));
		sim.desks.received(annId, "Ann", Wire.join(Wire.SAVE, Desk.NOTE, "Rules", "No griefing.\nBe kind."));
		sim.desks.received(annId, "Ann", Wire.join(Wire.SAVE, Desk.PICTURE, "Flag", picture(16, 5)));
		sim.desks.received(annId, "Ann", Wire.join(Wire.PRINT, "Rules"));
		check("printer: without a network it says so (" + ann.toast() + ")", sim.printed.isEmpty() && ann.toast().contains("on no network"));
		sim.desks.received(annId, "Ann", Wire.join(Wire.JOIN, r.key(), ""));
		sim.desks.received(annId, "Ann", Wire.join(Wire.PRINT, "Rules"));
		check("printer: without a printer in the router's reach it says so (" + ann.toast() + ")", sim.printed.isEmpty() && ann.toast().startsWith("No printer within 24 blocks"));
		sim.gear("Ann", Gear.PRINTER, Sim.at(0, 30));
		sim.desks.received(annId, "Ann", Wire.join(Wire.PRINT, "Rules"));
		check("printer: one that stands too far from the router is not reached", sim.printed.isEmpty());
		sim.gear("Ann", Gear.PRINTER, Sim.at(3, 3));
		click(ann, "app:files");
		click(ann, "row:0");
		click(ann, "print");
		check("printer: Print in Files prints a note as a book (" + sim.printed + " / " + ann.toast() + ")", sim.printed.equals(List.of("book|Ann|Rules|1|No griefing.\nBe kind.")) && ann.toast().equals("Printed \"Rules\" on Printer 2.")
				&& sim.paper.get("Ann") == 2);
		click(ann, "row:1");
		click(ann, "print");
		check("printer: and a picture as a map, 128 dots a side (" + sim.printed + ")", sim.printed.size() == 2 && sim.printed.get(1).equals("map|Ann|Flag|16384|1"));
		sim.paper.put("Ann", 0);
		click(ann, "print");
		check("printer: a print costs a sheet of paper (" + ann.toast() + ")", sim.printed.size() == 2 && ann.toast().equals("A print costs a sheet of paper, and you carry none."));
		sim.paper.put("Ann", 5);
		ann.key(Os.Key.ESCAPE);
		click(ann, "app:notes");
		click(ann, "f:name");
		type(ann, "Sign");
		click(ann, "f:body");
		type(ann, "x".repeat(700));
		click(ann, "print");
		check("printer: Print in Notes saves and prints; a long note takes more pages (" + sim.printed.get(sim.printed.size() - 1).substring(0, 20) + ")", sim.printed.size() == 3 && sim.printed.get(2).startsWith("book|Ann|Sign|4|")
				&& ann.files().containsKey("sign"));
		ann.key(Os.Key.ESCAPE);
		byte[] map = Print.map(picture(32, 3));
		check("printer: a picture's colours become the colours a map has", map != null && map.length == 128 * 128 && map[0] == map[16383] && map[0] != 0 && Print.map("16:zz") == null && Print.pages("").isEmpty()
				&& Print.pages("a\n".repeat(30)).size() == 3);

		// The switch, and the Smart Home app.
		sim.gear("Ann", Gear.SWITCH, Sim.at(4, 0));
		sim.gear("Bob", Gear.SWITCH, Sim.at(-4, 0));
		sim.desks.received(annId, "Ann", Wire.join(Wire.INSTALL, "home"));
		sim.desks.received(annId, "Ann", Wire.join(Wire.INSTALL, "term"));
		click(ann, "app:home");
		check("home: the things around the router are listed, not the printer out of reach (" + ann.state() + ")", ann.state().equals("things=3 switch:Switch 1=off switch:Switch 2=off printer:Printer 2"));
		click(ann, "sw:0");
		check("home: a click turns a switch on: redstone beside it gets its signal (" + ann.state() + ")", Boolean.TRUE.equals(sim.powered.get(Sim.at(4, 0))) && ann.state().contains("switch:Switch 1=on") && ann.state().contains("Switch 2=off"));
		click(ann, "row:0");
		for (int i = 0; i < 10; i++) ann.key(Os.Key.BACKSPACE);
		type(ann, "Gate");
		click(ann, "name");
		check("home: its owner names it (" + ann.state() + ")", ann.state().contains("switch:Gate=on"));
		click(ann, "row:1");
		type(ann, "!");
		click(ann, "name");
		check("home: the owner of the router names what others put there, too (" + ann.state() + ")", ann.state().contains("switch:Switch 2!=off"));
		Os bob = sim.sit("Bob", Sim.at(2, 2));
		sim.desks.received(Sim.id("Bob"), "Bob", Wire.join(Wire.JOIN, r.key(), ""));
		Gear.Device gate = sim.desks.gear().at(Sim.at(4, 0));
		sim.desks.received(Sim.id("Bob"), "Bob", Wire.join(Wire.GNAME, gate.key(), "Mine"));
		check("home: somebody else does not (" + bob.toast() + ")", gate.name.equals("Gate") && bob.toast().equals("Only Ann, who put it there, names it."));
		sim.desks.received(Sim.id("Bob"), "Bob", Wire.join(Wire.SW, gate.key(), "0"));
		Sim.draw(ann, 427, 240, -1, -1, Sim.clock);
		check("home: everybody on the router turns its switches, and every screen sees it (" + ann.state() + ")", Boolean.FALSE.equals(sim.powered.get(Sim.at(4, 0))) && ann.state().contains("switch:Gate=off"));
		ann.key(Os.Key.ESCAPE);
		click(ann, "app:term");
		type(ann, "switch gate on");
		key(ann, Os.Key.ENTER);
		check("terminal: switch <name> on turns it (" + ann.state() + ")", ann.state().equals("Gate -> on") && Boolean.TRUE.equals(sim.powered.get(Sim.at(4, 0))));
		type(ann, "switch");
		key(ann, Os.Key.ENTER);
		check("terminal: switch alone lists them (" + ann.state() + ")", ann.state().equals("off  Switch 2!  at -4 64 0"));
		type(ann, "print rules");
		key(ann, Os.Key.ENTER);
		check("terminal: print sends a file to the printer", sim.printed.size() == 4 && ann.state().equals("sent Rules to the printer"));
		ann.key(Os.Key.ESCAPE);
		sim.desks.gearRemoved(Sim.at(4, 0));
		click(ann, "app:home");
		check("home: a switch that is broken is gone from the screens (" + ann.state() + ")", ann.state().equals("things=2 switch:Switch 2!=off printer:Printer 2") && sim.desks.gear().at(Sim.at(4, 0)) == null);
		ann.key(Os.Key.ESCAPE);
		check("gear: a right click says what it is (" + sim.desks.gearSays(Sim.at(-4, 0)) + ")", sim.desks.gearSays(Sim.at(-4, 0)).startsWith("Switch 2! of Bob. On the network \"Ann's Wi-Fi\". It is off."));

		// The monitor.
		check("monitor: without one the screen is as it was", !ann.big());
		sim.gear("Ann", Gear.MONITOR, Sim.at(2, 1));
		sim.desks.received(annId, "Ann", Wire.join(Wire.CLOSE));
		ann = sim.sit("Ann", Sim.at(1, 0));
		Sim.draw(ann, 640, 360, -1, -1, Sim.clock);
		int[] large = ann.size();
		Os far = sim.sit("Cid", Sim.at(9, 9));
		Sim.draw(far, 640, 360, -1, -1, Sim.clock);
		check("monitor: a laptop beside a monitor has a larger screen (" + large[0] + "x" + large[1] + "), one farther away has not (" + far.size()[0] + "x" + far.size()[1] + ")",
				ann.big() && large[0] == 560 && large[1] == 320 && !far.big() && far.size()[0] == 420 && far.size()[1] == 236);

		// Dynafy.
		sim.desks.received(annId, "Ann", Wire.join(Wire.INSTALL, "dynafy"));
		sim.notes.clear();
		click(ann, "app:dynafy");
		check("dynafy: nothing plays at first (" + ann.state() + ")", ann.state().equals("tune=-1 by= speakers=0"));
		click(ann, "play:1");
		sim.tick(40);
		check("dynafy: with no speaker the tune sounds at the laptops on the router (" + sim.notes.size() + " notes, " + ann.state() + ")", ann.state().equals("tune=1 by=Ann speakers=0") && sim.notes.size() >= 3
				&& sim.notes.stream().anyMatch(n -> n.startsWith("1 64 0:")) && sim.notes.stream().anyMatch(n -> n.startsWith("2 64 2:")) && sim.notes.stream().noneMatch(n -> n.startsWith("9 64 9:")));
		sim.gear("Ann", Gear.SPEAKER, Sim.at(6, 6));
		sim.notes.clear();
		sim.tick(40);
		check("dynafy: with a speaker it sounds there, and only there (" + ann.state() + ")", ann.state().equals("tune=1 by=Ann speakers=1") && !sim.notes.isEmpty() && sim.notes.stream().allMatch(n -> n.startsWith("6 64 6:")));
		check("dynafy: everybody on the router sees what plays", bob.tuneNow() == 1);
		click(ann, "stop");
		sim.notes.clear();
		sim.tick(40);
		check("dynafy: Stop stops it (" + ann.state() + ")", ann.state().startsWith("tune=-1") && sim.notes.isEmpty());
		click(ann, "play:5");
		sim.tick(Tunes.ALL.get(5).ticks() + 40);
		check("dynafy: a tune ends by itself (" + ann.state() + ")", ann.state().startsWith("tune=-1") && sim.notes.size() > 20);
		boolean inRange = true;
		for (Tunes.Tune t : Tunes.ALL) for (int n : t.notes()) if (n < -1 || n > 24) inRange = false;
		check("dynafy: seven tunes, every note one a note block has", Tunes.ALL.size() == 7 && inRange);
		ann.key(Os.Key.ESCAPE);

		// The chests.
		sim.desks.received(annId, "Ann", Wire.join(Wire.INSTALL, "stock"));
		sim.chests.add(new Desks.Box(Sim.at(3, -2), "Chest", new java.util.LinkedHashMap<>(java.util.Map.of("Iron Ingot", 40, "Oak Planks", 12))));
		sim.chests.add(new Desks.Box(Sim.at(-5, 4), "Barrel", new java.util.LinkedHashMap<>(java.util.Map.of("Iron Pickaxe", 1))));
		sim.chests.add(new Desks.Box(Sim.at(8, 8), "Chest", new java.util.LinkedHashMap<>()));
		sim.chests.add(new Desks.Box(Sim.at(0, 60), "Chest", new java.util.LinkedHashMap<>(java.util.Map.of("Iron Block", 64))));
		click(ann, "app:stock");
		click(ann, "f:find");
		type(ann, "IRON");
		sim.time += 1000;
		key(ann, Os.Key.ENTER);
		check("stock: a search finds the chests in the router's reach that hold it, the fullest first (" + ann.state() + ")",
				ann.state().equals("find=iron boxes=3 found=2 [Chest 40 x Iron Ingot at 3 64 -2] [Barrel 1 x Iron Pickaxe at -5 64 4]"));
		click(ann, "show:1");
		check("stock: Show makes the chest glitter (" + ann.toast() + ")", sim.glows.equals(List.of(Sim.at(-5, 4))) && ann.toast().equals("It glitters at -5, 64, 4 for ten seconds."));
		sim.tick(45);
		check("stock: and it goes on glittering for a while", sim.glows.size() >= 2 && sim.glows.size() <= 12);
		for (int i = 0; i < 4; i++) ann.key(Os.Key.BACKSPACE);
		type(ann, "dirt");
		sim.time += 1000;
		click(ann, "find");
		check("stock: what is nowhere is found nowhere (" + ann.state() + ")", ann.state().equals("find=dirt boxes=3 found=0"));
		for (int i = 0; i < 4; i++) ann.key(Os.Key.BACKSPACE);
		sim.time += 1000;
		click(ann, "find");
		check("stock: with nothing typed every chest in reach is listed (" + ann.state() + ")", ann.state().startsWith("find= boxes=3 found=3 [Chest 52 x Iron Ingot at 3 64 -2]") && ann.state().endsWith("[Chest 0 x  at 8 64 8]"));
		sim.desks.received(annId, "Ann", Wire.join(Wire.GLOW, "overworld 0 64 60"));
		check("stock: a place out of the router's reach is not made to glitter", !sim.glows.contains(Sim.at(0, 60)));
	}

	private static void newer(Path dir) {
		Sim sim = new Sim(dir);
		UUID annId = Sim.id("Ann"), bobId = Sim.id("Bob");
		sim.router("Ann", Sim.at(0, 0));
		Routers.Router r = sim.desks.routers().at(Sim.at(0, 0));
		Os ann = sim.sit("Ann", Sim.at(1, 0));
		sim.desks.received(annId, "Ann", Wire.join(Wire.JOIN, r.key(), ""));
		for (String app : new String[] {"radar", "bank", "news", "craft", "skin"}) sim.desks.received(annId, "Ann", Wire.join(Wire.INSTALL, app));

		click(ann, "app:tasks");
		Sim.clock += 40;
		Sim.draw(ann, 427, 240, -1, -1, Sim.clock);
		check("tasks: the Task Manager is on every desk, and the router answers its ping (" + ann.state() + ")", ann.state().startsWith("apps=1 ping=") && !ann.state().endsWith("=-1") && Desk.BUILT_IN.contains("tasks"));
		click(ann, "app:radar");
		click(ann, "app:tasks");
		check("tasks: it lists what runs (" + ann.state() + ")", ann.state().startsWith("apps=2") && ann.place("end:radar") != null && ann.place("end:tasks") != null);
		click(ann, "end:radar");
		check("tasks: End closes an app", ann.windows().equals(List.of("tasks")));
		ann.key(Os.Key.ESCAPE);

		click(ann, "app:radar");
		Sim.draw(ann, 427, 240, -1, -1, Sim.clock);
		check("radar: the clock, the day, the moon and what comes (" + ann.state() + ")", ann.state().equals("clock=14:15 day=1 moon=Full moon weather=Clear sky comes=[Rain in 8 minutes.]"));
		sim.sky = new long[] {24000L * 4 + 14000, 2, 0, 2400, 600};
		Sim.clock += 3100;
		Sim.draw(ann, 427, 240, -1, -1, Sim.clock);
		ImageSurface night = Sim.draw(ann, 427, 240, -1, -1, Sim.clock);
		check("radar: at night, in a storm (" + ann.state() + ")", ann.state().equals("clock=20:00 day=5 moon=New moon weather=Thunderstorm comes=[The rain stops in 2 minutes., The thunder ends in 30 seconds.]")
				&& night.said.contains("No slimes in swamps tonight.") && night.said.contains("Sleep through the storm now."));
		check("radar: a world whose weather stands still has no plan (" + Sky.forecast(Sky.CLEAR, 0, 0, 0) + ")", Sky.forecast(Sky.CLEAR, 0, 0, 0).equals(List.of("No rain is planned.")) && Sky.forecast(Sky.RAIN, 0, 0, 0).equals(List.of("No end of it is planned.")));
		sim.sky = null;
		Sim.clock += 3100;
		Sim.draw(ann, 427, 240, -1, -1, Sim.clock);
		check("radar: a server that does not say is not guessed at (" + ann.state() + ")", ann.state().equals("sky=unknown"));
		check("sky: the moon goes round in eight days, and is lit as it should be", Sky.moon(0) == 0 && Sky.moon(24000L * 8) == 0 && Sky.moonLit(0) == 8 && Sky.moonLit(4) == 0 && Sky.moonLit(2) == 4 && Sky.moonLit(6) == 4
				&& Sky.clock(0).equals("06:00") && Sky.clock(18000).equals("00:00") && Sky.night(13000) && !Sky.night(6000));
		ann.key(Os.Key.ESCAPE);

		// The bank.
		sim.pockets.put("Ann/diamond", 12);
		sim.pockets.put("Ann/emerald", 3);
		sim.join("Bob");
		click(ann, "app:bank");
		check("bank: the account is empty at first; what is carried is counted (" + ann.state() + ")", ann.state().equals("bank=ok diamonds=0 emeralds=0 carried=12,3 item=diamond receipts=0"));
		click(ann, "f:amount");
		type(ann, "1x0");
		click(ann, "put");
		check("bank: Pay in takes the diamonds out of the inventory (" + ann.state() + ")", ann.state().equals("bank=ok diamonds=10 emeralds=0 carried=2,3 item=diamond receipts=1 last=Paid in 10 diamonds") && sim.pockets.get("Ann/diamond") == 2);
		click(ann, "put");
		check("bank: nobody pays in what they do not carry (" + ann.toast() + ")", ann.toast().equals("You carry only 2 diamonds.") && ann.state().contains("diamonds=10"));
		click(ann, "f:to");
		type(ann, "bob");
		ann.key(Os.Key.TAB);
		for (int i = 0; i < 3; i++) ann.key(Os.Key.BACKSPACE);
		type(ann, "4");
		click(ann, "pay");
		check("bank: Send moves them to another player's account, who is told (" + ann.toast() + " / " + sim.told + ")", ann.toast().equals("Sent 4 diamonds to Bob.") && sim.desks.bank().of(bobId).diamonds == 4
				&& sim.desks.bank().of(annId).diamonds == 6 && sim.told.contains("Bob: Ann sent you 4 diamonds. They are in the Bank app of a laptop."));
		ann.key(Os.Key.BACKSPACE);
		type(ann, "7");
		click(ann, "pay");
		check("bank: nobody sends more than the account holds (" + ann.toast() + ")", ann.toast().equals("The account holds only 6 diamonds.") && sim.desks.bank().of(bobId).diamonds == 4);
		click(ann, "item:emerald");
		ann.key(Os.Key.BACKSPACE);
		type(ann, "3");
		click(ann, "put");
		click(ann, "item:diamond");
		ann.key(Os.Key.BACKSPACE);
		type(ann, "5");
		click(ann, "take");
		check("bank: Take out gives them back (" + ann.state() + ")", ann.state().equals("bank=ok diamonds=1 emeralds=3 carried=7,0 item=diamond receipts=4 last=Took out 5 diamonds") && sim.pockets.get("Ann/diamond") == 7);
		sim.desks.received(annId, "Ann", Wire.join(Wire.BANK, "take", "diamond", "-5"));
		sim.desks.received(annId, "Ann", Wire.join(Wire.BANK, "pay", "Ann", "diamond", "1"));
		sim.desks.received(annId, "Ann", Wire.join(Wire.BANK, "put", "netherite", "1"));
		check("bank: a screen that asks for nonsense gets nothing", sim.desks.bank().of(annId).diamonds == 1 && sim.pockets.get("Ann/diamond") == 7);
		sim.desks.flush();
		Sim later = new Sim(dir);
		check("bank: the accounts are kept", later.desks.bank().of(bobId).diamonds == 4 && later.desks.bank().of(annId).emeralds == 3 && later.desks.bank().of(bobId).receipts.size() == 1);
		later.cloud();
		later.accounts.put("Ann", "rainbow");
		Os there = later.sit("Ann");
		later.desks.received(annId, "Ann", Wire.join(Wire.INSTALL, "cloud"));
		click(there, "app:bank");
		check("bank: with the Pocket Phone on the server it asks for the Dyna Cloud sign-in (" + there.state() + ")", there.state().startsWith("bank=cloud") && there.place("cloud") != null);
		later.desks.received(annId, "Ann", Wire.join(Wire.BANK, "take", "emerald", "3"));
		check("bank: and does nothing before it (" + there.toast() + ")", later.desks.bank().of(annId).emeralds == 3 && there.toast().equals("Sign in to Dyna Cloud first, in the Cloud app."));
		click(there, "cloud");
		type(there, "rainbow");
		key(there, Os.Key.ENTER);
		there.key(Os.Key.ESCAPE);
		Sim.draw(there, 427, 240, -1, -1, Sim.clock);
		check("bank: signed in, the account opens (" + there.state() + ")", there.cloud().equals("on") && there.state().startsWith("bank=ok diamonds=1 emeralds=3"));
		ann.key(Os.Key.ESCAPE);

		// The news.
		Os bob = sim.sit("Bob", Sim.at(2, 2));
		sim.desks.received(bobId, "Bob", Wire.join(Wire.JOIN, r.key(), ""));
		sim.desks.received(bobId, "Bob", Wire.join(Wire.INSTALL, "news"));
		click(bob, "app:news");
		check("news: nothing at first; who is no operator has no Write button (" + bob.state() + ")", bob.state().equals("posts=0 admin=false writing=false") && bob.place("write") == null);
		sim.desks.received(bobId, "Bob", Wire.join(Wire.NEWS, "post", "Free diamonds", "at my house"));
		check("news: and a screen that posts all the same is refused (" + bob.toast() + ")", sim.desks.news().posts().isEmpty() && bob.toast().equals("Only the operators of this server publish here."));
		sim.admins.add("Ann");
		click(ann, "app:news");
		click(ann, "write");
		type(ann, "Spawn is rebuilt");
		ann.key(Os.Key.TAB);
		type(ann, "Come and see the new market hall on Saturday.");
		// Cid is on the server, but at no laptop; Dora is not on the server at all.
		sim.join("Cid");
		sim.here.addAll(List.of("Ann", "Bob", "Cid"));
		sim.told.clear();
		click(ann, "post");
		check("news: everybody on the server reads the headline in the chat, at a laptop or not (" + sim.told + ")", sim.told.size() == 3
				&& sim.told.contains("Cid: [News] Spawn is rebuilt: Come and see the new market hall on Saturday.") && sim.told.contains("Bob: [News] Spawn is rebuilt: Come and see the new market hall on Saturday."));
		check("news: an operator publishes (" + ann.state() + ")", ann.state().equals("posts=1 admin=true writing=false shown=Spawn is rebuilt by Ann") && sim.desks.news().posts().size() == 1);
		ImageSurface read = Sim.draw(bob, 427, 240, -1, -1, Sim.clock);
		check("news: and everybody at a laptop reads it at once (" + bob.state() + " / " + bob.toast() + ")", bob.state().equals("posts=1 admin=false writing=false shown=Spawn is rebuilt by Ann") && bob.toast().equals("News: Spawn is rebuilt")
				&& read.said.toString().contains("Saturday"));
		bob.key(Os.Key.ESCAPE);
		click(bob, "app:browser");
		click(bob, "f:address");
		for (int i = 0; i < 20; i++) bob.key(Os.Key.BACKSPACE);
		type(bob, "servertrends.com");
		key(bob, Os.Key.ENTER);
		ImageSurface page = Sim.draw(bob, 427, 240, -1, -1, Sim.clock);
		check("news: servertrends.com in the browser shows the same (" + bob.state() + ")", bob.state().startsWith("at=servertrends.com title=Server Trends") && page.said.toString().contains("Spawn is rebuilt"));
		for (int i = 0; i < 20; i++) bob.key(Os.Key.BACKSPACE);
		type(bob, "craftapp.com/brewing");
		key(bob, Os.Key.ENTER);
		page = Sim.draw(bob, 427, 240, -1, -1, Sim.clock);
		check("craft: craftapp.com/brewing in the browser is the brewing page (" + bob.state() + ")", bob.state().startsWith("at=craftapp.com/brewing title=") && page.said.toString().contains("blaze powder"));
		// News without a laptop: the command "/laptop news", from the console.
		sim.told.clear();
		String refused = sim.desks.publish("Server", "  ", "x"), done = sim.desks.publish("Server", "Restart at noon", "");
		check("news: the command publishes for everybody, and wants a headline (" + refused + " / " + sim.told + ")", refused != null && done == null && sim.told.size() == 3 && sim.told.contains("Cid: [News] Restart at noon")
				&& sim.desks.news().posts().size() == 2 && sim.desks.news().posts().get(1).author().equals("Server"));
		// Who was away reads it when they join: the newest headline, once.
		sim.told.clear();
		sim.names.put(Sim.id("Dora"), "Dora");
		sim.desks.joined(Sim.id("Dora"), "Dora");
		boolean caughtUp = sim.told.size() == 2 && sim.told.get(0).equals("Dora: [News] Restart at noon") && sim.told.get(1).startsWith("Dora: [News] 1 more since you were last here");
		sim.desks.joined(Sim.id("Dora"), "Dora");
		sim.desks.joined(Sim.id("Cid"), "Cid");
		check("news: who was away is told the newest headline when they join, and only once (" + sim.told + ")", caughtUp && sim.told.size() == 2);
		long was = sim.time;
		sim.time += Desks.NEWS_FRESH_MS + 1000;
		sim.names.put(Sim.id("Eve"), "Eve");
		sim.desks.joined(Sim.id("Eve"), "Eve");
		check("news: what is older than a week is not brought up any more (" + sim.told + ")", sim.told.size() == 2);
		sim.time = was;
		// The server remembers over a restart who has read what.
		Sim restarted = new Sim(dir);
		restarted.names.put(Sim.id("Dora"), "Dora");
		restarted.names.put(Sim.id("Fay"), "Fay");
		restarted.desks.joined(Sim.id("Dora"), "Dora");
		boolean kept = restarted.told.isEmpty();
		restarted.desks.joined(Sim.id("Fay"), "Fay");
		check("news: after a restart nobody is told twice, and a newcomer is told (" + restarted.told + ")", kept && restarted.told.size() == 2 && restarted.told.get(0).equals("Fay: [News] Restart at noon"));
		sim.told.clear();
		for (int i = 0; i < 14; i++) sim.desks.received(annId, "Ann", Wire.join(Wire.NEWS, "post", "Post " + i, "x"));
		check("news: twelve posts are kept, the oldest go", sim.desks.news().posts().size() == News.POSTS && sim.desks.news().posts().get(0).title().equals("Post 2"));
		click(ann, "del");
		check("news: Delete takes the one shown away (" + ann.state() + ")", sim.desks.news().posts().size() == 11 && ann.state().startsWith("posts=11 admin=true writing=false shown=Post 12"));
		ann.key(Os.Key.ESCAPE);

		// CraftApp.
		click(ann, "app:craft");
		ImageSurface brew = Sim.draw(ann, 427, 240, -1, -1, Sim.clock);
		check("craft: the brewing page is there (" + ann.state() + ")", ann.state().startsWith("tab=0 lines=") && brew.said.contains("Brewing") && brew.said.toString().contains("nether wart"));
		click(ann, "tab:1");
		ImageSurface trades = Sim.draw(ann, 427, 240, -1, -1, Sim.clock);
		check("craft: and the trades", trades.said.contains("Villager trades"));
		click(ann, "tab:3");
		for (int i = 0; i < 2; i++) click(ann, "first+");
		click(ann, "second+");
		for (int i = 0; i < 5; i++) click(ann, "weight+");
		click(ann, "renamed");
		check("craft: the anvil's cost is counted as the anvil counts it (" + ann.state() + ")", ann.state().equals("tab=3 lines=" + ann.state().replaceAll(".*lines=(\\d+).*", "$1") + " cost=10") && Guide.anvil(2, 1, 5, true) == 3 + 1 + 5 + 1
				&& Guide.penalty(5) == 31 && Guide.anvil(5, 3, 2, false) == 40);
		for (int i = 0; i < 4; i++) click(ann, "first+");
		ImageSurface dear = Sim.draw(ann, 427, 240, -1, -1, Sim.clock);
		check("craft: at forty levels it says Too Expensive", dear.said.contains("Too Expensive!"));
		ann.key(Os.Key.ESCAPE);

		// The Skin Studio.
		sim.desks.received(annId, "Ann", Wire.join(Wire.SAVE, Desk.PICTURE, "Stripes", picture(16, 5)));
		sim.desks.received(annId, "Ann", Wire.join(Wire.SAVE, Desk.NOTE, "Words", "no picture"));
		click(ann, "app:skin");
		ImageSurface shirt = Sim.draw(ann, 427, 240, -1, -1, Sim.clock);
		check("skin: the pictures of the desk are offered, a note is not (" + ann.state() + ")", ann.state().equals("mode=shirt back=false picture=Stripes") && ann.place("pic:0") != null && ann.place("pic:1") == null);
		click(ann, "mode:1");
		check("skin: a cape is shown from behind (" + ann.state() + ")", ann.state().equals("mode=cape back=true picture=Stripes"));
		click(ann, "turn");
		click(ann, "mode:2");
		ImageSurface banner = Sim.draw(ann, 427, 240, -1, -1, Sim.clock);
		check("skin: as a banner; every view stays cheap to draw (" + shirt.fills + ", " + banner.fills + ")", ann.state().equals("mode=banner back=false picture=Stripes") && ann.place("turn") == null && shirt.fills < 900 && banner.fills < 900);
		sim.gear("Ann", Gear.PRINTER, Sim.at(2, 0));
		click(ann, "print");
		check("skin: Print prints the picture as a map (" + sim.printed + ")", sim.printed.size() == 1 && sim.printed.get(0).startsWith("map|Ann|Stripes|"));
		click(ann, "paint");
		check("skin: Edit opens it in Paint (" + ann.state() + ")", ann.windows().contains("paint") && ann.state().contains("name=Stripes"));
		ann.key(Os.Key.ESCAPE);
		ann.key(Os.Key.ESCAPE);

		// The USB drive.
		click(ann, "app:files");
		click(ann, "drive");
		check("usb: with no drive in the hand Files says so (" + ann.state() + ")", ann.state().endsWith("drive=none"));
		click(ann, "back");
		click(ann, "row:0");
		click(ann, "tousb");
		check("usb: and nothing is copied (" + ann.toast() + ")", ann.toast().equals("Hold a USB drive in your hand."));
		List<String> stick = new java.util.ArrayList<>();
		sim.drives.put("Ann", stick);
		click(ann, "tousb");
		click(ann, "row:1");
		click(ann, "tousb");
		check("usb: To USB copies files onto the drive in the hand (" + ann.toast() + ", " + stick.size() + ")", stick.size() == 2 && ann.toast().startsWith("Copied \"") && Desk.files(stick).get(0).name().equals("Stripes"));
		click(ann, "drive");
		check("usb: the drive's files are listed (" + ann.state() + ")", ann.state().endsWith("drive=2"));
		// The drive goes to Bob, on another laptop, on no network.
		sim.drives.remove("Ann");
		sim.drives.put("Bob", stick);
		Os bob2 = sim.sit("Bob", new Place("nether", 5, 64, 5));
		click(bob2, "app:files");
		click(bob2, "drive");
		click(bob2, "usb:0");
		click(bob2, "usbin");
		check("usb: whoever holds it copies them to their desk, on any laptop (" + bob2.toast() + ")", bob2.files().containsKey("stripes") && bob2.files().get("stripes").body().equals(picture(16, 5)) && bob2.toast().equals("Copied \"Stripes\" from the drive."));
		click(bob2, "usb:1");
		click(bob2, "usbdel");
		check("usb: Delete takes a file off the drive, not off the desk it came from (" + bob2.state() + ")", stick.size() == 1 && bob2.state().endsWith("drive=1") && ann.files().containsKey("words"));
		for (int i = 0; i < 9; i++) {
			sim.desks.received(bobId, "Bob", Wire.join(Wire.SAVE, Desk.NOTE, "N" + i, "x"));
			sim.desks.received(bobId, "Bob", Wire.join(Wire.USB, "out", "N" + i));
		}
		check("usb: a drive holds eight files (" + bob2.toast() + ")", stick.size() == Wire.USB_FILES && bob2.toast().equals("The drive is full (8 files)."));
		stick.add("nonsense");
		stick.add(Wire.join("file", Desk.PICTURE, "Bad", "16:zz"));
		sim.desks.received(bobId, "Bob", Wire.join(Wire.USB));
		check("usb: what is not a file on a drive is not read as one (" + bob2.state() + ")", bob2.state().endsWith("drive=8"));
	}

	public static void main(String[] args) throws Exception {
		Path dir = Files.createTempDirectory("dynalaptop-test");
		wire();
		desktop(dir.resolve("a"));
		files(dir.resolve("b"));
		mail(dir.resolve("c"));
		market(dir.resolve("d"));
		guard(dir.resolve("e"));
		windows(dir.resolve("f"));
		routers(dir.resolve("g"));
		trails(dir.resolve("h"));
		games(dir.resolve("h2"));
		together(dir.resolve("i"));
		browser(dir.resolve("j"));
		cloud(dir.resolve("k"));
		more(dir.resolve("l"));
		lock(dir.resolve("m"));
		widgets(dir.resolve("n"));
		gear(dir.resolve("o"));
		newer(dir.resolve("p"));
		photos(dir.resolve("ph"));
		System.out.println(passed + " passed, " + failed + " failed");
		if (failed > 0) System.exit(1);
	}
}
