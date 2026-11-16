# Lucky Token (Fabric 1.20.1)

**Download:** latest jar on the [Releases page](../../releases) (built automatically on every push). Needs Fabric API. Install on the server and on clients (clients without it still get the shop, just without the search box).

![Lucky Token](screenshots/token.png)

| Finding a token | Celebration |
|---|---|
| ![](screenshots/find_popup.png) | ![](screenshots/find_celebration.png) |

| Shop | Search |
|---|---|
| ![](screenshots/shop.png) | ![](screenshots/shop_search.png) |

## How it works
- The first time you open a **loot chest** (dungeon, village, shipwreck...) or a **chest another player placed**, you get a 1 in 137000 roll for a **Lucky Token**. Each chest rolls once per player. Your own placed chests never count, so break-and-replace farming does nothing.
- On find: the token pops up on screen like a totem, then 3 seconds of a golden light beam and gold fireworks around you (visual only, no damage), a title, a sound, and a server-wide message.
- Right click the token to open the shop: every item from the creative tabs (potions and enchanted books included), with categories, pages and a search box.
  - Left click = 1, right click = 10, shift click = full stack.
  - Taking 16 or more at once asks for a second click to confirm.
  - The token has 64 credits and disappears when they run out.

## Config (`config/luckytoken.json`)
| Key | Default | Meaning |
|---|---|---|
| `odds` | 137000 | 1 in N chance per eligible chest |
| `credits` | 64 | items per token |
| `confirmAbove` | 16 | purchases this big need a second click |
| `bannedItems` | bedrock, barrier, ... | item ids hidden from the shop |

Restart the server after editing.

## Build
`./gradlew build` produces `build/libs/luckytoken-1.0.0.jar`.
