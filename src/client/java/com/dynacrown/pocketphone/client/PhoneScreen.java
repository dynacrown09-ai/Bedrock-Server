package com.dynacrown.pocketphone.client;

import com.dynacrown.pocketphone.PocketPhone;
import com.dynacrown.pocketphone.phone.Key;
import com.dynacrown.pocketphone.phone.Phone;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

/**
 * The phone on the game's screen. It is drawn anew with every picture the game draws, so it is
 * as smooth as the game is; the game goes on behind it.
 */
final class PhoneScreen extends Screen {
	private final Phone phone;
	private final McGfx gfx = new McGfx();
	/** Where the phone's display begins on the screen, and how large one of its pixels is there. */
	private float originX, originY, scale = 1;
	private boolean failed;
	/** Whether the display fills the window in the picture drawn last: then no place is beside the phone. */
	private boolean filled;
	/** The key for the large picture is down: what it sends meanwhile is the same press, not a new one. */
	private boolean fillKeyHeld;
	private boolean wasLocked = true;
	/** How long the phone's part of the last pictures took, for the log: nanoseconds and pictures. */
	private long drawNanos;
	private int draws;
	/** Whether this screen has asked the game for text, and when it last looked whether it still gets it. */
	private boolean textAsked;
	private long textLooked;
	/** True once any text has come from the game since it started: then letters are never made from keys. */
	private static boolean textCame;
	/** Letters made from key presses: the letter, the time from which it counts if the game's own text has not come, and whether the phone was locked. */
	private final java.util.ArrayDeque<Object[]> fromKeys = new java.util.ArrayDeque<>();
	/** How long the game's text may take to follow its key, in milliseconds. It follows at once where it comes at all. */
	private static final long TEXT_WAIT_MS = 120;

	PhoneScreen(Phone phone) {
		super(Component.literal("Pocket Phone"));
		this.phone = phone;
	}

	/** The phone's pixels are whole pixels of the monitor wherever the window is large enough: sharp, and as large as fits. */
	private int layout(Minecraft mc) {
		int bodyW = Phone.W + 2 * Phone.BEZEL, bodyH = Phone.H + 2 * Phone.BEZEL;
		int gui = Math.max(1, mc.getWindow().getGuiScale());
		filled = phone.filling();
		if (filled) {
			// A video call or a game with S pressed: the display alone, as high as the window is.
			// Its pixels are no longer whole pixels of the monitor; in return nothing is left over.
			float s = Math.min(height / (float) Phone.H, width / (float) Phone.W);
			scale = s;
			originX = (width - Phone.W * s) / 2f;
			originY = (height - Phone.H * s) / 2f;
			phone.room((int) Math.ceil(originX / s) + 1, (int) Math.ceil(originY / s) + 1);
			return Math.max(1, Math.round(s * gui));
		}
		phone.room(Phone.BEZEL, Phone.BEZEL);
		int real = Math.max(1, (mc.getWindow().getHeight() - 8) / bodyH);
		real = Math.min(real, Math.max(1, (mc.getWindow().getWidth() - 8) / bodyW));
		float s = real / (float) gui;
		// A window too small for even that shows the phone smaller than one to one.
		if (bodyH * s > height - 2) s = (height - 2) / (float) bodyH;
		scale = s;
		originX = (width - Phone.W * s) / 2f;
		originY = (height - Phone.H * s) / 2f;
		return real;
	}

	/** The phone was taken out with the key for the large picture, and the key is still down. */
	void fillKeyHeld(boolean held) {
		fillKeyHeld = held;
	}

	private int px(double screenX) {
		return (int) Math.floor((screenX - originX) / scale);
	}

	private int py(double screenY) {
		return (int) Math.floor((screenY - originY) / scale);
	}

	private void draw(GuiGraphicsExtractor g) {
		if (failed) return;
		Minecraft mc = Minecraft.getInstance();
		try {
			int fine = layout(mc);
			g.fill(0, 0, width, height, 0x60000000);
			double mx = mc.mouseHandler.getScaledXPos(mc.getWindow()), my = mc.mouseHandler.getScaledYPos(mc.getWindow());
			g.pose().pushMatrix();
			g.pose().translate(originX, originY);
			g.pose().scale(scale, scale);
			long began = System.nanoTime();
			gfx.begin(g, mc.font, fine);
			try {
				phone.render(gfx, px(mx), py(my));
			} finally {
				gfx.end();
				g.pose().popMatrix();
			}
			drawNanos += System.nanoTime() - began;
			draws++;
			text(mc);
			if (wasLocked != phone.locked()) {
				wasLocked = phone.locked();
				PocketPhone.LOGGER.info(wasLocked ? "The phone is locked" : "The phone is unlocked");
			}
		} catch (RuntimeException e) {
			// Better no phone than no game: say why, once, and put the phone away.
			failed = true;
			PocketPhone.LOGGER.error("The phone could not be drawn", e);
			Mc.setScreen(mc, null);
		}
	}

	/**
	 * Keeps the game handing out text while the phone is shown, and types the letters made from
	 * keys whose text never came. Called with every picture.
	 */
	private void text(Minecraft mc) {
		long now = System.currentTimeMillis();
		if (!textAsked) {
			textAsked = true;
			textLooked = now;
			McText.want(mc, this, true);
			PocketPhone.LOGGER.info("The phone asked the game for text input (now {})", onOff(McText.active(mc)));
		} else if (now - textLooked >= 1000) {
			// Somebody else may have switched it off since: look once a second, and ask again if so.
			textLooked = now;
			if (Boolean.FALSE.equals(McText.active(mc))) McText.want(mc, this, true);
		}
		while (!fromKeys.isEmpty() && !textCame && now >= (Long) fromKeys.peekFirst()[1]) {
			Object[] made = fromKeys.pollFirst();
			String letter = (String) made[0];
			// A key that woke the phone from its lock screen has done its work: it is not typed as well.
			if ((Boolean) made[2] && !phone.locked()) continue;
			safely(() -> phone.typed(letter));
		}
		if (textCame) fromKeys.clear();
	}

