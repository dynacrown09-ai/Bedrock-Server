package com.dynacrown.pocketphone.preview;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import com.dynacrown.pocketphone.core.ClipBook;
import com.dynacrown.pocketphone.core.Json;
import com.dynacrown.pocketphone.core.PhoneServer;
import com.dynacrown.pocketphone.core.Protocol;
import com.dynacrown.pocketphone.phone.Clip;
import com.dynacrown.pocketphone.phone.Key;
import com.dynacrown.pocketphone.phone.Phone;
import com.dynacrown.pocketphone.phone.Tok;
import com.dynacrown.pocketphone.phone.Voice;
import com.dynacrown.pocketphone.phone.apps.CameraApp;
import com.dynacrown.pocketphone.phone.apps.VideoApp;

/** Videos with the player's voice, the microphone's button, and the minute an admin films. */
final class FilmTest {
	private FilmTest() {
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
		sim.renderPixels(-100, -100);
		sim.phone.mouseDown(x, y);
		sim.phone.mouseUp(x, y);
		sim.renderPixels(-100, -100);
	}

	private static Sim phone(Path tmp, String name) throws Exception {
		Sim sim = new Sim(Files.createTempDirectory(tmp, name), 1);
		sim.host.manualNow = 1_800_000_000_000L;
		sim.host.moving = false;
		sim.openPhone();
		sim.phone.unlock();
		ticks(sim, 3);
		return sim;
	}

	private static short[] tone(int samples, double hz, int loud) {
		short[] out = new short[samples];
		for (int i = 0; i < samples; i++) out[i] = (short) Math.round(Math.sin(i * 2 * Math.PI * hz / Voice.RATE) * loud);
		return out;
	}

	/** A picture as the camera films it: a sky, ground, and a block that moves with {@code f}. With {@code noise}, as hard to pack as a picture gets. */
	private static int[] picture(int f, boolean noise) {
		int[] px = new int[Clip.PW * Clip.PH];
		java.util.Random r = new java.util.Random(f);
		int bx = 20 + f * 7 % (Clip.PW - 80), by = 150 + f * 3 % 120;
		for (int y = 0; y < Clip.PH; y++) {
			for (int x = 0; x < Clip.PW; x++) {
				int c = y < 240 ? 0xFF5A96EB + (y / 4 << 16) : 0xFF469C3C - ((y - 240) / 4 << 8);
				if (x >= bx && x < bx + 60 && y >= by && y < by + 60) c = 0xFF8A5A2B;
				if (noise) c = 0xFF000000 | r.nextInt(0x1000000);
				px[y * Clip.PW + x] = c;
			}
		}
		return px;
	}

	/** How loud packets {@code from} to {@code to} of a video's sound are: the root mean square of their samples. */
	private static double loud(Clip clip, int from, int to) {
		double sum = 0;
		long n = 0;
		for (int i = from; i < to && i < clip.sound.size(); i++) {
			short[] pcm = Voice.decode(clip.sound.get(i));
			if (pcm == null) continue;
			for (short s : pcm) sum += (double) s * s;
			n += pcm.length;
		}
		return n == 0 ? 0 : Math.sqrt(sum / n);
	}

	static void run(Path tmp) throws Exception {
		file(tmp);
		server();
		camera(tmp);
		admin(tmp);
	}

