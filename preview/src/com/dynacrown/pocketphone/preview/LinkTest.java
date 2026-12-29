package com.dynacrown.pocketphone.preview;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import com.dynacrown.pocketphone.core.Json;
import com.dynacrown.pocketphone.core.LinkBook;
import com.dynacrown.pocketphone.core.Protocol;
import com.dynacrown.pocketphone.phone.Bluetooth;
import com.dynacrown.pocketphone.phone.Clip;
import com.dynacrown.pocketphone.phone.Key;
import com.dynacrown.pocketphone.phone.Phone;
import com.dynacrown.pocketphone.phone.Store;
import com.dynacrown.pocketphone.phone.apps.BluetoothApp;
import com.dynacrown.pocketphone.phone.apps.BtDeviceApp;
import com.dynacrown.pocketphone.phone.apps.BtPickApp;
import com.dynacrown.pocketphone.phone.apps.PasscodeApp;
import com.dynacrown.pocketphone.phone.apps.SettingsApp;
import com.dynacrown.pocketphone.phone.apps.TicTacApp;

/** Checks of the passcode and of Bluetooth. Run by {@link SelfTest}. */
final class LinkTest {
	private static final String ALEX = FakeHost.ALEX, STEVE = FakeHost.STEVE;

	private LinkTest() {
	}

	private static void eq(String what, Object expected, Object actual) {
		SelfTest.check(what, expected, actual);
	}

	private static void tap(Sim sim, int x, int y) {
		sim.renderPixels(-100, -100);
		sim.phone.mouseDown(x, y);
		sim.phone.mouseUp(x, y);
		sim.renderPixels(-100, -100);
	}

	private static void ticks(Sim sim, int n) {
		for (int i = 0; i < n; i++) {
			sim.host.manualNow += 50;
			sim.tick();
		}
	}

	private static Sim phone(Path dir) throws Exception {
		Sim sim = new Sim(dir, 1);
		sim.host.manualNow = 1_800_000_000_000L;
		sim.host.emptyWorld = true;
		sim.host.moving = false;
		sim.host.btAlexSendsPhoto = false;
		sim.openPhone();
		return sim;
	}

	static void run(Path tmp) throws Exception {
		passcode(tmp);
		relay();
		pairing(tmp);
		files(tmp);
		hostile(tmp);
		game(tmp);
	}

	// ------------------------------------------------------------------ passcode

