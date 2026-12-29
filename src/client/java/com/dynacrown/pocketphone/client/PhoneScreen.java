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

	PhoneScreen(Phone phone) {
		super(Component.literal("Pocket Phone"));
		this.phone = phone;
	}

	/** The phone's pixels are whole pixels of the monitor wherever the window is large enough: sharp, and as large as fits. */
	private int layout(Minecraft mc) {
		int bodyW = Phone.W + 2 * Phone.BEZEL, bodyH = Phone.H + 2 * Phone.BEZEL;
		int gui = Math.max(1, mc.getWindow().getGuiScale());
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
			gfx.begin(g, mc.font, fine);
			try {
				phone.render(gfx, px(mx), py(my));
			} finally {
				gfx.end();
				g.pose().popMatrix();
			}
		} catch (RuntimeException e) {
			// Better no phone than no game: say why, once, and put the phone away.
			failed = true;
			PocketPhone.LOGGER.error("The phone could not be drawn", e);
			Mc.setScreen(mc, null);
		}
	}

	/** A mistake in an app must not close the game: it is written to the log and the game goes on. */
	private static void safely(Runnable what) {
		try {
			what.run();
		} catch (RuntimeException e) {
			PocketPhone.LOGGER.error("The phone stumbled", e);
		}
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
		PocketPhoneClient.screenGone(this);
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent e, boolean doubleClick) {
		if (e.button() == 0) safely(() -> phone.mouseDown(px(e.x()), py(e.y())));
		return true;
	}

	@Override
	public boolean mouseReleased(MouseButtonEvent e) {
		if (e.button() == 0) safely(() -> phone.mouseUp(px(e.x()), py(e.y())));
		return true;
	}

	@Override
	public boolean mouseDragged(MouseButtonEvent e, double dx, double dy) {
		if (e.button() == 0) safely(() -> phone.mouseMove(px(e.x()), py(e.y())));
		return true;
	}

	@Override
	public boolean mouseScrolled(double x, double y, double across, double up) {
		if (up != 0) safely(() -> phone.scroll(px(x), py(y), up * 1.5));
		return true;
	}

	/** The game's key numbers (GLFW's) for the keys the phone knows. */
	private static Key key(int code) {
		return switch (code) {
			case 257, 335 -> Key.ENTER;
			case 259 -> Key.BACKSPACE;
			case 261 -> Key.DELETE;
			case 263 -> Key.LEFT;
			case 262 -> Key.RIGHT;
			case 265 -> Key.UP;
			case 264 -> Key.DOWN;
			case 268 -> Key.HOME;
			case 269 -> Key.END;
			case 256 -> Key.ESCAPE;
			case 258 -> Key.TAB;
			case 87 -> Key.W;
			case 65 -> Key.A;
			case 83 -> Key.S;
			case 68 -> Key.D;
			case 80 -> Key.P;
			case 32 -> Key.SPACE;
			default -> null;
		};
	}

	@Override
	public boolean keyPressed(KeyEvent e) {
		Key k = e.isPaste() ? Key.PASTE : key(e.key());
		if (k != null) safely(() -> phone.key(k));
		return true;
	}

	@Override
	public boolean keyReleased(KeyEvent e) {
		Key k = key(e.key());
		if (k != null) safely(() -> phone.keyUp(k));
		return true;
	}

	@Override
	public boolean charTyped(CharacterEvent e) {
		String text = e.codepointAsString();
		safely(() -> phone.typed(text));
		return true;
	}
}