	/** The file: pictures, then the sound; what the server takes and what it does not. */
	private static void file(Path tmp) throws Exception {
		Path dir = Files.createTempDirectory(tmp, "film-file");
		eq("film: a packet of a video's sound is a packet of a call's", Voice.PACKET_BYTES, Protocol.CLIP_SOUND_PACKET);
		eq("film: a minute is 1200 pictures, twenty seconds 400", "1200 400", Clip.ADMIN_FRAMES + " " + Clip.MAX_FRAMES);
		eq("film: 40 pictures are 50 packets of sound", 50, Clip.Maker.soundFor(40));
		eq("film: the largest video with a minute of sound fits the limit", true,
				19 + 4L * Protocol.CLIP_ADMIN_FRAMES + Protocol.CLIP_PICTURE_BYTES + 8 + (Clip.Maker.soundFor(Protocol.CLIP_ADMIN_FRAMES) + 1L) * Protocol.CLIP_SOUND_PACKET <= Protocol.TOK_MAX_BYTES);

		Clip.Maker m = new Clip.Maker();
		short[] voice = tone(Voice.FRAME * 60, 440, 8000);
		int[] state = new int[2];
		int took = 0;
		for (int f = 0; f < 40; f++) {
			m.add(picture(f, false), Clip.PW, Clip.PH);
			while (took < 60 && m.sound(Voice.encode(voice, took * Voice.FRAME, state))) took++;
		}
		eq("film: sound is taken only as far as the pictures go", 52, took);
		String name = m.save(dir, 5);
		byte[] data = Files.readAllBytes(dir.resolve(name));
		Clip clip = Clip.load(dir, name);
		eq("film: a video with sound is a video for the server", 40, ClipBook.frames(data));
		eq("film: it loads with its pictures and its sound", "40 51 true", clip.frames.size() + " " + clip.sound.size() + " " + clip.hasSound());
		eq("film: the sound comes back as it was said", true, Math.abs(loud(clip, 2, 50) - 8000 / Math.sqrt(2)) < 400);
		Clip poster = Clip.load(dir, name, 1);
		eq("film: the first picture alone is read without the sound", "1 false 2000", poster.frames.size() + " " + poster.hasSound() + " " + poster.totalMillis());
		String kept = Clip.keep(dir, 9, data);
		eq("film: a video with sound that came from elsewhere is kept, sound and all", 51, kept == null ? -1 : Clip.load(dir, kept).sound.size());

		// Without sound a video is what it was before.
		Clip.Maker quiet = new Clip.Maker();
		for (int f = 0; f < 12; f++) quiet.add(picture(f, false), Clip.PW, Clip.PH);
		byte[] plain = Files.readAllBytes(dir.resolve(quiet.save(dir, 20)));
		eq("film: a video without sound ends with its last picture", "12 false", ClipBook.frames(plain) + " " + Clip.read(plain).hasSound());
		eq("film: and is made as before 0.8.0", true, java.util.Arrays.equals(plain, Clip.bytes(20, List.of(picture(0, false), picture(1, false), picture(2, false), picture(3, false),
				picture(4, false), picture(5, false), picture(6, false), picture(7, false), picture(8, false), picture(9, false), picture(10, false), picture(11, false)))));

		// What is not a video's sound.
		int tail = data.length - 51 * Voice.PACKET_BYTES - 8;
		byte[] cut = java.util.Arrays.copyOf(data, data.length - 7);
		eq("film: sound that breaks off is refused", -1, ClipBook.frames(cut));
		byte[] other = data.clone();
		other[tail] = 'X';
		eq("film: something else after the pictures is refused", "-1 false", ClipBook.frames(other) + " " + Clip.read(other).hasSound());
		byte[] wild = data.clone();
		wild[tail + 8 + 3 * Voice.PACKET_BYTES + 2] = (byte) 200;
		eq("film: a packet that is no packet is refused", -1, ClipBook.frames(wild));
		byte[] longer = java.util.Arrays.copyOf(data, data.length + 4 * Voice.PACKET_BYTES);
		longer[tail + 7] = 55;
		eq("film: more sound than the pictures last is refused", -1, ClipBook.frames(longer));
		eq("film: and the phone plays no more of it than fits", false, Clip.read(longer).hasSound());

		// A minute.
		Clip.Maker minute = new Clip.Maker(Clip.ADMIN_FRAMES);
		int[] same = picture(3, false);
		boolean all = true;
		for (int f = 0; f < Clip.ADMIN_FRAMES; f++) all &= minute.add(f % 100 == 0 ? picture(f, false) : same, Clip.PW, Clip.PH);
		eq("film: a minute of pictures is taken, and not one more", "true false 1200", all + " " + minute.add(same, Clip.PW, Clip.PH) + " " + minute.size());
		byte[] sixty = Files.readAllBytes(dir.resolve(minute.save(dir, 30)));
		eq("film: a minute is a video for the server", 1200, ClipBook.frames(sixty));
		eq("film: and plays for a minute", 60_000, Clip.read(sixty).millis());
		byte[] more = sixty.clone();
		more[9] = (byte) (1201 >> 8);
		more[10] = (byte) 1201;
		eq("film: more than a minute is no video", -1, ClipBook.frames(more));
		eq("film: twenty seconds stay as fine as they were", 400, new Clip.Maker().most());

		// Pictures as hard to pack as they get: a minute of them still takes no more room than twenty seconds may.
		Clip.Maker hard = new Clip.Maker(Clip.ADMIN_FRAMES);
		int[][] noise = {picture(1, true), picture(2, true), picture(3, true)};
		int n = 0;
		while (n < Clip.ADMIN_FRAMES && hard.add(noise[n % 3], Clip.PW, Clip.PH)) n++;
		byte[] heavy = Files.readAllBytes(dir.resolve(hard.save(dir, 40)));
		eq("film: a minute of the hardest pictures is filmed to the end", 1200, n);
		eq("film: and fits where twenty seconds fit (" + heavy.length + " bytes)", true, heavy.length <= 19 + 4 * 1200 + Protocol.CLIP_PICTURE_BYTES && ClipBook.frames(heavy) == 1200);
	}