	private static void passcode(Path tmp) throws Exception {
		Path dir = Files.createTempDirectory(tmp, "passcode");
		Sim sim = phone(dir);
		Phone p = sim.phone;
		Store st = p.store;
		eq("passcode: none on a new phone", false, st.hasPasscode());
		p.unlock();
		eq("passcode: without one a tap unlocks", false, p.locked());
		eq("passcode: only four digits are taken", "false false false false", st.setPasscode("123") + " " + st.setPasscode("12345") + " " + st.setPasscode("12a4") + " " + st.setPasscode(null));
		eq("passcode: still none", false, st.hasPasscode());

		p.launch(new SettingsApp());
		eq("passcode: Settings offers it, and Bluetooth", true, sim.textDrawn("Passcode") || scrollTo(sim, "Passcode"));
		p.goHome();
		p.launch(new PasscodeApp(PasscodeApp.Mode.SET));
		eq("passcode: asks to choose", true, sim.textDrawn("Choose a passcode"));
		p.typed("1234");
		eq("passcode: asks again", true, sim.textDrawn("Enter it once more"));
		p.typed("9999");
		eq("passcode: two different ones set nothing", true, !st.hasPasscode() && sim.textDrawn("They did not match") && sim.textDrawn("Choose a passcode"));
		p.typed("12");
		p.key(Key.BACKSPACE);
		p.typed("234");
		p.typed("1234");
		eq("passcode: set, and the page closes", true, st.hasPasscode() && !(p.current() instanceof PasscodeApp));
		eq("passcode: right and wrong", "true false false", st.checkPasscode("1234") + " " + st.checkPasscode("1235") + " " + st.checkPasscode(""));
		String file = Files.readString(dir.resolve("phone.json"));
		eq("passcode: the file holds a salt and a hash, not the code", true, file.contains("\"passcode\"") && file.contains("\"hash\"") && !file.contains("\"1234\"") && !file.contains(":1234"));

		// The phone is put away and taken out again.
		sim.closePhone();
		sim.openPhone();
		eq("passcode: opening the phone locks it", true, p.locked() && !p.askingCode());
		p.notify("Alex", "the secret meeting place", null);
		eq("passcode: the lock screen says who wrote, not what", true, sim.textDrawn("Alex") && sim.textDrawn("Unlock to read") && !sim.textDrawn("secret"));
		p.unlock();
		eq("passcode: a tap brings the pad, not the home screen", true, p.locked() && p.askingCode() && sim.textDrawn("Enter passcode"));
		for (int y = 4; y < Phone.H; y += 9) {
			for (int x = 4; x < Phone.W; x += 40) tap(sim, x, y > 86 && y < 190 ? 2 : y);
		}
		eq("passcode: tapping around the pad does not unlock", true, p.locked());
		p.typed("0000");
		eq("passcode: a wrong code is told and counted", true, p.locked() && sim.textDrawn("Wrong passcode") && st.passFails == 1);
		p.key(Key.ENTER);
		p.key(Key.SPACE);
		eq("passcode: keys do not unlock either", true, p.locked());
		// The keys of the pad: 1, 2, 3 in the first row, 4 in the second.
		tap(sim, 29, 100);
		tap(sim, 63, 100);
		eq("passcode: two digits in", 2, p.codeLength());
		tap(sim, 97, 172);
		eq("passcode: the erase key", 1, p.codeLength());
		tap(sim, 63, 100);
		tap(sim, 97, 100);
		tap(sim, 29, 124);
		eq("passcode: the right code on the pad unlocks", true, !p.locked() && st.passFails == 0);

		// Guessing.
		sim.closePhone();
		sim.openPhone();
		p.unlock();
		for (int i = 0; i < 5; i++) p.typed("111" + i);
		eq("passcode: five wrong tries cost a wait", true, p.locked() && sim.textDrawn("Try again in 30 s"));
		p.typed("1234");
		eq("passcode: during the wait even the right code is not taken", true, p.locked() && p.codeLength() == 0);
		Sim again = phone(dir);
		again.host.manualNow = sim.host.manualNow;
		again.phone.unlock();
		again.phone.typed("1234");
		eq("passcode: restarting the game does not end the wait", true, again.phone.locked() && again.phone.store.passFails == 5);
		sim.host.manualNow += 29_000;
		eq("passcode: the wait counts down", true, sim.textDrawn("Try again in 1 s"));
		sim.host.manualNow += 1_000;
		p.typed("1234");
		eq("passcode: after the wait the right code opens", false, p.locked());

		// Taking a photo hides the phone for a moment; that must not lock it.
		sim.host.takePhoto(false);
		for (int i = 0; i < 40; i++) sim.tick();
		eq("passcode: still unlocked after a photo", true, sim.open && !p.locked());

		// Without the lock screen the pad comes at once.
		st.lockScreen = false;
		sim.closePhone();
		sim.openPhone();
		eq("passcode: lock screen off, the pad comes at once", true, p.locked() && p.askingCode());
		p.typed("1234");
		st.lockScreen = true;

		p.launch(new PasscodeApp(PasscodeApp.Mode.OFF));
		p.typed("4321");
		eq("passcode: turning it off needs the code", true, st.hasPasscode() && sim.textDrawn("Wrong passcode"));
		p.typed("1234");
		eq("passcode: off", false, st.hasPasscode());
		sim.closePhone();
		sim.openPhone();
		p.unlock();
		eq("passcode: and a tap unlocks again", false, p.locked());
		st.setPasscode("2468");
		p.launch(new PasscodeApp(PasscodeApp.Mode.CHANGE));
		p.typed("2468");
		p.typed("1357");
		p.typed("1357");
		eq("passcode: changed", "true false", st.checkPasscode("1357") + " " + st.checkPasscode("2468"));
		p.save();
		Sim back = phone(dir);
		back.phone.unlock();
		eq("passcode: kept over a restart", true, back.phone.locked() && back.phone.askingCode() && back.phone.store.checkPasscode("1357"));
	}

	/** Scrolls the page down until some text shows. */
	private static boolean scrollTo(Sim sim, String text) {
		for (int i = 0; i < 30; i++) {
			if (sim.textDrawn(text)) return true;
			sim.phone.scroll(60, 120, -1);
			for (int f = 0; f < 20; f++) {
				sim.host.manualNow += 16;
				sim.renderPixels(-100, -100);
			}
		}
		return sim.textDrawn(text);
	}

	// ------------------------------------------------------------------ the server's part

