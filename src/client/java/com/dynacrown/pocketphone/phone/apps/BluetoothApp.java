package com.dynacrown.pocketphone.phone.apps;

import java.util.List;
import java.util.Map;

import com.dynacrown.pocketphone.core.Protocol;
import com.dynacrown.pocketphone.phone.App;
import com.dynacrown.pocketphone.phone.Bluetooth;
import com.dynacrown.pocketphone.phone.Draw;
import com.dynacrown.pocketphone.phone.Gfx;
import com.dynacrown.pocketphone.phone.Phone;
import com.dynacrown.pocketphone.phone.Scroller;
import com.dynacrown.pocketphone.phone.Theme;

/** Settings, Bluetooth: the switch, the phones in reach, requests to connect, and the last files. */
public final class BluetoothApp extends App {
	private final Scroller scroll = new Scroller();

	@Override
	public String title() {
		return "Bluetooth";
	}

	@Override
	public String usageName() {
		return "Settings";
	}

	/** "Photo to Alex", "Video from Steve". */
	static String what(Bluetooth.Transfer t) {
		return (t.kind == Bluetooth.Kind.PHOTO ? "Photo" : "Video") + (t.incoming ? " from " : " to ") + t.peerName;
	}

	/** One file: what it is, and a bar, "Done" or why it failed. Returns the y below it. */
	static int transfer(Gfx g, Bluetooth.Transfer t, int y, int accent) {
		Draw.round(g, 5, y, Phone.W - 10, 27, 6, Theme.CARD);
		g.text(Draw.fit(g, what(t), Phone.W - 22), 11, y + 4, Theme.TEXT);
		if (t.state == Bluetooth.State.RUNNING) {
			int bw = Phone.W - 22 - 28;
			g.fill(11, y + 18, bw, 3, Theme.CARD_HI);
			g.fill(11, y + 18, (int) Math.round(bw * t.progress()), 3, accent);
			Draw.textR(g, (int) Math.floor(t.progress() * 100) + "%", Phone.W - 11, y + 15, Theme.SUB);
		} else if (t.state == Bluetooth.State.DONE) {
			g.text(t.incoming ? (t.kind == Bluetooth.Kind.PHOTO ? "Saved to Photos" : "Saved to Videos") : "Sent, " + size(t.size), 11, y + 15, Theme.GREEN);
		} else {
			g.text(Draw.fit(g, t.note.isEmpty() ? "Failed" : t.note, Phone.W - 22), 11, y + 15, Theme.RED);
		}
		return y + 30;
	}

	static String size(int bytes) {
		return bytes < 1024 ? bytes + " B" : bytes < 1024 * 1024 ? (bytes + 512) / 1024 + " KB" : String.format("%.1f MB", bytes / 1048576.0);
	}

