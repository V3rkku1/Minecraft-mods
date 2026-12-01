# Lucky Token (Fabric 1.20.1)

**Download:** latest jar on the [Releases page](../../releases) (built automatically on every push). Needs Fabric API. Install on the server and on clients (clients without it still get the shop, just without the search box).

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
`./gradlew build` produces `build/libs/luckytoken-1.0.0.jar`.

# ProjectE + Circle Alchemy

Folder `projecte/`. A fork of [ProjectEF](https://github.com/wchiway/ProjectEF) (the MIT Fabric port of [ProjectE](https://github.com/sinkillerj/ProjectE)) for **Fabric 1.21.1**, with all its items, armor, tools and EMC unchanged, plus Circle Alchemy (Fullmetal Alchemist style). Needs Fabric API. Install on the server and every client. The jar is attached to every release; build locally with `cd projecte && ./gradlew build`.

- **Chalk** (calcite + bone meal, 32 uses): right click the top of a block to draw a 3x3 **Transmutation Circle**.
- **Transmute:** drop items on the circle, hold what you want, right click the circle. Equal exchange uses ProjectE **EMC** values. Leftover EMC goes to your ProjectE EMC. At most one stack is made at a time.
- **Clap alchemy** (after 25 transmutations): **Z** raises a wall, sneak + Z digs a pit, Z looking down lifts you on a pillar (ores and other valuable ground become cobblestone).
- **Combat alchemy:** **B** stone spikes (the ground cracks just before each one erupts), **N** arm blade (exists only in your hand: it vanishes when dropped, put in a container or switched away), **J** spark blast: a spark runs to where you look, a red ring shows the blast area for about a second, then it explodes (hurts mobs, never breaks blocks). Step out of the ring to dodge. Keys can be changed in Controls (ProjectE section).
- **Effects:** alchemy lightning and warning rings are real glowing 3D shapes, with their own sounds (clap, circle hum, crackle, spike, fuse, blast; subtitles included). The sounds are made by `projecte/scripts/gen_alchemy_sounds.py`.
- **Crimson Stone:** a diamond on a circle with 8+ mobs nearby. Doubles circle value, halves cooldowns, removes hunger cost. 100 uses; a charge is only used when a transmutation succeeds.

| Circle | Transmute | Clap wall |
|---|---|---|
| ![](screenshots/alchemy/1_circle_with_items.png) | ![](screenshots/alchemy/2_transmute_lightning.png) | ![](screenshots/alchemy/4_clap_wall.png) |
| **Spikes** | **Arm blade** | **Spark blast** |
| ![](screenshots/alchemy/5a_spikes_warning.png) | ![](screenshots/alchemy/6_arm_blade.png) | ![](screenshots/alchemy/7a_spark_warning.png) |

Tests: `./gradlew test` (equal-exchange math), `./gradlew runGametest` (17 in-game tests on a headless server; CI runs them before every release), `xvfb-run ./gradlew runShowcase` (plays every feature in a real client and saves the screenshots above to `build/showcase/screenshots`).
