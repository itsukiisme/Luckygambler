package com.luckygambler;

import com.mojang.brigadier.Command;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.exceptions.CommandSyntaxException;

import net.minecraft.entity.attribute.EntityAttributes;
import net.minecraft.server.command.CommandManager;
import net.minecraft.server.command.ServerCommandSource;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;

/**
 * /gamble        - opens the gambling screen.
 * /gamble odds   - shows the random-prize odds for each luck level.
 */
public final class GambleCommand {
	private GambleCommand() {}

	public static void register(CommandDispatcher<ServerCommandSource> dispatcher) {
		dispatcher.register(
			CommandManager.literal("gamble")
				.executes(context -> open(context.getSource()))
				.then(CommandManager.literal("odds")
					.executes(context -> showOdds(context.getSource())))
				.then(CommandManager.literal("search")
					.then(CommandManager.argument("name", StringArgumentType.greedyString())
						.executes(context -> search(context.getSource(), StringArgumentType.getString(context, "name")))))
		);
	}

	/** /gamble search <name>: open the prize picker already filtered by that name. */
	private static int search(ServerCommandSource source, String query) throws CommandSyntaxException {
		ServerPlayerEntity player = source.getPlayerOrThrow();
		ServerWorld world = source.getWorld();

		GambleSession session = GambleSession.of(player);
		session.world = world;
		session.features = world.getEnabledFeatures();
		session.awaitingSearch = false;
		session.search = query;
		session.page = 0;

		GuiUtil.openPicker(player, session);
		return Command.SINGLE_SUCCESS;
	}

	private static int open(ServerCommandSource source) throws CommandSyntaxException {
		ServerPlayerEntity player = source.getPlayerOrThrow();
		ServerWorld world = source.getWorld();

		GambleSession session = GambleSession.of(player);
		session.world = world;
		session.features = world.getEnabledFeatures();
		session.awaitingSearch = false;
		session.page = 0;

		GuiUtil.openMain(player, session);
		return Command.SINGLE_SUCCESS;
	}

	private static int showOdds(ServerCommandSource source) throws CommandSyntaxException {
		ServerPlayerEntity player = source.getPlayerOrThrow();
		ServerWorld world = source.getWorld();
		double playerLuck = player.getAttributeValue(EntityAttributes.LUCK);

		player.sendMessage(
			Text.literal("Random-prize odds by luck level (no prize chosen). Open /gamble to see exact chances for a chosen prize.")
				.formatted(Formatting.GOLD),
			false
		);

		GamblingLoot.Tier[] tiers = GamblingLoot.Tier.values();
		for (int level = 0; level <= GamblingLoot.MAX_LEVEL; level++) {
			double[] odds = GamblingLoot.odds(level, playerLuck);
			StringBuilder sb = new StringBuilder();
			for (int i = 0; i < tiers.length; i++) {
				if (i > 0) sb.append("  ");
				sb.append(tiers[i].label.charAt(0)).append(' ').append(String.format("%.1f%%", odds[i] * 100.0));
			}
			player.sendMessage(
				Text.literal("Luck level " + level + ": ").formatted(Formatting.YELLOW)
					.append(Text.literal(sb.toString()).formatted(Formatting.GRAY)),
				false
			);
		}

		StringBuilder pools = new StringBuilder("Items in each prize tier: ");
		for (int i = 0; i < tiers.length; i++) {
			if (i > 0) pools.append(", ");
			pools.append(tiers[i].label).append(' ').append(GamblingLoot.poolSize(tiers[i], world.getEnabledFeatures()));
		}
		player.sendMessage(Text.literal(pools.toString()).formatted(Formatting.DARK_GRAY), false);
		player.sendMessage(
			Text.literal("(B=Bust C=Common U=Uncommon R=Rare E=Epic L=Legendary)").formatted(Formatting.DARK_GRAY),
			false
		);
		return Command.SINGLE_SUCCESS;
	}
}
