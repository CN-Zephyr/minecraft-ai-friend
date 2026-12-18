package org.qiandengji.hudpilot;

import io.papermc.paper.math.Position;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.Random;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.WorldCreator;
import org.bukkit.entity.SpawnCategory;
import org.bukkit.generator.ChunkGenerator;
import org.bukkit.generator.WorldInfo;
import org.bukkit.plugin.java.JavaPlugin;

/**
 * Deterministic void dimension (qideng:spire) hosting SAO-style floor sectors on a 10x10 horizontal grid.
 * Completely separate from qideng:sky so Cloud City's blueprint checksum stays untouched.
 */
final class SpireWorld extends ChunkGenerator {
    static final NamespacedKey KEY = new NamespacedKey("qideng", "spire");
    static final String NAME = "qideng_spire";
    private static final String SPEC_VERSION = "spire-f1-v3";
    static final int BASE_Y = 80;
    static final double FLOOR_Y = 81.0;

    enum Zone {
        TOWN_OF_BEGINNINGS("起始之镇 · 圈内安全区", true),
        ORIGIN_PLAINS("起始原野", false),
        HORUNKA_VILLAGE("霍伦卡村 · 安全据点", true),
        FOREST_OF_WANDERING("彷徨之森", false),
        TOLBANA("托尔巴纳 · 圈内安全区", true),
        LABYRINTH("第 1 层迷宫塔", false),
        BOSS_ROOM("反水晶空间 · 第 1 层头目大厅", false),
        VOID("圣塔虚空边界", false);

        final String label;
        final boolean safe;

        Zone(String label, boolean safe) {
            this.label = label;
            this.safe = safe;
        }

        boolean isSafeZone() {
            return safe;
        }
    }

    static World open(JavaPlugin plugin) throws IOException {
        if (!Bukkit.isPrimaryThread()) throw new IOException("Spire world must be opened on the main thread");
        World primary = Bukkit.getWorld(NamespacedKey.minecraft("overworld"));
        if (primary == null) throw new IOException("Start spire after primary world has loaded");
        Path base = primary.getWorldPath().toAbsolutePath().normalize();
        if (!base.endsWith(Path.of("dimensions", "minecraft", "overworld")))
            throw new IOException("Unexpected primary dimension layout");
        Path directory = base.getParent().getParent().resolve("qideng/spire");
        Path marker = directory.resolve("qideng-spire.instance");
        boolean fresh = Files.notExists(directory, LinkOption.NOFOLLOW_LINKS);
        if (Files.isSymbolicLink(directory.getParent()) || Files.isSymbolicLink(directory)
                || Files.exists(Bukkit.getWorldContainer().toPath().resolve(NAME), LinkOption.NOFOLLOW_LINKS))
            throw new IOException("Ambiguous spire dimension path");
        World spire = Bukkit.getWorld(KEY);
        if (spire != Bukkit.getWorld(NAME) || (spire != null && (fresh || !(spire.getGenerator() instanceof SpireWorld))))
            throw new IOException("Spire dimension key or name already in use");
        String prefix = KEY + " " + SPEC_VERSION + " ";
        if (!fresh && (!Files.isRegularFile(marker, LinkOption.NOFOLLOW_LINKS)
                || Files.size(marker) != prefix.length() + 36 || !Files.readString(marker).startsWith(prefix)
                || (spire == null && !Files.isRegularFile(directory.resolve("data/minecraft/world_gen_settings.dat")))))
            throw new IOException("Unrecognized or incomplete spire dimension");
        SpireWorld generator = spire == null ? new SpireWorld() : (SpireWorld) spire.getGenerator();
        if (spire == null) {
            spire = WorldCreator.ofKey(KEY).environment(World.Environment.NORMAL)
                    .generator(generator).generateStructures(false).bonusChest(false).seed(2603278L)
                    .forcedSpawnPosition(Position.block(0, 81, 42), 180, 0).createWorld();
            if (spire == null || spire.getGenerator() != generator) throw new IOException("Spire generator rejected");
        }
        if (spire == primary || !spire.getKey().equals(KEY) || !spire.getName().equals(NAME)
                || spire.getEnvironment() != World.Environment.NORMAL
                || !spire.getWorldPath().toAbsolutePath().normalize().equals(directory))
            throw new IOException("Wrong spire dimension identity");
        String identity = prefix + spire.getUID();
        if (!fresh && !Files.readString(marker).equals(identity)) throw new IOException("Spire world UUID mismatch");
        for (SpawnCategory c : SpawnCategory.values()) if (c != SpawnCategory.MISC) spire.setSpawnLimit(c, 0);
        if (spire.getBlockAt(0, BASE_Y, 42).getType().isAir()
                || !spire.getBlockAt(0, BASE_Y + 1, 42).isEmpty()
                || !spire.getBlockAt(0, BASE_Y + 2, 42).isEmpty()) {
            throw new IOException("Unsafe spire landing at 0,81,42");
        }
        if (!spire.setSpawnLocation(new Location(spire, 0.5, FLOOR_Y, 42.5, 180f, 0f)))
            throw new IOException("Cannot set spire spawn");
        if (fresh) Files.writeString(marker, identity, StandardOpenOption.CREATE_NEW);
        return spire;
    }

