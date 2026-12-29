package com.dynacrown.pocketphone;

import java.util.function.Consumer;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.TooltipDisplay;
import net.minecraft.world.level.Level;

/** The phone in the player's hand: a right click opens it. */
public class PhoneItem extends Item {
	public PhoneItem(Item.Properties properties) {
		super(properties);
	}

	@Override
	public InteractionResult use(Level level, Player player, InteractionHand hand) {
		if (level.isClientSide()) {
			Runnable open = PocketPhone.openOnClient;
			if (open != null) {
				try {
					open.run();
				} catch (Throwable t) {
					// A phone that cannot open must not take the game down with it.
					PocketPhone.LOGGER.error("The phone could not be opened", t);
				}
			}
		}
		return InteractionResult.SUCCESS;
	}

	@Override
	@SuppressWarnings("deprecation")
	public void appendHoverText(ItemStack stack, Item.TooltipContext context, TooltipDisplay display, Consumer<Component> lines, TooltipFlag flag) {
		lines.accept(Component.literal("Right click to open").withStyle(ChatFormatting.GRAY));
		lines.accept(Component.literal(PocketPhone.CREDIT).withStyle(ChatFormatting.GOLD));
	}
}
