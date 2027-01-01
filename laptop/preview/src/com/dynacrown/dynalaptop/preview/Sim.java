package com.dynacrown.dynalaptop.preview;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.dynacrown.dynalaptop.core.Desks;
import com.dynacrown.dynalaptop.ui.Os;

/** A server without Minecraft: the real desks, and the real screens of as many players as are wanted. */
public final class Sim implements Desks.Out {
	public final Desks desks;
	public final Map<UUID, Os> screens = new HashMap<>();
	public final Map<UUID, String> names = new HashMap<>();
	public final List<String> told = new ArrayList<>(), lids = new ArrayList<>(), warned = new ArrayList<>(), sent = new ArrayList<>();
	public long time = 1_700_000_000_000L;

	public Sim(Path dir) {
		desks = new Desks(dir, this, () -> time);
	}

	public static UUID id(String name) {
		return UUID.nameUUIDFromBytes(("player:" + name).getBytes(java.nio.charset.StandardCharsets.UTF_8));
	}

	/** The player is on the server, but at no laptop. */
	public void join(String name) {
		names.put(id(name), name);
		desks.seen(id(name), name);
	}

	/** The player sits down at a laptop: a new screen, told everything by the server. */
	public Os sit(String name) {
		UUID id = id(name);
		names.put(id, name);
		Os os = new Os(text -> desks.received(id, name, text));
		screens.put(id, os);
		desks.open(id, name);
		return os;
	}

	@Override
	public void send(UUID to, String text) {
		sent.add(names.get(to) + " < " + text);
		Os os = screens.get(to);
		if (os != null) os.receive(text);
	}

	@Override
	public void tell(UUID to, String text) {
		told.add(names.get(to) + ": " + text);
	}

	@Override
	public void lid(UUID player) {
		lids.add(names.get(player));
	}

	@Override
	public void warn(String text) {
		warned.add(text);
	}

	/** Draws the screen as the game would, in a window of that size. */
	public static ImageSurface draw(Os os, int w, int h, int mx, int my, long now) {
		ImageSurface s = new ImageSurface(w, h, 0xFF5B8BD0);
		os.render(s, w, h, mx, my, now);
		return s;
	}

	/** The clock the screens are drawn by in {@link #click}; the pictures for the docs set it. */
	public static long clock = 1_700_000_000_000L;

	/** A click on the thing of that name, as it was last drawn. False when there is no such thing. */
	public static boolean click(Os os, String what) {
		draw(os, 427, 240, -1, -1, clock);
		int[] at = os.place(what);
		if (at == null) return false;
		os.mouseDown(at[0], at[1]);
		os.mouseUp();
		draw(os, 427, 240, -1, -1, clock);
		return true;
	}
}
