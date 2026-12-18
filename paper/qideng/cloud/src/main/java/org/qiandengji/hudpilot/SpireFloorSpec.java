package org.qiandengji.hudpilot;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.TreeMap;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.java.JavaPlugin;

/**
 * Data-driven 100-floor catalogue for the SAO-style Northwest Star-Ring Spire Conquest.
 * Computes deterministic 10x10 horizontal grid sectors and exposes Floor 1..100 specifications.
 */
final class SpireFloorSpec {
    static final int GRID_COLUMNS = 10;
    static final int SECTOR_STRIDE = 320;
    static final int MAX_FLOORS = 100;

    record FloorSpec(
            int floorId,
            boolean open,
            String name,
            String theme,
            String bossName,
            String bossSkin,
            int bossHp,
            int bossBars,
            int bossArm,
            int bossDamage,
            double bossScale,
            double swapThreshold,
            String laTrophy,
            String laTitle,
            int rewardCoins,
            int rewardTokens,
            int rewardElo,
            int laBonusTokens,
            int gridX,
            int gridZ
    ) {}

    private final int totalFloors;
    private final int openFloors;
    private final Map<Integer, FloorSpec> floors;
    private final TreeMap<Integer, String> tierBands;

    SpireFloorSpec(JavaPlugin plugin) {
        Path path = plugin.getDataFolder().toPath().resolve("floors.yml");
        if (!Files.exists(path)) {
            plugin.saveResource("floors.yml", false);
        }
        YamlConfiguration cfg = YamlConfiguration.loadConfiguration(path.toFile());
        this.totalFloors = Math.clamp(cfg.getInt("total-floors", MAX_FLOORS), 1, MAX_FLOORS);
        this.openFloors = Math.clamp(cfg.getInt("open-floors", 1), 1, this.totalFloors);
        this.tierBands = parseTiers(cfg.getConfigurationSection("tiers"));
        this.floors = parseFloors(cfg.getConfigurationSection("floors"), this.totalFloors, this.openFloors, this.tierBands);
    }

    private SpireFloorSpec(Path yamlPath) {
        YamlConfiguration cfg = YamlConfiguration.loadConfiguration(yamlPath.toFile());
        this.totalFloors = Math.clamp(cfg.getInt("total-floors", MAX_FLOORS), 1, MAX_FLOORS);
        this.openFloors = Math.clamp(cfg.getInt("open-floors", 1), 1, this.totalFloors);
        this.tierBands = parseTiers(cfg.getConfigurationSection("tiers"));
        this.floors = parseFloors(cfg.getConfigurationSection("floors"), this.totalFloors, this.openFloors, this.tierBands);
    }

    static SpireFloorSpec loadFromFile(Path yamlPath) {
        return new SpireFloorSpec(yamlPath);
    }

    static int sectorGridX(int floorId) {
        return ((Math.max(1, floorId) - 1) % GRID_COLUMNS) * SECTOR_STRIDE;
    }

    static int sectorGridZ(int floorId) {
        return ((Math.max(1, floorId) - 1) / GRID_COLUMNS) * SECTOR_STRIDE;
    }

    private static TreeMap<Integer, String> parseTiers(ConfigurationSection sec) {
        TreeMap<Integer, String> map = new TreeMap<>();
        if (sec != null) {
            for (String key : sec.getKeys(false)) {
                String[] bounds = key.split("-", 2);
                try {
                    int start = Integer.parseInt(bounds[0].trim());
                    map.put(start, sec.getString(key, "星环云域"));
                } catch (NumberFormatException ignored) {}
            }
        }
        if (map.isEmpty()) map.put(1, "青穹古廊");
        return map;
    }

    private static String bandTheme(TreeMap<Integer, String> bands, int floorId) {
        var entry = bands.floorEntry(floorId);
        return entry != null ? entry.getValue() : "星环云域";
    }

