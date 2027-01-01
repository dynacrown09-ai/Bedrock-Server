package com.dynacrown.realmlogin.paper;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import io.papermc.paper.connection.PlayerGameConnection;
import io.papermc.paper.dialog.Dialog;
import io.papermc.paper.dialog.DialogResponseView;
import io.papermc.paper.event.player.PlayerCustomClickEvent;
import io.papermc.paper.registry.data.dialog.ActionButton;
import io.papermc.paper.registry.data.dialog.DialogBase;
import io.papermc.paper.registry.data.dialog.action.DialogAction;
import io.papermc.paper.registry.data.dialog.body.DialogBody;
import io.papermc.paper.registry.data.dialog.input.DialogInput;
import io.papermc.paper.registry.data.dialog.type.DialogType;

import net.kyori.adventure.key.Key;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;

import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.Plugin;

/**
 * The game's own dialog, for players whose game does not have the mod: a title, a few lines, one
 * box for the password (two for a new player) and two buttons. What is typed comes back to the
 * server when a button is pressed.
 */
final class PaperDialogs implements Listener {
	/** What a pressed button is handed: the button ("submit" or "leave") and what the two boxes held. */
	interface Pressed {
		void pressed(UUID player, String button, String password, String again);
	}

	private static final String NAMESPACE = "realmlogin", PASSWORD = "password", AGAIN = "again";

	private final Plugin plugin;
	private final Pressed pressed;
	/** 0: with the pickaxe beside the welcome; 1: words only, should a server not take the first. */
	private int plainer;

	PaperDialogs(Plugin plugin, Pressed pressed) {
		this.plugin = plugin;
		this.pressed = pressed;
	}

	private static Component line(String text, NamedTextColor colour) {
		return Component.text(text, colour);
	}

	private static String time(int seconds) {
		if (seconds >= 120) return "about " + Math.round(seconds / 60f) + " minutes";
		return Math.max(1, seconds) + " seconds";
	}

	private static Dialog dialog(String realm, String name, boolean register, int shortest, int longest, int secondsLeft, String error, boolean withItem) {
		// Short lines: the whole dialog is to fit a small window without a bar to scroll it.
		String welcome = register ? "Welcome, " + name + "! You are new here." : "Welcome back, " + name + "!";
		String ask = register ? "Choose a password: " + shortest + " to " + longest + " characters, no spaces." : "Type your password to enter the realm.";
		List<DialogBody> body = new ArrayList<>();
		if (withItem) {
			body.add(DialogBody.item(new ItemStack(Material.DIAMOND_PICKAXE)).description(DialogBody.plainMessage(line(welcome, NamedTextColor.WHITE), 200))
					.showDecorations(false).showTooltip(false).build());
		} else {
			body.add(DialogBody.plainMessage(line(welcome, NamedTextColor.WHITE), 310));
		}
		body.add(DialogBody.plainMessage(line(ask, NamedTextColor.WHITE), 310));
		if (error != null && !error.isEmpty()) body.add(DialogBody.plainMessage(line(error, NamedTextColor.RED), 310));
		else body.add(DialogBody.plainMessage(line("You have " + time(secondsLeft) + ".   by Dynacrown\uD83D\uDC51", NamedTextColor.YELLOW), 310));

		List<DialogInput> inputs = new ArrayList<>();
		inputs.add(DialogInput.text(PASSWORD, Component.text("Password")).width(200).maxLength(Math.max(1, longest)).build());
		if (register) inputs.add(DialogInput.text(AGAIN, Component.text("The same again")).width(200).maxLength(Math.max(1, longest)).build());

		ActionButton go = ActionButton.builder(line(register ? "Create my password" : "Enter the realm", NamedTextColor.GOLD)).width(130)
				.action(DialogAction.customClick(Key.key(NAMESPACE, "submit"), null)).build();
		ActionButton leave = ActionButton.builder(Component.text("Leave")).width(70).action(DialogAction.customClick(Key.key(NAMESPACE, "leave"), null)).build();

		// A button closes the dialog. (The game's "waiting for the server" would be the other choice, but
		// then only a new dialog takes that screen away.) The player is held all the same; a wrong
		// password brings the dialog back with the reason in red.
		DialogBase base = DialogBase.builder(Component.text(realm, NamedTextColor.GOLD, TextDecoration.BOLD))
				.canCloseWithEscape(false).pause(false).afterAction(DialogBase.DialogAfterAction.CLOSE).body(body).inputs(inputs).build();
		return Dialog.create(factory -> factory.empty().base(base).type(DialogType.multiAction(List.of(go, leave)).columns(2).build()));
	}

	/** Shows the dialog to one player. False when this server would not take it. */
	boolean show(Player player, String realm, String name, boolean register, int shortest, int longest, int secondsLeft, String error) {
		while (plainer < 2) {
			try {
				player.showDialog(dialog(realm, name, register, shortest, longest, secondsLeft, error, plainer == 0));
				return true;
			} catch (RuntimeException | LinkageError e) {
				plugin.getLogger().warning("[Dyna Realm sign-in] This server did not take the sign-in dialog (" + (plainer == 0 ? "with the pickaxe" : "words only") + "): " + e);
				plainer++;
			}
		}
		return false;
	}

	/** Takes the dialog off the player's screen, if it is there. */
	void close(Player player) {
		try {
			player.closeDialog();
		} catch (RuntimeException | LinkageError e) {
			// A server that shows none has none to take away.
		}
	}

	/** A button of a dialog was pressed. */
	@EventHandler
	public void clicked(PlayerCustomClickEvent e) {
		Key what = e.getIdentifier();
		if (!NAMESPACE.equals(what.namespace())) return;
		if (!(e.getCommonConnection() instanceof PlayerGameConnection game)) return;
		Player player = game.getPlayer();
		if (player == null) return;
		DialogResponseView typed = e.getDialogResponseView();
		String password = typed == null ? null : typed.getText(PASSWORD), again = typed == null ? null : typed.getText(AGAIN);
		UUID id = player.getUniqueId();
		String button = what.value(), first = password == null ? "" : password, second = again == null ? "" : again;
		if (Bukkit.isPrimaryThread()) pressed.pressed(id, button, first, second);
		else Bukkit.getScheduler().runTask(plugin, () -> pressed.pressed(id, button, first, second));
	}
}
