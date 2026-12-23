---
parent: manual
position: 1
---

# Recipe Search

- Each recipe is named by what comes out. Under it, small, is what goes in. In a list of what makes one item it is the other way around. Time, power and the tier are at the right.

## Drop a Wire to Search

- Drag a wire from any slot and let go on empty board: Recipe Search opens, showing only recipes that use (or make) that item.
- Pick a recipe and the machine comes in already wired.
- Hold **Shift** while picking to balance the new machine too.
- The first row, **Take from Outside** for an input or **Send Out** for an output, adds a source or drain tile instead: the item comes from, or goes to, outside the page.
- Hold **Ctrl** when you let go to get the small popup instead (junction, drain or void).
- Or right-click a slot and choose **Find What Makes This**, **Find What Uses This**, **Take from Outside** or **Send Out**.

## Your Modules and Templates

- When one of your modules makes what you look for, it is listed above the recipes with a purple edge. Below it come ready-made lines from **Templates** that make it.
- A click puts the module on the board, wired like a recipe would be. A template becomes a module of your own first, listed in the **Modules** tab.
- From an output's wire you get the modules that use the item.

## What You Can Build Now

- Set **My tier** in the title bar, like MV: recipes you can build come first. The rest go to the bottom under **Later**, greyed, with what is missing: "needs HV power" or "needs Toluene, from HV". You can still add them.
- **Any** lists everything alike again. Each world keeps its own tier.
- It looks at power and ingredients, not at the multiblocks you have built or the quests you have done.

## Hearted Recipes First

- A recipe you gave the heart in EMI ("Set as default recipe") is listed first when you search for what it makes, drop a wire that fits it, or use Switch Recipe.

## Machine Tabs

- The tabs under the search box show one recipe type each, with how many recipes matched.

## One Row per Choice

- Recipes that differ only in something added, like Fertilizer in the Greenhouse, the coolant in a Cutter or the gas in a blast furnace, are one row. Each choice is a button with its time: put the mouse on one to see what it takes and gives, click it to add it. It is the same in Switch Recipe and Show All.
- When the choice does not change the time, like Copper Ingot or Copper Dust for Bronze, the buttons stand among the ingredients, before the arrow.

## All Recipes of a Machine

- Type a machine's name, like `greenhouse`, and press **Show All** on its row: every recipe it has, over the whole board, with pictures of what goes in and what comes out. Things it needs but does not use up, like a sapling or a circuit, are there too.
- A click adds that recipe. **Shift+click** adds it and stays, to pick more; their cards go under each other.
- The box at the top right narrows the list with the same words as recipe search. **R** / **U** look up the item under the mouse, and **Esc** goes back to the search.

## Water Makers

- The Water Collector (80 mB/s on average), Aqueous Accumulator (5,000 mB/s) and Infinite Water Cover (16,000 mB/s) are listed too, by name or when you drop a wire that needs Water.

## One Row per Material Family

- A recipe that repeats for every material, like Crushed Ore + Water → Purified Ore, shows as one row with an orange edge: "Crushed Ore → Purified Ore".
- Click it to list the materials, type one to narrow the list, then pick. **Back** or **Esc** returns to the results.
- The first row there, **Any material**, adds a card without a material: "Ore Washer (any Crushed Ore)". Wire a real item into it, like Crushed Gold Ore, and it becomes that recipe; the cards wired after it follow.
- Typing the material in the first place (`crushed iron`) gives its recipe directly.

## Switch Recipe: Product First

- Switch Recipe on a card lists what its machine can make. Click a product, like Benzene, to see every recipe of that machine that gives it: hearted ones first, then the fastest.
- Each row says how much one machine makes at the card's tier and what a unit costs in power ("87.5 mB/s · 0.73 EU/mB"). **Back** or **Esc** returns to the products.

## Search Prefixes

- Input: `in:iron`, `input:steam`, or `>iron`.
- Output: `out:steel`, `output:oxygen`, or `<steel`.
- Both: `in:iron out:steel`.
- AND: space or '&' (`pyrolyse oil` needs both words).
- OR: '|' (`oil | creosote`).
- NOT: '!' (`!in:water`, `pyrolyse !charcoal`).
- Mod: `@gtceu` or `@minecraft`.
- Tag: `#forge:logs` or `in:#forge:dusts`.
- Machine: `**pyrolyse_oven**` or `m:macerator`.
- Exact words: `"sulfuric acid"`.

## Pausing the Game

- The **⏸** / **▶** button in the bottom-right corner sets whether singleplayer pauses while the board is open.
