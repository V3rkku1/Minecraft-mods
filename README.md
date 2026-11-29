# Lucky Token (Fabric 1.20.1)

**Download:** jar on the [Releases page](../../releases) (built on every push; only the newest build is kept). Needs Fabric API. Install on the server and on clients (clients without it still get the shop, just without the search box).

![Lucky Token](screenshots/token.png)

**When found:**

![](screenshots/find_banner.png)

**Mythic token (1 in 1,000,000):**

![](screenshots/mythic_found.png)

**Someone else finds one / `/luckystats`:**

![](screenshots/other_found_and_stats.png)

| Shop | Search |
|---|---|
| ![](screenshots/shop.png) | ![](screenshots/shop_search.png) |

## How it works
- Opening **any chest, barrel, shulker box or chest minecart** (loot or crafted) gives a 1 in 137000 roll for a **Lucky Token**. The same chest rolls again for you only after 50 seconds, so spam-clicking does nothing. Admins can set `countAllChests` to `false` so only loot containers and ones placed by another player count.
- Even rarer: a 1 in 1,000,000 **Mythic Lucky Token** (purple, 128 credits, longer purple celebration).
- On find: a "YOU FOUND / LUCKY SHOP ACCESS" banner with the medallion zooms in for 5 seconds, plus 3 seconds of a golden light beam and gold fireworks around you (visual only, no damage), custom fanfare sound, and a server-wide message. Every other player with the mod sees a small "<NAME> FOUND" banner at the top of their screen.
- `/luckystats [player]` shows how many rolls you've had, your total chance so far, and tokens found.
- Right click the token to open the shop: every item from the creative tabs (potions and enchanted books included), with categories, pages and a search box.
  - Left click = 1, right click = 10, shift click = full stack.
  - Taking 16 or more at once asks for a second click to confirm.
  - The token has 64 credits and disappears when they run out.

## Config (`config/luckytoken.json`)
| Key | Default | Meaning |
|---|---|---|
| `odds` | 137000 | 1 in N chance per eligible chest |
| `credits` | 64 | items per token |
| `mythicOdds` | 1000000 | 1 in N chance for a Mythic token (rolled first) |
| `mythicCredits` | 128 | items per Mythic token |
| `chestCooldownSeconds` | 50 | seconds before the same chest can roll again for you |
| `countAllChests` | true | every chest counts; `false` = only loot chests and chests placed by another player |
| `confirmAbove` | 16 | purchases this big need a second click |
| `bannedItems` | bedrock, barrier, ... | item ids hidden from the shop |

Restart the server after editing.

## Build
`./gradlew build` produces `build/libs/luckytoken-1.0.0.jar` and `originextension/build/libs/origin-extension-1.0.0.jar`.

# Origin Extension (Origins addon, Fabric 1.20.1)

