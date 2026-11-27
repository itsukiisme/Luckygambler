package com.luckygambler;

import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

import net.minecraft.component.DataComponentTypes;
import net.minecraft.inventory.Inventory;
import net.minecraft.item.BlockItem;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.registry.Registries;
import net.minecraft.resource.featuretoggle.FeatureSet;
import net.minecraft.util.Formatting;
import net.minecraft.util.math.random.Random;

/**
 * All of the gambling math lives here.
 *
 * HOW IT WORKS
 *  1. EVERY item in the game (vanilla and modded) is automatically sorted into a tier:
 *     Bust, Common, Uncommon, Rare, Epic or Legendary (see classify()).
 *  2. Every tier has a "value". The items you put in the wager area add up to a wager value.
 *     Stacking the same item has diminishing returns (count ^ STACK_EXPONENT), so it
 *     helps but can never get silly.
 *  3. TARGET MODE: you pick a prize. Win chance = tierCap * r / (r + HALF_RATIO) where
 *     r = wager value / prize value. The rarer the prize, the lower its cap, so the chance
 *     can never go too high, and rare prizes are always hard.
 *  4. RANDOM MODE (no target): the wager value sets a luck level 0..4, which tilts a
 *     random roll toward rarer tiers.
 */
public final class GamblingLoot {
	private GamblingLoot() {}

	public enum Tier {
		//     label        colour                     base weight (the rarer, the smaller)
		BUST("Bust", Formatting.GRAY, 40.0),
		COMMON("Common", Formatting.WHITE, 35.0),
		UNCOMMON("Uncommon", Formatting.YELLOW, 17.0),
		RARE("Rare", Formatting.AQUA, 6.0),
		EPIC("Epic", Formatting.LIGHT_PURPLE, 1.8),
		LEGENDARY("Legendary", Formatting.GOLD, 0.2);

		public final String label;
		public final Formatting color;
		public final double baseWeight;

		Tier(String label, Formatting color, double baseWeight) {
			this.label = label;
			this.color = color;
			this.baseWeight = baseWeight;
		}
	}

	public static final String[] LEVEL_NAMES = {"Common", "Uncommon", "Rare", "Epic", "Legendary"};
	public static final int MAX_LEVEL = 4;

	/** How much each luck level adds to the random-mode multiplier. */
	public static final double LUCK_PER_LEVEL = 0.9;
	/** Extra multiplier per point of the player's Luck attribute (Potion of Luck etc). */
	public static final double LUCK_PER_ATTRIBUTE = 0.25;

	/** Stacking: a stack of N counts as N ^ STACK_EXPONENT items. Lower = stacking helps less. */
	public static final double STACK_EXPONENT = 0.75;
	/** Target mode: wager/prize ratio at which you reach half of the tier's max chance. */
	public static final double HALF_RATIO = 1.5;
	/** Target mode: chance of getting ANY consolation prize after a miss (otherwise you get nothing). */
	public static final double CONSOLATION_CHANCE = 0.08;
	/** A consolation prize comes from this many tiers below the prize you went for. */
	public static final int CONSOLATION_TIER_DROP = 3;
	/** Random mode: wager value at which you reach half of the max luck level. */
	public static final double LEVEL_HALF_VALUE = 40.0;

	public record Result(Tier tier, ItemStack stack) {}

	/** How much one item of this tier is worth when wagered, and how hard it is to win. */
	public static double tierValue(Tier tier) {
		return switch (tier) {
			case BUST -> 1.0;
			case COMMON -> 2.0;
			case UNCOMMON -> 8.0;
			case RARE -> 30.0;
			case EPIC -> 120.0;
			case LEGENDARY -> 500.0;
		};
	}

	/** The highest win chance you can EVER get for a prize of this tier, no matter how much you stack. */
	public static double tierCap(Tier tier) {
		return switch (tier) {
			case BUST -> 0.90;
			case COMMON -> 0.85;
			case UNCOMMON -> 0.70;
			case RARE -> 0.50;
			case EPIC -> 0.32;
			case LEGENDARY -> 0.18;
		};
	}

	/** How many of a prize you get at most. */
	public static int countCap(Tier tier) {
		return switch (tier) {
			case BUST -> 8;
			case COMMON -> 16;
			case UNCOMMON -> 8;
			case RARE -> 4;
			case EPIC -> 2;
			case LEGENDARY -> 1;
		};
	}