	private static String onOff(Boolean b) {
		return b == null ? "not told" : b ? "on" : "off";
	}

	/** For the test in the game: "on", "off" or "not told". */
	static String textInput() {
		return onOff(McText.active(Minecraft.getInstance()));
	}

	/** A mistake in an app must not close the game: it is written to the log and the game goes on. */
	private static void safely(Runnable what) {
		try {
			what.run();
		} catch (RuntimeException e) {
			PocketPhone.LOGGER.error("The phone stumbled", e);
		}
	}

	/** Thousandths of a second the phone takes to draw itself once, on average since the last asking; and how many shapes. */
	double drawMillis() {
		double ms = draws == 0 ? 0 : drawNanos / 1e6 / draws;
		drawNanos = 0;
		draws = 0;
		return ms;
	}

	int shapes() {
		return gfx.shapes();
	}

	// Two shapes of the same two methods: the game calls the one its version knows.

	public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float partial) {
		draw(g);
	}

	public void extractRenderState(GuiGraphicsExtractor g) {
		draw(g);
	}

	public void extractBackground(GuiGraphicsExtractor g, int mouseX, int mouseY, float partial) {
	}

	public void extractBackground(GuiGraphicsExtractor g) {
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}

	/** Escape goes back a page inside the phone; the phone puts itself away from its first page. */
	@Override
	public boolean shouldCloseOnEsc() {
		return false;
	}

	@Override
	public void removed() {
		super.removed();
		if (textAsked) {
			textAsked = false;
			McText.want(Minecraft.getInstance(), this, false);
		}
		fromKeys.clear();
		PocketPhoneClient.screenGone(this);
	}

	/** Whether a place on the screen is on the phone, its frame included. */
	private boolean onPhone(double x, double y) {
		if (filled) return true;
		int px = px(x), py = py(y);
		return px >= -Phone.BEZEL - 2 && py >= -Phone.BEZEL - 2 && px < Phone.W + Phone.BEZEL + 2 && py < Phone.H + Phone.BEZEL + 2;
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent e, boolean doubleClick) {
		// A click beside the phone, with any button, puts it away: a way out that needs no key.
		if (!onPhone(e.x(), e.y())) {
			PocketPhoneClient.close();
			return true;
		}
		if (McKeys.left(e)) safely(() -> phone.mouseDown(px(e.x()), py(e.y())));
		return true;
	}

	@Override
	public boolean mouseReleased(MouseButtonEvent e) {
		if (McKeys.left(e)) safely(() -> phone.mouseUp(px(e.x()), py(e.y())));
		return true;
	}

	@Override
	public boolean mouseDragged(MouseButtonEvent e, double dx, double dy) {
		if (McKeys.left(e)) safely(() -> phone.mouseMove(px(e.x()), py(e.y())));
		return true;
	}

	@Override
	public boolean mouseScrolled(double x, double y, double across, double up) {
		if (up != 0) safely(() -> phone.scroll(px(x), py(y), up * 1.5));
		return true;
	}

	@Override
	public boolean keyPressed(KeyEvent e) {
		// The key for the large picture is S unless the player gave it another key in the game's controls.
		boolean fill = !e.isPaste() && PocketPhoneClient.isFillKey(e);
		if (fill && phone.canFill()) {
			// A key held down says "pressed" again and again; large and small change once for each press.
			if (fillKeyHeld) return true;
			fillKeyHeld = true;
		}
		Key known = e.isPaste() ? Key.PASTE : fill ? Key.S : McKeys.of(e);
		// The keys that answer, end and mute a call from the pocket do the same on the call's own screen.
		// And M is the microphone in the camera, the loudspeaker in a video. Everywhere else these keys are left as they were.
		boolean letters = phone.calls.showing() || phone.current() instanceof com.dynacrown.pocketphone.phone.apps.CameraApp
				|| phone.current() instanceof com.dynacrown.pocketphone.phone.apps.VideoApp;
		Key k = known == null && letters ? PocketPhoneClient.pocketKeyOf(e) : known;
		// The game's text for this key follows at once. If it never has, the key's own letter is kept ready.
		if (!textCame && McText.canMakeLetters()) {
			String letter = McText.letter(e);
			if (letter != null) fromKeys.addLast(new Object[] {letter, System.currentTimeMillis() + TEXT_WAIT_MS, phone.locked()});
		}
		if (k != null) {
			safely(() -> phone.key(k));
			return true;
		}
		// A key the phone does not know goes to the game's own handling of screens, which
		// closes a screen on Escape: so Escape gets out even if the game renames its keys again.
		try {
			super.keyPressed(e);
		} catch (RuntimeException ex) {
			PocketPhone.LOGGER.error("The phone stumbled", ex);
		}
		return true;
	}

	@Override
	public boolean keyReleased(KeyEvent e) {
		if (PocketPhoneClient.isFillKey(e)) fillKeyHeld = false;
		Key k = McKeys.of(e);
		if (k != null) safely(() -> phone.keyUp(k));
		return true;
	}

	@Override
	public boolean charTyped(CharacterEvent e) {
		String text = e.codepointAsString();
		if (!textCame) {
			textCame = true;
			PocketPhone.LOGGER.info("Text comes from the game");
		}
		fromKeys.clear();
		safely(() -> phone.typed(text));
		return true;
	}
}
