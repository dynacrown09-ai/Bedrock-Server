package com.dynacrown.pocketphone.client.mixin;

import com.dynacrown.pocketphone.client.PocketPhoneClient;
import net.minecraft.client.renderer.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * The phone's camera looks at the world here: the game has just drawn the world and has not yet
 * drawn any screen over it, so the picture is free of the phone itself. It is the place where the
 * game takes the small picture for its own list of worlds.
 */
@Mixin(GameRenderer.class)
public abstract class GameRendererMixin {
	@Inject(method = "tryTakeScreenshotIfNeeded", at = @At("HEAD"), require = 0)
	private void pocketphone$worldDrawn(CallbackInfo info) {
		PocketPhoneClient.worldDrawn();
	}
}
