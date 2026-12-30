package com.dynacrown.pocketphone.preview;

import com.dynacrown.pocketphone.phone.Clip;
import com.dynacrown.pocketphone.phone.Phone;
import com.dynacrown.pocketphone.phone.apps.CameraApp;
import com.dynacrown.pocketphone.phone.apps.GalleryApp;
import com.dynacrown.pocketphone.phone.apps.TorchApp;
import com.dynacrown.pocketphone.phone.apps.VideoApp;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/**
 * The camera that shows the world as it is right now, pictures that fill the whole screen, and
 * the torch that lights the world.
 */
final class ViewTest {
	private ViewTest() {
	}

	private static void eq(String what, Object expected, Object actual) {
		SelfTest.check("view: " + what, expected, actual);
	}

	private static int[] tap(Sim sim, int x, int y) {
		sim.renderPixels(-100, -100);
		sim.phone.mouseDown(x, y);
		sim.phone.mouseUp(x, y);
		return sim.renderPixels(-100, -100);
	}

	private static int[] ticks(Sim sim, int n) {
		int[] px = null;
		for (int i = 0; i < n; i++) {
			sim.host.manualNow += 50;
			sim.tick();
			px = sim.renderPixels(-100, -100);
		}
		return px;
	}

	/** The colour of one pixel of the phone's display in a picture of the whole preview. */
	private static int at(int[] px, int x, int y) {
		return px[(y + 14) * Sim.VW + x + 14] | 0xFF000000;
	}

	/** How many of some pixels along the edges and in the middle of the display show the picture. */
	private static int same(int[] screen, int[] picture) {
		// A picture finer than the display: the display shows every k-th pixel of it.
		int k = 1;
		while (picture.length > Phone.W * k * Phone.H * k) k++;
		int[][] spots = {{2, 60}, {123, 60}, {2, 120}, {123, 120}, {63, 60}, {30, 100}, {96, 130}, {63, 120}};
		int n = 0;
		for (int[] s : spots) {
			if (at(screen, s[0], s[1]) == (picture[s[1] * k * Phone.W * k + s[0] * k] | 0xFF000000)) n++;
		}
		return n;
	}