	// ---------------------------------------------------------------------------------
	// Item classification. Edit these lists to move items between tiers.
	// ---------------------------------------------------------------------------------

	/** Items that can never be won (technical, unobtainable, or useless as a default stack). */
	private static final Set<String> EXCLUDED_IDS = Set.of(
		"air", "barrier", "light", "structure_void", "structure_block", "jigsaw", "debug_stick",
		"command_block", "chain_command_block", "repeating_command_block", "command_block_minecart",
		"knowledge_book", "bedrock", "spawner", "trial_spawner", "vault", "reinforced_deepslate",
		"end_portal_frame", "farmland", "budding_amethyst", "petrified_oak_slab", "player_head",
		"enchanted_book", "written_book", "filled_map", "potion", "splash_potion", "lingering_potion",
		"tipped_arrow", "test_block", "test_instance_block"
	);

	private static final Set<Item> BUST_ITEMS = Set.of(
		Items.STICK, Items.DIRT, Items.COARSE_DIRT, Items.GRAVEL, Items.ROTTEN_FLESH,
		Items.POISONOUS_POTATO, Items.SPIDER_EYE, Items.COBBLESTONE, Items.COBBLED_DEEPSLATE,
		Items.NETHERRACK, Items.SAND, Items.ANDESITE, Items.DIORITE, Items.GRANITE, Items.TUFF,
		Items.WHEAT_SEEDS, Items.FLINT, Items.BONE, Items.STRING
	);

	private static final Set<String> EPIC_IDS = Set.of(
		"netherite_scrap", "ancient_debris", "totem_of_undying", "shulker_shell", "heart_of_the_sea",
		"trident", "diamond_block", "conduit", "wither_skeleton_skull", "echo_shard",
		"recovery_compass", "end_crystal", "netherite_upgrade_smithing_template", "ominous_trial_key",
		"nautilus_shell", "breeze_rod", "sculk_catalyst", "creaking_heart"
	);

	private static final Set<String> LEGENDARY_IDS = Set.of(
		"nether_star", "beacon", "elytra", "enchanted_golden_apple", "dragon_egg", "dragon_head",
		"mace", "heavy_core"
	);

	private static final Set<String> RARE_IDS = Set.of(
		"golden_apple", "blaze_rod", "name_tag", "saddle", "emerald_block", "lodestone", "ender_eye",
		"dragon_breath", "enchanting_table", "ender_chest", "respawn_anchor", "sponge", "wet_sponge",
		"experience_bottle", "wind_charge", "crossbow", "bundle", "tnt", "crying_obsidian", "obsidian"
	);

	private static final String[] UNCOMMON_KEYWORDS = {
		"iron", "gold", "emerald", "lapis", "redstone", "quartz", "amethyst", "ender_pearl",
		"smithing_template", "banner_pattern", "pottery_sherd", "bell", "chainmail", "horse_armor",
		"ghast_tear", "glow_ink_sac", "prismarine", "enchant", "shield", "bow", "firework"
	};

	private static final Map<Item, Tier> TIER_CACHE = new ConcurrentHashMap<>();

	/** The tier an item belongs to: the higher of our name-based list and its vanilla rarity. */
	public static Tier classify(Item item) {
		return TIER_CACHE.computeIfAbsent(item, GamblingLoot::computeTier);
	}

	private static Tier computeTier(Item item) {
		String id = Registries.ITEM.getId(item).getPath();

		if (BUST_ITEMS.contains(item)) {
			return Tier.BUST;
		}

		Tier byName = Tier.COMMON;
		if (LEGENDARY_IDS.contains(id)
			|| (id.startsWith("netherite_") && !id.equals("netherite_scrap") && !id.contains("smithing_template"))) {
			byName = Tier.LEGENDARY;
		} else if (EPIC_IDS.contains(id)) {
			byName = Tier.EPIC;
		} else if (RARE_IDS.contains(id) || id.contains("diamond") || id.contains("music_disc") || id.contains("spawn_egg")) {
			byName = Tier.RARE;
		} else {
			for (String keyword : UNCOMMON_KEYWORDS) {
				if (id.contains(keyword)) {
					byName = Tier.UNCOMMON;
					break;
				}
			}
		}

		Tier byRarity = switch (item.getDefaultStack().getRarity()) {
			case COMMON -> Tier.COMMON;
			case UNCOMMON -> Tier.UNCOMMON;
			case RARE -> Tier.RARE;
			case EPIC -> Tier.EPIC;
		};

		return byName.ordinal() >= byRarity.ordinal() ? byName : byRarity;
	}

