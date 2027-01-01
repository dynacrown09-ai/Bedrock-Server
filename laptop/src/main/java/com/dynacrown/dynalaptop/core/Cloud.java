package com.dynacrown.dynalaptop.core;

import java.util.UUID;

/**
 * Dyna Cloud as the laptops see it. The accounts are those of the Pocket Phone mod: a laptop
 * has none of its own, it only asks whether a password is the right one.
 */
public interface Cloud {
	/** Whether that player has made an account (on their phone). */
	boolean account(UUID player);

	/** Null when the password is the player's, else why they are not let in. */
	String check(UUID player, String password);
}