	/** The server: who is an admin is told to the phone, and only an admin posts more than twenty seconds. */
	private static void server() throws Exception {
		long[] now = {1_000_000};
		List<String> out = new ArrayList<>();
		PhoneServer srv = new PhoneServer((id, json) -> out.add(id + " " + json), () -> now[0]);
		for (String[] who : new String[][] {{"A", "Ann"}, {"B", "Bob"}}) {
			srv.join(who[0], who[1]);
			srv.cloud.admit(who[0]);
		}
		out.clear();
		srv.admin("A", true);
		srv.admin("A", true);
		srv.admin("B", false);
		eq("admin: the phone is told once when its player becomes an admin", List.of("A {\"t\":\"admin\",\"on\":true}"), out);
		out.clear();
		srv.handle("B", Json.write(Json.map("t", Protocol.HELLO, "v", Protocol.VERSION)));
		srv.handle("A", Json.write(Json.map("t", Protocol.HELLO, "v", Protocol.VERSION)));
		eq("admin: and each time it says hello", true, out.contains("B {\"t\":\"admin\",\"on\":false}") && out.contains("A {\"t\":\"admin\",\"on\":true}"));

		Clip.Maker m = new Clip.Maker(Clip.ADMIN_FRAMES);
		int[] px = picture(1, false);
		for (int f = 0; f < 401; f++) m.add(px, Clip.PW, Clip.PH);
		java.io.ByteArrayOutputStream file = new java.io.ByteArrayOutputStream();
		Path dir = Files.createTempDirectory("film-server");
		byte[] data = Files.readAllBytes(dir.resolve(m.save(dir, 1)));
		for (String who : new String[] {"B", "A"}) {
			out.clear();
			now[0] += 100_000;
			int parts = (data.length + Protocol.TOK_CHUNK_BYTES - 1) / Protocol.TOK_CHUNK_BYTES;
			srv.handle(who, Json.write(Json.map("t", Protocol.TOK_UP, "size", data.length, "parts", parts, "text", "long")));
			for (int i = 0; i < parts; i++) {
				now[0] += 50;
				byte[] part = java.util.Arrays.copyOfRange(data, i * Protocol.TOK_CHUNK_BYTES, Math.min(data.length, (i + 1) * Protocol.TOK_CHUNK_BYTES));
				srv.handle(who, Json.write(Json.map("t", Protocol.TOK_CHUNK, "i", i, "d", java.util.Base64.getEncoder().encodeToString(part))));
			}
			String said = String.join(" | ", out);
			if (who.equals("B")) eq("admin: twenty seconds and a picture are not taken from a player", true, said.contains("Only admins can post more than 20 seconds") && !said.contains("\"ok\":true"));
			else eq("admin: they are taken from an admin", true, said.contains("\"ok\":true") && !said.contains("Only admins"));
		}
		srv.leave("A");
		srv.join("A", "Ann");
		eq("admin: who left is no admin until the world says so again", false, srv.admin("A"));
	}

