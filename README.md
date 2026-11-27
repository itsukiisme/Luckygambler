# Lucky Gambler (Fabric, Minecraft 1.21.11)

Hold any item and type **/gamble** to put **1 of it** in and gamble for **any item in the game**.

## Commands
- `/gamble` - gamble 1 of the item in your main hand.
- `/gamble odds` - show your odds for every wager level.

## How it plays
- The item you gamble sets your **luck** (Common -> Legendary). Rarer item = much better odds.
- Prizes are **every item in the game** (vanilla and other mods), sorted automatically into tiers:
  **Bust, Common, Uncommon, Rare, Epic, Legendary**. The rarer the tier, the tinier its base chance.
- Rarer prizes also come in smaller amounts (Legendary is always 1).
- Epic and Legendary wins are announced to the whole server.
- A Potion of Luck (Luck attribute) adds a little extra luck on top.
- Technical items (command blocks, barrier, bedrock, spawners, etc.) can't be won.

## Rough odds (no Luck potion)
| Item gambled | Bust | Common | Uncommon | Rare | Epic | Legendary |
|---|---|---|---|---|---|---|
| Common (dirt, etc.) | 40% | 35% | 17% | 6% | 1.8% | 0.2% |
| Uncommon (iron ingot) | 16.8% | 28% | 25.8% | 17.3% | 9.9% | 2.1% |
| Rare (diamond) | 7.3% | 17.9% | 24.3% | 24% | 20.2% | 6.3% |
| Epic (totem) | 3.4% | 11% | 19.7% | 25.7% | 28.5% | 11.7% |
| Legendary (netherite ingot) | 1.7% | 6.8% | 15.2% | 24.7% | 34.1% | 17.4% |

## Tweaking (all in `GamblingLoot.java`)
- `Tier` base weights: how rare each prize tier is.
- `LUCK_PER_LEVEL`: how much each rarity level boosts luck.
- `EXCLUDED_IDS`, `BUST_ITEMS`, `EPIC_IDS`, `LEGENDARY_IDS`, `RARE_IDS`, `UNCOMMON_KEYWORDS`: which items land in which tier.
  Anything not listed is Common, or whatever its vanilla rarity says if that is higher.

## Building
1. Install JDK 21.
2. Add the Gradle wrapper (copy `gradlew`, `gradlew.bat`, and `gradle/` from the
   [Fabric example mod](https://github.com/FabricMC/fabric-example-mod), or run `gradle wrapper`).
3. Check `gradle.properties` against https://fabricmc.net/develop for the exact 1.21.11 versions.
4. Run `./gradlew build`. The jar is in `build/libs/`. Drop it in your `mods` folder with Fabric API.

No installs needed? Push this folder to a GitHub repo: the included workflow
(`.github/workflows/build.yml`) builds the jar and attaches it under Actions > the run > Artifacts.
