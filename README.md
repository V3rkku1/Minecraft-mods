# Minecraft Mods (Fabric 1.20.1)

Thirteen separate Fabric mods for Minecraft 1.20.1. Each one is its own jar; install only the ones you want. All except Key Share need [Fabric API](https://modrinth.com/mod/fabric-api).

## Download

- **Releases page:** [Releases](../../releases). Each push rebuilds only the mods that changed, and their version goes up (`1.0.<build number>`). Older releases are deleted once every jar in them has a newer build, so the newest jar of every mod is always there.
- **Mod Manager:** [V3rkku1/mod-manager](https://github.com/V3rkku1/mod-manager) lists every mod here in its marketplace (Minecraft profile with the Fabric loader) and updates them when a new build comes out.

| Mod | Jar | Install on | Extra requirements |
|---|---|---|---|
| [Lucky Token](#lucky-token) | `luckytoken-*.jar` | server + clients | |
| [Chest Randomizer](#chest-randomizer) | `chest-randomizer-*.jar` | server | |
| [UPnP LAN](#upnp-lan) | `upnp-lan-*.jar` | host's client | |
| [Energy Wave](#energy-wave) | `energy-wave-*.jar` | server + clients | |
| [Grapple Gear](#grapple-gear) | `grapple-gear-*.jar` | server + clients | |
| [Firearms](#firearms) | `firearms-*.jar` | server + clients | |
| [Origin Extension](#origin-extension) | `origin-extension-*.jar` | server + clients | Origins, Pehkui |
| [Money](#money) | `money-*.jar` | server + clients | |
| [Circle Alchemy](#circle-alchemy) | `circle-alchemy-*.jar` | server + clients | |
| [Key Share](#key-share) | `key-share-*.jar` (1.20.1), `key-share-1.21-*.jar` (1.21.1) | client | |
| [Weed Farm](#weed-farm) | `weed-farm-*.jar` | server + clients | |
| [Elemental Bending](#elemental-bending) | `bending-*.jar` (1.20.1), `bending-1.21-*.jar` (1.21.1) | server + clients | |
| [God Bending](#god-bending) | `god-bending-1.21-*.jar` (1.21.1) | server + clients | [Elemental Bending](#elemental-bending) 1.21.1 |
| [Ki Power](#ki-power) | `ki-power-1.21-*.jar` (1.21.1) | server + clients | |
| [Casino](#casino) | `casino-*.jar` | server + clients | [Money](#money) |

Items from Lucky Token, Energy Wave, Grapple Gear, Firearms, Money, Circle Alchemy and Weed Farm are in the **My Mods** tab of the creative inventory. Origin Extension items are in the Tools and Food & Drinks tabs.

## Build

`./gradlew build` builds every mod; each jar lands in `<mod>/build/libs/` (`build/libs/` for Lucky Token). `./gradlew :money:build` builds one.

# Lucky Token

Folder `src/` (the root project). Install on the server and on clients (clients without it still get the shop, just without the search box). Turn token finding off with `/gamerule luckyTokens false` (or in Create World → More → Game Rules → Drops).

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

# Chest Randomizer

Folder `chest-randomizer/`. Structure loot is replaced with random items the first time it is generated (opened, broken or pulled by a hopper): chests, barrels, chest minecarts, dispensers, shulker boxes and suspicious sand/gravel. Mob loot-table drops, fishing catches and blocks a player mines are randomized too (drops with NBT, like filled shulker boxes, are kept). Turn loot randomizing off with `/gamerule randomLoot false` (or in Create World → More → Game Rules → Drops). Optional: `/gamerule randomCrafting true` makes every crafting, furnace (incl. smoker/blast furnace) and smithing recipe give a random item (same recipe = same item in that world). Stack size kept, capped at the new item's max. Your own containers are never touched. Server-side only; needs Fabric API.

# UPnP LAN

Folder `upnp-lan/`. Client only. Install it on the host's client (needs Fabric API; friends don't need it). Press **Open to LAN**: the mod asks your router (UPnP) to open the port and puts the address friends can join with in chat (click to copy). The port is closed again when you leave the world or the game exits. It is opened with a 10-minute lease that the game keeps renewing, so even if the game is force-closed the router closes it within 10 minutes (except on routers that only support permanent forwards; the mod warns you then).

If it fails: turn on UPnP in your router settings, or forward the TCP port shown manually. If the mod says your address is private, your internet provider shares one public IP between customers (CGNAT) and friends can't connect directly; use a tunnel like playit.gg or a VPN like ZeroTier instead.

Anyone who has the address can join while the world is open, so only share it with friends.

# Energy Wave

Folder `energy-wave/`. Install it on the server/host and every client (needs Fabric API). Adds the **Wave Orb** (Combat tab, or craft: lapis blocks in the corners, diamonds on the sides, TNT in the middle). Hold right click: for 2 seconds a glowing blue energy ball charges between your hands (blue flames get pulled in, the hum rises). Keep holding and it fires a solid glowing beam, white core and blue glow, that shoots forward and follows where you look for up to 5 seconds. Mobs in the beam get hurt and pushed away, and where it hits blocks it keeps exploding, digging through the terrain. Let go to end it with one huge blast (flash, shockwave ring, boom). Blasts close to you are weaker so you don't blow yourself up. 3-second cooldown. Letting go before the charge is full cancels it. Sounds are generated by `energy-wave/sounds.py` (numpy + ffmpeg).

# Grapple Gear

Folder `grapple-gear/`. Install it on the server/host and every client (needs Fabric API). Adds **Grapple Gear** (Combat tab, or craft: iron ingots in the corners and bottom middle, string top middle, leather on the sides, crossbow in the center). Wear it in the chest slot (protects like an iron chestplate).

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

# Firearms

Folder `firearms/`. Install it on the server/host and every client (needs Fabric API). Items are in the My Mods and Combat tabs.

- **Heavy Pistol (.50):** semi-auto, 7 rounds, 16 damage. Craft: `III` / ` GI` (iron ingots, gunpowder).
- **AK Rifle:** full-auto at 600 rounds/min, 30 rounds, 8 damage. Craft: `III` / `PGI` / `P  ` (iron, gunpowder, planks).
- **Butterfly Knife:** 8 damage, quick stabs. Flips open when you pull it out; **G** twirls it (inspect). Craft: iron ingot over two iron nuggets.

Controls with a gun: **left click** fires, **hold right click** aims down the sights (zoom, no crosshair, tighter spread, less recoil), **R** reloads. Keys can be changed in Controls. Headshots do double damage; damage drops to half at long range. Bullets break glass and glass panes, nothing else. Unlimited reserve ammo, so you only reload.

First person shows your own arms (right hand on the grip, left hand supporting; during a reload the left hand pulls the magazine, brings the new one up and racks the slide/bolt), the gun lowered while sprinting (aiming or shooting stops a sprint), the gun moving between hip and sights, recoil kick, muzzle flash, the pistol slide cycling (and locking back when empty), and a reload animation where the magazine drops out and a new one is pushed in before the slide/bolt is racked. Other players see you aim with both arms, hear the shots and see muzzle smoke.

Models and textures are generated by `firearms/models.py`, sounds by `firearms/sounds.py`.

# Origin Extension

Folder `originextension/`. Install on the server/host and every client. Needs Fabric API, [Origins](https://modrinth.com/mod/origins) and [Pehkui](https://modrinth.com/mod/pehkui). Adds 14 origins to the Origins picker. Ability keys are the Origins primary (`G`) and secondary keys.

Set an origin directly: `/origin set @s origins:origin originextension:<id>`. Ids: `fat_people`, `short_people`, `narcoleptic`, `random_disability`, `blind`, `deaf`, `wheelchair`, `prosthetic_arm`, `blade_runner`, `autistic`, `adhd`, `chronic_illness`, `nonverbal`, `guide_dog`.

## Fat People
- **Belly Slam** (primary ability key, default `G`): blasts a crater at your feet. Costs 30 stamina, 10 s cooldown.
- **Wide Body**: twice as wide (Pehkui width 2), so you cannot fit through a one-block door.
- **Heavy**: 15% slower walking.
- **Always Hungry**: 3x hunger from everything, plus idle hunger drain (one food bar per ~7 min standing still).
- **Heavy Landing**: every landing breaks the 2 blocks under you and blasts a small crater. Sneak to land softly. Bedrock and other wither-proof blocks are safe.
- **Stamina bar**: sprinting drains it in 5 s, refills in ~15 s. Below 25 you cannot sprint. At 0 you pant and get Slowness II.

## Short People
- **Short**: half height (Pehkui height 0.5), fits through 1-block gaps.
- **Tiny Tantrum** (primary ability key, default `G`): hop, scream like an angry goat (high pitch) and knock everyone nearby flying. Breaks no blocks. 10 s cooldown.
- **Black Out** (secondary ability key): blindness + nausea, then 2 s later you wake up at a random spot within 200 blocks. 1 min cooldown.
- **Needs Booze**: booze meter empties in 5 min. Below 25 you get nausea, at 0 you take damage every 2 s. Respawn refills it to 50.
- **Beer** item: shapeless craft of 2 wheat + sugar + glass bottle. Drink = +40 booze, gives the bottle back. Also in the Food & Drinks creative tab.

## Narcoleptic
- **Sleep Attacks**: every minute, 25% chance to fall asleep for 5 s (blind, cannot move or mine).
- **Power Nap** (primary ability key): nap 3 s, get Regeneration III. 1 min cooldown.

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

**Random Disability:** pick it and you become one of the 10 disability origins at random.

# Money

Folder `money/` (Minecraft 1.20.1) and `money-1.21/` (Minecraft 1.21.1, jar `money-1.21-*.jar`; worlds upgraded from 1.20.1 keep balances and market listings). Install on the server/host and every client (needs Fabric API). An economy like the real world: physical cash, a bank, a player market with sales tax, and a pawn shop. No commands: everything is done in the bank app.

- **Bank button** (phone): top right of your inventory screen. Opens **CraftBank**, a bank app, without any item taking inventory space. The **ATM** item (craft: iron ingots around, glass pane in the middle, redstone bottom middle) opens it too. Tabs:
  - *Account*: gold bank card with your animated balance, cash on you, Deposit all cash, Withdraw (type the amount, paid out in the biggest bills), and your last 30 transactions with dates.
  - *Transfer*: online players with their faces; pick one, type an amount, Send.
  - *Market*: every listing with item icon, seller and price, a search box; select one and Buy (or take back your own). Sell an item by clicking it in your inventory (shown at the bottom of the app) and typing a price (shows what you get after tax).
  - *Pawn*: price list with icons; click a stack in your inventory to see what it is worth and sell it with one click.
  - *Top*: the 10 richest players.
  Every action is checked by the server; the app only asks. Players without the mod on their client get the older chest-screen ATM instead (amounts with -/+ buttons, shift click = x10).
- **Cash:** $1 Coin, $5, $20 and $100 Bills (My Mods tab). Cash is physical: it can be traded, dropped, stolen and is lost on death like any item. Right click cash to put the stack in the bank.
- **Bank:** every player starts with $100. The bank is safe and saved with the world.
- **Market:** max 27 listings each. Buying is paid from your bank. Sellers get the price minus 5% sales tax, even while offline (told on next login). Click your own listing to take it back.
- **Pawn shop:** the server buys ores, gems and ingots (coal $1 ... diamond $40, netherite ingot $700). This is where new money comes from; the sales tax removes money, so prices don't run away.

# Circle Alchemy

Folder `circle-alchemy/`. Install on the server/host and every client (needs Fabric API). Alchemy with equal exchange: you can only make something by giving up the same value.

- **Chalk** (craft: calcite + bone meal; 32 uses): right click the top of a block to draw a 3x3 **Transmutation Circle** around it (needs a flat, empty 3x3 area; breaking any part erases it).
- **Transmute:** drop items anywhere on the circle, hold one of what you want to make, and right click the circle. The items on it turn into as many of the held item as their value pays for (max 64 at once); only what is needed is used up. Every item has a value: cobblestone/dirt 1, plank 8, log/coal 32, iron 256, gold 2048, diamond/emerald 8192, netherite 73728, and more (blocks of ores count 9x). Items with no value can't be used or made.
- **Clap alchemy** (unlocked after 25 transmutations): press **C**.
  - Looking at the ground: a 3-wide, 3-high wall rises from it, following the terrain (the ground is moved up, so a trench is left).
  - Sneaking: dig a 3x3x3 pit where you look (blocks drop).
  - Looking straight down: a 5-block pillar lifts you up.
- **Combat alchemy** (same unlock):
  - **V**: a line of stone spikes erupts toward where you look (14 blocks), 7 damage and throws mobs up; they crumble after 3 s.
  - **B**: turn your empty hand into an **Arm Blade** (iron sword strength) and back. It disappears when you switch slots.
  - **N**: a spark runs to the block you look at (32 blocks) and explodes (follows the `mobGriefing` game rule).
  - Each use costs some hunger and has a short cooldown. Keys can be changed in Controls.
- **Crimson Stone:** the dark way. Put a diamond on a circle with at least 8 mobs within 4 blocks and use the circle: every one of them dies and a Crimson Stone forms. While you carry it, everything on a circle counts double, powers have half cooldown and cost no hunger, and alchemy works even before you unlock it. 100 uses.
- Every transmutation and power crackles with blue alchemy lightning.
- Spawn protection and claims are respected: the powers only change blocks you are allowed to change. Blocks with contents (chests, furnaces) and unbreakable blocks are never moved.

# Key Share

Folder `key-share/` (Minecraft 1.20.1) and `key-share-1.21/` (Minecraft 1.21.1). Client only, needs nothing else. In vanilla Minecraft, when two controls are bound to the same key only one of them works (the Controls screen shows them in red). With Key Share every control on that key works: pressing it triggers all of them, so mods that picked the same default key no longer break each other. Rebind keys in Controls as usual if you don't want two actions on one key.

# Weed Farm

Folder `weed-farm/`. Install on the server and on clients.

- **Seeds:** 1 in 20 chance when you break grass or tall grass, or 3 for 2 emeralds from the wandering trader.
- **Grow:** plant on farmland like wheat. Bone meal works. Fully grown plants drop 1 to 3 buds and extra seeds (Fortune adds more).
- **Roll:** 1 bud + 1 paper (shapeless) = 2 joints.
- **Smoke:** hold right click on a joint for 2 seconds. You get Nausea and Regeneration for 10 s, Slowness and Hunger (munchies) for 30 s, and Luck for 1 min.
- **Sell:** farmer villagers (level 2) buy 8 buds or 3 joints for 1 emerald. Wandering traders buy 4 buds for 1 emerald. With the [Money](#money) mod, the pawn shop buys buds for $3 and joints for $2.

# Elemental Bending

Folder `bending/` (Minecraft 1.20.1) and `bending-1.21/` (Minecraft 1.21.1, same features). Install on the server and on clients.

| The element masters | Tidal Wave | Rock Throw |
|---|---|---|
| ![](screenshots/bending/bosses.png) | ![](screenshots/bending/0_4_Tidal_Wave.png) | ![](screenshots/bending/rock_throw.png) |
| **Blazing Ring** | **Lightning** | **Tornado** |
| ![](screenshots/bending/2_3_Blazing_Ring.png) | ![](screenshots/bending/2_4_Lightning.png) | ![](screenshots/bending/3_4_Tornado.png) |
| **Glider** | **Air Shield** | **Flamethrower at night** |
| ![](screenshots/bending/glider.png) | ![](screenshots/bending/air_shield.png) | ![](screenshots/bending/flamethrower_night.png) |

Nobody starts with bending. You have to beat an element master and craft its essence into a scroll:

- **Masters:** **Water Queen** (oceans, beaches, rivers; walks on water, heals in water and rain), **Earth Lord** (forests, taiga, jungle), **Fire Lord** (desert, badlands, savanna; fire-proof) and **Air Monk** (mountains, windswept hills; dodges half of all arrows). While you are in one of these biomes, a master has a 1 in 20 chance each minute to appear about 28 blocks away (overworld, not in peaceful, not if another master is within 256 blocks). Each has 300 health, armor, a boss bar and three bending attacks that get faster below half health. They leave when no player is within 128 blocks.
- **Essence:** a beaten master always drops its **Essence** (plus 100 XP), and the server announces who beat it.
- **Scrolls:** craft paper (top, left, right) around the essence, with a water bucket / emerald / blaze rod / feather under it, into a **Waterbending / Earthbending / Firebending / Airbending Scroll**. The **Avatar Scroll** takes all four essences, a totem of undying and 4 paper (`WPE` / `PTP` / `FPA`). Right click a scroll to learn it. This replaces the element you have now.
- **Avatar:** all four elements and all their passives. Press **Y** to switch which element you bend. Each element keeps its own cooldowns and mastery.
- `/bending forget` removes your bending. Spawn eggs for the four masters are in the My Mods creative tab, for testing. The left side of the screen shows your six abilities, their keys and cooldowns. Keys (change them in Controls → Bending): **R, G, Z, V, B, H**.

| Key | Water | Earth | Fire | Air |
|---|---|---|---|---|
| R | **Water Whip**: pulls a ball of water from your source to float beside you; **punch** to lash it at what you look at (sneak + punch: frozen ice shard that slows); press R again for a wide sweeping whip | **Rock Throw**: rips the block you look at out of the ground as a boulder that floats in front of you; **punch** (left click) to hurl it where you look. The hole fills back in after 15 s (sneak: 5-stone barrage) | **Fire Blast**: fireball, ignites (sneak: 3 in a spread) | **Air Blast**: spiral gust that hits everything in line and throws it back (sneak: launch yourself backwards) |
| G | **Ice Spikes**: line of ice spikes, slows and freezes | **Earth Wall**: 5x3 wall rises, following uneven ground, sinks after 8 s | **Flamethrower**: 2.5 s stream of fire | **Air Scooter**: ride a spinning ball of air for 6 s, steer by looking |
| Z | **Water Spout**: ride a water column 5 blocks up for 5 s, steer by looking | **Earth Pillar**: launches you up (sneak: under what you look at) | **Fire Jets**: fly where you look for 1 s | **Glider**: Aang's glider staff opens over your head (a gust lifts you off the ground); glide where you look for 10 s, dive for speed, pull up to climb; sneak or land to fold it |
| V | **Healing Waters**: heals you and nearby players, removes poison | **Earthquake**: shockwave of jumping rocks, 10 blocks | **Blazing Ring**: ring of fire bursts outward | **Air Shield**: 4 s; panes of wind circle you, projectiles bounce off, mobs pushed away |
| B | **Tidal Wave**: 9-wide wave sweeps 20 blocks, puts out fires | **Earth Armor**: rocks lock onto you: Resistance II + 4 hearts, 30 s | **Lightning**: charge 1.5 s, strikes and chains to 3 more targets; getting hit while charging makes it backfire on you | **Tornado**: follows where you look for 6 s, sucks mobs in and whirls torn-up ground and leaves |
| H (ultimate) | **Bloodbending**: only at night (full moon: held twice as long); hold a creature in the air, fling it (sneak: throw early) | **Meteor**: giant boulder rises over you and explodes on impact | **Combustion**: third-eye beam that explodes | **Hurricane**: fly in a storm with mobs circling you, then a huge blast |

**Mastery (progression):** every move you use gives mastery XP (ultimates 3). Your level (0 to 10, shown above your abilities with a progress bar) makes all your moves stronger: +8% damage, +6% size, reach and area (bigger fireballs, blast rings, quakes, waves, explosions, tornadoes, longer flamethrower; lightning chains to more targets) and up to 30% shorter cooldowns per level. New benders start with three moves; the rest unlock with mastery: 4th move at level 1, 5th at level 2, the ultimate at level 4 (10, 30 and 100 uses). Mastery is saved per element, so a new element from a scroll starts from level 0. In creative mode everything is unlocked.

![](screenshots/bending/mastery.png)

**Passives**
- Water: like in the show, waterbenders need water: every move except Bloodbending needs water, ice or snow within 8 blocks, rain, or a water bottle/bucket in your inventory (a waterskin; it is not used up). You see the water stream from the source to your hands. Water breathing, Dolphin's Grace, night vision underwater; Regeneration in water or rain. Stronger at night (Strength I, attacks 1.2x) and strongest under the full moon (Strength II, 1.5x); attacks also hit 1.3x harder in water or rain.
- Earth: Haste; Resistance while on the ground; sneak on the ground to make creatures within 24 blocks glow (seismic sense).
- Fire: **punch** with an empty hand to throw a jab of fire, like firebending martial arts. Power comes from the sun: attacks do 1.25x by day under open sky and 0.75x at night, plus Strength in sunlight. No firebending underwater. Immune to fire and lava; bare-hand hits set targets on fire.
- Air: no fall damage; double jump (press jump in mid-air); Speed and Jump Boost; **Air Swipe**: punch with an empty hand to send a crescent of air that knocks back what it hits.

**Visual effects:** besides particles, bending uses real moving blocks: flames are drawn as glowing, flickering fire with a soft orange halo that always faces you, flying and dying out, water is drawn as rippling blobs with Minecraft's animated water texture (water ball, spout column, tidal wave wall, healing orbs), ice shards are ice, air is drawn as translucent white wind streaks whirling around (air ball, scooter, shield, glider gusts, a funnel of wind rings in tornadoes, the hurricane) plus torn-up debris, earth is real rock torn from the ground. Fire lights up its surroundings (also at night and in caves). Big moves shake the camera of nearby players, and Lightning and Combustion flash the screen white.

Notes: explosions (Combustion, Meteor) never break blocks. Ice spikes, walls and pillars only fill empty space, respect spawn protection, and disappear on their own (also when the server stops). In creative mode cooldowns are 0.5 s.

# God Bending

Folder `god-bending-1.21/` (Minecraft 1.21.1). An add-on for [Elemental Bending](#elemental-bending): install it next to `bending-1.21` on the server and on clients. It makes all bending far stronger and destructive:

- **Every move:** double damage and 1.5x size, reach and area, on top of mastery.
- **Meteor (earth) and Combustion (fire)** explosions are twice as big and break blocks like TNT.
- **God move** for your element (Avatar: the element you bend right now) on **N** (Controls → Bending), 60 s cooldown (1 s in creative). The HUD shows it under your abilities.

| Element | God move |
|---|---|
| Earth | **Tectonic Meteor**: look at the ground (not right at your feet). A huge ball of earth up to 15 blocks wide is ripped out, leaving a crater, and floats over your head. Press N again to throw it where you look (after 10 s it throws itself): it hits like a meteorite with a giant explosion and rains rubble. |
| Fire | **Sun Fall**: a small sun grows over your head for 1.5 s, then falls where you look: giant explosion and the land around burns. |
| Water | **Tsunami**: a 15-wide, 7-tall wave rolls 50 blocks forward along the ground, flattening trees, buildings and anything not harder than stone, and sweeping mobs away. |
| Air | **Cataclysm**: a giant tornado for 12 s at the spot you look at, following your aim. It tears up the ground and flings it, sucking in and whirling every mob near it. |

God moves break real blocks (not in spawn protection or where you can't build). Chests and other containers, bedrock and obsidian are never broken.


# Ki Power

Folder `ki-power-1.21/` (Minecraft 1.21.1). Install on the server and on clients. Every player has **Ki** (bar top-left). Only four keys (Controls → Ki Power):

| Key | Does |
|---|---|
| **Left Alt** (hold) | **Charge Ki**: blue flame aura, ground chunks float up. Refills Ki and slowly raises max Ki. |
| **R** (hold) | Use the selected technique (shown under the Ki bar). |
| **V** (hold) | Technique wheel: point the mouse at a technique and let go (or click, scroll, or press 1-8). The game keeps running. |
| **G** | Transform: tap goes to the next unlocked form, then powers down. Hold for the form wheel. |
| **Double-tap jump** | **Flight** (300 max Ki). Landing ends it. |
| **Sneak + hold jump** (on the ground) | **Super jump**: glowing cracks spread under you while you charge (up to 2 s, 0.3 Ki/tick). Let go to leap up to about 25 blocks high, toward where you face. Landing from a strong jump blasts a crater (with `mobGriefing` on), hurts and throws back mobs around you, and takes no fall damage. Plain jumps stay instant. |

| Technique | Needs | Ki | Notes |
|---|---|---|---|
| **Ki Blast** (hold) | | 4 a shot | Rapid shots from alternating hands, 3 damage each, no block damage. |
| **Kamehameha** (hold, release) | | 0.6/tick charging | Ball grows at your hip (up to 4 s); release to fire a beam that follows your aim. Full charge: about 44 damage in total. 3 s cooldown. |
| **Instant Transmission** (tap) | 200 max Ki | 30 | Teleport to what you look at (100 blocks). On a mob or player you appear right behind it; at open sky you dash 30 blocks. 3 s cooldown. |
| **Spirit Bomb** (hold, release) | 350 max Ki | 0.6/tick charging | Arms up, light streams in, a ball up to 6 blocks wide grows overhead (about 9 s). Release to throw it: huge explosion. 30 s cooldown. |
| **Final Flash** (hold, release) | 250 max Ki | 0.9/tick charging | Arms flung wide, a golden ball gathers at your chest; release for a wide gold beam, 1.4x Kamehameha damage. 5 s cooldown (shared with Kamehameha). |
| **Destructo Disc** (hold, release) | 150 max Ki | 0.5/tick charging | Hand raised, a spinning saw disc grows overhead (1 s). Release to throw: it slices through every mob in its path (up to 14 damage each) and cuts through wood, leaves and dirt (with `mobGriefing` on); stops at stone. 4 s cooldown. |
| **Galick Gun** (hold, release) | 180 max Ki | 0.7/tick charging | Both palms thrust forward, a purple ball builds; release for a purple beam, 1.2x Kamehameha damage. 4 s cooldown (shared with the other beams). |
| **Special Beam Cannon** (hold, release) | 220 max Ki | 0.8/tick charging | Two fingers to the forehead, sparks crackle. Release: a thin golden drill wrapped in a purple spiral that pierces walls and every mob in the line for one huge hit (up to about 40 damage). 6 s cooldown. |

| Form (G) | Needs | Ki drain | Buffs |
|---|---|---|---|
| **Kaioken** | 120 max Ki | 3/s | Strength I, Speed I; techniques x1.2. Red aura and steam; costs 1 health every 2 s. |
| **Super Saiyan** | 150 max Ki | 5/s | Strength I, Speed I; techniques x1.3. Golden aura, lightning, glowing gold hair. |
| **Super Saiyan 2** | 190 max Ki | 6.4/s | Strength II, Speed I; techniques x1.42. Spikier hair, blue sparks. |
| **Super Saiyan 3** | 230 max Ki | 10/s | Strength II, Speed II; techniques x1.55. Huge aura, long hair, heavy lightning. |
| **Super Saiyan God** | 260 max Ki | 6/s | Strength II, Speed II, Resistance I; techniques x1.6. Slim red aura, embers, red hair. |
| **Super Saiyan Blue** | 280 max Ki | 8/s | Strength II, Speed II, Resistance I; techniques x1.7. Blue aura and hair. |
| **Ultra Instinct** | 320 max Ki | 12/s | Strength II, Speed III, Resistance I; techniques x1.8. Silver aura; attacks miss you (you sidestep, 8 Ki each). |
| **Ultra Ego** | 360 max Ki | 10/s | Strength III, Speed II, Resistance II; techniques x2. Purple aura; landing hits restores 6 Ki. |

- Flight drains 4 Ki a second, flies at creative speed and stops Ki from refilling.
- Max Ki starts at 100 and grows (to 1000) by charging and by spending Ki. It is saved and kept on death. Creative mode: everything unlocked, no Ki cost or cooldowns.
- Transforming sends out a blast wave that blows leaves off the trees (they tumble away) and knocks over trees close to you, which topple and smash (8 blocks for Kaioken, up to 22 for Ultra Ego; off when `mobGriefing` is false). Nothing drops.
- In first person the screen edges glow in your aura colour while transformed or charging.
- Transformed punches hit like bombs: a fully charged punch blasts the mob away (harder in stronger forms) with a shockwave in your aura colour.
- Forms and flight end when Ki runs out.
- Kamehameha and Spirit Bomb break blocks only when `mobGriefing` is on.
# Casino

Folder `casino/` (Minecraft 1.20.1) and `casino-1.21/` (Minecraft 1.21.1, needs `money-1.21`). Install on the server and on clients, together with the [Money](#money) mod: every bet is taken from your bank balance and every win is paid into it (shown in the ATM's activity list). Deposit cash at an ATM to play.

| Found in the world | Hotel tower and pool |
|---|---|
| ![](screenshots/casino/world.png) | ![](screenshots/casino/tower.png) |
| **Outside** | **Inside** |
| ![](screenshots/casino/outside.png) | ![](screenshots/casino/inside.png) |
| **Slots** | **Roulette** |
| ![](screenshots/casino/slots.png) | ![](screenshots/casino/roulette.png) |

- **Casinos spawn in the world** in deserts, plains, savannas and badlands, about one every 600 to 1,200 blocks, on reasonably flat ground (the terrain is blended around a stone podium). Find the nearest with `/locate structure casino:casino`.
- **What's there:** glowing CASINO sign with marquee lights, red carpet, palm trees, lit fountains and lamp posts outside; inside, checkered carpet, gold chandeliers and columns, 38 slot machines (wall rows plus a high-limit island), two roulette and two blackjack tables with a croupier or dealer at each, a bar with a bartender, a cashier's cage, and a **VIP vault** with two loot chests (cash bills, gold, emeralds, diamonds, golden apples, rarely an enchanted golden apple). Behind it stands a 40-block **hotel tower** with lit windows and a glowing gold crown, a pool deck and a palm garden. The staff can't be hurt and stay at their posts.
- **Casino Blueprint** (My Mods tab, creative mode or operators only): right click the ground twice to build the same casino in front of you (37 x 62 blocks; it replaces everything there).
- **Slot Machine, Roulette Table, Blackjack Table** blocks (My Mods tab) can also be placed anywhere. Right click to play.
- **Slots ("Lucky 7s")**: bet $5 to $500 split over 5 paylines (3 rows and 2 diagonals). Three of a kind pays x6 (cherry) to x250 (diamond) per line, two cherries from the left x3. Reels spin with motion blur and stop one by one, winning lines light up, coins rain down, and the marquee bulbs flash. Press SPIN, Space, or pull the lever. **Progressive jackpot**: 2% of every bet goes into a server-wide pot (starts at $1,000); three diamonds on the middle line wins it and is announced to everyone. Returns about 90% plus the jackpot share, and about 40% of spins win something.
- **Roulette** (European, single zero): pick a chip ($1 to $500), click the layout to place it (right click removes): numbers 35:1, red/black, odd/even, 1-18/19-36 1:1, dozens and columns 2:1. Watch the wheel spin and the ball bounce into its pocket; winning bets light up. REBET repeats your last bets.
- **Blackjack**: six-deck shoe, dealer stands on 17, blackjack pays 3:2, double on your first two cards. Cards slide out of the shoe and the dealer's hole card flips over. Leaving mid-hand stands for you.
- All results are decided by the server; the screens only animate them.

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
