package com.luckygambler;

import java.util.ArrayList;
import java.util.Comparator;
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
 * Item browser: every prize in the game with search, category and tier filters and sorting.
 *
 *  rows 0-3 : items (36 per page)
 *  row 4    : [search] [clear filters] [6 tier filters] [sort]
 *  row 5    : [prev] [5 category filters] [page] [next] [back]
 */
public class PickerScreenHandler extends ScreenHandler {
	private static final int SIZE = 54;
	private static final int PER_PAGE = 36;

	private static final int SEARCH_SLOT = 36;
	private static final int CLEAR_SLOT = 37;
	private static final int FIRST_TIER_SLOT = 38; // 38..43 = the six tiers
	private static final int SORT_SLOT = 44;
	private static final int PREV_SLOT = 45;
	private static final int FIRST_CATEGORY_SLOT = 46; // 46..50 = the five categories
	private static final int PAGE_SLOT = 51;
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
				handleClick(slotIndex, button, actionType == SlotActionType.QUICK_MOVE);
			}
			return;
		}
		if (actionType == SlotActionType.QUICK_MOVE || actionType == SlotActionType.QUICK_CRAFT) {
			return;
		}
		super.onSlotClick(slotIndex, button, actionType, clicker);
	}

	private void handleClick(int slotIndex, int button, boolean shift) {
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

		if (slotIndex == SEARCH_SLOT) {
			if (button == 1) {
				session.search = null;
				session.page = 0;
			} else {
				// Close the screen (keeping the wager safe) and wait for the player to type in chat.
				session.awaitingSearch = true;
				session.switching = true;
				player.closeHandledScreen();
				player.sendMessage(
					Text.literal("Type the item you are looking for in chat (e.g. ").formatted(Formatting.YELLOW)
						.append(Text.literal("diamond sword").formatted(Formatting.WHITE))
						.append(Text.literal("). Type ").formatted(Formatting.YELLOW))
						.append(Text.literal("cancel").formatted(Formatting.WHITE))
						.append(Text.literal(" to go back. Your wager is kept safe.").formatted(Formatting.YELLOW)),
					false
				);
				return;
			}
		} else if (slotIndex == CLEAR_SLOT) {
			session.filter = null;
			session.category = null;
			session.search = null;
			session.page = 0;
		} else if (slotIndex == SORT_SLOT) {
			session.sortAlphabetical = !session.sortAlphabetical;
			session.page = 0;
		} else if (slotIndex == PREV_SLOT) {
			session.page = Math.max(0, session.page - (shift ? 5 : 1));
		} else if (slotIndex == NEXT_SLOT) {
			session.page = Math.min(pages - 1, session.page + (shift ? 5 : 1));
		} else if (slotIndex == BACK_SLOT) {
			session.switching = true;
			GuiUtil.openMain(player, session);
			return;
		} else if (slotIndex >= FIRST_TIER_SLOT && slotIndex < FIRST_TIER_SLOT + GamblingLoot.Tier.values().length) {
			GamblingLoot.Tier clicked = GamblingLoot.Tier.values()[slotIndex - FIRST_TIER_SLOT];
			session.filter = session.filter == clicked ? null : clicked;
			session.page = 0;
		} else if (slotIndex >= FIRST_CATEGORY_SLOT && slotIndex < FIRST_CATEGORY_SLOT + GamblingLoot.Category.values().length) {
			GamblingLoot.Category clicked = GamblingLoot.Category.values()[slotIndex - FIRST_CATEGORY_SLOT];
			session.category = session.category == clicked ? null : clicked;
			session.page = 0;
		}
		refresh();
	}

	private void refresh() {
		// ---- build the filtered list
		GamblingLoot.Tier[] tiers = GamblingLoot.Tier.values();
		items = new ArrayList<>();
		for (int i = tiers.length - 1; i >= 0; i--) {
			if (session.filter != null && session.filter != tiers[i]) {
				continue;
			}
			for (Item item : GamblingLoot.pool(tiers[i], session.features)) {
				if (session.category != null && GamblingLoot.category(item) != session.category) {
					continue;
				}
				if (!GamblingLoot.matchesSearch(item, session.search)) {
					continue;
				}
				items.add(item);
			}
		}
		if (session.sortAlphabetical) {
			items.sort(Comparator.comparing(GamblingLoot::displayName));
		}
		pages = Math.max(1, (items.size() + PER_PAGE - 1) / PER_PAGE);
		session.page = Math.max(0, Math.min(session.page, pages - 1));

		// ---- items
		for (int i = 0; i < PER_PAGE; i++) {
			int index = session.page * PER_PAGE + i;
			if (index < items.size()) {
				Item item = items.get(index);
				GamblingLoot.Tier tier = GamblingLoot.classify(item);
				ItemStack stack = new ItemStack(item);
				stack.set(DataComponentTypes.LORE, new LoreComponent(new ArrayList<>(List.of(
					GuiUtil.line(tier.label + "  |  " + GamblingLoot.category(item).label, tier.color),
					GuiUtil.line(String.format("Max win chance: %.0f%%", GamblingLoot.tierCap(tier) * 100.0), Formatting.GRAY),
					GuiUtil.line(" ", Formatting.GRAY),
					GuiUtil.line("Click to choose this prize", Formatting.GREEN)
				))));
				view.setStack(i, stack);
			} else {
				view.setStack(i, ItemStack.EMPTY);
			}
		}
		if (items.isEmpty()) {
			view.setStack(13, GuiUtil.button(
				Items.BARRIER,
				GuiUtil.line("No items match", Formatting.RED, Formatting.BOLD),
				List.of(
					GuiUtil.line("Try a different search, or press the", Formatting.GRAY),
					GuiUtil.line("red Clear button to reset the filters.", Formatting.GRAY)
				),
				false
			));
		}

		// ---- row 4: search, clear, tiers, sort
		boolean searching = session.search != null && !session.search.isBlank();
		List<Text> searchLore = new ArrayList<>();
		searchLore.add(GuiUtil.line(searching ? "Searching: \"" + session.search + "\"" : "Find any item by name", searching ? Formatting.WHITE : Formatting.GRAY));
		searchLore.add(GuiUtil.line(" ", Formatting.GRAY));
		searchLore.add(GuiUtil.line("Click: type a name in chat", Formatting.GREEN));
		searchLore.add(GuiUtil.line("Right-click: clear search", Formatting.GREEN));
		view.setStack(SEARCH_SLOT, GuiUtil.button(
			Items.NAME_TAG,
			GuiUtil.line("Search", Formatting.AQUA, Formatting.BOLD),
			searchLore,
			searching
		));

		boolean anyFilter = session.filter != null || session.category != null || searching;
		view.setStack(CLEAR_SLOT, GuiUtil.button(
			Items.RED_DYE,
			GuiUtil.line("Clear all filters", Formatting.RED, Formatting.BOLD),
			List.of(GuiUtil.line(anyFilter ? "Click to show every item again." : "No filters active.", Formatting.GRAY)),
			false
		));

		for (int i = 0; i < tiers.length; i++) {
			boolean active = session.filter == tiers[i];
			view.setStack(FIRST_TIER_SLOT + i, GuiUtil.button(
				TIER_ICONS[i],
				GuiUtil.line(tiers[i].label + " items", tiers[i].color, Formatting.BOLD),
				List.of(
					GuiUtil.line(GamblingLoot.pool(tiers[i], session.features).size() + " items in this tier", Formatting.GRAY),
					GuiUtil.line(active ? "Showing only this tier (click to undo)" : "Click to show only this tier", Formatting.GREEN)
				),
				active
			));
		}

		view.setStack(SORT_SLOT, GuiUtil.button(
			Items.HOPPER,
			GuiUtil.line("Sort: " + (session.sortAlphabetical ? "A to Z" : "Rarest first"), Formatting.YELLOW, Formatting.BOLD),
			List.of(GuiUtil.line("Click to switch sorting.", Formatting.GREEN)),
			false
		));

		// ---- row 5: paging and categories
		view.setStack(PREV_SLOT, GuiUtil.button(
			Items.ARROW,
			GuiUtil.line("Previous page", Formatting.YELLOW, Formatting.BOLD),
			List.of(GuiUtil.line("Shift-click: back 5 pages", Formatting.GRAY)),
			false
		));
		GamblingLoot.Category[] categories = GamblingLoot.Category.values();
		for (int i = 0; i < categories.length; i++) {
			boolean active = session.category == categories[i];
			view.setStack(FIRST_CATEGORY_SLOT + i, GuiUtil.button(
				categories[i].icon,
				GuiUtil.line(categories[i].label, Formatting.GREEN, Formatting.BOLD),
				List.of(GuiUtil.line(active ? "Showing only this category (click to undo)" : "Click to show only " + categories[i].label.toLowerCase(), Formatting.GRAY)),
				active
			));
		}
		view.setStack(PAGE_SLOT, GuiUtil.button(
			Items.PAPER,
			GuiUtil.line("Page " + (session.page + 1) + " / " + pages, Formatting.WHITE, Formatting.BOLD),
			List.of(GuiUtil.line(items.size() + " item" + (items.size() == 1 ? "" : "s") + " shown", Formatting.GRAY)),
			false
		));
		view.setStack(NEXT_SLOT, GuiUtil.button(
			Items.ARROW,
			GuiUtil.line("Next page", Formatting.YELLOW, Formatting.BOLD),
			List.of(GuiUtil.line("Shift-click: forward 5 pages", Formatting.GRAY)),
			false
		));
		view.setStack(BACK_SLOT, GuiUtil.button(
			Items.BARRIER,
			GuiUtil.line("Back", Formatting.RED, Formatting.BOLD),
			List.of(GuiUtil.line("Return to the gamble screen.", Formatting.GRAY)),
			false
		));
	}
}
