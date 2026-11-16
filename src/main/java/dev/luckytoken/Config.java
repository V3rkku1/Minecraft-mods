package dev.luckytoken;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import net.fabricmc.loader.api.FabricLoader;
import org.slf4j.LoggerFactory;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/** config/luckytoken.json, written with defaults on first start. Missing fields keep their defaults. */
public class Config {
    public int odds = 137_000;
    public int credits = 64;
    public int mythicOdds = 1_000_000; // rolled first on every eligible chest
    public int mythicCredits = 128;
    public int chestCooldownSeconds = 50; // the same chest can roll again for you after this long
    public boolean countAllChests = true; // false: only loot chests and chests placed by another player roll
    public int confirmAbove = 16; // purchases of at least this many items need a second click
    public List<String> bannedItems = List.of("minecraft:bedrock", "minecraft:barrier", "minecraft:light",
            "minecraft:structure_void", "minecraft:end_portal_frame", "minecraft:reinforced_deepslate",
            "minecraft:debug_stick", "minecraft:knowledge_book", "minecraft:spawner");

    static Config load() {
        Path path = FabricLoader.getInstance().getConfigDir().resolve(LuckyToken.ID + ".json");
        Gson gson = new GsonBuilder().setPrettyPrinting().create();
        try {
            Config c = Files.exists(path) ? gson.fromJson(Files.readString(path), Config.class) : new Config();
            if (c.odds < 1 || c.credits < 1 || c.mythicOdds < 1 || c.mythicCredits < 1 || c.chestCooldownSeconds < 0) throw new IllegalArgumentException("odds and credits must be at least 1");
            Files.writeString(path, gson.toJson(c)); // also adds fields new in this version
            return c;
        } catch (Exception e) {
            LoggerFactory.getLogger(LuckyToken.ID).error("Bad {}, using defaults", path, e);
            return new Config();
        }
    }
}
