package com.dynacrown.pocketphone.preview;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import com.dynacrown.pocketphone.phone.Host;
import com.dynacrown.pocketphone.phone.Music;
import com.dynacrown.pocketphone.phone.Phone;
import com.dynacrown.pocketphone.phone.Recorder;
import com.dynacrown.pocketphone.phone.Wav;
import com.dynacrown.pocketphone.phone.apps.MusicApp;
import com.dynacrown.pocketphone.phone.apps.MusicPlayApp;
import com.dynacrown.pocketphone.phone.apps.NameApp;
import com.dynacrown.pocketphone.phone.apps.RecorderApp;

/** Checks of the Music player and the Voice Recorder, against a pretend sound card. Run by {@link SelfTest}. */
final class SoundTest {
	private SoundTest() {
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

	private static Sim phone(Path tmp, String name) throws Exception {
		Sim sim = new Sim(Files.createTempDirectory(tmp, name), 1);
		sim.host.manualNow = 1_800_000_000_000L;
		sim.host.emptyWorld = true;
		sim.host.moving = false;
		sim.openPhone();
		sim.phone.unlock();
		ticks(sim, 10);
		return sim;
	}

	static void run(Path tmp) throws Exception {
		wav(tmp);
		music(tmp);
		recorder(tmp);
	}

	/** The file format, both ways. */
	private static void wav(Path tmp) throws Exception {
		Path dir = Files.createTempDirectory(tmp, "wav");
		short[] pcm = new short[1600];
		for (int i = 0; i < pcm.length; i++) pcm[i] = (short) (Math.sin(i * 0.1) * 12000);
		Path f = dir.resolve("a.wav");
		Wav.write(f, pcm, pcm.length, 16000);
		Host.Pcm back = Wav.read(f);
		eq("wav: what is written comes back the same", "16000 1 1600 true", back.rate() + " " + back.channels() + " " + back.data().length + " " + java.util.Arrays.equals(pcm, back.data()));
		eq("wav: the length is read from the header alone", 100L, Wav.millis(f));
		Path two = dir.resolve("two.wav");
		FakeHost.tune(two, 44100, true, 0.5, new int[] {0, 7}, 0.25, 1);
		Host.Pcm stereo = Wav.read(two);
		eq("wav: two channels stay two", "44100 2 44100 500", stereo.rate() + " " + stereo.channels() + " " + stereo.data().length + " " + Wav.millis(two));

		// Eight bits, and a chunk before the sound, as editors write them.
		java.nio.ByteBuffer b = java.nio.ByteBuffer.allocate(12 + 24 + 12 + 8 + 4).order(java.nio.ByteOrder.LITTLE_ENDIAN);
		b.putInt(0x46464952).putInt(52).putInt(0x45564157);
		b.putInt(0x20746D66).putInt(16).putShort((short) 1).putShort((short) 1).putInt(8000).putInt(8000).putShort((short) 1).putShort((short) 8);
		b.putInt(0x5453494C).putInt(4).putInt(0);
		b.putInt(0x61746164).putInt(4).put((byte) 128).put((byte) 255).put((byte) 0).put((byte) 128);
		Path f8 = dir.resolve("b.wav");
		Files.write(f8, b.array());
		Host.Pcm eight = Wav.read(f8);
		eq("wav: eight bits and extra chunks are read", "8000 1 4 0 true true", eight.rate() + " " + eight.channels() + " " + eight.data().length + " " + eight.data()[0] + " "
				+ (eight.data()[1] > 32000) + " " + (eight.data()[2] < -32000));

		Path bad = dir.resolve("c.wav");
		Files.write(bad, "this is no sound at all".getBytes());
		String said = "";
		try {
			Wav.read(bad);
		} catch (java.io.IOException e) {
			said = "refused";
		}
		eq("wav: a file that is no sound is refused, not played as noise", "refused", said);
	}

	private static void music(Path tmp) throws Exception {
		Sim sim = phone(tmp, "music");
		Phone p = sim.phone;
		FakeHost h = sim.host;
		Music m = p.music;
		eq("music: the app is on the home screen", true, p.home().slotOf(MusicApp.NAME) != null);

		MusicApp app = new MusicApp();
		p.launch(app);
		ticks(sim, 4);
		eq("music: an empty folder says where the songs go", true, sim.textDrawn("No songs yet") && sim.textDrawn("Open the folder"));
		eq("music: the folder is made for the player", true, Files.isDirectory(m.dir()));

		Path dir = m.dir();
		FakeHost.tune(dir.resolve("Band - First Song.wav"), 22050, true, 3, new int[] {0, 4, 7}, 0.25, 1);
		FakeHost.tune(dir.resolve("Second.wav"), 16000, false, 2, new int[] {0, 3, 7}, 0.25, 1);
		FakeHost.tune(dir.resolve("Third.wav"), 44100, true, 2, new int[] {0, 5, 7}, 0.25, 1);
		Files.write(dir.resolve("Broken.wav"), "nothing".getBytes());
		Files.write(dir.resolve("notes.txt"), "not a song".getBytes());
		app.onAction();
		ticks(sim, 4);
		List<Music.Song> songs = m.songs();
		eq("music: refresh finds the songs, by name, and nothing else", "4 First Song|Broken|Second|Third", songs.size() + " " + songs.get(0).title + "|" + songs.get(1).title + "|"
				+ songs.get(2).title + "|" + songs.get(3).title);
		eq("music: \"Artist - Title\" in a file name is told apart", "Band 3000", songs.get(0).artist + " " + songs.get(0).millis);
		eq("music: the list is shown", true, sim.textDrawn("First Song") && sim.textDrawn("Third"));

		// A tap on a row plays it.
		ticks(sim, 45);
		tap(sim, 40, MusicApp.LIST_TOP + 8);
		ticks(sim, 4);
		eq("music: a tap on a song plays it", "0 true READY", m.currentIndex() + " " + m.playing() + " " + m.deck.state());
		eq("music: a line is opened at the song's speed, in stereo", "1 22050 2", h.lines.size() + " " + h.lines.get(0).rate + " " + h.lines.get(0).channels);
		long before = h.lineSamples;
		ticks(sim, 20);
		long heard = h.lineSamples - before;
		eq("music: a second of ticks plays a second of sound", true, heard > 14_000 && heard < 18_000);
		eq("music: and it is loud enough to hear", true, h.linePeak > 4000);
		eq("music: the position follows", true, Math.abs(m.deck.positionMs() - 1200) < 250);
		eq("music: the bar at the bottom names the song", true, sim.textDrawn("First Song") && sim.textDrawn("Band"));

		// The bar's pause button.
		tap(sim, MusicApp.BAR_PLAY_X, Phone.BOTTOM - MusicApp.BAR_H / 2);
		long at = m.deck.positionMs();
		before = h.lineSamples;
		ticks(sim, 10);
		eq("music: pause stops the sound where it is", "false READY true 0", m.playing() + " " + m.deck.state() + " " + (Math.abs(m.deck.positionMs() - at) < 60) + " " + (h.lineSamples - before));
		tap(sim, MusicApp.BAR_PLAY_X, Phone.BOTTOM - MusicApp.BAR_H / 2);
		ticks(sim, 4);
		eq("music: and play goes on from there", true, m.playing() && m.deck.positionMs() >= at);

		// The player screen.
		tap(sim, 40, Phone.BOTTOM - MusicApp.BAR_H / 2);
		eq("music: a tap on the bar opens the player", true, p.current() instanceof MusicPlayApp);
		eq("music: which shows the song", true, sim.textDrawn("First Song") && sim.textDrawn("Band"));
		tap(sim, MusicPlayApp.NEXT_X, MusicPlayApp.KEYS_Y);
		ticks(sim, 3);
		eq("music: next passes over the file that cannot be read", "2 Second true true", m.currentIndex() + " " + m.current().title + " " + m.playing() + " " + songs.get(1).failed);
		eq("music: one line at a time; the new one has the new song's speed", "1 16000 1", h.lines.size() + " " + h.lines.get(0).rate + " " + h.lines.get(0).channels);
		tap(sim, MusicPlayApp.PREV_X, MusicPlayApp.KEYS_Y);
		ticks(sim, 3);
		eq("music: previous passes over it the other way", "0 First Song", m.currentIndex() + " " + m.current().title);

		// Seeking: a tap two thirds along the bar.
		tap(sim, MusicPlayApp.SEEK_X + MusicPlayApp.SEEK_W * 2 / 3, MusicPlayApp.SEEK_Y);
		eq("music: a tap on the bar seeks", true, Math.abs(m.deck.positionMs() - 2000) < 200);
		// The volume, by a tap on its bar.
		tap(sim, MusicPlayApp.VOL_X + MusicPlayApp.VOL_W / 4, MusicPlayApp.VOL_Y);
		eq("music: the volume bar sets the volume", true, Math.abs(m.deck.volume() - 0.25f) < 0.06f);
		h.linePeak = 0;
		ticks(sim, 6);
		eq("music: and the sound is that much quieter", true, h.linePeak > 500 && h.linePeak < 6500);
		m.deck.volume(1);

		// The song ends: the next one follows by itself.
		ticks(sim, 30);
		eq("music: when a song ends the next one that plays starts", "2 true", m.currentIndex() + " " + m.playing());
		// The broken file: marked, and the music does not stop.
		m.play(1);
		ticks(sim, 4);
		eq("music: a file that cannot be read is skipped", "2 true true", m.currentIndex() + " " + m.playing() + " " + songs.get(1).failed);
		p.back();
		ticks(sim, 3);
		eq("music: and the list says so", true, sim.textDrawn("Cannot be played"));

		// The end of the list, without and with repeat.
		m.repeat(Music.REPEAT_OFF);
		m.play(3);
		ticks(sim, 50);
		eq("music: the last song ends the music", "false", String.valueOf(m.playing()));
		m.repeat(Music.REPEAT_ALL);
		m.play(3);
		ticks(sim, 50);
		eq("music: repeat all goes round to the first", "0 true", m.currentIndex() + " " + m.playing());
		m.repeat(Music.REPEAT_ONE);
		m.play(2);
		ticks(sim, 50);
		eq("music: repeat one plays it again", "2 true", m.currentIndex() + " " + m.playing());
		m.repeat(Music.REPEAT_OFF);

		// Shuffle: every song once before any comes twice.
		m.shuffle(true);
		m.play(0);
		ticks(sim, 2);
		java.util.Set<Integer> seen = new java.util.HashSet<>();
		seen.add(m.currentIndex());
		for (int i = 0; i < 2; i++) {
			m.next();
			ticks(sim, 2);
			seen.add(m.currentIndex());
		}
		eq("music: shuffle plays every song that can play before one comes again", "[0, 2, 3]", new java.util.TreeSet<>(seen).toString());
		// And a second round has them all again.
		seen.clear();
		for (int i = 0; i < 3; i++) {
			m.next();
			ticks(sim, 2);
			seen.add(m.currentIndex());
		}
		eq("music: and so in the next round", "[0, 2, 3]", new java.util.TreeSet<>(seen).toString());
		m.shuffle(false);

		// Music plays on with the phone away, and stops when the world is left.
		m.play(0);
		ticks(sim, 3);
		sim.closePhone();
		before = h.lineSamples;
		ticks(sim, 10);
		eq("music: plays on with the phone put away", true, m.playing() && h.lineSamples - before > 6000);
		sim.openPhone();
		p.unlock();
		p.shutDown();
		ticks(sim, 2);
		eq("music: leaving the world stops it and gives the line back", "false 0", m.playing() + " " + h.lines.size());

		// A computer without a speaker: the screen still moves.
		h.hasSpeaker = false;
		m.play(2);
		ticks(sim, 10);
		eq("music: without a speaker the song still runs, silently", true, m.playing() && m.deck.positionMs() > 300);
		ticks(sim, 60);
		h.hasSpeaker = true;

		// A song that is deleted while the phone runs.
		Files.delete(dir.resolve("Third.wav"));
		m.play(3);
		ticks(sim, 4);
		eq("music: a song whose file is gone is marked, the phone lives", true, songs.get(3).failed && !m.playing() || m.currentIndex() != 3);
	}

	private static void recorder(Path tmp) throws Exception {
		Sim sim = phone(tmp, "recorder");
		Phone p = sim.phone;
		FakeHost h = sim.host;
		h.quietRoom = true;
		Recorder r = p.recorder;
		eq("recorder: the app is on the home screen", true, p.home().slotOf(RecorderApp.NAME) != null);
		RecorderApp app = new RecorderApp();
		p.launch(app);
		ticks(sim, 4);
		eq("recorder: empty at first", true, sim.textDrawn("No recordings yet") && sim.textDrawn("Tap to record"));
		eq("recorder: the microphone is off until asked", false, h.micOn);

		tap(sim, RecorderApp.REC_X, RecorderApp.REC_Y);
		eq("recorder: the round button starts recording", "true true", r.recording() + " " + h.micOn);
		short[] one = FakeHost.hrmm(170), three = new short[one.length * 3];
		for (int i = 0; i < 3; i++) System.arraycopy(one, 0, three, i * one.length, one.length);
		h.micSay(three);
		ticks(sim, 30);
		eq("recorder: time runs while it records", true, Math.abs(r.recordedMs() - 1500) < 200 && sim.textDrawn("Tap to stop"));
		float top = 0;
		for (float v : r.shape()) top = Math.max(top, v);
		eq("recorder: the wave shows what was said", true, top > 0.1f);
		tap(sim, RecorderApp.REC_X, RecorderApp.REC_Y);
		eq("recorder: the button stops it, the microphone is given back", "false false 1", r.recording() + " " + h.micOn + " " + r.takes().size());
		Recorder.Take take = r.takes().get(0);
		eq("recorder: the take is a .wav file of the right length", true, Files.isRegularFile(take.file) && take.file.toString().endsWith(".wav") && Math.abs(take.millis - 1500) < 200);
		Host.Pcm pcm = Wav.read(take.file);
		int peak = 0;
		for (short v : pcm.data()) peak = Math.max(peak, Math.abs(v));
		eq("recorder: with the voice in it", true, pcm.rate() == 16000 && pcm.channels() == 1 && peak > 3000);
		eq("recorder: and it is in the list, under the time it was made", "Recording 1 true", take.name + " " + sim.textDrawn("Recording 1"));

		// Play it.
		long before = h.lineSamples;
		tap(sim, 40, RecorderApp.LIST_TOP + 10);
		ticks(sim, 10);
		eq("recorder: a tap on a take plays it", true, take.file.equals(r.playing()) && h.lineSamples - before > 6000);
		ticks(sim, 40);
		eq("recorder: until it ends", true, r.playing() == null || !r.sounding());

		// Rename, through the pencil.
		tap(sim, RecorderApp.EDIT_X, RecorderApp.LIST_TOP + 12);
		eq("recorder: the pencil opens the name", true, p.current() instanceof NameApp);
		NameApp name = (NameApp) p.current();
		name.set("Idea: for / the *base*");
		name.submit();
		ticks(sim, 3);
		take = r.takes().get(0);
		eq("recorder: the new name is the file's name, without what a file name cannot have", "Idea for the base true true", take.name + " " + Files.isRegularFile(take.file) + " "
				+ take.file.getFileName().toString().equals("Idea for the base.wav"));
		eq("recorder: back in the list under that name", true, p.current() == app && sim.textDrawn("Idea for"));

		// A second take; the same name is refused.
		app.toggle();
		h.micSay(FakeHost.hrmm(120));
		ticks(sim, 12);
		app.toggle();
		ticks(sim, 2);
		eq("recorder: a second take; the newest is first", 2, r.takes().size());
		Recorder.Take second = r.takes().get(0).name.startsWith("Idea") ? r.takes().get(1) : r.takes().get(0);
		String why = r.rename(second, "Idea for the base");
		eq("recorder: two takes cannot have one name", true, why != null && Files.isRegularFile(second.file));

		// Too short to keep.
		app.toggle();
		ticks(sim, 1);
		app.toggle();
		ticks(sim, 2);
		eq("recorder: a blink of a recording is not kept", 2, r.takes().size());

		// The bin: the first tap asks, the second deletes.
		int n = r.takes().size();
		tap(sim, RecorderApp.TRASH_X, RecorderApp.LIST_TOP + 12);
		eq("recorder: one tap on the bin deletes nothing", n, r.takes().size());
		tap(sim, RecorderApp.TRASH_X, RecorderApp.LIST_TOP + 12);
		eq("recorder: the second does", n - 1, r.takes().size());
		try (java.util.stream.Stream<Path> files = Files.list(r.dir())) {
			eq("recorder: and the file is gone from the folder", (long) (n - 1), files.count());
		}

		// Music stops for a recording, and a recording that plays stops for music.
		FakeHost.tune(p.music.dir().resolve("Song.wav"), 22050, false, 4, new int[] {0, 4, 7}, 0.25, 1);
		p.music.scan();
		p.music.play(0);
		ticks(sim, 4);
		app.toggle();
		ticks(sim, 4);
		eq("recorder: music pauses while you record", "true false", r.recording() + " " + p.music.playing());
		app.toggle();
		ticks(sim, 2);
		r.play(r.takes().get(0));
		ticks(sim, 3);
		p.music.toggle();
		ticks(sim, 3);
		eq("recorder: one sound at a time", "true false", p.music.playing() + " " + r.sounding());
		p.music.pause();

		// No microphone.
		h.hasMic = false;
		app.toggle();
		ticks(sim, 2);
		eq("recorder: without a microphone it says so", true, !r.recording() && sim.textDrawn("No microphone found"));
		h.hasMic = true;

		// Not during a call: the call has the microphone.
		h.botGreets = false;
		h.friendCalls(FakeHost.STEVE, false);
		ticks(sim, 6);
		String no = r.start();
		eq("recorder: not during a call", "Not during a call", String.valueOf(no));
		p.calls.decline();
		ticks(sim, 60);

		// Leaving the world in the middle of a recording keeps it.
		p.goHome();
		p.launch(app);
		n = r.takes().size();
		app.toggle();
		eq("recorder: after the call it records again", "true ", r.recording() + " " + sim.texts().stream().filter(t -> t.startsWith("Not")).findFirst().orElse(""));
		h.micSay(FakeHost.hrmm(150));
		ticks(sim, 14);
		p.shutDown();
		eq("recorder: leaving the world keeps what was recorded", "false false " + (n + 1), r.recording() + " " + h.micOn + " " + r.takes().size());
		eq("recorder: the deck is idle at the end", true, !r.deck.playing());
	}
}