	/** The camera: a video with the voice, the microphone's button, and playing it back. */
	private static void camera(Path tmp) throws Exception {
		Sim sim = phone(tmp, "film-camera");
		Phone p = sim.phone;
		CameraApp cam = new CameraApp();
		p.launch(cam);
		ticks(sim, 2);
		eq("camera: a photo has no microphone button", false, sim.textDrawn("With sound"));
		cam.videoMode(true);
		ticks(sim, 2);
		eq("camera: in VIDEO mode it says the video is with sound, and the microphone is still off", true, sim.textDrawn("With sound") && !sim.host.micOn && !cam.muted());

		// With the voice, then muted, then with the voice again.
		cam.shutter();
		ticks(sim, 1);
		eq("camera: filming switches the microphone on", true, cam.recording() && cam.hasMic() && sim.host.micOn);
		sim.host.micSay(tone(Voice.RATE * 3, 300, 9000));
		ticks(sim, 39);
		eq("camera: it shows that it hears you", true, cam.level() > 0.3f);
		tap(sim, CameraApp.MIC_X, CameraApp.MIC_Y);
		ticks(sim, 1);
		eq("camera: the microphone's button mutes, and switches the microphone off", true, cam.muted() && cam.recording() && !sim.host.micOn && sim.textDrawn("Muted"));
		ticks(sim, 39);
		eq("camera: muted, it hears nothing", 0f, cam.level());
		p.key(Key.M);
		ticks(sim, 1);
		eq("camera: M brings the voice back", true, !cam.muted() && sim.host.micOn && cam.recording());
		sim.host.micSay(tone(Voice.RATE * 3, 300, 9000));
		ticks(sim, 39);
		cam.shutter();
		ticks(sim, 2);
		eq("camera: the microphone goes off when the video is done", true, !cam.recording() && !sim.host.micOn);
		List<String> names = Clip.list(Clip.dir(sim.host));
		Clip clip = Clip.load(Clip.dir(sim.host), names.get(0));
		eq("camera: six seconds of pictures, and sound as long", "120 150", clip.frames.size() + " " + clip.sound.size());
		double first = loud(clip, 5, 45), middle = loud(clip, 56, 94), last = loud(clip, 106, 145);
		eq("camera: the voice is in the video, the muted part is silent, the voice comes back (" + Math.round(first) + ", " + Math.round(middle) + ", " + Math.round(last) + ")",
				true, first > 5000 && middle < 30 && last > 5000);
		eq("camera: the server takes it", 120, ClipBook.frames(Files.readAllBytes(Clip.dir(sim.host).resolve(names.get(0)))));

		// Playing it.
		VideoApp video = new VideoApp(names.get(0));
		p.launch(video);
		long before = sim.host.speakerSamples;
		ticks(sim, 40);
		long heard = sim.host.speakerSamples - before;
		eq("play: the video's sound is played with its pictures, two seconds in two seconds (" + heard + ")", true, video.hasSound() && Math.abs(heard - 2 * Voice.RATE) <= Voice.FRAME * 4);
		video.toggle();
		before = sim.host.speakerSamples;
		ticks(sim, 20);
		eq("play: paused, it is silent", before, sim.host.speakerSamples);
		video.toggle();
		p.key(Key.M);
		before = sim.host.speakerSamples;
		ticks(sim, 20);
		eq("play: M silences the video, the pictures go on", true, video.silent() && sim.host.speakerSamples == before && !video.paused());
		p.key(Key.M);
		ticks(sim, 20);
		eq("play: M again and it is heard again", true, !video.silent() && sim.host.speakerSamples > before);
		// Over the end and from the start again: the sound follows.
		before = sim.host.speakerSamples;
		ticks(sim, 130);
		heard = sim.host.speakerSamples - before;
		eq("play: it plays on over the end, in step (" + heard + ")", true, Math.abs(heard - 130 * Voice.RATE / 20) <= Voice.FRAME * 6);
		p.back();
		before = sim.host.speakerSamples;
		ticks(sim, 10);
		eq("play: closed, it is silent", before, sim.host.speakerSamples);

		// Muted from the start: the microphone is never switched on, and the video has no sound.
		p.goHome();
		cam = new CameraApp();
		p.launch(cam);
		cam.videoMode(true);
		cam.toggleMute();
		sim.host.events.clear();
		cam.shutter();
		ticks(sim, 30);
		cam.shutter();
		ticks(sim, 2);
		names = Clip.list(Clip.dir(sim.host));
		eq("camera: a video muted all the way has no sound, and the microphone was never on", "30 false false",
				Clip.load(Clip.dir(sim.host), names.get(0)).frames.size() + " " + Clip.load(Clip.dir(sim.host), names.get(0)).hasSound() + " " + sim.host.events.contains("sound:mic1"));
		video = new VideoApp(names.get(0));
		p.launch(video);
		before = sim.host.speakerSamples;
		ticks(sim, 20);
		eq("play: a video without sound plays silent and has no loudspeaker button", true, !video.hasSound() && sim.host.speakerSamples == before);
		p.back();

		// The voice comes in later: what was filmed before is silent.
		sim.host.manualNow += 5000;
		cam.shutter();
		ticks(sim, 40);
		cam.toggleMute();
		ticks(sim, 1);
		sim.host.micSay(tone(Voice.RATE * 3, 300, 9000));
		ticks(sim, 39);
		cam.shutter();
		ticks(sim, 2);
		names = Clip.list(Clip.dir(sim.host));
		clip = Clip.load(Clip.dir(sim.host), names.get(0));
		eq("camera: unmuted halfway, the first half is silent and the second has the voice", true, clip.frames.size() == 80 && clip.sound.size() == 100 && loud(clip, 0, 48) < 30 && loud(clip, 56, 98) > 5000);

		// A computer without a microphone.
		sim.host.hasMic = false;
		sim.host.manualNow += 5000;
		cam.shutter();
		ticks(sim, 30);
		eq("camera: without a microphone it says so and films on", true, cam.recording() && cam.noMic() && sim.textDrawn("No microphone"));
		cam.shutter();
		ticks(sim, 2);
		names = Clip.list(Clip.dir(sim.host));
		eq("camera: that video is saved without sound", "30 false", Clip.load(Clip.dir(sim.host), names.get(0)).frames.size() + " " + Clip.load(Clip.dir(sim.host), names.get(0)).hasSound());
		sim.host.hasMic = true;

		// A call takes the phone and the microphone.
		sim.host.manualNow += 5000;
		cam.shutter();
		sim.host.micSay(tone(Voice.RATE * 3, 300, 9000));
		ticks(sim, 30);
		int videos = Clip.list(Clip.dir(sim.host)).size();
		sim.host.friendCalls(FakeHost.ALEX, false);
		ticks(sim, 3);
		eq("camera: a call that comes in ends the filming and keeps the video", true, !cam.recording() && Clip.list(Clip.dir(sim.host)).size() == videos + 1);
		p.calls.accept();
		ticks(sim, 10);
		eq("camera: the call has the microphone", true, sim.host.micOn && p.calls.voice().hasMic());
		p.calls.hangUp();
		ticks(sim, 80);
	}