    static Zone zoneAt(SpireFloorSpec.FloorSpec spec, Location loc) {
        if (spec == null || loc == null) return Zone.VOID;
        return zoneAtCoords(spec.gridX(), spec.gridZ(), loc.getX(), loc.getY(), loc.getZ());
    }

    static Zone zoneAtCoords(int gx, int gz, double x, double y, double z) {
        if (y < BASE_Y - 1.5 || y > BASE_Y + 16.0) return Zone.VOID;
        double lx = x - gx;
        double lz = z - gz;
        double townDz = lz - 34.0;
        if (townDz <= 20.5 && lz >= 14.5 && (lx * lx + townDz * townDz <= 20.5 * 20.5)) {
            return Zone.TOWN_OF_BEGINNINGS;
        }
        if (lx <= -20.5 && lx >= -66.5 && lz <= 12.5 && lz >= -20.5) {
            if (lx >= -34.5 && lz >= -12.5 && lz <= 4.5) {
                return Zone.HORUNKA_VILLAGE;
            }
            return Zone.FOREST_OF_WANDERING;
        }
        double tolDz = lz + 38.0;
        if ((lx * lx + tolDz * tolDz <= 16.5 * 16.5)
                || (Math.abs(lx) <= 3.5 && ((lz <= -21.0 && lz >= -23.5) || (lz <= -52.5 && lz >= -55.0)))) {
            return Zone.TOLBANA;
        }
        if (lz < 14.5 && lz >= -22.5 && Math.abs(lx) <= 20.5) {
            return Zone.ORIGIN_PLAINS;
        }
        if (lz < -54.5 && lz >= -106.5 && Math.abs(lx) <= 18.5) {
            return Zone.LABYRINTH;
        }
        double bdx = lx, bdz = lz + 128.0;
        if ((bdx * bdx + bdz * bdz <= 17.5 * 17.5)
                || (lz < -106.5 && lz >= -112.0 && Math.abs(lx) <= 3.5)
                || (lz <= -143.5 && lz >= -149.5 && Math.abs(lx) <= 3.5)) {
            return Zone.BOSS_ROOM;
        }
        return Zone.VOID;
    }

    static boolean insideBossChamber(SpireFloorSpec.FloorSpec spec, Location loc) {
        if (spec == null || loc == null) return false;
        double lx = loc.getX() - spec.gridX();
        double lz = loc.getZ() - spec.gridZ() + 128.0;
        return loc.getY() >= BASE_Y - 0.5 && loc.getY() <= BASE_Y + 14.0 && Math.hypot(lx, lz) <= 16.5;
    }

    static double clampBossX(SpireFloorSpec.FloorSpec spec, double x) {
        return Math.clamp(x, spec.gridX() - 11.5, spec.gridX() + 11.5);
    }

    static double clampBossZ(SpireFloorSpec.FloorSpec spec, double z) {
        return Math.clamp(z, spec.gridZ() - 139.5, spec.gridZ() - 116.5);
    }

    static Location safePlazaLoc(World w, SpireFloorSpec.FloorSpec s) {
        return new Location(w, s.gridX() + 0.5, FLOOR_Y, s.gridZ() + 42.5, 180f, 0f);
    }

    static Location gateShrineLoc(World w, SpireFloorSpec.FloorSpec s) {
        return new Location(w, s.gridX() + 0.5, FLOOR_Y, s.gridZ() + 28.5, 0f, 0f);
    }

    static Location monumentShrineLoc(World w, SpireFloorSpec.FloorSpec s) {
        return new Location(w, s.gridX() - 12.5, FLOOR_Y, s.gridZ() + 34.5, -90f, 0f);
    }

    static Location horunkaQuestLoc(World w, SpireFloorSpec.FloorSpec s) {
        return new Location(w, s.gridX() - 28.5, FLOOR_Y, s.gridZ() - 4.5, -90f, 0f);
    }

    static Location tolbanaPlazaLoc(World w, SpireFloorSpec.FloorSpec s) {
        return new Location(w, s.gridX() + 0.5, FLOOR_Y, s.gridZ() - 34.5, 180f, 0f);
    }

    static Location tolbanaGateLoc(World w, SpireFloorSpec.FloorSpec s) {
        return new Location(w, s.gridX() + 0.5, FLOOR_Y, s.gridZ() - 38.5, 0f, 0f);
    }

    static Location diavelShrineLoc(World w, SpireFloorSpec.FloorSpec s) {
        return new Location(w, s.gridX() - 6.5, FLOOR_Y, s.gridZ() - 38.5, -90f, 0f);
    }

    static Location argoShrineLoc(World w, SpireFloorSpec.FloorSpec s) {
        return new Location(w, s.gridX() + 6.5, FLOOR_Y, s.gridZ() - 38.5, 90f, 0f);
    }

    static Location mechanismLoc(World w, SpireFloorSpec.FloorSpec s) {
        return new Location(w, s.gridX() + 10.5, FLOOR_Y, s.gridZ() - 98.5, 90f, 0f);
    }

