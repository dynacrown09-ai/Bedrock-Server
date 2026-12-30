package com.dynacrown.realmlogin.client;

import java.util.ArrayDeque;

import com.dynacrown.realmlogin.RealmLogin;
import com.dynacrown.realmlogin.ui.LoginForm;
import com.dynacrown.realmlogin.ui.LoginForm.Key;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

/**
 * The sign-in screen as the game shows it. It covers the whole window, it cannot be closed with
 * Escape, and every key and click ends here: nothing reaches the game behind it. What it shows
 * and does is {@link LoginForm}; this class only carries the game's drawing and input to it.
 */
final class LoginScreen extends Screen {
	private final LoginForm form;
	private final McSurface surface = new McSurface();
	private boolean failed;

	// Typing: see McText. The game hands out text only while it is asked to.
	private boolean textAsked, textCame;
	private long textLooked;
	/** Letters made from keys, each with the time from which it counts if the game's own text has not come. */
	private final ArrayDeque<Object[]> fromKeys = new ArrayDeque<>();
	private static final long TEXT_WAIT_MS = 120;

	LoginScreen(LoginForm form) {
		super(Component.literal("Sign in"));
		this.form = form;
	}

	private void draw(GuiGraphicsExtractor g) {
		Minecraft mc = Minecraft.getInstance();
		if (failed) {
			// Never the world behind: a plain dark screen, and the words.
			g.fill(0, 0, g.guiWidth(), g.guiHeight(), 0xFF101320);
			String one = "The sign-in screen could not be drawn.", two = "Click to leave the server, and tell its owner.";
			g.nextStratum();
			g.text(mc.font, one, (g.guiWidth() - mc.font.width(one)) / 2, g.guiHeight() / 2 - 10, 0xFFFFFFFF, false);
			g.text(mc.font, two, (g.guiWidth() - mc.font.width(two)) / 2, g.guiHeight() / 2 + 4, 0xFFFF7070, false);
			return;
		}
		try {
			int mx = (int) mc.mouseHandler.getScaledXPos(mc.getWindow()), my = (int) mc.mouseHandler.getScaledYPos(mc.getWindow());
			surface.begin(g, mc.font);
			try {
				form.render(surface, g.guiWidth(), g.guiHeight(), mx, my, System.currentTimeMillis());
			} finally {
				surface.end();
			}
			text(mc);
		} catch (RuntimeException e) {
			failed = true;
			RealmLogin.LOGGER.error("The sign-in screen could not be drawn", e);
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
		while (!fromKeys.isEmpty() && !textCame && now >= (Long) fromKeys.peekFirst()[1]) form.typed((String) fromKeys.pollFirst()[0]);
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

	@Override
	public boolean shouldCloseOnEsc() {
		return false;
	}

	/** Nothing closes this screen but the server's word. */
	@Override
	public void onClose() {
	}

	@Override
	public void removed() {
		super.removed();
		if (textAsked) {
			textAsked = false;
			McText.want(Minecraft.getInstance(), this, false);
		}
		fromKeys.clear();
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent e, boolean doubleClick) {
		if (failed) form.leave();
		else if (McKeys.left(e)) form.click((int) Math.floor(e.x()), (int) Math.floor(e.y()));
		return true;
	}

	@Override
	public boolean mouseReleased(MouseButtonEvent e) {
		return true;
	}

	@Override
	public boolean mouseScrolled(double x, double y, double across, double up) {
		return true;
	}

	@Override
	public boolean keyPressed(KeyEvent e) {
		if (e.isPaste()) {
			try {
				form.typed(Minecraft.getInstance().keyboardHandler.getClipboard());
			} catch (RuntimeException ex) {
				// Nothing to paste.
			}
			return true;
		}
		Key k = McKeys.of(e);
		if (k != null) {
			form.key(k);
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
		return true;
	}

	@Override
	public boolean charTyped(CharacterEvent e) {
		textCame = true;
		fromKeys.clear();
		form.typed(e.codepointAsString());
		return true;
	}
}