	private static void relay() {
		List<String> sentTo = new ArrayList<>();
		boolean[] near = {true};
		long[] clock = {5000};
		LinkBook link = new LinkBook((id, json) -> sentTo.add(id + " " + json), () -> clock[0], (a, b) -> near[0]);
		link.join("a");
		link.join("b");
		link.handle("a", Json.map("t", Protocol.BT_PAIR, "to", "b", "f", "someone-else", "name", "A"));
		Map<String, Object> got = Json.readObject(sentTo.get(0).substring(2));
		eq("relay: passed on to the other phone", "b 1", sentTo.get(0).charAt(0) + " " + sentTo.size());
		eq("relay: the sender is set by the server, whatever the packet claims", "a null A", got.get("f") + " " + got.get("to") + " " + got.get("name"));
		sentTo.clear();
		near[0] = false;
		link.handle("a", Json.map("t", Protocol.BT_PART, "to", "b", "d", "xx"));
		eq("relay: out of reach, nothing is passed on and the sender is told", true, sentTo.size() == 1 && sentTo.get(0).startsWith("a ") && sentTo.get(0).contains(Protocol.BT_GONE));
		sentTo.clear();
		near[0] = true;
		link.handle("a", Json.map("t", Protocol.BT_PAIR, "to", "c"));
		eq("relay: nobody of that name online", true, sentTo.size() == 1 && sentTo.get(0).startsWith("a ") && sentTo.get(0).contains(Protocol.BT_GONE));
		sentTo.clear();
		link.handle("a", Json.map("t", Protocol.BT_PAIR, "to", "a"));
		link.handle("a", Json.map("t", Protocol.BT_PAIR));
		link.handle("stranger", Json.map("t", Protocol.BT_PAIR, "to", "b"));
		eq("relay: to oneself, to nobody, from someone not online: dropped", 0, sentTo.size());
		clock[0] = 9000;
		for (int i = 0; i < 200; i++) link.handle("a", Json.map("t", Protocol.BT_PART, "to", "b"));
		eq("relay: no more than 80 packets a second from one phone", Protocol.BT_PACKETS_PER_SECOND, sentTo.size());
		clock[0] = 10_000;
		link.handle("a", Json.map("t", Protocol.BT_PART, "to", "b"));
		eq("relay: the next second counts anew", Protocol.BT_PACKETS_PER_SECOND + 1, sentTo.size());
		link.leave("b");
		sentTo.clear();
		link.handle("a", Json.map("t", Protocol.BT_PAIR, "to", "b"));
		eq("relay: a player who left is out of reach", true, sentTo.get(0).contains(Protocol.BT_GONE));
	}

	// ------------------------------------------------------------------ pairing