    static Location bossDoorLoc(World w, SpireFloorSpec.FloorSpec s) {
        return new Location(w, s.gridX() + 0.5, FLOOR_Y, s.gridZ() - 105.5, 180f, 0f);
    }

    static Location labyrinthReturnLoc(World w, SpireFloorSpec.FloorSpec s) {
        return new Location(w, s.gridX() + 0.5, FLOOR_Y, s.gridZ() - 103.5, 180f, 0f);
    }

    static Location bossEntryLoc(World w, SpireFloorSpec.FloorSpec s) {
        return new Location(w, s.gridX() + 0.5, FLOOR_Y, s.gridZ() - 115.5, 180f, 0f);
    }

    static Location bossSpawnLoc(World w, SpireFloorSpec.FloorSpec s) {
        return new Location(w, s.gridX() + 0.5, FLOOR_Y, s.gridZ() - 134.5, 0f, 0f);
    }

    static Location floor2GateLoc(World w, SpireFloorSpec.FloorSpec s) {
        return new Location(w, s.gridX() + 0.5, FLOOR_Y, s.gridZ() - 143.5, 0f, 0f);
    }

    @Override
    public void generateNoise(WorldInfo info, Random random, int cx, int cz, ChunkData chunk) {
        if (!KEY.equals(info.getKey()) || chunk.getMinHeight() > BASE_Y - 6 || chunk.getMaxHeight() < BASE_Y + 20)
            throw new IllegalStateException("Unexpected spire world or build height");
        int x0 = cx << 4, z0 = cz << 4;
        for (int rz = 0; rz < 16; rz++) {
            int wz = z0 + rz;
            int row = Math.floorDiv(wz + 160, SpireFloorSpec.SECTOR_STRIDE);
            if (row != 0) continue;
            for (int rx = 0; rx < 16; rx++) {
                int wx = x0 + rx;
                int col = Math.floorDiv(wx + 160, SpireFloorSpec.SECTOR_STRIDE);
                if (col != 0) continue;
                paintFloorOneColumn(chunk, rx, rz, wx, wz);
            }
        }
    }