	static void run(Path tmp) throws Exception {
		Sim sim = new Sim(Files.createTempDirectory(tmp, "view"), 1);
		sim.host.manualNow = 1_800_000_000_000L;
		sim.openPhone();
		Phone p = sim.phone;
		p.unlock();
		ticks(sim, 10);

		// ---- the camera
		sim.host.moving = true;
		CameraApp cam = new CameraApp();
		p.launch(cam);
		int[] px = ticks(sim, 2);
		int[] first = sim.host.viewPixels(CameraApp.viewW(false), CameraApp.viewH(false), false);
		eq("the viewfinder is four times as fine as the screen counts, each way", Phone.W * 4 + "x" + Phone.H * 4, CameraApp.viewW(false) + "x" + CameraApp.viewH(false));
		eq("the camera has the whole screen", true, cam.fullScreen());
		eq("and the picture reaches every edge of it", 8, same(px, first));
		// The player walks on: so does the picture, without the phone being put away.
		px = ticks(sim, 30);
		int[] later = sim.host.viewPixels(CameraApp.viewW(false), CameraApp.viewH(false), false);
		int moved = 0;
		for (int i = 0; i < first.length; i++) if (first[i] != later[i]) moved++;
		eq("the picture is what the player sees now, not what they saw before", true, moved > first.length / 20 && same(px, later) == 8);
		eq("the phone stayed in the hand all along", true, sim.open && p.current() == cam);

		// A photo: taken there and then.
		int before = sim.host.photos().size();
		tap(sim, CameraApp.SHUTTER_X, CameraApp.SHUTTER_Y);
		ticks(sim, 2);
		List<String> photos = sim.host.photos();
		eq("the round button takes a photo while the phone stays up", "1 true", (photos.size() - before) + " " + (sim.open && p.current() == cam));
		eq("a photo is upright, like the screen", false, sim.host.photoWide(photos.get(0)));
		eq("an old one lies on its side", true, sim.host.photoWide(photos.get(photos.size() - 1)));

		// A video: every picture another one.
		sim.host.moving = true;
		tap(sim, Phone.W / 2 + 23, CameraApp.MODES_Y + 6);
		tap(sim, CameraApp.SHUTTER_X, CameraApp.SHUTTER_Y);
		eq("VIDEO, then the round button: it films", true, cam.recording());
		ticks(sim, 40);
		tap(sim, CameraApp.SHUTTER_X, CameraApp.SHUTTER_Y);
		ticks(sim, 2);
		List<String> clips = Clip.list(Clip.dir(sim.host));
		Clip clip = clips.isEmpty() ? null : Clip.load(Clip.dir(sim.host), clips.get(0));
		eq("the button again stops and keeps it", true, !cam.recording() && clip != null && clip.frames.size() >= 40);
		eq("the video is upright, four pixels for each of the screen's", "252x448", clip == null ? null : clip.w + "x" + clip.h);
		int changes = 0;
		for (int i = 1; clip != null && i < clip.frames.size(); i++) {
			if (!java.util.Arrays.equals(clip.frames.get(i - 1), clip.frames.get(i))) changes++;
		}
		eq("and it moves: picture after picture is a new one", true, clip != null && changes >= clip.frames.size() * 3 / 4);
		// "Video saved" lies over the top of the screen for a moment.
		ticks(sim, 45);
		tap(sim, 9, Phone.STATUS_H + 8);
		eq("the arrow in the corner goes back", true, p.current() != cam);

		// ---- a video, played
		sim.host.moving = false;
		VideoApp video = new VideoApp(clips.get(0));
		p.launch(video);
		px = ticks(sim, 1);
		eq("a video plays over the whole screen", "true 8", video.fullScreen() + " " + same(px, clip.frames.get(video.frame())));
		tap(sim, 60, 110);
		int held = video.frame();
		ticks(sim, 10);
		eq("a tap on it pauses", "true " + held, video.paused() + " " + video.frame());
		tap(sim, 60, 110);
		ticks(sim, 10);
		eq("another one plays on", true, !video.paused() && video.frame() != held);
		tap(sim, Phone.W - 11, Phone.STATUS_H + 8);
		eq("the bin asks first", true, sim.textDrawn("Delete video?") && Clip.list(Clip.dir(sim.host)).size() == clips.size());
		tap(sim, 30, VideoApp.DELETE_Y + 8);
		eq("Keep keeps it", true, !sim.textDrawn("Delete video?") && p.current() == video);
		tap(sim, Phone.W - 11, Phone.STATUS_H + 8);
		tap(sim, 90, VideoApp.DELETE_Y + 8);
		eq("Delete deletes it and goes back", true, Clip.list(Clip.dir(sim.host)).size() == clips.size() - 1 && p.current() != video);

		// ---- a photo, looked at
		GalleryApp gallery = new GalleryApp();
		p.launch(gallery);
		ticks(sim, 1);
		eq("the photos are a grid under the usual bar", false, gallery.fullScreen());
		ticks(sim, 45);
		tap(sim, 20, Phone.TOP + 40);
		px = ticks(sim, 1);
		int[] photo = sim.host.photoPixels(photos.get(0), Phone.W * GalleryApp.FINE, Phone.H * GalleryApp.FINE);
		eq("a tap on one shows it over the whole screen", "true 8 true", gallery.fullScreen() + " " + same(px, photo) + " " + sim.textDrawn("1 of " + photos.size()));
		tap(sim, Phone.W - 10, Phone.H / 2);
		px = ticks(sim, 1);
		eq("the arrow at the edge shows the next", true, sim.textDrawn("2 of " + photos.size()));
		eq("one that lies on its side keeps its shape, on black", "ff000000 ff000000", Integer.toHexString(at(px, 63, 40)) + " " + Integer.toHexString(at(px, 63, 190)));
		tap(sim, 9, Phone.STATUS_H + 8);
		eq("the arrow in the corner goes back to the grid", true, p.current() == gallery && !gallery.fullScreen());
		p.goHome();

		// ---- the torch
		TorchApp torch = new TorchApp();
		p.launch(torch);
		ticks(sim, 1);
		eq("the torch is off to begin with", "false false", torch.on() + " " + sim.host.lamp());
		tap(sim, Phone.W / 2, TorchApp.SWITCH_Y);
		ticks(sim, 2);
		eq("a tap switches it on, and the world is told", "true true true", torch.on() + " " + sim.host.lamp() + " " + sim.textDrawn("Lights the world"));
		sim.closePhone();
		ticks(sim, 40);
		eq("it stays on with the phone put away, to walk with", true, sim.host.lamp());
		sim.openPhone();
		p.unlock();
		ticks(sim, 2);
		p.goHome();
		ticks(sim, 2);
		eq("and with another app open", true, sim.host.lamp() && p.torch());
		torch = new TorchApp();
		p.launch(torch);
		tap(sim, Phone.W / 2, TorchApp.SWITCH_Y);
		ticks(sim, 2);
		eq("another tap switches it off", "false false", torch.on() + " " + sim.host.lamp());
	}
}
