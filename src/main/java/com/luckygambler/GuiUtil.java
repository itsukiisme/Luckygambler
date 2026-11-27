package com.luckygambler;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.component.DataComponentTypes;
import net.minecraft.component.type.LoreComponent;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.screen.SimpleNamedScreenHandlerFactory;
import net.minecraft.screen.slot.Slot;
import net.minecraft.inventory.Inventory;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;

public final class GuiUtil {
	private GuiUtil() {}

	/** A plain, non-italic line of text. */
	public static Text line(String text, Formatting... formatting) {
		return Text.literal(text).formatted(formatting).styled(style -> style.withItalic(false));
	}

	public static ItemStack button(Item item, Text name, List<Text> lore, boolean glint) {
		ItemStack stack = new ItemStack(item);
		stack.set(DataComponentTypes.CUSTOM_NAME, name);
		if (lore != null && !lore.isEmpty()) {
			stack.set(DataComponentTypes.LORE, new LoreComponent(new ArrayList<>(lore)));
		}
		if (glint) {
			stack.set(DataComponentTypes.ENCHANTMENT_GLINT_OVERRIDE, true);
		}
		return stack;
	}

	public static ItemStack filler(Item pane) {
		return button(pane, line(" ", Formatting.GRAY), null, false);
	}

	public static void openMain(ServerPlayerEntity player, GambleSession session) {
		player.openHandledScreen(new SimpleNamedScreenHandlerFactory(
			(syncId, inventory, ignored) -> new GambleScreenHandler(syncId, inventory, session, player),
			Text.literal("Lucky Gambler").formatted(Formatting.GOLD, Formatting.BOLD)
		));
	}

	public static void openPicker(ServerPlayerEntity player, GambleSession session) {
		player.openHandledScreen(new SimpleNamedScreenHandlerFactory(
			(syncId, inventory, ignored) -> new PickerScreenHandler(syncId, inventory, session, player),
			Text.literal("Choose your prize").formatted(Formatting.DARK_AQUA, Formatting.BOLD)
		));
	}

	/** A slot that shows an item but can never be taken from or put into. */
	public static final class LockedSlot extends Slot {
		public LockedSlot(Inventory inventory, int index, int x, int y) {
			super(inventory, index, x, y);
		}

		@Override
		public boolean canInsert(ItemStack stack) {
			return false;
		}

		@Override
		public boolean canTakeItems(PlayerEntity player) {
			return false;
		}
	}
}