	private static void pairing(Path tmp) throws Exception {
		Path dir = Files.createTempDirectory(tmp, "pairing");
		Sim sim = phone(dir);
		Phone p = sim.phone;
		p.unlock();
		Bluetooth bt = p.bluetooth;
		eq("bluetooth: off on a new phone, and nothing in sight", "false 0", bt.on() + " " + bt.devices().size());
		bt.pair(ALEX);
		ticks(sim, 50);
		eq("bluetooth: off, nothing can be paired", false, bt.isPaired(ALEX));

		p.launch(new BluetoothApp());
		eq("bluetooth: the page explains itself while off", true, sim.textDrawn("Turn it on") && !sim.textDrawn("Alex"));
		tap(sim, 60, Phone.TOP + 14);
		eq("bluetooth: the switch turns it on", true, bt.on() && sim.textDrawn("Visible as Dynacrown"));
		List<Bluetooth.Device> seen = bt.devices();
		eq("bluetooth: Alex and Steve are in reach, Mina is not", "2 Alex 4.0 false Steve", seen.size() + " " + seen.get(0).name() + " " + seen.get(0).distance() + " " + seen.get(0).paired() + " " + seen.get(1).name());
		eq("bluetooth: shown", true, sim.textDrawn("Alex") && sim.textDrawn("4 m") && sim.textDrawn("Steve") && sim.textDrawn("Pair"));

		// Alex is the first row under "IN REACH".
		tap(sim, 60, Phone.TOP + 6 + 23 + 14 + 11 + 12);
		eq("bluetooth: a tap asks", true, ALEX.equals(bt.asking()) && sim.textDrawn("asking.."));
		ticks(sim, 40);
		eq("bluetooth: Alex said yes", true, bt.isPaired(ALEX) && bt.asking() == null && sim.textDrawn("4 m, paired"));
		eq("bluetooth: Steve was not asked", false, bt.isPaired(STEVE));
		tap(sim, 60, Phone.TOP + 6 + 23 + 14 + 11 + 12);
		eq("bluetooth: a paired phone opens its page", true, p.current() instanceof BtDeviceApp && "Alex".equals(p.current().title()) && sim.textDrawn("In reach, 4 m") && sim.textDrawn("Send a photo"));
		p.back();

		// A phone that never answers.
		sim.host.btAnswers = false;
		bt.pair(STEVE);
		ticks(sim, 200);
		eq("bluetooth: still waiting after ten seconds", STEVE, bt.asking());
		ticks(sim, 120);
		eq("bluetooth: no answer ends the asking", true, bt.asking() == null && !bt.isPaired(STEVE));
		sim.host.btAnswers = true;

		// Someone asks us.
		for (int i = 0; i < 400; i++) sim.tick();
		int notices = p.notices.size();
		p.onPacket(Json.write(Json.map("t", Protocol.BT_PAIR, "f", STEVE, "name", "Steve")));
		eq("bluetooth: a request is announced, not granted", true, bt.requests().containsKey(STEVE) && !bt.isPaired(STEVE) && p.notices.size() == notices + 1 && "Steve wants to connect".equals(p.notices.get(0).body()));
		eq("bluetooth: and shown with two buttons", true, sim.textDrawn("wants to connect") && sim.textDrawn("Accept") && sim.textDrawn("No"));
		bt.decline(STEVE);
		eq("bluetooth: declined", true, bt.requests().isEmpty() && !bt.isPaired(STEVE));
		p.onPacket(Json.write(Json.map("t", Protocol.BT_PAIR, "f", STEVE, "name", "Steve\n=<b>with a very long name indeed")));
		eq("bluetooth: a name from outside is cut down to plain text", "Steve<b>with a very long", bt.requests().get(STEVE));
		bt.accept(STEVE);
		eq("bluetooth: accepted", true, bt.isPaired(STEVE) && bt.requests().isEmpty());
		p.onPacket(Json.write(Json.map("t", Protocol.BT_PAIR, "f", FakeHost.MINA, "name", "Mina")));
		eq("bluetooth: a request from out of reach is ignored", 0, bt.requests().size());
		p.onPacket(Json.write(Json.map("t", Protocol.BT_OK, "f", FakeHost.MINA, "name", "Mina")));
		eq("bluetooth: nobody pairs by saying yes to a question never asked", false, bt.isPaired(FakeHost.MINA));

		// Walking away.
		sim.host.btDistance.put(ALEX, 30.0);
		eq("bluetooth: out of reach, out of the list", true, !bt.inReach(ALEX) && bt.devices().size() == 1 && bt.pairedAway().containsKey(ALEX));
		eq("bluetooth: listed as paired but away", true, sim.textDrawn("PAIRED, OUT OF REACH"));
		eq("bluetooth: nothing can be sent that far", "Alex is out of reach", bt.send(ALEX, Bluetooth.Kind.PHOTO, sim.host.photos().get(0)));
		sim.host.btDistance.put(ALEX, 4.0);

		p.save();
		Sim back = phone(dir);
		eq("bluetooth: on, and the paired phones, are kept over a restart", "true true true", back.phone.bluetooth.on() + " " + back.phone.bluetooth.isPaired(ALEX) + " " + back.phone.bluetooth.isPaired(STEVE));
		bt.forget(STEVE);
		eq("bluetooth: forgotten", false, bt.isPaired(STEVE));
		bt.setOn(false);
		p.onPacket(Json.write(Json.map("t", Protocol.BT_PAIR, "f", STEVE, "name", "Steve")));
		eq("bluetooth: off, the phone hears nothing", true, bt.requests().isEmpty() && bt.devices().isEmpty());
	}

	// ------------------------------------------------------------------ files

	private static List<int[]> frames(int n) {
		List<int[]> frames = new ArrayList<>();
		java.util.Random r = new java.util.Random(n);
		for (int f = 0; f < n; f++) {
			int[] px = new int[Clip.W * Clip.H];
			for (int i = 0; i < px.length; i++) px[i] = 0xFF000000 | r.nextInt(0x1000000);
			frames.add(px);
		}
		return frames;
	}

	private static Sim paired(Path tmp, String name) throws Exception {
		Sim sim = phone(Files.createTempDirectory(tmp, name));
		sim.phone.unlock();
		sim.phone.bluetooth.setOn(true);
		sim.phone.bluetooth.pair(ALEX);
		ticks(sim, 40);
		return sim;
	}

