# Lucky Token (Fabric 1.20.1)

Turn token finding off with `/gamerule luckyTokens false` (or in Create World → More → Game Rules → Drops).

**Download:** latest jar on the [Releases page](../../releases) (built automatically on every push). Needs Fabric API. Install on the server and on clients (clients without it still get the shop, just without the search box).

**All in one:** `my-mods-all-in-one-1.0.0.jar` contains every mod below in a single jar (still needs Fabric API). Use either it or the separate jars, not both.

All items from these mods (Lucky Tokens, Wave Orb, Grapple Gear, Gas Canister, Grapple Blade, guns and knife) are in the **My Mods** tab of the creative inventory.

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

# Chest Randomizer (Fabric 1.20.1)

Separate mod in `chest-randomizer/`. Structure loot is replaced with random items the first time it is generated (opened, broken or pulled by a hopper): chests, barrels, chest minecarts, dispensers, shulker boxes and suspicious sand/gravel. Mob loot-table drops, fishing catches and blocks a player mines are randomized too (drops with NBT, like filled shulker boxes, are kept). Turn loot randomizing off with `/gamerule randomLoot false` (or in Create World → More → Game Rules → Drops). Optional: `/gamerule randomCrafting true` makes every crafting, furnace (incl. smoker/blast furnace) and smithing recipe give a random item (same recipe = same item in that world). Stack size kept, capped at the new item's max. Your own containers are never touched. Server-side only; needs Fabric API. Jar is attached to the same releases as `chest-randomizer-*.jar`.

# UPnP LAN (Fabric 1.20.1, client)

Separate mod in `upnp-lan/`. Install it on the host's client (needs Fabric API; friends don't need it). Press **Open to LAN**: the mod asks your router (UPnP) to open the port and puts the address friends can join with in chat (click to copy). The port is closed again when you leave the world or the game exits. It is opened with a 10-minute lease that the game keeps renewing, so even if the game is force-closed the router closes it within 10 minutes (except on routers that only support permanent forwards; the mod warns you then).

If it fails: turn on UPnP in your router settings, or forward the TCP port shown manually. If the mod says your address is private, your internet provider shares one public IP between customers (CGNAT) and friends can't connect directly; use a tunnel like playit.gg or a VPN like ZeroTier instead.

Anyone who has the address can join while the world is open, so only share it with friends.

# Energy Wave (Fabric 1.20.1)

Separate mod in `energy-wave/`. Install it on the server/host and every client (needs Fabric API). Adds the **Wave Orb** (Combat tab, or craft: lapis blocks in the corners, diamonds on the sides, TNT in the middle). Hold right click: for 2 seconds a glowing blue energy ball charges between your hands (blue flames get pulled in, the hum rises). Keep holding and it fires a solid glowing beam, white core and blue glow, that shoots forward and follows where you look for up to 5 seconds. Mobs in the beam get hurt and pushed away, and where it hits blocks it keeps exploding, digging through the terrain. Let go to end it with one huge blast (flash, shockwave ring, boom). Blasts close to you are weaker so you don't blow yourself up. 3-second cooldown. Letting go before the charge is full cancels it. Sounds are generated by `energy-wave/sounds.py` (numpy + ffmpeg).

# Grapple Gear (Fabric 1.20.1)

Separate mod in `grapple-gear/`. Install it on the server/host and every client (needs Fabric API). Adds **Grapple Gear** (Combat tab, or craft: iron ingots in the corners and bottom middle, string top middle, leather on the sides, crossbow in the center). Wear it in the chest slot (protects like an iron chestplate).

- **Z** fires the left hook, **X** the right hook, at what you're looking at (up to 48 blocks). Each hook works like a real rope: hold the key to reel in, and your sideways momentum is kept so you swing in arcs around the anchor. Let go to release. Out of gas, the rope still holds but stops reeling. Both keys can be changed in Controls.
- Wearing it shows a 3D rig on your body: gas canisters and hook launchers on the hips, a belt and a back tank with hoses. Hooks fly out on real wires and bite into the block with a clank.
- **Gas:** reeling burns gas (white puffs from your hips), standing on the ground slowly refills it (about 10 seconds for a full tank). A small bar under the crosshair shows it when not full. **Space in mid-air** fires a gas boost where you look (costs a chunk of gas; the bar turns red when there isn't enough).
- Custom sounds: hook fire, clank, winch whir while reeling, gas hiss, and rushing wind that gets louder the faster you go. Your view widens at high speed. Sounds are generated by `grapple-gear/sounds.py` (numpy + ffmpeg).
- Steer with WASD while on a rope. Let go mid-flight to fling yourself with your momentum.
- No fall damage while hooked; a fall counts only from where you let go.
- **Gas Canister** (craft: iron ingot + gunpowder + glass bottle, makes 2; stacks to 16): right click while wearing the gear to refill your gas instantly, even mid-air.
- **Grapple Blade** (craft: iron nugget on top of an iron ingot on top of a stick): a light sword that swings faster than an iron sword with the same damage, but wears out faster (180 uses). In the main hand it hits harder the faster you're moving, up to +10 damage when you swing in at full speed.
- **Two swords:** hold a sword in your off hand too. Every hit adds half the off-hand sword's damage, both arms swing, and both swords wear down.
- Everyone sees each other's wires. On a dedicated server, set `allow-flight=true` in `server.properties`, or long swings can get players kicked for "flying".

# Firearms (Fabric 1.20.1)

Separate mod in `firearms/`. Install it on the server/host and every client (needs Fabric API). Items are in the My Mods and Combat tabs.

- **Heavy Pistol (.50):** semi-auto, 7 rounds, 16 damage. Craft: `III` / ` GI` (iron ingots, gunpowder).
- **AK Rifle:** full-auto at 600 rounds/min, 30 rounds, 8 damage. Craft: `III` / `PGI` / `P  ` (iron, gunpowder, planks).
- **Butterfly Knife:** 8 damage, quick stabs. Flips open when you pull it out; **G** twirls it (inspect). Craft: iron ingot over two iron nuggets.

Controls with a gun: **left click** fires, **hold right click** aims down the sights (zoom, no crosshair, tighter spread, less recoil), **R** reloads. Keys can be changed in Controls. Headshots do double damage; damage drops to half at long range. Bullets break glass and glass panes, nothing else. Unlimited reserve ammo, so you only reload.

First person shows your own arms (right hand on the grip, left hand supporting; during a reload the left hand pulls the magazine, brings the new one up and racks the slide/bolt), the gun lowered while sprinting (aiming or shooting stops a sprint), the gun moving between hip and sights, recoil kick, muzzle flash, the pistol slide cycling (and locking back when empty), and a reload animation where the magazine drops out and a new one is pushed in before the slide/bolt is racked. Other players see you aim with both arms, hear the shots and see muzzle smoke.

Models and textures are generated by `firearms/models.py`, sounds by `firearms/sounds.py`.
