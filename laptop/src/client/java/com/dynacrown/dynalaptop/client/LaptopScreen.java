package com.dynacrown.dynalaptop.client;

import java.util.ArrayDeque;

import com.dynacrown.dynalaptop.DynaLaptop;
import com.dynacrown.dynalaptop.ui.Os;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

/**
 * The laptop's screen as the game shows it. What it shows and does is {@link Os}; this class only
 * carries the game's drawing, mouse and keys to it. The world goes on behind it.
 */
final class LaptopScreen extends Screen {
	final Os os;
	private final McSurface surface = new McSurface();
	private boolean failed;
	// Typing: see McText. The game hands out text only while it is asked to.
	private boolean textAsked, textCame;
	private long textLooked;
	/** Letters made from keys, each with the time from which it counts if the game's own text has not come. */
	private final ArrayDeque<Object[]> fromKeys = new ArrayDeque<>();
	private static final long TEXT_WAIT_MS = 120;

	LaptopScreen(Os os) {
		super(Component.literal("Laptop"));
		this.os = os;
	}

	private void draw(GuiGraphicsExtractor g) {
		Minecraft mc = Minecraft.getInstance();
		if (failed) {
			String one = "The laptop's screen could not be drawn.", two = "Press Escape to leave it.";
			g.fill(0, g.guiHeight() / 2 - 18, g.guiWidth(), g.guiHeight() / 2 + 22, 0xE0101320);
			g.nextStratum();
			g.text(mc.font, one, (g.guiWidth() - mc.font.width(one)) / 2, g.guiHeight() / 2 - 10, 0xFFFFFFFF, false);
			g.text(mc.font, two, (g.guiWidth() - mc.font.width(two)) / 2, g.guiHeight() / 2 + 4, 0xFFFF7070, false);
			return;
		}
		try {
			int mx = (int) mc.mouseHandler.getScaledXPos(mc.getWindow()), my = (int) mc.mouseHandler.getScaledYPos(mc.getWindow());
			surface.begin(g, mc.font);
			try {
				os.render(surface, g.guiWidth(), g.guiHeight(), mx, my, System.currentTimeMillis());
			} finally {
				surface.end();
			}
			text(mc);
		} catch (RuntimeException e) {
			failed = true;
			DynaLaptop.LOGGER.error("The laptop's screen could not be drawn", e);
		}
	}

	/** Keeps the game handing out text while the screen is shown, and types the letters made from keys whose text never came. */
	private void text(Minecraft mc) {
		long now = System.currentTimeMillis();
		if (!textAsked) {
			textAsked = true;
			textLooked = now;
			McText.want(mc, this, true);
		} else if (now - textLooked >= 1000) {
			textLooked = now;
			if (Boolean.FALSE.equals(McText.active(mc))) McText.want(mc, this, true);
		}
		while (!fromKeys.isEmpty() && !textCame && now >= (Long) fromKeys.peekFirst()[1]) os.typed((String) fromKeys.pollFirst()[0]);
		if (textCame) fromKeys.clear();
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

	/** Escape is the laptop's own: it closes a window first, and leaves only from the bare desktop. */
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
		// A guest in the browser (the phone) is told that its page is gone.
		try {
			os.shut();
		} catch (RuntimeException e) {
			DynaLaptop.LOGGER.warn("The laptop could not close its windows: {}", e.toString());
		}
		DynaLaptopClient.gone(this);
	}

	private void leave() {
		Minecraft mc = Minecraft.getInstance();
		if (Mc.screen(mc) == this) Mc.setScreen(mc, null);
	}

	private void after() {
		if (os.off()) leave();
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent e, boolean doubleClick) {
		if (!failed && McKeys.left(e)) {
			os.mouseDown((int) Math.floor(e.x()), (int) Math.floor(e.y()));
			after();
		}
		return true;
	}

	@Override
	public boolean mouseReleased(MouseButtonEvent e) {
		if (!failed && McKeys.left(e)) os.mouseUp();
		return true;
	}

	@Override
	public boolean mouseScrolled(double x, double y, double across, double up) {
		if (!failed && up != 0) os.scroll((int) Math.floor(x), (int) Math.floor(y), up > 0 ? 1 : -1);
		return true;
	}

	@Override
	public boolean keyPressed(KeyEvent e) {
		Os.Key k = McKeys.of(e);
		if (failed) {
			if (k == Os.Key.ESCAPE) leave();
			return true;
		}
		if (e.isPaste()) {
			try {
				os.typed(Minecraft.getInstance().keyboardHandler.getClipboard());
			} catch (RuntimeException ex) {
				// Nothing to paste.
			}
			return true;
		}
		if (k != null) {
			os.key(k);
			after();
			return true;
		}
		// The game's text for this key follows at once. If it never has, the key's own letter is kept ready.
		if (!textCame && McText.canMakeLetters()) {
			String letter = McText.letter(e);
			if (letter != null) fromKeys.addLast(new Object[] {letter, System.currentTimeMillis() + TEXT_WAIT_MS});
		}
		return true;
	}

	@Override
	public boolean keyReleased(KeyEvent e) {
		// Only the games want to know: a tank drives for as long as its key is down.
		if (failed) return true;
		try {
			Os.Key k = McKeys.of(e);
			String key = k != null ? k.name() : McKeys.letter(e);
			if (key != null) os.keyUp(key);
		} catch (RuntimeException ex) {
			// A key that goes up unnoticed stops nothing but a tank.
		}
		return true;
	}

	@Override
	public boolean charTyped(CharacterEvent e) {
		textCame = true;
		fromKeys.clear();
		if (!failed) os.typed(e.codepointAsString());
		return true;
	}
}