	private static void files(Path tmp) throws Exception {
		Sim sim = paired(tmp, "files");
		Phone p = sim.phone;
		Bluetooth bt = p.bluetooth;
		String photo = sim.host.photos().get(0);
		int photoSize = sim.host.photoData(photo).length;
		eq("send: not to a phone that is not paired", "Pair with this phone first", bt.send(STEVE, Bluetooth.Kind.PHOTO, photo));
		eq("send: not a photo that does not exist", "That file cannot be read", bt.send(ALEX, Bluetooth.Kind.PHOTO, "nope.png"));
		eq("send: not a file outside the videos", "That file cannot be read", bt.send(ALEX, Bluetooth.Kind.VIDEO, "../phone.json"));

		p.launch(new BtDeviceApp(ALEX));
		BtPickApp pick = new BtPickApp(ALEX, Bluetooth.Kind.PHOTO);
		p.launch(pick);
		sim.renderPixels(-100, -100);
		tap(sim, 20, Phone.TOP + 16);
		eq("send: a tap on a photo starts it and goes back", true, p.current() instanceof BtDeviceApp && bt.sending() != null && bt.sending().name.equals(photo));
		ticks(sim, 30);
		eq("send: the photo arrived whole", "DONE [Alex photo " + photoSize + "]", bt.sending().state + " " + sim.host.btReceived);
		eq("send: said on the page", true, sim.textDrawn("Photo to Alex") && sim.textDrawn("Sent, "));

		// A video of several parts.
		String clip = Clip.save(Clip.dir(sim.host), sim.host.manualNow, frames(60));
		long clipSize = Clip.size(Clip.dir(sim.host), clip);
		eq("send: the video is big enough to need many parts", true, clipSize > 60_000);
		eq("send: started", null, bt.send(ALEX, Bluetooth.Kind.VIDEO, clip));
		eq("send: one file at a time", "Wait for the other file", bt.send(ALEX, Bluetooth.Kind.PHOTO, photo));
		ticks(sim, 2);
		Bluetooth.Transfer t = bt.sending();
		eq("send: under way, 12000 bytes a tick", true, t.state == Bluetooth.State.RUNNING && t.moved == 24_000 && t.progress() > 0 && t.progress() < 1);
		p.launch(new BluetoothApp());
		eq("send: the bar shows", true, sim.textDrawn("Video to Alex") && sim.textDrawn("%"));
		ticks(sim, 60);
		eq("send: the video arrived whole", "DONE Alex video " + clipSize, t.state + " " + sim.host.btReceived.get(1));

		// The other phone walks away in the middle.
		sim.host.btReceived.clear();
		bt.send(ALEX, Bluetooth.Kind.VIDEO, clip);
		ticks(sim, 2);
		sim.host.btDistance.put(ALEX, 25.0);
		ticks(sim, 30);
		eq("send: out of reach in the middle, the transfer fails and says why", true, bt.sending().state == Bluetooth.State.FAILED && bt.sending().note.contains("out of reach") && sim.host.btReceived.isEmpty());
		sim.host.btDistance.put(ALEX, 4.0);
		eq("send: and another can be started afterwards", null, bt.send(ALEX, Bluetooth.Kind.PHOTO, photo));
		ticks(sim, 30);

		// Receiving: Alex sends a picture, part by part.
		int photos = sim.host.photos().size();
		for (int i = 0; i < 400; i++) sim.tick();
		int notices = p.notices.size();
		sim.host.btSendPhoto(ALEX, "alex-village-2.png");
		ticks(sim, 20);
		Bluetooth.Transfer in = bt.recent().get(0);
		eq("receive: the picture is in Photos", "1 DONE true", (sim.host.photos().size() - photos) + " " + in.state + " " + in.incoming);
		eq("receive: saved under the name the transfer tells", sim.host.photos().get(0), in.note);
		eq("receive: announced", "Photo from Alex", p.notices.size() == notices + 1 ? p.notices.get(0).body() : "no notice");
		int[] sent = sim.host.photoPixels("alex-village-2.png", 29, 18), kept = sim.host.photoPixels(in.note, 29, 18);
		eq("receive: it is the picture that was sent", true, java.util.Arrays.equals(sent, kept));
		eq("receive: shown", true, sim.textDrawn("Photo from Alex") && sim.textDrawn("Saved to Photos"));

		// Two phones of ours: what one sends as a video, the other can play.
		Sim other = paired(tmp, "files2");
		byte[] data = Files.readAllBytes(Clip.dir(sim.host).resolve(clip));
		int per = Protocol.BT_PART_CHARS / 4 * 3, parts = (data.length + per - 1) / per;
		other.phone.onPacket(Json.write(Json.map("t", Protocol.BT_FILE, "f", ALEX, "id", "v1", "kind", "video", "size", data.length, "parts", parts)));
		for (int i = 0; i < parts; i++) {
			other.phone.onPacket(Json.write(Json.map("t", Protocol.BT_PART, "f", ALEX, "id", "v1", "i", i,
					"d", java.util.Base64.getEncoder().encodeToString(java.util.Arrays.copyOfRange(data, i * per, Math.min(data.length, (i + 1) * per))))));
		}
		List<String> clips = Clip.list(Clip.dir(other.host));
		eq("receive: a video arrives as one playable video", 1, clips.size());
		Clip got = Clip.load(Clip.dir(other.host), clips.get(0));
		eq("receive: with every frame as filmed", true, got != null && got.frames.size() == 60 && java.util.Arrays.equals(got.frames.get(59), Clip.load(Clip.dir(sim.host), clip).frames.get(59)));
		eq("receive: no temporary file is left behind", false, Files.exists(Clip.dir(other.host).resolve("incoming.tmp")));
	}

