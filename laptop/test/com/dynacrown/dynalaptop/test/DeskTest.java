package com.dynacrown.dynalaptop.test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;

import com.dynacrown.dynalaptop.core.Desk;
import com.dynacrown.dynalaptop.core.Desks;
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

	public static void main(String[] args) throws Exception {
		Path dir = Files.createTempDirectory("dynalaptop-test");
		wire();
		desktop(dir.resolve("a"));
		files(dir.resolve("b"));
		mail(dir.resolve("c"));
		market(dir.resolve("d"));
		guard(dir.resolve("e"));
		System.out.println(passed + " passed, " + failed + " failed");
		if (failed > 0) System.exit(1);
	}
}
