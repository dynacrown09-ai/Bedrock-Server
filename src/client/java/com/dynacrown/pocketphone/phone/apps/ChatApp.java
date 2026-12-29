package com.dynacrown.pocketphone.phone.apps;

import java.util.List;

import com.dynacrown.pocketphone.core.Protocol;
import com.dynacrown.pocketphone.phone.App;
import com.dynacrown.pocketphone.phone.Draw;
import com.dynacrown.pocketphone.phone.Gfx;
import com.dynacrown.pocketphone.phone.Host;
import com.dynacrown.pocketphone.phone.Icons;
import com.dynacrown.pocketphone.phone.Key;
import com.dynacrown.pocketphone.phone.Messages;
import com.dynacrown.pocketphone.phone.Phone;
import com.dynacrown.pocketphone.phone.Scroller;
import com.dynacrown.pocketphone.phone.Store;
import com.dynacrown.pocketphone.phone.TextField;
import com.dynacrown.pocketphone.phone.Theme;
import com.dynacrown.pocketphone.phone.Tok;

public final class ChatApp extends App {
	/** A location shared in a message. */
	record Loc(int x, int y, int z, String dim, String name) {
		static Loc parse(String text) {
			if (!text.startsWith(Protocol.LOCATION_PREFIX)) return null;
			String[] p = text.substring(Protocol.LOCATION_PREFIX.length()).split(",", 5);
			if (p.length < 4) return null;
			try {
				String name = p.length == 5 && !p[4].isBlank() ? p[4].trim() : "Shared location";
				return new Loc(Integer.parseInt(p[0].trim()), Integer.parseInt(p[1].trim()), Integer.parseInt(p[2].trim()), p[3].trim(), name);
			} catch (NumberFormatException e) {
				return null;
			}
		}

		String encode() {
			return Protocol.LOCATION_PREFIX + x + "," + y + "," + z + "," + dim + "," + name.replace(',', ' ');
		}
	}

	private static final int INPUT_H = 19;
	private static final int BUBBLE_W = 86;

	private final String peer;
	private final Scroller scroll = new Scroller();
	private final TextField input = new TextField(Protocol.MAX_TEXT, false);
	private int seen = -1;

	public ChatApp(String peer) {
		this.peer = peer;
		input.placeholder = "Message";
	}

	public String peer() {
		return peer;
	}

	/** One-line summary of a message for lists and notifications. */
	public static String preview(String text) {
		Loc l = Loc.parse(text);
		if (l != null) return "Location: " + l.name();
		return text.trim().equals(Tok.link(Tok.linkIn(text))) ? Catalog.TOK_NAME + " video" : text;
	}

	@Override
	public String title() {
		return phone.messages.name(peer);
	}

	@Override
	public String usageName() {
		return "Messages";
	}

	@Override
	public String action() {
		return "pin";
	}

	/** Shares where you are standing. */
	@Override
	public void onAction() {
		Host h = phone.host;
		Loc l = new Loc((int) Math.floor(h.x()), (int) Math.floor(h.y()), (int) Math.floor(h.z()), h.dimension(), h.playerName() + "'s spot");
		send(l.encode());
	}

	@Override
	public void opened() {
		phone.focus(input);
		scroll.toEnd();
		phone.messages.markRead(peer);
	}

	private void send(String text) {
		if (!phone.host.serverHasMod()) {
			phone.sound(Host.Sound.ERROR);
			phone.toast("No signal");
			return;
		}
		phone.messages.send(peer, text);
		scroll.toEnd();
	}

	private void submit() {
		String text = input.text().trim();
		if (text.isEmpty()) return;
		send(text);
		input.clear();
	}

