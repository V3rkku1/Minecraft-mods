# Lucky Token (Fabric 1.20.1)

- Opening a chest you never opened before = 1 in 137000 roll for a **Lucky Token**. Each chest rolls once per player (saved with the world). Crafted/placed chests count.
- On find: totem-style pop-up of the token, totem particles, title, challenge sound, server-wide message.
- Token holds 64 credits. Right click it to open the shop: every item, paged, with a search box (name or id). Left click = 1, right click = 10, shift click = full stack. Token vanishes at 0 credits.

Build: `./gradlew build` → `build/libs/luckytoken-1.0.0.jar`. Needs Fabric API.