	// ---------------------------------------------------------------------------------
	// Categories and search (used by the prize picker)
	// ---------------------------------------------------------------------------------

	public enum Category {
		BLOCKS("Blocks", Items.GRASS_BLOCK),
		TOOLS("Tools", Items.IRON_PICKAXE),
		COMBAT("Combat", Items.IRON_SWORD),
		FOOD("Food", Items.COOKED_BEEF),
		OTHER("Other", Items.ENDER_PEARL);

		public final String label;
		public final Item icon;

		Category(String label, Item icon) {
			this.label = label;
			this.icon = icon;
		}
	}

	private static final Set<String> COMBAT_IDS = Set.of(
		"bow", "crossbow", "trident", "mace", "shield", "totem_of_undying", "elytra",
		"arrow", "spectral_arrow", "wind_charge", "fire_charge"
	);
	private static final Set<String> TOOL_IDS = Set.of(
		"shears", "fishing_rod", "flint_and_steel", "compass", "clock", "brush", "spyglass", "lead",
		"carrot_on_a_stick", "warped_fungus_on_a_stick", "recovery_compass"
	);

	private static final Map<Item, Category> CATEGORY_CACHE = new ConcurrentHashMap<>();
	private static final Map<Item, String> NAME_CACHE = new ConcurrentHashMap<>();

	public static Category category(Item item) {
		return CATEGORY_CACHE.computeIfAbsent(item, GamblingLoot::computeCategory);
	}

	private static Category computeCategory(Item item) {
		String id = Registries.ITEM.getId(item).getPath();
		if (id.endsWith("sword") || id.endsWith("helmet") || id.endsWith("chestplate")
			|| id.endsWith("leggings") || id.endsWith("boots") || COMBAT_IDS.contains(id)) {
			return Category.COMBAT;
		}
		if (id.endsWith("axe") || id.endsWith("shovel") || id.endsWith("hoe")
			|| id.contains("bucket") || TOOL_IDS.contains(id)) {
			return Category.TOOLS;
		}
		if (item.getDefaultStack().contains(DataComponentTypes.FOOD)) {
			return Category.FOOD;
		}
		if (item instanceof BlockItem) {
			return Category.BLOCKS;
		}
		return Category.OTHER;
	}

	/** Lower-case English display name, e.g. "diamond sword". */
	public static String displayName(Item item) {
		return NAME_CACHE.computeIfAbsent(item, i -> i.getName().getString().toLowerCase(Locale.ROOT));
	}

	/** True if every word of the query appears in the item's id or display name. */
	public static boolean matchesSearch(Item item, String query) {
		if (query == null) {
			return true;
		}
		String trimmed = query.toLowerCase(Locale.ROOT).trim();
		if (trimmed.isEmpty()) {
			return true;
		}
		String haystack = Registries.ITEM.getId(item).getPath().replace('_', ' ') + " " + displayName(item);
		for (String word : trimmed.split("\\s+")) {
			if (!haystack.contains(word)) {
				return false;
			}
		}
		return true;
	}

	// ---------------------------------------------------------------------------------
	// Prize pools (every registered item, built once on first use)
	// ---------------------------------------------------------------------------------

	private static Map<Tier, List<Item>> pools;

	private static synchronized Map<Tier, List<Item>> pools(FeatureSet enabledFeatures) {
		if (pools == null) {
			Map<Tier, List<Item>> built = new EnumMap<>(Tier.class);
			for (Tier tier : Tier.values()) {
				built.put(tier, new ArrayList<>());
			}
			for (Item item : Registries.ITEM) {
				String id = Registries.ITEM.getId(item).getPath();
				if (EXCLUDED_IDS.contains(id) || id.startsWith("infested_") || id.startsWith("test_")) {
					continue;
				}
				if (!item.isEnabled(enabledFeatures)) {
					continue;
				}
				built.get(classify(item)).add(item);
			}
			for (List<Item> list : built.values()) {
				list.sort((a, b) -> Registries.ITEM.getId(a).toString().compareTo(Registries.ITEM.getId(b).toString()));
			}
			pools = built;
		}
		return pools;
	}

