package com.luckygambler;

import com.mojang.brigadier.Command;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.exceptions.CommandSyntaxException;

import net.minecraft.entity.attribute.EntityAttributes;
import net.minecraft.item.ItemStack;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.server.command.CommandManager;
import net.minecraft.server.command.ServerCommandSource;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvent;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;

/**
 * /gamble        - put 1 of the item in your main hand into the gamble.
 * /gamble odds   - show your odds for every wager level.
 */
public final class GambleCommand {
	private GambleCommand() {}

	public static void register(CommandDispatcher<ServerCommandSource> dispatcher) {
		dispatcher.register(
			CommandManager.literal("gamble")
				.executes(context -> gamble(context.getSource()))
				.then(CommandManager.literal("odds")
					.executes(context -> showOdds(context.getSource())))
		);
	}

	private static int gamble(ServerCommandSource source) throws CommandSyntaxException {
		ServerPlayerEntity player = source.getPlayerOrThrow();
		ServerWorld world = source.getWorld();
		ItemStack held = player.getMainHandStack();

		if (held.isEmpty()) {
			player.sendMessage(
				Text.literal("Hold an item in your main hand, then type /gamble. (/gamble odds shows the odds.)")
					.formatted(Formatting.RED),
				false
			);
			return 0;
		}

		double playerLuck = player.getAttributeValue(EntityAttributes.LUCK);
		int level = GamblingLoot.wagerLevel(held);
		double mult = GamblingLoot.luckMultiplier(level, playerLuck);
		Text wagerName = held.getName();

		if (!player.isCreative()) {
			held.decrement(1);
		}

		GamblingLoot.Result result = GamblingLoot.roll(world.getRandom(), level, playerLuck, world.getEnabledFeatures());
		ItemStack reward = result.stack();
		GamblingLoot.Tier tier = result.tier();
		Text rewardName = reward.getName();
		int rewardCount = reward.getCount();

		player.getInventory().offerOrDrop(reward);

		player.sendMessage(
			Text.literal("You gambled ").formatted(Formatting.GRAY)
				.append(wagerName)
				.append(Text.literal(String.format(" (%s, luck x%.1f)", GamblingLoot.LEVEL_NAMES[level], mult))),
			false
		);

		String headline = tier == GamblingLoot.Tier.BUST ? "BUST! " : "[" + tier.label + "] ";
		player.sendMessage(
			Text.literal(headline).formatted(tier.color, Formatting.BOLD)
				.append(Text.literal("You got " + rewardCount + "x ").formatted(tier.color))
				.append(rewardName),
			false
		);

		double x = player.getX();
		double y = player.getY() + 1.0;
		double z = player.getZ();

		switch (tier) {
			case BUST -> {
				play(world, player, SoundEvents.ENTITY_VILLAGER_NO);
				world.spawnParticles(ParticleTypes.SMOKE, x, y, z, 12, 0.3, 0.3, 0.3, 0.02);
			}
			case COMMON, UNCOMMON -> {
				play(world, player, SoundEvents.ENTITY_EXPERIENCE_ORB_PICKUP);
				world.spawnParticles(ParticleTypes.HAPPY_VILLAGER, x, y, z, 10, 0.3, 0.3, 0.3, 0.0);
			}
			case RARE -> {
				play(world, player, SoundEvents.ENTITY_PLAYER_LEVELUP);
				world.spawnParticles(ParticleTypes.HAPPY_VILLAGER, x, y, z, 25, 0.4, 0.4, 0.4, 0.0);
			}
			case EPIC, LEGENDARY -> {
				play(world, player, SoundEvents.UI_TOAST_CHALLENGE_COMPLETE);
				world.spawnParticles(ParticleTypes.TOTEM_OF_UNDYING, x, y, z, 40, 0.4, 0.6, 0.4, 0.3);
				source.getServer().getPlayerManager().broadcast(
					Text.empty()
						.append(player.getDisplayName())
						.append(Text.literal(" hit a " + tier.label.toUpperCase() + " prize: ").formatted(tier.color, Formatting.BOLD))
						.append(Text.literal(rewardCount + "x ").formatted(tier.color))
						.append(rewardName),
					false
				);
			}
		}

		return Command.SINGLE_SUCCESS;
	}

	private static void play(ServerWorld world, ServerPlayerEntity player, SoundEvent sound) {
		world.playSound(null, player.getBlockPos(), sound, SoundCategory.PLAYERS, 1.0f, 1.0f);
	}

	private static int showOdds(ServerCommandSource source) throws CommandSyntaxException {
		ServerPlayerEntity player = source.getPlayerOrThrow();
		ServerWorld world = source.getWorld();
		double playerLuck = player.getAttributeValue(EntityAttributes.LUCK);

		player.sendMessage(
			Text.literal("/gamble: hold any item and type /gamble to gamble 1 of it. Rarer item = better luck!")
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
				Text.literal(GamblingLoot.LEVEL_NAMES[level] + " item: ").formatted(Formatting.YELLOW)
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
