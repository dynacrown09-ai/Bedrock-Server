package com.dynacrown.pocketphone.phone.apps;

import com.dynacrown.pocketphone.phone.App;
import com.dynacrown.pocketphone.phone.Draw;
import com.dynacrown.pocketphone.phone.Gfx;
import com.dynacrown.pocketphone.phone.Host;
import com.dynacrown.pocketphone.phone.Key;
import com.dynacrown.pocketphone.phone.Phone;
import com.dynacrown.pocketphone.phone.Store;
import com.dynacrown.pocketphone.phone.TextField;
import com.dynacrown.pocketphone.phone.Theme;

/** Details of one waypoint: rename, recolour, navigate, share, delete. */
public final class WaypointApp extends App {
	private final Store.Waypoint wp;
	private final TextField name = new TextField(24, false);
	private final boolean fresh;
	private boolean confirmDelete;

	public WaypointApp(Store.Waypoint wp, boolean fresh) {
		this.wp = wp;
		this.fresh = fresh;
		name.set(wp.name);
		name.placeholder = "Name";
	}

	@Override
	public String title() {
		return "Waypoint";
	}

	@Override
	public String usageName() {
		return "GPS";
	}

	@Override
	public String action() {
		return "share";
	}

	@Override
	public void onAction() {
		commit();
		phone.launch(new ContactsApp("Share with", id -> {
			phone.messages.send(id, new ChatApp.Loc(wp.x, wp.y, wp.z, wp.dim, wp.name).encode());
			phone.launch(new ChatApp(id));
		}));
	}

	@Override
	public void opened() {
		if (fresh) phone.focus(name);
	}

	private void commit() {
		String s = name.text().trim();
		if (!s.isEmpty() && !s.equals(wp.name)) {
			wp.name = s;
			phone.save();
		}
	}

	@Override
	public void closed() {
		commit();
	}

	@Override
	public void render(Gfx g, int mx, int my) {
		Host h = phone.host;
		int y = Phone.TOP + 6;
		g.text("NAME", 8, y, Theme.DIM);
		y += 10;
		boolean f = phone.focused(name);
		Draw.round(g, 5, y, Phone.W - 10, 15, 4, Theme.CARD);
		if (f) Draw.roundOutline(g, 5, y, Phone.W - 10, 15, 4, accent());
		name.render(g, 10, y + 4, Phone.W - 20, f, phone.ticks, Theme.TEXT);
		hit(5, y, Phone.W - 10, 15, () -> phone.focus(name));
		y += 21;

		// Colour choice.
		for (int i = 0; i < GpsApp.COLORS.length; i++) {
			int cx = 14 + i * 19;
			boolean sel = Math.floorMod(wp.color, GpsApp.COLORS.length) == i;
			if (sel) Draw.circle(g, cx, y + 6, 7, Theme.WHITE);
			Draw.circle(g, cx, y + 6, 5, GpsApp.COLORS[i]);
			int idx = i;
			hit(cx - 8, y - 2, 17, 17, () -> {
				phone.click();
				wp.color = idx;
				phone.save();
			});
		}
		y += 20;

		// Navigation card.
		Draw.round(g, 5, y, Phone.W - 10, 62, 6, Theme.CARD);
		g.text("X " + wp.x, 11, y + 6, Theme.TEXT);
		g.text("Y " + wp.y, 11, y + 17, Theme.TEXT);
		g.text("Z " + wp.z, 11, y + 28, Theme.TEXT);
		g.text(Draw.fit(g, Ui.dimName(wp.dim), 60), 11, y + 41, Theme.SUB);
		int cx = Phone.W - 30, cy = y + 24;
		Draw.circle(g, cx, cy, 17, Theme.CARD_HI);
		Draw.circle(g, cx, cy, 15, Theme.BG);
		if (wp.dim.equals(h.dimension())) {
			GpsApp.arrow(g, cx, cy, 10, GpsApp.bearing(h, wp), accent());
			Draw.textC(g, GpsApp.distance(h, wp), cx + 1, y + 47, Theme.TEXT);
			int dy = wp.y - (int) Math.floor(h.y());
			if (dy != 0) g.text((dy > 0 ? "Up " : "Down ") + Math.abs(dy), 11, y + 51, Theme.DIM);
		} else {
			Draw.textC(g, "?", cx + 1, cy - 3, Theme.DIM);
			Draw.textC(g, "Other dim.", cx + 1, y + 47, Theme.DIM);
		}
		y += 68;

		int bw = Phone.W - 10;
		if (confirmDelete) {
			button(g, mx, my, 5, y, bw / 2 - 2, 16, "Cancel", Theme.CARD_HI, Theme.TEXT, () -> confirmDelete = false);
			button(g, mx, my, 5 + bw / 2 + 2, y, bw / 2 - 2, 16, "Delete", Theme.RED, Theme.WHITE, () -> {
				phone.store.waypoints(h.worldId()).remove(wp);
				phone.save();
				phone.pop();
			});
		} else {
			button(g, mx, my, 5, y, bw, 16, "Delete waypoint", Theme.CARD, Theme.RED, () -> confirmDelete = true);
		}
	}

	@Override
	public boolean key(Key k) {
		if (k == Key.ENTER) {
			commit();
			phone.focus(null);
			return true;
		}
		return false;
	}
}