	// ------------------------------------------------------------------ a phone that means harm

	private static void hostile(Path tmp) throws Exception {
		Sim sim = paired(tmp, "hostile");
		Phone p = sim.phone;
		Bluetooth bt = p.bluetooth;
		int photos = sim.host.photos().size();
		byte[] junk = "this is not a picture at all".getBytes();
		String d = java.util.Base64.getEncoder().encodeToString(junk);

		p.onPacket(Json.write(Json.map("t", Protocol.BT_FILE, "f", STEVE, "id", "a", "kind", "photo", "size", junk.length, "parts", 1)));
		p.onPacket(Json.write(Json.map("t", Protocol.BT_PART, "f", STEVE, "id", "a", "i", 0, "d", d)));
		eq("hostile: a phone that is not paired cannot send", "0 0", bt.recent().size() + " " + (sim.host.photos().size() - photos));

		p.onPacket(Json.write(Json.map("t", Protocol.BT_FILE, "f", ALEX, "id", "b", "kind", "photo", "size", junk.length, "parts", 1)));
		p.onPacket(Json.write(Json.map("t", Protocol.BT_PART, "f", ALEX, "id", "b", "i", 0, "d", d)));
		eq("hostile: what is no picture is not saved as one", "FAILED That was not a picture 0", bt.recent().get(0).state + " " + bt.recent().get(0).note + " " + (sim.host.photos().size() - photos));

		p.onPacket(Json.write(Json.map("t", Protocol.BT_FILE, "f", ALEX, "id", "c", "kind", "video", "size", junk.length, "parts", 1)));
		p.onPacket(Json.write(Json.map("t", Protocol.BT_PART, "f", ALEX, "id", "c", "i", 0, "d", d)));
		eq("hostile: nor what is no video", "FAILED 0 false", bt.recent().get(0).state + " " + Clip.list(Clip.dir(sim.host)).size() + " " + Files.exists(Clip.dir(sim.host).resolve("incoming.tmp")));

		int before = bt.recent().size();
		p.onPacket(Json.write(Json.map("t", Protocol.BT_FILE, "f", ALEX, "id", "e", "kind", "photo", "size", Protocol.BT_MAX_BYTES + 1, "parts", 667)));
		p.onPacket(Json.write(Json.map("t", Protocol.BT_FILE, "f", ALEX, "id", "f", "kind", "program", "size", 10, "parts", 1)));
		p.onPacket(Json.write(Json.map("t", Protocol.BT_FILE, "f", ALEX, "id", "g", "kind", "photo", "size", 10, "parts", 5000)));
		p.onPacket(Json.write(Json.map("t", Protocol.BT_FILE, "f", ALEX, "id", "h", "kind", "photo", "size", -4, "parts", 1)));
		eq("hostile: too big, the wrong kind, a wrong count of parts, a negative size: all refused", before, bt.recent().size());

		p.onPacket(Json.write(Json.map("t", Protocol.BT_FILE, "f", ALEX, "id", "i", "kind", "photo", "size", 12_000, "parts", 2)));
		p.onPacket(Json.write(Json.map("t", Protocol.BT_PART, "f", ALEX, "id", "i", "i", 1, "d", d)));
		eq("hostile: parts out of order end the transfer", "FAILED The file arrived damaged", bt.recent().get(0).state + " " + bt.recent().get(0).note);

		p.onPacket(Json.write(Json.map("t", Protocol.BT_FILE, "f", ALEX, "id", "j", "kind", "photo", "size", 10, "parts", 1)));
		p.onPacket(Json.write(Json.map("t", Protocol.BT_PART, "f", ALEX, "id", "j", "i", 0, "d", d)));
		eq("hostile: more bytes than announced end it too", Bluetooth.State.FAILED, bt.recent().get(0).state);

		p.onPacket(Json.write(Json.map("t", Protocol.BT_FILE, "f", ALEX, "id", "k", "kind", "photo", "size", 10, "parts", 1)));
		p.onPacket(Json.write(Json.map("t", Protocol.BT_PART, "f", ALEX, "id", "k", "i", 0, "d", "***not base64***")));
		eq("hostile: and so does what is not even data", Bluetooth.State.FAILED, bt.recent().get(0).state);

		p.onPacket(Json.write(Json.map("t", Protocol.BT_FILE, "f", ALEX, "id", "l", "kind", "photo", "size", 12_000, "parts", 2)));
		p.onPacket(Json.write(Json.map("t", Protocol.BT_PART, "f", ALEX, "id", "l", "i", 0, "d", d)));
		ticks(sim, 200);
		eq("hostile: a file that stops coming is still waited for after ten seconds", Bluetooth.State.RUNNING, bt.recent().get(0).state);
		ticks(sim, 120);
		eq("hostile: and given up after fifteen", "FAILED Connection lost", bt.recent().get(0).state + " " + bt.recent().get(0).note);
		eq("hostile: after all that, not one new photo", photos, sim.host.photos().size());
		eq("hostile: the list of files stays short", true, bt.recent().size() <= 6);

		p.onPacket(Json.write(Json.map("t", Protocol.BT_GAME, "f", STEVE, "op", "invite")));
		eq("hostile: no game with a phone that is not paired", null, bt.game());
		p.onPacket("{\"t\":\"bt.part\"}");
		p.onPacket("{\"t\":\"bt.file\",\"f\":\"" + ALEX + "\"}");
		p.onPacket("{\"t\":\"bt.nonsense\",\"f\":\"" + ALEX + "\"}");
		eq("hostile: half-empty packets do no harm", true, bt.on());
	}

