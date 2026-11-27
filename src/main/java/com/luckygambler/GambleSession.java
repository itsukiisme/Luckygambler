package com.luckygambler;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.inventory.SimpleInventory;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.resource.featuretoggle.FeatureSet;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;

/**
 * Per-player gambling state. It lives while the server runs, so the wager area and the chosen
 * target survive switching between the main screen and the item picker.
 */
public final class GambleSession {
	private static final Map<UUID, GambleSession> SESSIONS = new HashMap<>();

	public static final int WAGER_SIZE = 28;

	public final SimpleInventory wager = new SimpleInventory(WAGER_SIZE);
	public Item target;
	public GamblingLoot.Tier filter;
	public GamblingLoot.Category category;
	/** Text typed in chat for the prize search; null = no search. */
	public String search;
	public boolean sortAlphabetical;
	/** True while we are waiting for the player to type a search in chat. */
	public boolean awaitingSearch;
	public int page;

	/** The last thing this player won, shown in the main screen. */
	public ItemStack lastReward;
	public GamblingLoot.Tier lastTier;
	public boolean lastHit;
	public boolean lastWasTarget;
	/** True while one of our screens is opening another one, so items are not handed back. */
	public boolean switching;
	public ServerWorld world;
	public FeatureSet features;

	public static GambleSession of(ServerPlayerEntity player) {
		return SESSIONS.computeIfAbsent(player.getUuid(), id -> new GambleSession());
	}

	/** The session if the player has one, without creating it. */
	public static GambleSession peek(ServerPlayerEntity player) {
		return SESSIONS.get(player.getUuid());
	}

	public static void onDisconnect(ServerPlayerEntity player) {
		GambleSession session = SESSIONS.get(player.getUuid());
		if (session != null) {
			session.returnItems(player);
		}
	}

	public static void clearAll() {
		SESSIONS.clear();
	}

	/** Gives every wagered item back to the player (or drops it if their inventory is full). */
	public void returnItems(PlayerEntity player) {
		for (int i = 0; i < wager.size(); i++) {
			ItemStack stack = wager.removeStack(i);
			if (!stack.isEmpty()) {
				player.getInventory().offerOrDrop(stack);
			}
		}
	}

	/** Called by each of our screens when it closes. */
	public void onScreenClosed(PlayerEntity player) {
		if (switching) {
			switching = false;
			return;
		}
		returnItems(player);
	}
}