	public static List<Item> pool(Tier tier, FeatureSet enabledFeatures) {
		return Collections.unmodifiableList(pools(enabledFeatures).get(tier));
	}

	public static int poolSize(Tier tier, FeatureSet enabledFeatures) {
		return pools(enabledFeatures).get(tier).size();
	}

	/** True if this item is allowed to be a prize (so it can be chosen as a target). */
	public static boolean isPrize(Item item, FeatureSet enabledFeatures) {
		return pools(enabledFeatures).get(classify(item)).contains(item);
	}

	// ---------------------------------------------------------------------------------
	// Wager value, odds and rolling
	// ---------------------------------------------------------------------------------

	/** Total value of everything in the wager area. The same item in several slots is merged first. */
	public static double wagerValue(Inventory wager) {
		Map<Item, Integer> totals = new HashMap<>();
		for (int i = 0; i < wager.size(); i++) {
			ItemStack stack = wager.getStack(i);
			if (!stack.isEmpty()) {
				totals.merge(stack.getItem(), stack.getCount(), Integer::sum);
			}
		}
		double value = 0.0;
		for (Map.Entry<Item, Integer> entry : totals.entrySet()) {
			value += tierValue(classify(entry.getKey())) * Math.pow(entry.getValue(), STACK_EXPONENT);
		}
		return value;
	}

	public static int itemCount(Inventory wager) {
		int count = 0;
		for (int i = 0; i < wager.size(); i++) {
			count += wager.getStack(i).getCount();
		}
		return count;
	}

	/** Target mode: chance (0..1) to win the chosen prize. */
	public static double winChance(Tier target, double wagerValue, double playerLuck) {
		double ratio = wagerValue / tierValue(target) * (1.0 + 0.1 * Math.max(0.0, playerLuck));
		return tierCap(target) * ratio / (ratio + HALF_RATIO);
	}

	/** Random mode: continuous luck level 0..MAX_LEVEL from the wager value. */
	public static double luckLevel(double wagerValue) {
		return MAX_LEVEL * wagerValue / (wagerValue + LEVEL_HALF_VALUE);
	}

	public static double luckMultiplier(double level, double playerLuck) {
		return 1.0 + LUCK_PER_LEVEL * level + LUCK_PER_ATTRIBUTE * Math.max(0.0, playerLuck);
	}

	/** Random mode: probability (0..1) of each tier, indexed by Tier.ordinal(). */
	public static double[] odds(double level, double playerLuck) {
		double mult = luckMultiplier(level, playerLuck);
		Tier[] tiers = Tier.values();
		double[] weights = new double[tiers.length];
		double total = 0.0;
		for (int i = 0; i < tiers.length; i++) {
			weights[i] = tiers[i].baseWeight * Math.pow(mult, i);
			total += weights[i];
		}
		for (int i = 0; i < weights.length; i++) {
			weights[i] /= total;
		}
		return weights;
	}

	public static ItemStack stackOf(Item item, Tier tier, Random random) {
		int max = Math.max(1, Math.min(countCap(tier), item.getMaxCount()));
		return new ItemStack(item, 1 + random.nextInt(max));
	}

	/** A random item of the given tier (falls back to lower tiers if a tier is empty). */
	public static Result randomFromTier(Tier tier, Random random, FeatureSet enabledFeatures) {
		Tier[] tiers = Tier.values();
		Map<Tier, List<Item>> allPools = pools(enabledFeatures);
		int idx = tier.ordinal();
		while (idx > 0 && allPools.get(tiers[idx]).isEmpty()) {
			idx--;
		}
		Tier chosen = tiers[idx];
		List<Item> pool = allPools.get(chosen);
		Item item = pool.get(random.nextInt(pool.size()));
		return new Result(chosen, stackOf(item, chosen, random));
	}

	/** Random mode roll. */
	public static Result roll(Random random, double level, double playerLuck, FeatureSet enabledFeatures) {
		Tier[] tiers = Tier.values();
		double[] odds = odds(level, playerLuck);

		double pick = random.nextDouble();
		Tier chosen = tiers[tiers.length - 1];
		for (int i = 0; i < tiers.length; i++) {
			pick -= odds[i];
			if (pick < 0.0) {
				chosen = tiers[i];
				break;
			}
		}
		return randomFromTier(chosen, random, enabledFeatures);
	}
}