## Fat People
Jar: `origin-extension-1.0.0.jar` on the same Releases page. Needs Fabric API, [Origins](https://modrinth.com/mod/origins) and [Pehkui](https://modrinth.com/mod/pehkui).

- **Belly Slam** (primary ability key, default `G`): blasts a crater at your feet. Costs 30 stamina, 10 s cooldown.
- **Wide Body**: twice as wide (Pehkui width 2), so you cannot fit through a one-block door.
- **Heavy**: 15% slower walking.
- **Always Hungry**: 3x hunger from everything, plus idle hunger drain (one food bar per ~7 min standing still).
- **Heavy Landing**: every landing breaks the 2 blocks under you and blasts a small crater. Sneak to land softly. Bedrock and other wither-proof blocks are safe.
- **Stamina bar**: sprinting drains it in 5 s, refills in ~15 s. Below 25 you cannot sprint. At 0 you pant and get Slowness II.

## Short People (second origin, same jar)
- **Short**: half height (Pehkui height 0.5), fits through 1-block gaps.
- **Tiny Tantrum** (primary ability key, default `G`): hop, scream like an angry goat (high pitch) and knock everyone nearby flying. Breaks no blocks. 10 s cooldown.
- **Black Out** (secondary ability key): blindness + nausea, then 2 s later you wake up at a random spot within 200 blocks. 1 min cooldown.
- **Needs Booze**: booze meter empties in 5 min. Below 25 you get nausea, at 0 you take damage every 2 s. Respawn refills it to 50.
- **Beer** item: shapeless craft of 2 wheat + sugar + glass bottle. Drink = +40 booze, gives the bottle back. Also in the Food & Drinks creative tab.

Test: `/origin set @s origins:origin originextension:short_people`

## Disability origins
Each origin's powers are listed in the in-game origin picker. Summary:

| Origin | Ability key | Perks | Drawbacks |
|---|---|---|---|
| Blind | Echolocation: mobs within 24 blocks glow 5 s | Sneak = block outlines (Cane Sense), immune to Blindness/Darkness, mobs within 8 blocks glow faintly | Fog (~12 blocks), sign text and held maps hidden |
| Deaf | none | Sculk particles where sounds play, full knockback immunity, trades 10% cheaper, permanent Night Vision | Hears nothing |
| Wheelchair User | Wheelie Boost dash | +30% speed on ground, rolls up 1-block steps, +2 damage, knockback resistance | Half jump height, cannot climb ladders/vines |
| Prosthetic Arm | Swap tool: Drill (Haste II) / Blade (+3 dmg) / Grapple. Secondary key = grapple pull | Keeps hotbar slot 1 on death. Prosthetic Arm item in slot 1 = upgrades (see below) | Offhand items drop, 5 s overheat after a swap |
| Blade Runner | none | +50% jump, +20% sprint speed, half fall damage | Slow in water, slower on soul sand/soil and mud |
| Autistic | none | Pickaxe in hand = ores within 6 blocks outlined, +1.5 reach, same block mined in a row = stacking Haste | >8 mobs within 8 blocks = Slowness + Nausea, unless wearing Headphones |
| ADHD | Hyperfocus: Strength II + Haste II + Speed for 20 s | Sprinting costs no hunger | 10 s Slowness II after, 2 min cooldown |
| Chronic Illness | none | Good potions last 2x, food heals 50% more, sleeping refills spoons, riding or standing still refills slowly, Spoon Snack +4 | 12-spoon bar drained by sprinting, mining, fighting. 0 spoons = Weakness + Slowness |
| Nonverbal | none | No vibrations (sculk/Warden ignore you), right click wild wolf/cat = tamed, allays follow you, +50% damage to mobs not targeting you | Cannot ring bells or use goat horns |
| Guide Dog Partner | none | Strong tamed Guide Dog (40 HP, 6 dmg), new one 2 min after it dies, dog glows and growls near hostiles | Light fog, Slowness I without the dog nearby |

Prosthetic upgrades (keep the arm in hotbar slot 1):
| Arm | How to get | Bonus |
|---|---|---|
| Iron Prosthetic Arm | craft: 2 iron ingots + redstone (diagonal) | +1 blade damage, +2 armor, grapple 32 blocks |
| Diamond Prosthetic Arm | smithing table: redstone block + iron arm + diamond | +2 blade damage, +4 armor, Drill Haste III |
| Netherite Prosthetic Arm | smithing table: netherite upgrade template + diamond arm + netherite ingot | +3 blade damage, +6 armor, fireproof |

Advancements (tab "Origin Extension"): **Adapted** (use origin abilities 100 times), **Pack Leader** (keep your Guide Dog alive 10 in-game days).

Items: **Headphones** (iron + wool, wear on head), **Cane** (sticks, right click = mobs within 16 blocks glow, 2 s cooldown), **Spoon Snack** (bread + honey bottle, makes 4), **Beer**.

**Random Disability** origin: pick it and you become one of the 10 disability origins at random.

Test: `/origin set @s origins:origin originextension:blind` (ids: `random_disability`, `blind`, `deaf`, `wheelchair`, `prosthetic_arm`, `blade_runner`, `autistic`, `adhd`, `chronic_illness`, `nonverbal`, `guide_dog`, `narcoleptic`, `fat_people`, `short_people`)

## Narcoleptic
- **Sleep Attacks**: every minute, 25% chance to fall asleep for 5 s (blind, cannot move or mine).
- **Power Nap** (primary ability key): nap 3 s, get Regeneration III. 1 min cooldown.
