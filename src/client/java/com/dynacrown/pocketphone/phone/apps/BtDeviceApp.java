package com.dynacrown.pocketphone.phone.apps;

import com.dynacrown.pocketphone.phone.App;
import com.dynacrown.pocketphone.phone.Bluetooth;
import com.dynacrown.pocketphone.phone.Draw;
import com.dynacrown.pocketphone.phone.Gfx;
import com.dynacrown.pocketphone.phone.Phone;
import com.dynacrown.pocketphone.phone.Theme;

/** One paired phone: send it a photo or a video, play with its owner, or forget it. */
public final class BtDeviceApp extends App {
	private final String id;
	private boolean confirmForget;

	public BtDeviceApp(String id) {
		this.id = id;
	}

	@Override
	public String title() {
		return phone.bluetooth.nameOf(id);
	}

	@Override
	public String usageName() {
		return "Settings";
	}

	@Override
	public void render(Gfx g, int mx, int my) {
		Bluetooth bt = phone.bluetooth;
		if (!bt.isPaired(id)) {
			empty(g, "x", "Not paired any more", "Go back to pair again");
			return;
		}
		int y = Phone.TOP + 6;
		boolean near = bt.inReach(id);
		Draw.round(g, 5, y, Phone.W - 10, 18, 5, Theme.CARD);
		Draw.circle(g, 14, y + 9, 3, near ? Theme.GREEN : Theme.DIM);
		g.text(near ? "In reach, " + Math.round(bt.distance(id)) + " m" : bt.on() ? "Out of reach" : "Bluetooth is off", 22, y + 5, near ? Theme.TEXT : Theme.SUB);
		y += 24;

		int dim = near ? accent() : Theme.CARD_HI, fg = near ? Theme.WHITE : Theme.DIM;
		button(g, mx, my, 6, y, Phone.W - 12, 18, "Send a photo", dim, fg, () -> pick(Bluetooth.Kind.PHOTO));
		y += 22;
		button(g, mx, my, 6, y, Phone.W - 12, 18, "Send a video", dim, fg, () -> pick(Bluetooth.Kind.VIDEO));
		y += 22;
		button(g, mx, my, 6, y, Phone.W - 12, 18, "Play a game", dim, fg, () -> {
			if (!near) phone.toast(bt.on() ? bt.nameOf(id) + " is out of reach" : "Bluetooth is off");
			else phone.launch(new BtGamesApp(id));
		});
		y += 26;

		for (Bluetooth.Transfer t : bt.recent()) {
			if (!t.peer.equals(id)) continue;
			y = BluetoothApp.transfer(g, t, y, accent());
			break;
		}

		button(g, mx, my, 6, Phone.BOTTOM - 22, Phone.W - 12, 16, confirmForget ? "Tap again to forget" : "Forget this phone", confirmForget ? Theme.RED : Theme.CARD_HI, Theme.TEXT, () -> {
			if (confirmForget) {
				String name = bt.nameOf(id);
				bt.forget(id);
				phone.toast(name + " forgotten");
				phone.pop();
			} else {
				confirmForget = true;
			}
		});
	}

	private void pick(Bluetooth.Kind kind) {
		confirmForget = false;
		if (!phone.bluetooth.inReach(id)) {
			phone.toast(phone.bluetooth.nameOf(id) + " is out of reach");
			return;
		}
		phone.launch(new BtPickApp(id, kind));
	}
}