	@Override
	public void render(Gfx g, int mx, int my) {
		Bluetooth bt = phone.bluetooth;
		int top = Phone.TOP, vh = Phone.BOTTOM - top;
		scroll.view(top, vh);
		clip(g, 0, top, Phone.W, vh);
		int y = top + 6 - scroll.off;
		int start = y;

		boolean hot = over(mx, my, 5, y, Phone.W - 10, 18);
		Draw.round(g, 5, y, Phone.W - 10, 18, 5, hot ? Theme.CARD_HI : Theme.CARD);
		g.text("Bluetooth", 11, y + 6, Theme.TEXT);
		Ui.toggle(g, Phone.W - 29, y + 4, bt.on(), accent());
		hit(5, y, Phone.W - 10, 18, () -> {
			phone.click();
			bt.setOn(!bt.on());
		});
		y += 23;

		if (!bt.on()) {
			for (String l : Draw.wrap(g, "Turn it on to find phones within " + Protocol.BT_REACH + " blocks. Paired phones can send each other photos and videos, and play together.", Phone.W - 16)) {
				g.text(l, 8, y, Theme.DIM);
				y += 10;
			}
			unclip(g);
			scroll.content(y - start + 6);
			return;
		}
		g.text(Draw.fit(g, "Visible as " + phone.host.playerName(), Phone.W - 16), 8, y, Theme.SUB);
		y += 14;

		for (Map.Entry<String, String> r : List.copyOf(bt.requests().entrySet())) {
			Draw.round(g, 5, y, Phone.W - 10, 41, 6, Theme.CARD);
			g.text(Draw.fit(g, r.getValue(), Phone.W - 22), 11, y + 4, Theme.TEXT);
			g.text("wants to connect", 11, y + 14, Theme.SUB);
			String id = r.getKey();
			int half = (Phone.W - 22 - 4) / 2;
			button(g, mx, my, 11, y + 25, half, 13, "Accept", accent(), Theme.WHITE, () -> bt.accept(id));
			button(g, mx, my, 11 + half + 4, y + 25, half, 13, "No", Theme.CARD_HI, Theme.TEXT, () -> bt.decline(id));
			y += 44;
		}

		g.text("IN REACH", 8, y, Theme.DIM);
		y += 11;
		List<Bluetooth.Device> devices = bt.devices();
		if (devices.isEmpty()) {
			g.text("No phones in reach.", 8, y, Theme.SUB);
			y += 14;
		}
		for (Bluetooth.Device d : devices) {
			boolean over = over(mx, my, 5, y, Phone.W - 10, 27);
			Draw.round(g, 5, y, Phone.W - 10, 27, 6, over ? Theme.CARD_HI : Theme.CARD);
			g.text(Draw.fit(g, d.name(), Phone.W - 22 - 40), 11, y + 4, Theme.TEXT);
			boolean asking = d.id().equals(bt.asking());
			g.text(Math.round(d.distance()) + " m" + (d.paired() ? ", paired" : asking ? ", asking.." : ""), 11, y + 15, d.paired() ? Theme.GREEN : Theme.SUB);
			if (d.paired()) {
				Draw.textR(g, ">", Phone.W - 12, y + 9, Theme.SUB);
				hit(5, y, Phone.W - 10, 27, () -> {
					phone.click();
					phone.launch(new BtDeviceApp(d.id()));
				});
			} else if (!asking) {
				Draw.round(g, Phone.W - 11 - 32, y + 7, 32, 13, 5, accent());
				Draw.textC(g, "Pair", Phone.W - 11 - 16 + 1, y + 10, Theme.WHITE);
				hit(5, y, Phone.W - 10, 27, () -> {
					phone.click();
					bt.pair(d.id());
				});
			}
			y += 30;
		}

		Map<String, String> away = bt.pairedAway();
		if (!away.isEmpty()) {
			y += 3;
			g.text("PAIRED, OUT OF REACH", 8, y, Theme.DIM);
			y += 11;
			for (Map.Entry<String, String> e : away.entrySet()) {
				boolean over = over(mx, my, 5, y, Phone.W - 10, 16);
				Draw.round(g, 5, y, Phone.W - 10, 16, 4, over ? Theme.CARD_HI : Theme.CARD);
				g.text(Draw.fit(g, e.getValue(), Phone.W - 34), 11, y + 5, Theme.SUB);
				Draw.textR(g, ">", Phone.W - 12, y + 5, Theme.DIM);
				String id = e.getKey();
				hit(5, y, Phone.W - 10, 16, () -> {
					phone.click();
					phone.launch(new BtDeviceApp(id));
				});
				y += 18;
			}
		}

		if (!bt.recent().isEmpty()) {
			y += 3;
			g.text("FILES", 8, y, Theme.DIM);
			y += 11;
			for (Bluetooth.Transfer t : bt.recent()) y = transfer(g, t, y, accent());
		}
		unclip(g);
		scroll.content(y - start + 6);
		scroll.bar(g, Phone.W);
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