	// ------------------------------------------------------------------ the game

	private static void game(Path tmp) throws Exception {
		Sim sim = paired(tmp, "game");
		Phone p = sim.phone;
		Bluetooth bt = p.bluetooth;
		eq("game: three in a row is found", "[2, 4, 6] null", java.util.Arrays.toString(Bluetooth.lineOf(new int[] {0, 0, 1, 0, 1, 0, 1, 0, 0}, 1)) + " " + Bluetooth.lineOf(new int[] {1, 1, 2, 0, 0, 0, 0, 0, 0}, 1));
		eq("game: no invitation to a phone that is not paired", "Pair with this phone first", bt.invite(STEVE));

		p.launch(new BtDeviceApp(ALEX));
		tap(sim, 60, Phone.TOP + 6 + 24 + 44 + 9);
		eq("game: the button invites and opens the board", true, p.current() instanceof TicTacApp && bt.game().state == Bluetooth.GameState.INVITING && sim.textDrawn("Waiting for Alex"));
		eq("game: no move before the other one is in", false, bt.move(4));
		ticks(sim, 30);
		eq("game: Alex is in, and we begin", true, bt.game().state == Bluetooth.GameState.PLAYING && bt.game().myTurn && sim.textDrawn("Your turn") && sim.textDrawn("You are X"));
		// The top left cell.
		tap(sim, 33, Phone.TOP + 38 + 15);
		eq("game: a tap sets my mark and passes the turn", true, bt.game().cells[0] == 1 && !bt.game().myTurn && sim.textDrawn("Alex's turn"));
		eq("game: not twice in a row", false, bt.move(1));
		ticks(sim, 25);
		eq("game: Alex took the middle", true, bt.game().cells[4] == 2 && bt.game().myTurn);
		eq("game: not onto a taken cell", false, bt.move(4));
		bt.move(1);
		ticks(sim, 25);
		eq("game: Alex stops my row", 2, bt.game().cells[2]);
		bt.move(3);
		ticks(sim, 25);
		eq("game: and wins with the diagonal", "LOST [2, 4, 6]", bt.game().state + " " + java.util.Arrays.toString(bt.game().line));
		eq("game: said", true, sim.textDrawn("Alex won") && sim.textDrawn("Play again"));
		eq("game: no move after the end", false, bt.move(5));

		// Again; this time the other side is played by hand.
		tap(sim, 60, Phone.TOP + 38 + 90 + 10 + 9);
		eq("game: Play again invites anew", Bluetooth.GameState.INVITING, bt.game().state);
		ticks(sim, 30);
		sim.host.btAnswers = false;
		bt.move(0);
		p.onPacket(Json.write(Json.map("t", Protocol.BT_GAME, "f", ALEX, "op", "move", "cell", 0)));
		eq("game: the other side cannot take my cell", true, bt.game().cells[0] == 1 && !bt.game().myTurn);
		p.onPacket(Json.write(Json.map("t", Protocol.BT_GAME, "f", ALEX, "op", "move", "cell", 3)));
		p.onPacket(Json.write(Json.map("t", Protocol.BT_GAME, "f", ALEX, "op", "move", "cell", 4)));
		eq("game: nor move twice", "2 0", bt.game().cells[3] + " " + bt.game().cells[4]);
		p.onPacket(Json.write(Json.map("t", Protocol.BT_GAME, "f", STEVE, "op", "move", "cell", 5)));
		p.onPacket(Json.write(Json.map("t", Protocol.BT_GAME, "f", ALEX, "op", "move", "cell", 9)));
		eq("game: a third phone, or a cell off the board, changes nothing", "0 true", bt.game().cells[5] + " " + bt.game().myTurn);
		bt.move(1);
		p.onPacket(Json.write(Json.map("t", Protocol.BT_GAME, "f", ALEX, "op", "move", "cell", 4)));
		bt.move(2);
		eq("game: my row of three wins", "WON [0, 1, 2]", bt.game().state + " " + java.util.Arrays.toString(bt.game().line));
		eq("game: said too", true, sim.textDrawn("You won!"));

		// A draw.
		bt.invite(ALEX);
		p.onPacket(Json.write(Json.map("t", Protocol.BT_GAME, "f", ALEX, "op", "accept")));
		int[] mine = {0, 2, 3, 7, 8}, theirs = {1, 4, 5, 6};
		for (int i = 0; i < 5; i++) {
			bt.move(mine[i]);
			if (i < 4) p.onPacket(Json.write(Json.map("t", Protocol.BT_GAME, "f", ALEX, "op", "move", "cell", theirs[i])));
		}
		eq("game: a full board without a row is a draw", Bluetooth.GameState.DRAW, bt.game().state);

		// The other one leaves, or walks away.
		bt.invite(ALEX);
		p.onPacket(Json.write(Json.map("t", Protocol.BT_GAME, "f", ALEX, "op", "accept")));
		p.onPacket(Json.write(Json.map("t", Protocol.BT_GAME, "f", ALEX, "op", "quit")));
		eq("game: the other one left", true, bt.game().state == Bluetooth.GameState.GONE && sim.textDrawn("Alex left the game"));
		bt.invite(ALEX);
		p.onPacket(Json.write(Json.map("t", Protocol.BT_GAME, "f", ALEX, "op", "accept")));
		sim.host.btDistance.put(ALEX, 40.0);
		ticks(sim, 25);
		eq("game: out of reach ends the game", Bluetooth.GameState.GONE, bt.game().state);
		sim.host.btDistance.put(ALEX, 4.0);
		p.goHome();
		eq("game: leaving the board leaves the game", null, bt.game());

		// Being invited.
		for (int i = 0; i < 400; i++) sim.tick();
		p.onPacket(Json.write(Json.map("t", Protocol.BT_GAME, "f", ALEX, "op", "invite")));
		eq("game: an invitation is announced", true, bt.game().state == Bluetooth.GameState.INVITED && "Alex invites you to play".equals(p.notices.get(0).body()));
		p.launch(new TicTacApp());
		eq("game: with a choice", true, sim.textDrawn("Alex invites you") && sim.textDrawn("Play") && sim.textDrawn("No thanks"));
		tap(sim, 30, Phone.TOP + 38 + 90 + 10 + 9);
		eq("game: accepted, Alex starts as X", true, bt.game().state == Bluetooth.GameState.PLAYING && !bt.game().myTurn && !bt.game().iAmX && sim.textDrawn("You are O"));
		p.onPacket(Json.write(Json.map("t", Protocol.BT_GAME, "f", ALEX, "op", "move", "cell", 4)));
		eq("game: Alex's first move arrives", true, bt.game().cells[4] == 2 && bt.game().myTurn);
	}
}