    private static void paintFloorOneColumn(ChunkData chunk, int rx, int rz, int lx, int lz) {
        // 1. Town of Beginnings centered at (0, 34), radius 20, opening north at z=14..15
        int tdz = lz - 34;
        int townRSq = lx * lx + tdz * tdz;
        if (townRSq <= 20 * 20 && lz >= 15) {
            fillUnderCrust(chunk, rx, rz, BASE_Y - 3, BASE_Y - 1, Material.STONE_BRICKS);
            boolean crossInlay = (lx == 0 || tdz == 0) && townRSq <= 16 * 16;
            boolean inPalaceCourt = lx >= -16 && lx <= -10 && lz >= 30 && lz <= 38;
            Material top = (lx == 0 && lz == 28) ? Material.AMETHYST_BLOCK
                    : inPalaceCourt ? Material.POLISHED_BLACKSTONE_BRICKS
                    : crossInlay ? Material.SMOOTH_QUARTZ
                    : townRSq <= 11 * 11 ? Material.POLISHED_ANDESITE
                    : townRSq <= 14 * 14 ? Material.CRACKED_STONE_BRICKS : Material.SMOOTH_QUARTZ;
            chunk.setBlock(rx, BASE_Y, rz, top);

            // Black Iron Palace Portico & Monument of Life on west side (leaves monumentShrineLoc -12.5, 34.5 walkable).
            if (lx == -15 && Math.abs(lz - 34) <= 1) {
                for (int y = BASE_Y + 1; y <= BASE_Y + 7; y++) {
                    Material m = (y == BASE_Y + 6) ? Material.SEA_LANTERN
                            : (y % 2 == 0) ? Material.CRYING_OBSIDIAN : Material.OBSIDIAN;
                    chunk.setBlock(rx, y, rz, m);
                }
            } else if (lx == -14 && Math.abs(lz - 34) == 3) {
                for (int y = BASE_Y + 1; y <= BASE_Y + 5; y++) {
                    chunk.setBlock(rx, y, rz, Material.CHISELED_DEEPSLATE);
                }
                chunk.setBlock(rx, BASE_Y + 6, rz, Material.SOUL_LANTERN);
            }

            // Central Teleport Gate Archway framing gateShrineLoc (0.5, 81, +28.5).
            if (lz == 27 && Math.abs(lx) == 4) {
                for (int y = BASE_Y + 1; y <= BASE_Y + 5; y++) {
                    chunk.setBlock(rx, y, rz, y == BASE_Y + 3 ? Material.CRYING_OBSIDIAN : Material.CHISELED_STONE_BRICKS);
                }
                chunk.setBlock(rx, BASE_Y + 6, rz, Material.AMETHYST_BLOCK);
            } else if (lz == 27 && Math.abs(lx) <= 4) {
                chunk.setBlock(rx, BASE_Y + 6, rz, Math.abs(lx) == 1 ? Material.CRYING_OBSIDIAN : Material.CHISELED_STONE_BRICKS);
                chunk.setBlock(rx, BASE_Y + 7, rz, Material.STONE_BRICKS);
                if (lx == 0) chunk.setBlock(rx, BASE_Y + 5, rz, Material.AMETHYST_BLOCK);
                else if (Math.abs(lx) == 2) chunk.setBlock(rx, BASE_Y + 5, rz, Material.SEA_LANTERN);
            }

            // Decorative corner lamp pedestals inside plaza
            if (Math.abs(lx) == 8 && Math.abs(tdz) == 8) {
                chunk.setBlock(rx, BASE_Y + 1, rz, Material.CHISELED_STONE_BRICKS);
                chunk.setBlock(rx, BASE_Y + 2, rz, Material.LANTERN);
            }

            // Perimeter city wall open only at north gate (lz <= 17 && |lx| <= 3)
            boolean northOpening = lz <= 17 && Math.abs(lx) <= 3;
            if (townRSq > 19 * 19 && !northOpening) {
                for (int y = BASE_Y + 1; y <= BASE_Y + 3; y++) {
                    chunk.setBlock(rx, y, rz, y == BASE_Y + 3 && ((lx + lz) & 1) == 0 ? Material.STONE_BRICK_WALL : Material.STONE_BRICKS);
                }
            }
            if (lz == 15 && Math.abs(lx) == 4) {
                for (int y = BASE_Y + 1; y <= BASE_Y + 5; y++) chunk.setBlock(rx, y, rz, Material.CHISELED_STONE_BRICKS);
                chunk.setBlock(rx, BASE_Y + 6, rz, Material.LANTERN);
            } else if (lz == 15 && Math.abs(lx) <= 3) {
                chunk.setBlock(rx, BASE_Y + 5, rz, Material.STONE_BRICKS);
                if (lx == 0) chunk.setBlock(rx, BASE_Y + 4, rz, Material.SEA_LANTERN);
            }
            return;
        }

        // 2. Tolbana Amphitheater & Second Safe Zone centered at (0, -38), radius 16 + north/south gate bridges
        int tolDz = lz + 38;
        int tolRSq = lx * lx + tolDz * tolDz;
        boolean tolBridge = Math.abs(lx) <= 3 && ((lz >= -23 && lz <= -21) || (lz >= -55 && lz <= -53));
        if (tolRSq <= 16 * 16 || tolBridge) {
            fillUnderCrust(chunk, rx, rz, BASE_Y - 2, BASE_Y - 1, Material.STONE_BRICKS);
            boolean centerRing = tolRSq <= 11 * 11 && ((lx == 0 || tolDz == 0) || tolRSq == 9 * 9);
            Material top = (lx == 0 && lz == -38) ? Material.AMETHYST_BLOCK
                    : centerRing ? Material.SMOOTH_QUARTZ
                    : ((lx + lz) & 1) == 0 ? Material.POLISHED_ANDESITE : Material.STONE_BRICKS;
            chunk.setBlock(rx, BASE_Y, rz, top);

            // Amphitheater stepped semicircular seating on east/west arcs
            boolean arcSeats = tolRSq > 11 * 11 && tolRSq <= 15 * 15 && Math.abs(lx) > 3 && Math.abs(tolDz) <= 13;
            if (arcSeats) {
                chunk.setBlock(rx, BASE_Y + 1, rz, Material.STONE_BRICKS);
                if (tolRSq >= 13 * 13 + 9) {
                    chunk.setBlock(rx, BASE_Y + 2, rz, Material.SMOOTH_QUARTZ);
                }
            }
            if (tolRSq > 15 * 15 && Math.abs(lx) > 3) {
                chunk.setBlock(rx, BASE_Y + 1, rz, Material.STONE_BRICK_WALL);
                if (Math.abs(lx) == 16 && tolDz == 0) {
                    chunk.setBlock(rx, BASE_Y + 2, rz, Material.LANTERN);
                }
            }
            // Twin Tolbana entry arches (south lz=-23, north lz=-53)
            if ((lz == -23 || lz == -53) && Math.abs(lx) == 4) {
                for (int y = BASE_Y + 1; y <= BASE_Y + 5; y++) chunk.setBlock(rx, y, rz, Material.CHISELED_STONE_BRICKS);
                chunk.setBlock(rx, BASE_Y + 6, rz, Material.LANTERN);
            } else if ((lz == -23 || lz == -53) && Math.abs(lx) <= 3) {
                chunk.setBlock(rx, BASE_Y + 5, rz, Material.SMOOTH_QUARTZ);
                if (lx == 0) chunk.setBlock(rx, BASE_Y + 4, rz, Material.SEA_LANTERN);
            }
            return;
        }

        // 3. Horunka Village ([-34..-21, -12..+4]) & Forest of Wandering ([-66..-21, -20..+12])
        if (lx <= -21 && lx >= -66 && lz <= 12 && lz >= -20) {
            boolean inHorunka = lx >= -34 && lz >= -12 && lz <= 4;
            boolean mainTrail = lz >= -6 && lz <= -3 && lx >= -56;
            boolean cottageFootprint = lx >= -32 && lx <= -24 && lz >= -12 && lz <= -10;
            boolean toxicClearingN = (lx + 49) * (lx + 49) + (lz + 12) * (lz + 12) <= 9;
            boolean toxicClearingS = (lx + 55) * (lx + 55) + (lz - 2) * (lz - 2) <= 9;

            if (inHorunka) {
                fillUnderCrust(chunk, rx, rz, BASE_Y - 2, BASE_Y - 1, Material.COBBLESTONE);
                Material surf = (lx == -29 && lz == -5) ? Material.GLOWSTONE
                        : mainTrail ? Material.COBBLESTONE
                        : ((lx + lz) & 1) == 0 ? Material.POLISHED_ANDESITE : Material.GRASS_BLOCK;
                chunk.setBlock(rx, BASE_Y, rz, surf);
                if (cottageFootprint) {
                    boolean frame = lx == -32 || lx == -24 || lz == -12 || lz == -10;
                    for (int y = BASE_Y + 1; y <= BASE_Y + 3; y++) {
                        chunk.setBlock(rx, y, rz, frame ? Material.OAK_LOG : Material.OAK_PLANKS);
                    }
                    chunk.setBlock(rx, BASE_Y + 4, rz, Material.SPRUCE_PLANKS);
                } else if (lx == -25 && lz == -8) {
                    chunk.setBlock(rx, BASE_Y + 1, rz, Material.OAK_FENCE);
                    chunk.setBlock(rx, BASE_Y + 2, rz, Material.LANTERN);
                }
                return;
            }

            // Forest of Wandering floor + bog clearings
            fillUnderCrust(chunk, rx, rz, BASE_Y - 2, BASE_Y - 1, Material.STONE);
            Material floor = mainTrail ? (((lx + lz) & 1) == 0 ? Material.COBBLESTONE : Material.MOSSY_COBBLESTONE)
                    : (toxicClearingN || toxicClearingS) ? (((lx + lz) & 1) == 0 ? Material.MOSS_BLOCK : Material.LIME_TERRACOTTA)
                    : (((lx * 7 + lz * 3) & 3) == 0 ? Material.PODZOL : Material.GRASS_BLOCK);
            chunk.setBlock(rx, BASE_Y, rz, floor);

            // Forest perimeter moss walls
            if (lx == -66 || lz == -20 || lz == 12) {
                chunk.setBlock(rx, BASE_Y + 1, rz, Material.MOSSY_STONE_BRICK_WALL);
                return;
            }
            // Deterministic dark-oak trees strictly clear of trail, village, and Nepenthes pools
            int[][] trees = {
                {-39, -15}, {-39, 7}, {-44, -1}, {-46, 8},
                {-57, -15}, {-61, -6}, {-62, 6}, {-43, -15}
            };
            for (int[] tree : trees) {
                int dx = lx - tree[0], dz = lz - tree[1];
                if (dx == 0 && dz == 0) {
                    for (int y = BASE_Y + 1; y <= BASE_Y + 4; y++) chunk.setBlock(rx, y, rz, Material.DARK_OAK_LOG);
                }
                if (Math.abs(dx) <= 2 && Math.abs(dz) <= 2 && (Math.abs(dx) + Math.abs(dz)) <= 3) {
                    chunk.setBlock(rx, BASE_Y + 4, rz, Material.DARK_OAK_LEAVES);
                    if (Math.abs(dx) <= 1 && Math.abs(dz) <= 1) {
                        chunk.setBlock(rx, BASE_Y + 5, rz, Material.DARK_OAK_LEAVES);
                    }
                }
            }
            return;
        }

        // 4. Origin Plains ([-20..+20, -22..+14]) with central road, Horunka west road & shallow stream bridge
        if (lz <= 14 && lz >= -22 && Math.abs(lx) <= 20) {
            boolean stream = (lz == -17 || lz == -16) && Math.abs(lx) >= 5 && Math.abs(lx) <= 19;
            fillUnderCrust(chunk, rx, rz, BASE_Y - 2, BASE_Y - 1, stream ? Material.COBBLESTONE : Material.STONE);
            boolean road = Math.abs(lx) <= 3 || (lz >= -6 && lz <= -2 && lx <= -4);
            Material surface = stream ? Material.WATER
                    : (lz >= -17 && lz <= -16 && Math.abs(lx) <= 4) ? Material.STONE_BRICKS
                    : road ? (((lx + lz) & 1) == 0 ? Material.STONE_BRICKS : Material.COBBLESTONE)
                    : (((lx * 3 + lz * 5) & 3) == 0 ? Material.MOSS_BLOCK : Material.GRASS_BLOCK);
            chunk.setBlock(rx, BASE_Y, rz, surface);

            // Seal south/north edge corners outside town/Tolbana gates & Horunka pass
            boolean southCornerSeal = lz == 14 && Math.abs(lx) >= 4;
            boolean northCornerSeal = lz == -22 && Math.abs(lx) >= 4;
            boolean eastWall = lx == 20;
            boolean westWall = lx == -20 && (lz > 1 || lz < -8);
            if (southCornerSeal || northCornerSeal || eastWall || westWall) {
                chunk.setBlock(rx, BASE_Y + 1, rz, Material.MOSSY_STONE_BRICK_WALL);
                return;
            }
            // Ruined plains stone archways at lz=4 and lz=-10
            if ((lz == 4 || lz == -10) && Math.abs(lx) == 5) {
                for (int y = BASE_Y + 1; y <= BASE_Y + 5; y++) {
                    chunk.setBlock(rx, y, rz, y == BASE_Y + 3 ? Material.MOSSY_STONE_BRICKS : Material.CHISELED_STONE_BRICKS);
                }
            } else if ((lz == 4 || lz == -10) && Math.abs(lx) <= 4) {
                if (lz == -10 || Math.abs(lx) >= 2) chunk.setBlock(rx, BASE_Y + 6, rz, Material.CRACKED_STONE_BRICKS);
                if (lz == -10 && lx == 0) chunk.setBlock(rx, BASE_Y + 5, rz, Material.LANTERN);
            }
            if ((lx == 11 && (lz == 8 || lz == -5)) || (lx == -11 && (lz == 8 || lz == -13))) {
                chunk.setBlock(rx, BASE_Y + 1, rz, Material.CHISELED_STONE_BRICKS);
                chunk.setBlock(rx, BASE_Y + 2, rz, Material.LANTERN);
            }
            return;
        }

        // 5. Floor 1 Labyrinth Tower ([-18..+18, -106..-55]) with branched West/East passages & East Archer Balcony
        if (lz <= -55 && lz >= -106 && Math.abs(lx) <= 18) {
            fillUnderCrust(chunk, rx, rz, BASE_Y - 2, BASE_Y - 1, Material.DEEPSLATE_BRICKS);
            boolean mechInlay = Math.abs(lx - 11) <= 1 && (lz == -99 || lz == -98);
            Material floor = (lx == 10 && lz == -99) ? Material.GLOWSTONE
                    : mechInlay ? Material.AMETHYST_BLOCK
                    : (((lx + lz) & 1) == 0 ? Material.STONE_BRICKS : Material.DEEPSLATE_BRICKS);
            chunk.setBlock(rx, BASE_Y, rz, floor);

            boolean perimeter = Math.abs(lx) == 18
                    || (lz == -55 && Math.abs(lx) > 3)
                    || (lz == -106 && Math.abs(lx) > 2);
            if (perimeter) {
                boolean sconceCol = Math.abs(lx) == 18 && (lz == -59 || lz == -71 || lz == -89 || lz == -102);
                boolean nicheCol = Math.abs(lx) == 18 && (lz == -65 || lz == -81 || lz == -97);
                for (int y = BASE_Y + 1; y <= BASE_Y + 7; y++) {
                    Material m = y % 3 == 0 ? Material.CRACKED_STONE_BRICKS : Material.STONE_BRICKS;
                    if (sconceCol && y == BASE_Y + 4) m = Material.SEA_LANTERN;
                    else if (nicheCol && y >= BASE_Y + 2 && y <= BASE_Y + 4) m = Material.CHISELED_DEEPSLATE;
                    else if (nicheCol && y == BASE_Y + 3) m = Material.AMETHYST_BLOCK;
                    chunk.setBlock(rx, y, rz, m);
                }
            } else {
                // Branch divider between West Crypt Passage (x<0) and East Archer Gallery (x>0)
                if (Math.abs(lx) <= 1 && lz >= -88 && lz <= -68 && !(lz >= -79 && lz <= -75)) {
                    for (int y = BASE_Y + 1; y <= BASE_Y + 7; y++) chunk.setBlock(rx, y, rz, Material.DEEPSLATE_BRICKS);
                }
                // Segment 1 low pillars
                if (lz == -62 && Math.abs(lx) == 7) {
                    for (int y = BASE_Y + 1; y <= BASE_Y + 7; y++) chunk.setBlock(rx, y, rz, Material.CHISELED_STONE_BRICKS);
                }
                // East elevated archer balcony with south stair ramp
                if (lz >= -86 && lz <= -73 && lx >= 10 && lx <= 16) {
                    chunk.setBlock(rx, BASE_Y + 1, rz, Material.STONE_BRICKS);
                    chunk.setBlock(rx, BASE_Y + 2, rz, Material.POLISHED_ANDESITE);
                } else if ((lz == -72 || lz == -71) && lx >= 10 && lx <= 14) {
                    chunk.setBlock(rx, BASE_Y + 1, rz, Material.STONE_BRICK_SLAB);
                }
                // Mechanism altar backdrop (east sanctum)
                if (lx == 14 && (lz == -100 || lz == -97)) {
                    for (int y = BASE_Y + 1; y <= BASE_Y + 5; y++) {
                        chunk.setBlock(rx, y, rz, y == BASE_Y + 3 ? Material.AMETHYST_BLOCK : Material.CHISELED_DEEPSLATE);
                    }
                    chunk.setBlock(rx, BASE_Y + 6, rz, Material.SOUL_LANTERN);
                }
                // Ribbed gothic ceiling arches every 8 blocks
                if (lz == -60 || lz == -68 || lz == -76 || lz == -84 || lz == -92 || lz == -100) {
                    if (Math.abs(lx) == 17 && !(lx > 0 && lz >= -86 && lz <= -73)) {
                        for (int y = BASE_Y + 1; y <= BASE_Y + 7; y++) chunk.setBlock(rx, y, rz, Material.CHISELED_DEEPSLATE);
                    }
                    chunk.setBlock(rx, BASE_Y + 7, rz, Material.CHISELED_DEEPSLATE);
                }
                // Giant double Boss Gate frame at lz=-106
                if (lz == -106 && Math.abs(lx) <= 2) {
                    chunk.setBlock(rx, BASE_Y + 5, rz, Material.CRYING_OBSIDIAN);
                    chunk.setBlock(rx, BASE_Y + 6, rz, Material.CHISELED_DEEPSLATE);
                    chunk.setBlock(rx, BASE_Y + 7, rz, Material.STONE_BRICKS);
                }
            }
            chunk.setBlock(rx, BASE_Y + 8, rz, (lx == 0 && Math.abs(lz) % 8 == 0) ? Material.SEA_LANTERN : Material.DEEPSLATE_TILES);
            return;
        }

        // 6. Anti-Crystal Boss Chamber (center (0,-128), radius 17) + Entry Corridor (-111..-107) + 2F Staircase (-149..-144)
        boolean inCorridor = lz <= -107 && lz >= -111 && Math.abs(lx) <= 3;
        boolean inStairAlcove = lz <= -144 && lz >= -149 && Math.abs(lx) <= 3;
        int bdz = lz + 128;
        int bossRSq = lx * lx + bdz * bdz;
        if (inCorridor || inStairAlcove || bossRSq <= 17 * 17) {
            fillUnderCrust(chunk, rx, rz, BASE_Y - 2, BASE_Y - 1, Material.DEEPSLATE_BRICKS);
            if (inCorridor && bossRSq > 17 * 17) {
                chunk.setBlock(rx, BASE_Y, rz, Material.POLISHED_ANDESITE);
                if (Math.abs(lx) == 3) {
                    for (int y = BASE_Y + 1; y <= BASE_Y + 6; y++) chunk.setBlock(rx, y, rz, Material.STONE_BRICKS);
                } else {
                    chunk.setBlock(rx, BASE_Y + 6, rz, lx == 0 ? Material.SEA_LANTERN : Material.DEEPSLATE_TILES);
                }
                return;
            }
            if (inStairAlcove) {
                chunk.setBlock(rx, BASE_Y, rz, Material.POLISHED_ANDESITE);
                if (Math.abs(lx) == 3 || lz == -149) {
                    for (int y = BASE_Y + 1; y <= BASE_Y + 7; y++) {
                        chunk.setBlock(rx, y, rz, y == BASE_Y + 4 && lx == 0 ? Material.AMETHYST_BLOCK : Material.CHISELED_DEEPSLATE);
                    }
                } else {
                    int stepY = lz == -146 ? 1 : lz == -147 ? 2 : lz == -148 ? 3 : 0;
                    for (int y = BASE_Y + 1; y <= BASE_Y + stepY; y++) {
                        chunk.setBlock(rx, y, rz, Material.SMOOTH_QUARTZ);
                    }
                    chunk.setBlock(rx, BASE_Y + 7, rz, lx == 0 ? Material.SEA_LANTERN : Material.DEEPSLATE_TILES);
                }
                return;
            }

            boolean compassLine = (lx == 0 || bdz == 0) && bossRSq > 4 && bossRSq <= 15 * 15;
            Material arenaFloor = (Math.abs(lx) <= 1 && lz <= -142) ? Material.RED_NETHER_BRICKS
                    : bossRSq <= 4 ? Material.AMETHYST_BLOCK
                    : compassLine ? Material.CHISELED_DEEPSLATE
                    : bossRSq <= 56 ? Material.POLISHED_BLACKSTONE_BRICKS
                    : bossRSq <= 100 ? Material.CHISELED_STONE_BRICKS : Material.POLISHED_ANDESITE;
            chunk.setBlock(rx, BASE_Y, rz, arenaFloor);

            boolean southOpen = lz >= -113 && Math.abs(lx) <= 2;
            boolean northOpen = lz <= -142 && Math.abs(lx) <= 2;
            boolean wall = bossRSq > 16 * 16 && !southOpen && !northOpen;
            if (wall) {
                for (int y = BASE_Y + 1; y <= BASE_Y + 10; y++) {
                    Material m = y == BASE_Y + 5 ? Material.CHISELED_STONE_BRICKS : Material.DEEPSLATE_TILES;
                    chunk.setBlock(rx, y, rz, m);
                }
            } else if (lz == -142 && (Math.abs(lx) == 3 || Math.abs(lx) == 4)) {
                // Flanking throne pillars framing the sealed north 2F staircase arch
                for (int y = BASE_Y + 1; y <= BASE_Y + 5; y++) chunk.setBlock(rx, y, rz, Material.CHISELED_DEEPSLATE);
                chunk.setBlock(rx, BASE_Y + 6, rz, Material.SEA_LANTERN);
            } else if (Math.abs(lx) == 9 && Math.abs(bdz) == 9) {
                for (int y = BASE_Y + 1; y <= BASE_Y + 7; y++) chunk.setBlock(rx, y, rz, Material.CHISELED_STONE_BRICKS);
                chunk.setBlock(rx, BASE_Y + 8, rz, Material.CRYING_OBSIDIAN);
                chunk.setBlock(rx, BASE_Y + 9, rz, Material.SEA_LANTERN);
                chunk.setBlock(rx, BASE_Y + 10, rz, Material.AMETHYST_BLOCK);
            } else if (Math.abs(lx) == 7 && (lz == -117 || lz == -123 || lz == -133)) {
                // Six chamber braziers lighting the arena perimeter
                chunk.setBlock(rx, BASE_Y + 1, rz, Material.CHISELED_DEEPSLATE);
                chunk.setBlock(rx, BASE_Y + 2, rz, Material.SOUL_LANTERN);
            }

            if (bossRSq >= 132 && bossRSq <= 289) {
                chunk.setBlock(rx, BASE_Y + 11, rz, Material.DEEPSLATE_TILES);
            }
            if (bossRSq >= 72 && bossRSq <= 156) {
                chunk.setBlock(rx, BASE_Y + 12, rz, Math.abs(lx) == Math.abs(bdz) ? Material.SEA_LANTERN : Material.CHISELED_DEEPSLATE);
            }
            if (bossRSq >= 12 && bossRSq <= 90) {
                chunk.setBlock(rx, BASE_Y + 13, rz, bossRSq <= 20 ? Material.SEA_LANTERN : Material.DEEPSLATE_TILES);
            }
        }
    }

