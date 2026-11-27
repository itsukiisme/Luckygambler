package com.luckygambler;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import net.minecraft.component.DataComponentTypes;
import net.minecraft.component.type.LoreComponent;
import net.minecraft.entity.attribute.EntityAttributes;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.entity.player.PlayerInventory;
import net.minecraft.inventory.SimpleInventory;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.screen.ScreenHandler;
import net.minecraft.screen.ScreenHandlerType;
import net.minecraft.screen.slot.Slot;
import net.minecraft.screen.slot.SlotActionType;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvent;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.math.random.Random;

/**
 * The main /gamble screen (a 6-row chest layout, so it works with a vanilla client).
 *
 *  row 0        : chance indicator bar
 *  rows 1-4     : wager area (columns 0-6), put ANY items here
 *  right column : target picker, gamble button, stats, return button
 */
public class GambleScreenHandler extends ScreenHandler {
	private static final int SIZE = 54;

	private static final int TARGET_SLOT = 16;
	private static final int GAMBLE_SLOT_A = 25;
	private static final int GAMBLE_SLOT_B = 26;
	private static final int STATS_SLOT = 34;
	private static final int RETURN_SLOT = 43;
	private static final int HELP_SLOT = 49;

	/** container slot index -> wager inventory index, or -1 if it is not a wager slot. */
	private static final int[] CONTAINER_TO_WAGER = new int[SIZE];

	static {
		Arrays.fill(CONTAINER_TO_WAGER, -1);
		int next = 0;
		for (int row = 1; row <= 4; row++) {
			for (int col = 0; col <= 6; col++) {
				CONTAINER_TO_WAGER[row * 9 + col] = next++;
			}
		}
	}

	private final GambleSession session;
	private final ServerPlayerEntity player;
	private final SimpleInventory view = new SimpleInventory(SIZE);

