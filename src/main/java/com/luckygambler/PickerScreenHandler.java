package com.luckygambler;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.component.DataComponentTypes;
import net.minecraft.component.type.LoreComponent;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.entity.player.PlayerInventory;
import net.minecraft.inventory.SimpleInventory;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.screen.ScreenHandler;
import net.minecraft.screen.ScreenHandlerType;
import net.minecraft.screen.slot.Slot;
import net.minecraft.screen.slot.SlotActionType;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;

/**
 * Item browser: every prize in the game, 45 per page, filterable by tier.
 * Click an item to make it your target and go back to the gamble screen.
 */
public class PickerScreenHandler extends ScreenHandler {
	private static final int SIZE = 54;
	private static final int PER_PAGE = 45;

	private static final int PREV_SLOT = 45;
	private static final int FIRST_TIER_SLOT = 46; // 46..51 = the six tiers
	private static final int NEXT_SLOT = 52;
	private static final int BACK_SLOT = 53;

	private static final Item[] TIER_ICONS = {
		Items.GRAY_DYE, Items.WHITE_DYE, Items.YELLOW_DYE, Items.LIGHT_BLUE_DYE, Items.MAGENTA_DYE, Items.ORANGE_DYE
	};

	private final GambleSession session;
	private final ServerPlayerEntity player;
	private final SimpleInventory view = new SimpleInventory(SIZE);
	private List<Item> items = new ArrayList<>();
	private int pages = 1;

	public PickerScreenHandler(int syncId, PlayerInventory playerInventory, GambleSession session, ServerPlayerEntity player) {
		super(ScreenHandlerType.GENERIC_9X6, syncId);
		this.session = session;
		this.player = player;

		for (int i = 0; i < SIZE; i++) {
			addSlot(new GuiUtil.LockedSlot(view, i, 8 + (i % 9) * 18, 18 + (i / 9) * 18));
		}
		for (int row = 0; row < 3; row++) {
			for (int col = 0; col < 9; col++) {
				addSlot(new Slot(playerInventory, col + row * 9 + 9, 8 + col * 18, 140 + row * 18));
			}
		}
		for (int col = 0; col < 9; col++) {
			addSlot(new Slot(playerInventory, col, 8 + col * 18, 198));
		}

		refresh();
	}

	@Override
	public boolean canUse(PlayerEntity player) {
		return true;
	}

	@Override
	public void onClosed(PlayerEntity player) {
		super.onClosed(player);
		session.onScreenClosed(player);
	}

	@Override
	public ItemStack quickMove(PlayerEntity player, int slot) {
		return ItemStack.EMPTY;
	}

	@Override
	public void onSlotClick(int slotIndex, int button, SlotActionType actionType, PlayerEntity clicker) {
		if (slotIndex >= 0 && slotIndex < SIZE) {
			if (actionType == SlotActionType.PICKUP || actionType == SlotActionType.QUICK_MOVE) {
				handleClick(slotIndex);
			}
			return;
		}
		if (actionType == SlotActionType.QUICK_MOVE || actionType == SlotActionType.QUICK_CRAFT) {
			return;
		}
		super.onSlotClick(slotIndex, button, actionType, clicker);
	}

	private void handleClick(int slotIndex) {
		if (slotIndex < PER_PAGE) {
			int index = session.page * PER_PAGE + slotIndex;
			if (index < items.size()) {
				session.target = items.get(index);
				player.sendMessage(
					Text.literal("Prize set to ").formatted(Formatting.GRAY).append(new ItemStack(session.target).getName()),
					false
				);
				session.switching = true;
				GuiUtil.openMain(player, session);
			}
			return;
		}

		if (slotIndex == PREV_SLOT) {
			if (session.page > 0) {
				session.page--;
			}
		} else if (slotIndex == NEXT_SLOT) {
			if (session.page < pages - 1) {
				session.page++;
			}
		} else if (slotIndex == BACK_SLOT) {
			session.switching = true;
			GuiUtil.openMain(player, session);
			return;
		} else if (slotIndex >= FIRST_TIER_SLOT && slotIndex < FIRST_TIER_SLOT + GamblingLoot.Tier.values().length) {
			GamblingLoot.Tier clicked = GamblingLoot.Tier.values()[slotIndex - FIRST_TIER_SLOT];
			session.filter = session.filter == clicked ? null : clicked;
			session.page = 0;
		}
		refresh();
	}

	private void refresh() {
		// Build the (filtered) list: rarest tier first, each tier sorted by item id.
		items = new ArrayList<>();
		GamblingLoot.Tier[] tiers = GamblingLoot.Tier.values();
		for (int i = tiers.length - 1; i >= 0; i--) {
			if (session.filter == null || session.filter == tiers[i]) {
				items.addAll(GamblingLoot.pool(tiers[i], session.features));
			}
		}
		pages = Math.max(1, (items.size() + PER_PAGE - 1) / PER_PAGE);
		session.page = Math.max(0, Math.min(session.page, pages - 1));

		// Items
		for (int i = 0; i < PER_PAGE; i++) {
			int index = session.page * PER_PAGE + i;
			if (index < items.size()) {
				Item item = items.get(index);
				GamblingLoot.Tier tier = GamblingLoot.classify(item);
				ItemStack stack = new ItemStack(item);
				stack.set(DataComponentTypes.LORE, new LoreComponent(new ArrayList<>(List.of(
					GuiUtil.line("Tier: " + tier.label, tier.color),
					GuiUtil.line(String.format("Max win chance: %.0f%%", GamblingLoot.tierCap(tier) * 100.0), Formatting.GRAY),
					GuiUtil.line("Click to choose this prize", Formatting.GREEN)
				))));
				view.setStack(i, stack);
			} else {
				view.setStack(i, ItemStack.EMPTY);
			}
		}

		// Controls
		view.setStack(PREV_SLOT, GuiUtil.button(
			Items.ARROW,
			GuiUtil.line("Previous page", Formatting.YELLOW, Formatting.BOLD),
			List.of(GuiUtil.line("Page " + (session.page + 1) + " / " + pages, Formatting.GRAY)),
			false
		));
		view.setStack(NEXT_SLOT, GuiUtil.button(
			Items.ARROW,
			GuiUtil.line("Next page", Formatting.YELLOW, Formatting.BOLD),
			List.of(GuiUtil.line("Page " + (session.page + 1) + " / " + pages, Formatting.GRAY)),
			false
		));
		view.setStack(BACK_SLOT, GuiUtil.button(
			Items.BARRIER,
			GuiUtil.line("Back", Formatting.RED, Formatting.BOLD),
			List.of(GuiUtil.line("Return to the gamble screen.", Formatting.GRAY)),
			false
		));
		for (int i = 0; i < tiers.length; i++) {
			boolean active = session.filter == tiers[i];
			view.setStack(FIRST_TIER_SLOT + i, GuiUtil.button(
				TIER_ICONS[i],
				GuiUtil.line(tiers[i].label + " items", tiers[i].color, Formatting.BOLD),
				List.of(
					GuiUtil.line(GamblingLoot.pool(tiers[i], session.features).size() + " items", Formatting.GRAY),
					GuiUtil.line(active ? "Showing only this tier (click to show all)" : "Click to show only this tier", Formatting.GREEN)
				),
				active
			));
		}
	}
}