    private static void fillUnderCrust(ChunkData chunk, int rx, int rz, int yMin, int yMax, Material mat) {
        for (int y = yMin; y <= yMax; y++) chunk.setBlock(rx, y, rz, mat);
    }

    @Override public boolean shouldGenerateNoise() { return false; }
    @Override public boolean shouldGenerateSurface() { return false; }
    @Override public boolean shouldGenerateCaves() { return false; }
    @Override public boolean shouldGenerateDecorations() { return false; }
    @Override public boolean shouldGenerateStructures() { return false; }
    @Override public boolean shouldGenerateMobs() { return false; }
    @Override public Location getFixedSpawnLocation(World world, Random random) {
        return new Location(world, 0.5, FLOOR_Y, 42.5, 180f, 0f);
    }

    private static void require(boolean cond, String msg) {
        if (!cond) throw new AssertionError(msg);
    }

    public static void main(String[] args) {
        require(zoneAtCoords(0, 0, 0.5, FLOOR_Y, 42.5) == Zone.TOWN_OF_BEGINNINGS, "spawn in Town of Beginnings");
        require(zoneAtCoords(0, 0, 0.5, FLOOR_Y, 28.5).isSafeZone(), "Town Teleport Gate safe zone");
        require(zoneAtCoords(0, 0, -12.5, FLOOR_Y, 34.5) == Zone.TOWN_OF_BEGINNINGS, "Black Iron Palace monument zone");
        require(zoneAtCoords(0, 0, 0.5, FLOOR_Y, 0.5) == Zone.ORIGIN_PLAINS, "Origin Plains center");
        require(zoneAtCoords(0, 0, -28.5, FLOOR_Y, -4.5) == Zone.HORUNKA_VILLAGE && Zone.HORUNKA_VILLAGE.isSafeZone(), "Horunka safe outpost");
        require(zoneAtCoords(0, 0, -48.5, FLOOR_Y, -11.5) == Zone.FOREST_OF_WANDERING, "Forest of Wandering clearing");
        require(zoneAtCoords(0, 0, 0.5, FLOOR_Y, -38.5) == Zone.TOLBANA && Zone.TOLBANA.isSafeZone(), "Tolbana amphitheater safe zone");
        require(zoneAtCoords(0, 0, 10.5, FLOOR_Y, -98.5) == Zone.LABYRINTH, "Labyrinth mechanism zone");
        require(zoneAtCoords(0, 0, 0.5, FLOOR_Y, -128.0) == Zone.BOSS_ROOM, "Boss chamber zone");
        require(zoneAtCoords(0, 0, 0.5, BASE_Y + 13.0, -128.0) == Zone.BOSS_ROOM, "Boss dome ceiling inside zone");
        require(zoneAtCoords(0, 0, 0.5, FLOOR_Y, -146.5) == Zone.BOSS_ROOM, "2F spiral staircase alcove inside zone");
        require(zoneAtCoords(0, 0, 0.5, 40.0, 0.0) == Zone.VOID, "low y in void");
        require(zoneAtCoords(320, 0, 320.5, FLOOR_Y, 42.5) == Zone.TOWN_OF_BEGINNINGS, "F2 sector spawn safe zone");
        System.out.println("SPIRE_WORLD_TESTS_PASSED");
    }
}