	public GambleScreenHandler(int syncId, PlayerInventory playerInventory, GambleSession session, ServerPlayerEntity player) {
		super(ScreenHandlerType.GENERIC_9X6, syncId);
		this.session = session;
		this.player = player;

		for (int i = 0; i < SIZE; i++) {
			int x = 8 + (i % 9) * 18;
			int y = 18 + (i / 9) * 18;
			int wagerIndex = CONTAINER_TO_WAGER[i];
			if (wagerIndex >= 0) {
				addSlot(new Slot(session.wager, wagerIndex, x, y));
			} else {
				addSlot(new GuiUtil.LockedSlot(view, i, x, y));
			}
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

	// ---------------------------------------------------------------------------------
	// Clicks
	// ---------------------------------------------------------------------------------

	@Override
	public void onSlotClick(int slotIndex, int button, SlotActionType actionType, PlayerEntity clicker) {
		boolean lockedSlot = slotIndex >= 0 && slotIndex < SIZE && CONTAINER_TO_WAGER[slotIndex] < 0;
		if (lockedSlot && actionType != SlotActionType.QUICK_CRAFT) {
			if (actionType == SlotActionType.PICKUP || actionType == SlotActionType.QUICK_MOVE) {
				handleButton(slotIndex, button);
			}
			return;
		}
		super.onSlotClick(slotIndex, button, actionType, clicker);
		refresh();
	}

	@Override
	public ItemStack quickMove(PlayerEntity clicker, int slotIndex) {
		Slot slot = slots.get(slotIndex);
		if (slot == null || !slot.hasStack()) {
			return ItemStack.EMPTY;
		}
		ItemStack stack = slot.getStack();
		ItemStack copy = stack.copy();

		if (slotIndex < SIZE) {
			// wager area -> player inventory
			if (!insertItem(stack, SIZE, SIZE + 36, true)) {
				return ItemStack.EMPTY;
			}
		} else {
			// player inventory -> wager area (never into the decoration slots)
			if (!insertIntoWager(stack)) {
				return ItemStack.EMPTY;
			}
		}

		if (stack.isEmpty()) {
			slot.setStack(ItemStack.EMPTY);
		} else {
			slot.markDirty();
		}
		return copy;
	}

	private boolean insertIntoWager(ItemStack stack) {
		SimpleInventory inv = session.wager;
		boolean moved = false;

		for (int i = 0; i < inv.size() && !stack.isEmpty(); i++) {
			ItemStack target = inv.getStack(i);
			if (!target.isEmpty() && ItemStack.areItemsAndComponentsEqual(target, stack) && target.getCount() < target.getMaxCount()) {
				int amount = Math.min(stack.getCount(), target.getMaxCount() - target.getCount());
				target.increment(amount);
				stack.decrement(amount);
				inv.markDirty();
				moved = true;
			}
		}
		for (int i = 0; i < inv.size() && !stack.isEmpty(); i++) {
			if (inv.getStack(i).isEmpty()) {
				int amount = Math.min(stack.getCount(), stack.getMaxCount());
				inv.setStack(i, stack.split(amount));
				moved = true;
			}
		}
		return moved;
	}

	private void handleButton(int slotIndex, int button) {
		switch (slotIndex) {
			case TARGET_SLOT -> handleTarget(button);
			case GAMBLE_SLOT_A, GAMBLE_SLOT_B -> {
				gamble();
				refresh();
			}
			case RETURN_SLOT -> {
				session.returnItems(player);
				refresh();
			}
			default -> {}
		}
	}

	private void handleTarget(int button) {
		ItemStack cursor = getCursorStack();
		if (!cursor.isEmpty()) {
			// Holding an item and clicking = "I want this one" (your held item is NOT used up).
			Item chosen = cursor.getItem();
			if (GamblingLoot.isPrize(chosen, session.features)) {
				session.target = chosen;
				player.sendMessage(
					Text.literal("Prize set to ").formatted(Formatting.GRAY).append(cursor.getName()),
					false
				);
			} else {
				player.sendMessage(Text.literal("That item can't be won.").formatted(Formatting.RED), false);
			}
			refresh();
		} else if (button == 1) {
			session.target = null;
			player.sendMessage(Text.literal("Prize cleared: you will get a random prize.").formatted(Formatting.GRAY), false);
			refresh();
		} else {
			session.page = 0;
			session.switching = true;
			GuiUtil.openPicker(player, session);
		}
	}

	// ---------------------------------------------------------------------------------
	// The gamble itself
	// ---------------------------------------------------------------------------------

	private void gamble() {
		double wagerValue = GamblingLoot.wagerValue(session.wager);
		if (wagerValue <= 0.0) {
			player.sendMessage(Text.literal("Put some items in the wager area first!").formatted(Formatting.RED), false);
			return;
		}

		int itemCount = GamblingLoot.itemCount(session.wager);
		double playerLuck = player.getAttributeValue(EntityAttributes.LUCK);
		Random random = player.getRandom();
		Item target = session.target;

		GamblingLoot.Tier tier;
		ItemStack reward;
		boolean hit;
		double chance = 0.0;

		if (target != null) {
			GamblingLoot.Tier targetTier = GamblingLoot.classify(target);
			chance = GamblingLoot.winChance(targetTier, wagerValue, playerLuck);
			hit = random.nextDouble() < chance;
			if (hit) {
				tier = targetTier;
				reward = GamblingLoot.stackOf(target, targetTier, random);
			} else if (random.nextDouble() < GamblingLoot.CONSOLATION_CHANCE) {
					// Rare, weaker consolation prize (several tiers below the one you went for).
					int lowerIndex = Math.max(0, targetTier.ordinal() - GamblingLoot.CONSOLATION_TIER_DROP);
					GamblingLoot.Tier lower = GamblingLoot.Tier.values()[lowerIndex];
					GamblingLoot.Result consolation = GamblingLoot.randomFromTier(lower, random, session.features);
					tier = consolation.tier();
					reward = consolation.stack();
				} else {
					// Most misses give nothing at all: the wager is simply gone.
					tier = GamblingLoot.Tier.BUST;
					reward = ItemStack.EMPTY;
				}
		} else {
			double level = GamblingLoot.luckLevel(wagerValue);
			GamblingLoot.Result result = GamblingLoot.roll(random, level, playerLuck, session.features);
			tier = result.tier();
			reward = result.stack();
			hit = true;
		}

		session.wager.clear();

		boolean nothing = reward.isEmpty();
		session.lastReward = nothing ? new ItemStack(Items.BARRIER) : reward.copy();
		session.lastTier = tier;
		session.lastHit = hit;
		session.lastWasTarget = target != null;

		Text rewardName = nothing ? Text.literal("nothing") : reward.getName();
		int rewardCount = nothing ? 0 : reward.getCount();
		if (!nothing) {
			player.getInventory().offerOrDrop(reward);
		}

		player.sendMessage(
			Text.literal("You gambled " + itemCount + " item" + (itemCount == 1 ? "" : "s") + " (value " + format(wagerValue) + ")")
				.formatted(Formatting.GRAY),
			false
		);

		if (target != null && !hit) {
			if (nothing) {
				player.sendMessage(
					Text.literal("MISSED! ").formatted(Formatting.RED, Formatting.BOLD)
						.append(Text.literal(String.format("(%.1f%% chance) Your wager is gone.", chance * 100.0)).formatted(Formatting.GRAY)),
					false
				);
			} else {
				player.sendMessage(
					Text.literal("MISSED! ").formatted(Formatting.RED, Formatting.BOLD)
						.append(Text.literal(String.format("(%.1f%% chance) Lucky consolation: %dx ", chance * 100.0, rewardCount)).formatted(Formatting.GRAY))
						.append(rewardName),
					false
				);
			}
		} else {
			String headline = target != null ? "PRIZE WON! " : (tier == GamblingLoot.Tier.BUST ? "BUST! " : "[" + tier.label + "] ");
			player.sendMessage(
				Text.literal(headline).formatted(tier.color, Formatting.BOLD)
					.append(Text.literal("You got " + rewardCount + "x ").formatted(tier.color))
					.append(rewardName),
				false
			);
		}

		effects(tier, hit, rewardName, rewardCount);
	}

	private void effects(GamblingLoot.Tier tier, boolean hit, Text rewardName, int rewardCount) {
		var world = session.world;
		if (world == null) {
			return;
		}
		double x = player.getX();
		double y = player.getY() + 1.0;
		double z = player.getZ();

		if (!hit) {
			play(SoundEvents.ENTITY_VILLAGER_NO);
			world.spawnParticles(ParticleTypes.SMOKE, x, y, z, 12, 0.3, 0.3, 0.3, 0.02);
			return;
		}

		switch (tier) {
			case BUST -> {
				play(SoundEvents.ENTITY_VILLAGER_NO);
				world.spawnParticles(ParticleTypes.SMOKE, x, y, z, 12, 0.3, 0.3, 0.3, 0.02);
			}
			case COMMON, UNCOMMON -> {
				play(SoundEvents.ENTITY_EXPERIENCE_ORB_PICKUP);
				world.spawnParticles(ParticleTypes.HAPPY_VILLAGER, x, y, z, 10, 0.3, 0.3, 0.3, 0.0);
			}
			case RARE -> {
				play(SoundEvents.ENTITY_PLAYER_LEVELUP);
				world.spawnParticles(ParticleTypes.HAPPY_VILLAGER, x, y, z, 25, 0.4, 0.4, 0.4, 0.0);
			}
			case EPIC, LEGENDARY -> {
				play(SoundEvents.UI_TOAST_CHALLENGE_COMPLETE);
				world.spawnParticles(ParticleTypes.TOTEM_OF_UNDYING, x, y, z, 40, 0.4, 0.6, 0.4, 0.3);
				world.getServer().getPlayerManager().broadcast(
					Text.empty()
						.append(player.getDisplayName())
						.append(Text.literal(" hit a " + tier.label.toUpperCase() + " prize: ").formatted(tier.color, Formatting.BOLD))
						.append(Text.literal(rewardCount + "x ").formatted(tier.color))
						.append(rewardName),
					false
				);
			}
		}
	}

	private void play(SoundEvent sound) {
		session.world.playSound(null, player.getBlockPos(), sound, SoundCategory.PLAYERS, 1.0f, 1.0f);
	}

	private static String format(double value) {
		return value >= 100 ? String.format("%.0f", value) : String.format("%.1f", value);
	}

	// ---------------------------------------------------------------------------------
	// Drawing the decoration, buttons and the chance indicator
	// ---------------------------------------------------------------------------------

	private void refresh() {
		double wagerValue = GamblingLoot.wagerValue(session.wager);
		int itemCount = GamblingLoot.itemCount(session.wager);
		double playerLuck = player.getAttributeValue(EntityAttributes.LUCK);
		Item target = session.target;

		// ---- background: black, with a bottom border coloured by the chosen prize's tier
		Item accentPane = Items.PURPLE_STAINED_GLASS_PANE;
		if (target != null) {
			accentPane = switch (GamblingLoot.classify(target)) {
				case BUST -> Items.GRAY_STAINED_GLASS_PANE;
				case COMMON -> Items.WHITE_STAINED_GLASS_PANE;
				case UNCOMMON -> Items.YELLOW_STAINED_GLASS_PANE;
				case RARE -> Items.LIGHT_BLUE_STAINED_GLASS_PANE;
				case EPIC -> Items.MAGENTA_STAINED_GLASS_PANE;
				case LEGENDARY -> Items.ORANGE_STAINED_GLASS_PANE;
			};
		}
		ItemStack background = GuiUtil.filler(Items.BLACK_STAINED_GLASS_PANE);
		ItemStack accent = GuiUtil.filler(accentPane);
		for (int i = 0; i < SIZE; i++) {
			if (CONTAINER_TO_WAGER[i] < 0) {
				view.setStack(i, (i >= 45 ? accent : background).copy());
			}
		}

		// ---- chance indicator (row 0)
		double fraction;
		Text barName;
		List<Text> barLore = new ArrayList<>();
		double shownChance;

		if (target != null) {
			GamblingLoot.Tier tier = GamblingLoot.classify(target);
			shownChance = GamblingLoot.winChance(tier, wagerValue, playerLuck);
			double cap = GamblingLoot.tierCap(tier);
			fraction = shownChance / cap;
			barName = GuiUtil.line(String.format("Win chance: %.1f%%", shownChance * 100.0), Formatting.WHITE, Formatting.BOLD);
			barLore.add(GuiUtil.line(String.format("Max possible for a %s prize: %.0f%%", tier.label, cap * 100.0), Formatting.GRAY));
			barLore.add(GuiUtil.line("Add more or rarer items to raise it.", Formatting.GRAY));
		} else {
			double level = GamblingLoot.luckLevel(wagerValue);
			fraction = level / GamblingLoot.MAX_LEVEL;
			shownChance = fraction * 0.5;
			barName = GuiUtil.line(
				String.format("Random prize luck: x%.1f", GamblingLoot.luckMultiplier(level, playerLuck)),
				Formatting.WHITE, Formatting.BOLD
			);
			barLore.add(GuiUtil.line("No prize chosen: you get a random item.", Formatting.GRAY));
			barLore.add(GuiUtil.line("More luck = better odds of rare tiers.", Formatting.GRAY));
		}

		int filled = (int) Math.round(Math.max(0.0, Math.min(1.0, fraction)) * 9.0);
		if (wagerValue > 0.0 && filled == 0) {
			filled = 1;
		}
		// A "meter": each filled pane gets the colour of its position (red -> orange -> yellow -> lime).
		Item[] ramp = {
			Items.RED_STAINED_GLASS_PANE, Items.RED_STAINED_GLASS_PANE,
			Items.ORANGE_STAINED_GLASS_PANE, Items.ORANGE_STAINED_GLASS_PANE,
			Items.YELLOW_STAINED_GLASS_PANE, Items.YELLOW_STAINED_GLASS_PANE,
			Items.LIME_STAINED_GLASS_PANE, Items.LIME_STAINED_GLASS_PANE, Items.LIME_STAINED_GLASS_PANE
		};
		for (int i = 0; i < 9; i++) {
			Item pane = i < filled ? ramp[i] : Items.GRAY_STAINED_GLASS_PANE;
			view.setStack(i, GuiUtil.button(pane, barName, barLore, false));
		}

		// ---- target selector
		if (target == null) {
			view.setStack(TARGET_SLOT, GuiUtil.button(
				Items.COMPASS,
				GuiUtil.line("Choose your prize", Formatting.YELLOW, Formatting.BOLD),
				List.of(
					GuiUtil.line("Currently: random prize", Formatting.GRAY),
					GuiUtil.line(" ", Formatting.GRAY),
					GuiUtil.line("Click: browse every item", Formatting.GREEN),
					GuiUtil.line("Click while holding an item: pick that item", Formatting.GREEN)
				),
				false
			));
		} else {
			GamblingLoot.Tier tier = GamblingLoot.classify(target);
			ItemStack targetStack = new ItemStack(target);
			targetStack = GuiUtil.button(
				target,
				Text.literal("Prize: ").formatted(Formatting.YELLOW, Formatting.BOLD).styled(s -> s.withItalic(false))
					.append(new ItemStack(target).getName()),
				List.of(
					GuiUtil.line("Tier: " + tier.label, tier.color),
					GuiUtil.line(String.format("Win chance now: %.1f%%", shownChance * 100.0), Formatting.WHITE),
					GuiUtil.line(String.format("Max possible: %.0f%%", GamblingLoot.tierCap(tier) * 100.0), Formatting.GRAY),
					GuiUtil.line("Wager value for half of max: ~" + format(GamblingLoot.HALF_RATIO * GamblingLoot.tierValue(tier)), Formatting.GRAY),
					GuiUtil.line(" ", Formatting.GRAY),
					GuiUtil.line("Click: pick a different prize", Formatting.GREEN),
					GuiUtil.line("Right-click: clear (random prize)", Formatting.GREEN)
				),
				true
			);
			view.setStack(TARGET_SLOT, targetStack);
		}

		// ---- gamble button (2 slots wide)
		List<Text> gambleLore = new ArrayList<>();
		gambleLore.add(GuiUtil.line("Wager: " + itemCount + " item" + (itemCount == 1 ? "" : "s") + " (value " + format(wagerValue) + ")", Formatting.GRAY));
		if (target != null) {
			gambleLore.add(GuiUtil.line(String.format("Win chance: %.1f%%", shownChance * 100.0), Formatting.WHITE));
			gambleLore.add(GuiUtil.line("Miss = your wager is lost (rarely a small consolation)", Formatting.GRAY));
		} else {
			gambleLore.add(GuiUtil.line("Prize: random", Formatting.WHITE));
		}
		gambleLore.add(GuiUtil.line(" ", Formatting.GRAY));
		gambleLore.add(GuiUtil.line(wagerValue > 0 ? "Click to GAMBLE!" : "Put items in first", wagerValue > 0 ? Formatting.GREEN : Formatting.RED));
		ItemStack gambleButton = GuiUtil.button(
			wagerValue > 0 ? Items.LIME_CONCRETE : Items.RED_CONCRETE,
			GuiUtil.line("GAMBLE", wagerValue > 0 ? Formatting.GREEN : Formatting.RED, Formatting.BOLD),
			gambleLore,
			wagerValue > 0
		);
		view.setStack(GAMBLE_SLOT_A, gambleButton);
		view.setStack(GAMBLE_SLOT_B, gambleButton.copy());

		// ---- stats
		view.setStack(STATS_SLOT, GuiUtil.button(
			Items.GOLD_INGOT,
			GuiUtil.line("Wager value: " + format(wagerValue), Formatting.GOLD, Formatting.BOLD),
			List.of(
				GuiUtil.line("Rarer items are worth much more.", Formatting.GRAY),
				GuiUtil.line("Stacking the same item helps, but with", Formatting.GRAY),
				GuiUtil.line("diminishing returns.", Formatting.GRAY)
			),
			false
		));

		// ---- last result
		if (session.lastReward == null) {
			view.setStack(35, GuiUtil.button(
				Items.CHEST,
				GuiUtil.line("Last result", Formatting.WHITE, Formatting.BOLD),
				List.of(GuiUtil.line("Nothing yet. Place a bet!", Formatting.GRAY)),
				false
			));
		} else {
			ItemStack shown = session.lastReward.copy();
			GamblingLoot.Tier lastTier = session.lastTier;
			String verdict = session.lastWasTarget
				? (session.lastHit ? "You won your prize!" : (session.lastReward.isOf(Items.BARRIER) ? "Missed. Nothing this time." : "Missed. Lucky consolation."))
				: "Random prize";
			shown.set(DataComponentTypes.LORE, new LoreComponent(new ArrayList<>(List.of(
				GuiUtil.line("Last result: " + verdict, session.lastHit ? Formatting.GREEN : Formatting.RED),
				GuiUtil.line("Tier: " + lastTier.label, lastTier.color)
			))));
			shown.set(DataComponentTypes.ENCHANTMENT_GLINT_OVERRIDE, session.lastHit && lastTier.ordinal() >= GamblingLoot.Tier.RARE.ordinal());
			view.setStack(35, shown);
		}

		// ---- return button
		view.setStack(RETURN_SLOT, GuiUtil.button(
			Items.HOPPER,
			GuiUtil.line("Take everything back", Formatting.YELLOW, Formatting.BOLD),
			List.of(GuiUtil.line("Moves your wager back to your inventory.", Formatting.GRAY)),
			false
		));

		// ---- help
		view.setStack(HELP_SLOT, GuiUtil.button(
			Items.BOOK,
			GuiUtil.line("How it works", Formatting.AQUA, Formatting.BOLD),
			List.of(
				GuiUtil.line("1. Put ANY items in the wager area.", Formatting.GRAY),
				GuiUtil.line("2. Pick a prize (or leave it random).", Formatting.GRAY),
				GuiUtil.line("3. Watch the chance bar at the top.", Formatting.GRAY),
				GuiUtil.line("4. Click GAMBLE!", Formatting.GRAY),
				GuiUtil.line(" ", Formatting.GRAY),
				GuiUtil.line("Rarer prizes are much harder to win.", Formatting.GRAY),
				GuiUtil.line("Closing this screen returns your items.", Formatting.GRAY)
			),
			false
		));
	}
}