	/** An admin films a minute; everybody else twenty seconds. */
	private static void admin(Path tmp) throws Exception {
		Sim sim = phone(tmp, "film-admin");
		Phone p = sim.phone;
		ticks(sim, 30);
		eq("admin: a player is no admin, and films twenty seconds", "false 400", p.admin() + " " + p.filmFrames());
		CameraApp cam = new CameraApp();
		p.launch(cam);
		cam.videoMode(true);
		ticks(sim, 2);
		eq("admin: the camera does not promise a minute", false, sim.textDrawn("Up to 1:00, with sound"));
		sim.host.admin = true;
		ticks(sim, 3);
		eq("admin: made an admin, the phone knows and the camera says so", true, p.admin() && p.filmFrames() == 1200 && sim.textDrawn("Up to 1:00, with sound"));
		cam.shutter();
		sim.host.quietRoom = true;
		ticks(sim, 450);
		eq("admin: after twenty seconds an admin's camera films on", true, cam.recording() && cam.filmedMillis() == 22_500 && cam.mostFrames() == 1200);
		// No admin any more while filming: this video goes on to its minute, the next one does not.
		sim.host.admin = false;
		ticks(sim, 760);
		eq("admin: it stops by itself after a minute", false, cam.recording());
		List<String> names = Clip.list(Clip.dir(sim.host));
		Clip clip = Clip.load(Clip.dir(sim.host), names.get(0));
		byte[] data = Files.readAllBytes(Clip.dir(sim.host).resolve(names.get(0)));
		eq("admin: the minute is saved, with a minute of sound", "60000 1500", clip.millis() + " " + clip.sound.size());
		eq("admin: it is a video for the server, within the limit (" + data.length + " bytes)", true, ClipBook.frames(data) == 1200 && data.length <= Protocol.TOK_MAX_BYTES);
		sim.host.manualNow += 5000;
		cam.shutter();
		ticks(sim, 450);
		names = Clip.list(Clip.dir(sim.host));
		eq("admin: no admin any more, the next video stops at twenty seconds", "false 20000", cam.recording() + " " + Clip.load(Clip.dir(sim.host), names.get(0)).millis());

		// DynaTok takes the minute from an admin, and plays it with its sound.
		sim.host.admin = true;
		ticks(sim, 3);
		String minute = names.get(1);
		eq("tok: the minute is the video before", 60_000, Clip.load(Clip.dir(sim.host), minute).millis());
		eq("tok: an admin posts the minute", null, p.tok.upload(minute, "A whole minute"));
		for (int i = 0; i < 4000 && p.tok.uploading() == Tok.Up.SENDING; i++) ticks(sim, 1);
		ticks(sim, 5);
		Tok.Video mine = null;
		for (Tok.Video v : p.tok.videos()) if (v.frames == 1200) mine = v;
		eq("tok: it is up, with all its pictures (" + p.tok.uploading() + ")", true, mine != null && mine.author.equals(FakeHost.ME));
		// The same from a player who is no admin: the phone says no before it sends 22 MB to be sent back.
		// (That the server refuses it too is checked above, in server().)
		sim.host.admin = false;
		sim.host.manualNow += 600_000;
		ticks(sim, 3);
		eq("tok: a player's phone does not send a minute", "Only admins can post more than 20 seconds", p.tok.upload(minute, "A whole minute again"));
		eq("tok: and nothing is on its way", true, p.tok.uploading() != Tok.Up.SENDING);
	}
}