    private static Map<Integer, FloorSpec> parseFloors(
            ConfigurationSection sec,
            int totalFloors,
            int openFloors,
            TreeMap<Integer, String> bands) {
        Map<Integer, FloorSpec> out = new LinkedHashMap<>();
        for (int id = 1; id <= totalFloors; id++) {
            ConfigurationSection row = sec != null ? sec.getConfigurationSection(String.valueOf(id)) : null;
            boolean open = id <= openFloors && (row == null || row.getBoolean("open", true));
            String theme = bandTheme(bands, id);
            int gx = sectorGridX(id);
            int gz = sectorGridZ(id);
            if (row != null) {
                out.put(id, new FloorSpec(
                        id,
                        open,
                        row.getString("name", "第 " + id + " 层"),
                        row.getString("theme", theme),
                        row.getString("boss-name", "第 " + id + " 层守卫主"),
                        row.getString("boss-skin", "f1_cobalt_lord"),
                        Math.max(100, row.getInt("boss-hp", 500 + id * 120)),
                        Math.clamp(row.getInt("boss-bars", 3), 1, 6),
                        Math.max(0, row.getInt("boss-arm", 20 + id * 4)),
                        Math.max(10, row.getInt("boss-damage", 20 + id * 2)),
                        Math.max(0.8, row.getDouble("boss-scale", 1.35)),
                        Math.clamp(row.getDouble("swap-threshold", 0.33), 0.15, 0.70),
                        row.getString("la-trophy", "星穹纪念徽"),
                        row.getString("la-title", "第 " + id + " 层突破者"),
                        Math.max(10, row.getInt("reward-coins", 60 + id * 20)),
                        Math.max(2, row.getInt("reward-tokens", 12 + id * 3)),
                        Math.max(5, row.getInt("reward-elo", 22 + id * 3)),
                        Math.max(1, row.getInt("la-bonus-tokens", 8 + id * 2)),
                        gx,
                        gz
                ));
            } else {
                out.put(id, new FloorSpec(
                        id,
                        false,
                        theme + " · 第 " + id + " 层",
                        theme,
                        "守层领主 · 第 " + id + " 席",
                        "f1_cobalt_lord",
                        500 + id * 120,
                        id >= 5 ? 4 : 3,
                        20 + id * 3,
                        20 + id * 2,
                        1.35,
                        0.33,
                        "第 " + id + " 层星穹徽记",
                        "第 " + id + " 层突破者",
                        60 + id * 20,
                        12 + id * 3,
                        22 + id * 3,
                        8 + id * 2,
                        gx,
                        gz
                ));
            }
        }
        return Collections.unmodifiableMap(out);
    }

    int totalFloors() {
        return totalFloors;
    }

    int openFloors() {
        return openFloors;
    }

    FloorSpec floor(int floorId) {
        return floors.get(floorId);
    }

    String tierBandName(int floorId) {
        return bandTheme(tierBands, floorId);
    }

    private static void require(boolean cond, String msg) {
        if (!cond) throw new AssertionError(msg);
    }

    public static void main(String[] args) {
        if (args.length < 1) {
            throw new IllegalArgumentException("Usage: SpireFloorSpec <floors.yml>");
        }
        SpireFloorSpec loaded = loadFromFile(Path.of(args[0]));
        require(loaded.totalFloors() == 100 && loaded.openFloors() == 1, "expected 100 total, 1 open");
        FloorSpec f1 = loaded.floor(1);
        require(f1 != null && f1.open() && "艾恩葛朗特 · 第 1 层".equals(f1.name())
                && f1.bossHp() == 800 && f1.bossBars() == 4
                && Math.abs(f1.swapThreshold() - 0.25) < 1e-6 && "午夜大衣".equals(f1.laTrophy())
                && f1.gridX() == 0 && f1.gridZ() == 0,
                "invalid F1 spec: " + f1);
        FloorSpec f2 = loaded.floor(2);
        require(f2 != null && !f2.open() && f2.gridX() == 320 && f2.gridZ() == 0, "invalid F2 spec: " + f2);
        FloorSpec f100 = loaded.floor(100);
        require(f100 != null && !f100.open() && f100.gridX() == 2880 && f100.gridZ() == 2880,
                "invalid F100 spec: " + f100);
        System.out.println("SPIRE_FLOOR_SPEC_TESTS_PASSED");
    }
}
