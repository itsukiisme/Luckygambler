# Lucky Gambler (Fabric, Minecraft 1.21.11)

Type **/gamble** to open the gambling screen. It is a normal chest-style screen, so a vanilla client works (no client install needed).

## The screen
- **Top row: chance indicator.** A coloured bar plus the exact win chance (red = low, lime = high).
- **Left: wager area.** Put ANY items in. Stack as many as you like. Rarer items are worth much more.
- **Right column:**
  - Compass / prize slot: click to browse every item in the game, or click it while holding an item
    to choose that item. Right-click clears it (random prize).
  - **Finding items fast:** in the browser, click the name tag to type a name in chat
    (or use `/gamble search diamond sword`), filter by tier or category (Blocks, Tools, Combat, Food, Other),
    switch sorting (rarest first / A to Z), and shift-click the arrows to jump 5 pages.
  - GAMBLE button.
  - Wager value, "take everything back" hopper, and a help book.
- Closing the screen returns your items.

## How the odds work
- Every item has a tier: Bust, Common, Uncommon, Rare, Epic, Legendary.
- Wager value = items x tier value. Stacking the same item has diminishing returns (count^0.75).
- **Chosen prize:** chance = tierCap x r / (r + 1.5), where r = wager value / prize value.
  The cap is the highest chance you can ever get, so stacking can never make it too high:

| Prize tier | Max chance |
|---|---|
| Bust | 90% |
| Common | 85% |
| Uncommon | 70% |
| Rare | 50% |
| Epic | 32% |
| Legendary | 18% |

- A miss loses your wager. Only an 8% chance of a small consolation prize (3 tiers below the one you wanted); otherwise you get nothing.
- **No prize chosen:** a random prize, and a bigger wager makes rare tiers likelier.
- Epic and Legendary wins are announced to the whole server.
- `/gamble odds` shows random-prize odds by luck level.

## Tweaking (all in `GamblingLoot.java`)
`tierValue`, `tierCap`, `countCap`, `STACK_EXPONENT`, `HALF_RATIO`, and the item lists
(`EXCLUDED_IDS`, `BUST_ITEMS`, `EPIC_IDS`, `LEGENDARY_IDS`, `RARE_IDS`, `UNCOMMON_KEYWORDS`).

## Building
Pushing to `main` builds the jar with GitHub Actions. Get it from the Releases page or the `dist` folder.