	@Override
	public void render(Gfx g, int mx, int my) {
		Messages.Conv conv = phone.messages.existing(peer);
		List<Messages.Msg> msgs = conv == null ? List.of() : conv.msgs;
		if (msgs.size() != seen) {
			if (seen >= 0 && scroll.atEnd()) scroll.toEnd();
			seen = msgs.size();
		}

		int top = Phone.TOP;
		int h = Phone.BOTTOM - INPUT_H - top;
		// Measure.
		int total = 4;
		int[] heights = new int[msgs.size()];
		for (int i = 0; i < msgs.size(); i++) {
			Messages.Msg m = msgs.get(i);
			Loc loc = Loc.parse(m.text);
			heights[i] = loc != null ? 34 : videoOnly(m) ? 24 : lines(g, m).size() * 10 + 6 + (Tok.linkIn(m.text) > 0 ? 11 : 0);
			total += heights[i] + 3;
		}
		scroll.view(top, h);
		scroll.content(total);

		clip(g, 0, top, Phone.W, h);
		if (msgs.isEmpty()) {
			Draw.textC(g, "Say hello to", Phone.W / 2, top + h / 2 - 10, Theme.DIM);
			Draw.textC(g, Draw.fit(g, phone.messages.name(peer), Phone.W - 12), Phone.W / 2, top + h / 2 + 1, Theme.SUB);
		}
		int y = top + 4 - scroll.off;
		for (int i = 0; i < msgs.size(); i++) {
			Messages.Msg m = msgs.get(i);
			int bh = heights[i];
			if (y + bh > top && y < top + h) {
				Loc loc = Loc.parse(m.text);
				int bg = m.mine ? accent() : Theme.CARD_HI;
				if (loc != null) {
					int bx = m.mine ? Phone.W - 5 - BUBBLE_W : 5;
					Draw.round(g, bx, y, BUBBLE_W, bh, 5, bg);
					Icons.draw(g, "pin", bx + 5, y + 5, Theme.WHITE);
					g.text(Draw.fit(g, loc.name(), BUBBLE_W - 18), bx + 13, y + 4, Theme.WHITE);
					g.text(Draw.fit(g, loc.x() + " " + loc.y() + " " + loc.z(), BUBBLE_W - 10), bx + 5, y + 14, 0xD0FFFFFF);
					g.text(m.mine ? Ui.dimName(loc.dim()) : "Tap to save", bx + 5, y + 24, 0xA0FFFFFF);
					if (!m.mine) hit(bx, y, BUBBLE_W, bh, () -> saveLocation(loc));
				} else if (videoOnly(m)) {
					// A link to a DynaTok video and nothing else: a card to tap.
					int cw = 24 + g.textWidth(Catalog.TOK_NAME + " video") + 7;
					int bx = m.mine ? Phone.W - 5 - cw : 5;
					long video = Tok.linkIn(m.text);
					Draw.round(g, bx, y, cw, bh, 5, bg);
					Draw.circle(g, bx + 12, y + 12, 8, 0x40000000);
					VideoApp.playMark(g, bx + 10, y + 7, Theme.WHITE);
					g.text(Catalog.TOK_NAME + " video", bx + 24, y + 4, Theme.WHITE);
					g.text("Tap to watch", bx + 24, y + 14, 0xC0FFFFFF);
					hit(bx, y, cw, bh, () -> openVideo(video));
				} else {
					List<String> lines = lines(g, m);
					long video = Tok.linkIn(m.text);
					int bw = video > 0 ? g.textWidth("> Tap to watch") : 0;
					for (String l : lines) bw = Math.max(bw, g.textWidth(l));
					bw += 10;
					int bx = m.mine ? Phone.W - 5 - bw : 5;
					Draw.round(g, bx, y, bw, bh, 5, bg);
					for (int k = 0; k < lines.size(); k++) {
						g.text(lines.get(k), bx + 5, y + 4 + k * 10, Theme.WHITE);
					}
					if (video > 0) {
						// A link inside a longer message: the whole bubble opens it.
						g.text("> Tap to watch", bx + 5, y + 5 + lines.size() * 10, 0xC0FFFFFF);
						hit(bx, y, bw, bh, () -> openVideo(video));
					}
				}
			}
			y += bh + 3;
		}
		unclip(g);
		scroll.bar(g, Phone.W);

		// Input row.
		int iy = Phone.BOTTOM - INPUT_H;
		g.fill(0, iy, Phone.W, INPUT_H, Theme.BG);
		g.fill(0, iy, Phone.W, 1, Theme.LINE);
		Draw.round(g, 4, iy + 3, Phone.W - 26, 13, 6, Theme.CARD);
		input.render(g, 9, iy + 6, Phone.W - 36, phone.focused(input), phone.ticks, Theme.TEXT);
		hit(4, iy + 3, Phone.W - 26, 13, () -> phone.focus(input));
		boolean ready = !input.text().trim().isEmpty();
		Draw.circle(g, Phone.W - 11, iy + 9, 6, ready ? accent() : Theme.CARD_HI);
		Icons.draw(g, "send", Phone.W - 14, iy + 6, ready ? Theme.WHITE : Theme.DIM);
		hit(Phone.W - 20, iy + 1, 20, INPUT_H - 1, () -> {
			phone.click();
			submit();
		});
	}

	/** True for a message that is a link to a video and nothing more. */
	private static boolean videoOnly(Messages.Msg m) {
		long video = Tok.linkIn(m.text);
		return video > 0 && m.text.trim().equals(Tok.link(video));
	}

	private void openVideo(long video) {
		phone.click();
		TokApp.open(phone, video);
	}

	/** Wrapped lines of a message; worked out once, not every frame. */
	private static List<String> lines(Gfx g, Messages.Msg m) {
		if (m.lines == null) m.lines = Draw.wrap(g, m.text, BUBBLE_W - 10);
		return m.lines;
	}

	private void saveLocation(Loc loc) {
		List<Store.Waypoint> list = phone.store.waypoints(phone.host.worldId());
		if (list.size() >= Store.MAX_WAYPOINTS) {
			phone.sound(Host.Sound.ERROR);
			phone.toast("Waypoint list is full");
			return;
		}
		for (Store.Waypoint w : list) {
			if (w.x == loc.x() && w.y == loc.y() && w.z == loc.z() && w.dim.equals(loc.dim())) {
				phone.toast("Already saved");
				return;
			}
		}
		Store.Waypoint w = new Store.Waypoint();
		w.name = loc.name().length() > 24 ? loc.name().substring(0, 24) : loc.name();
		w.x = loc.x();
		w.y = loc.y();
		w.z = loc.z();
		w.dim = loc.dim();
		w.color = list.size();
		list.add(w);
		phone.save();
		phone.click();
		phone.toast("Saved to GPS");
	}

	@Override
	public boolean key(Key k) {
		if (k == Key.ENTER) {
			submit();
			return true;
		}
		return false;
	}

	@Override
	public void scroll(int x, int y, double amount) {
		scroll.wheel(amount);
	}

	@Override
	public void drag(int x, int y, int dx, int dy) {
		scroll.drag(dy);
	}
}
