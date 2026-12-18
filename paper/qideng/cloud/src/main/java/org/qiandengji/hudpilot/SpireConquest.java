package org.qiandengji.hudpilot;

import city.qideng.session.Session;
import io.papermc.paper.datacomponent.item.ResolvableProfile;
import io.papermc.paper.dialog.Dialog;
import io.papermc.paper.registry.data.dialog.ActionButton;
import io.papermc.paper.registry.data.dialog.DialogBase;
import io.papermc.paper.registry.data.dialog.action.DialogAction;
import io.papermc.paper.registry.data.dialog.type.DialogType;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import net.kyori.adventure.bossbar.BossBar;
import net.kyori.adventure.key.Key;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickCallback;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.title.Title;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.attribute.Attribute;
import org.bukkit.block.Block;
import org.bukkit.block.data.BlockData;
import org.bukkit.entity.Display;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Interaction;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.Mannequin;
import org.bukkit.entity.Player;
import org.bukkit.entity.TextDisplay;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.entity.EntityMountEvent;
import org.bukkit.event.entity.EntityTargetLivingEntityEvent;
import org.bukkit.event.entity.EntityTransformEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerItemDamageEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.LeatherArmorMeta;
import org.bukkit.profile.PlayerTextures;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.scoreboard.Team;
import org.bukkit.util.BlockVector;
import org.bukkit.util.Transformation;
import org.bukkit.util.Vector;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * SAO-style Floor 1 conquest coordinator inside the dedicated qideng:spire dimension.
 * Implements Town of Beginnings & Black Iron Palace, Origin Plains, Horunka "Secret Medicine of the Forest"
 * side quest (Anneal Blade), Tolbana Amphitheater checkpoint & Argo beta-guidebook misdirection,
 * branching Labyrinth Tower, and 4-bar Anti-Crystal Ilfang Boss raid with Nodachi twist & Coat of Midnight.
 */
final class SpireConquest implements Listener {
    private static final double[] RING_COS = new double[24], RING_SIN = new double[24];
    private static final Particle.DustOptions DUST_GOLD = new Particle.DustOptions(Color.fromRGB(0xEFBF7A), 1.4f);

    static {
        for (int i = 0; i < 24; i++) {
            double a = i * Math.PI / 12.0;
            RING_COS[i] = Math.cos(a);
            RING_SIN[i] = Math.sin(a);
        }
    }

    private enum Role {
        FIELD_BOAR, FIELD_WOLF, FOREST_NEPENTHES, LAB_KOBOLD, LAB_ARCHER, LAB_CAPTAIN, BOSS, BOSS_GUARD
    }

    private static final class MobUnit {
        final String id;
        final String name;
        final Role role;
        final Mannequin body;
        final double homeX, homeY, homeZ;
        final double patrolRadius, leashRadius, reach, moveSpeed;
        final boolean ranged;
        final int maxHp, baseArm, hitDamage;
        int hp, impactAge, nextAttackAge = 24, attackCount;
        double markX, markZ, telegraphRadius, leapStartX, leapStartZ;
        long staggerUntilMs;
        boolean alive = true;
        SkyBossRig rig;

        MobUnit(String id, String name, Role role, Mannequin body,
                double homeX, double homeY, double homeZ,
                double patrolRadius, double leashRadius, double reach, double moveSpeed,
                boolean ranged, int maxHp, int baseArm, int hitDamage) {
            this.id = id;
            this.name = name;
            this.role = role;
            this.body = body;
            this.homeX = homeX;
            this.homeY = homeY;
            this.homeZ = homeZ;
            this.patrolRadius = patrolRadius;
            this.leashRadius = leashRadius;
            this.reach = reach;
            this.moveSpeed = moveSpeed;
            this.ranged = ranged;
            this.maxHp = maxHp;
            this.baseArm = baseArm;
            this.hitDamage = hitDamage;
            this.hp = maxHp;
        }
    }

    private static final class SpireRun {
        final Player player;
        final SpireFloorSpec.FloorSpec spec;
        final BossBar bar = BossBar.bossBar(Component.empty(), 1f, BossBar.Color.GREEN, BossBar.Overlay.PROGRESS);
        final SkyCombatRules.CombatState combat = new SkyCombatRules.CombatState();
        final List<MobUnit> mobs = new ArrayList<>();
        final Map<UUID, String> shrineRoles = new HashMap<>();
        final List<Entity> shrineEntities = new ArrayList<>();
        final Set<BlockVector> gateBarrierBlocks = new HashSet<>();
        final Set<BlockVector> chamberDoorBlocks = new HashSet<>();
        final Set<BlockVector> stairSealBlocks = new HashSet<>();
        final Set<BlockVector> telegraphBlocks = new HashSet<>();

        SkyMenus.ArenaStats stats;
        SkyCombatRules.CombatProfile combatProfile;
        String archetype;
        SpireWorld.Zone lastZone = SpireWorld.Zone.TOWN_OF_BEGINNINGS;
        int hp, maxHp;
        int healCharges = 3, antidoteCharges = 2, teleportCharges = 1;
        int nepenthesKilled, lastBossBar, telegraphStartAge;
        boolean tolbanaReached, horunkaQuestAccepted, annealBladeEarned;
        boolean intelRead, mechanismUnlocked, bossActive, bossCleared, bossPhase3Swapped, bossReinforced, bossLeapTelegraph;
        boolean cloakEnabled = true;
        long startedMs, bossStartedMs, nextHitMs;
        long skillRecoveryUntilMs, switchWindowUntilMs, parryUntilMs;
        long debuffUntilMs, debuffImmuneUntilMs, nextDebuffTickMs;
        long suppressSkillUntilMs;
        int age, dodgeUntilAge, hits, guardSpawnSeq;
        String activeDebuff;
        TextDisplay telegraphText;
        MobUnit bossUnit;
        SkyBossRig playerCloakRig;

        SpireRun(Player player, SpireFloorSpec.FloorSpec spec, SkyMenus.ArenaStats stats) {
            this.player = player;
            this.spec = spec;
            this.stats = stats;
            this.combatProfile = SkyCombatRules.CombatProfile.from(stats);
            this.archetype = stats.weapon().archetype();
            this.maxHp = stats.maxHp();
            this.hp = this.maxHp;
            this.lastBossBar = spec.bossBars();
            this.startedMs = System.currentTimeMillis();
            this.combat.initForMatch(this.combatProfile, this.startedMs);
        }
    }

    private final SkyCity plugin;
    private final World sky;
    private final World spireWorld;
    private final HubStore store;
    private final ContentRegistry catalog;
    private final SkyGear gear;
    private final SkyCourt court;
    private final SpireFloorSpec specs;
    private final Map<UUID, SpireRun> runs = new HashMap<>();
    private final Map<UUID, MobUnit> mobByEntity = new HashMap<>();
    private final Map<UUID, SpireRun> ownerByEntity = new HashMap<>();
    private final Map<UUID, UUID> dialogTokens = new HashMap<>();
    private final BukkitTask ticker;
    private boolean closed;

    SpireConquest(
            SkyCity plugin,
            World sky,
            World spireWorld,
            HubStore store,
            ContentRegistry catalog,
            SkyGear gear,
            SkyCourt court,
            SpireFloorSpec specs) {
        this.plugin = plugin;
        this.sky = sky;
        this.spireWorld = spireWorld;
        this.store = store;
        this.catalog = catalog;
        this.gear = gear;
        this.court = court;
        this.specs = specs;
        this.ticker = Bukkit.getScheduler().runTaskTimer(plugin, this::tick, 2L, 2L);
    }

    static int bossBarIndex(int hp, int maxHp, int bars) {
        if (hp <= 0 || maxHp <= 0 || bars <= 1) return 1;
        int idx = (int) Math.ceil((hp * (double) bars) / maxHp);
        return Math.clamp(idx, 1, bars);
    }

    static float bossBarProgress(int hp, int maxHp, int bars) {
        if (hp <= 0 || maxHp <= 0) return 0f;
        if (bars <= 1) return Math.clamp((float) hp / maxHp, 0f, 1f);
        int idx = bossBarIndex(hp, maxHp, bars);
        double barSpan = maxHp / (double) bars;
        double floor = (idx - 1) * barSpan;
        return (float) Math.clamp((hp - floor) / barSpan, 0.0, 1.0);
    }

    static BossBar.Color bossBarColor(int barIndex, int bars) {
        if (bars <= 1 || barIndex <= 1) return BossBar.Color.RED;
        if (barIndex >= bars) return BossBar.Color.GREEN;
        if (bars >= 4 && barIndex == 2) return BossBar.Color.PINK;
        return BossBar.Color.YELLOW;
    }

    static boolean shouldTriggerPhase3(int hp, int maxHp, double swapThreshold, boolean alreadySwapped) {
        return !alreadySwapped && hp > 0 && maxHp > 0 && hp <= maxHp * swapThreshold;
    }

    static boolean isAntiCrystalBlocked(boolean bossActive, SpireWorld.Zone zone) {
        return bossActive || zone == SpireWorld.Zone.BOSS_ROOM;
    }

    static double computeSwitchBonus(boolean switchActive) {
        return switchActive ? 1.25 : 1.0;
    }

    static double computeStaggerBonus(boolean staggered) {
        return staggered ? 1.25 : 1.0;
    }

    static double computeAnnealBonus(boolean annealBladeEarned) {
        return annealBladeEarned ? 1.18 : 1.0;
    }

    private boolean eligibleDomain(Player p) {
        return !closed && p != null && p.isOnline() && !p.isDead() && p.isValid()
                && Session.ready(p) && !plugin.returning(p) && plugin.isSkyDomain(p.getWorld());
    }

    private boolean ownsFloor1LaTrophy(UUID playerId) {
        return store.getCodexEntries(playerId, "spire_la").stream()
                .anyMatch(e -> "spire_la:f1".equals(e.entryId()));
    }

    void openGateDialog(Player p) {
        if (!eligibleDomain(p)) return;
        UUID id = p.getUniqueId();
        UUID token = UUID.randomUUID();
        dialogTokens.put(id, token);

        SpireFloorSpec.FloorSpec f1 = specs.floor(1);
        HubStore.SpireConquestRecord first = store.getSpireConquest(1);
        String monumentLine = first == null
                ? "第 1 层全服首杀碑：尚待留名（等待首支/首位开拓者）"
                : "第 1 层全服首杀碑：终结者 " + first.firstLaName() + "（" + first.durationSec() + "s）";
        boolean hasLa = ownsFloor1LaTrophy(id);
        boolean hasClear = store.getCodexEntries(id, "spire_conquest").stream()
                .anyMatch(e -> "spire_floor:f1".equals(e.entryId()));
        SkyMenus.ArenaStats stats = SkyMenus.computeStats(p, catalog, store);

        String summary = "全塔共 " + specs.totalFloors() + " 层，当前开放第 1-" + specs.openFloors() + " 层（2F-100F 封印蓄势中）。\n"
                + "· 第 1 层 · " + f1.name() + "（" + f1.theme() + "）：领主「" + f1.bossName() + "」(" + f1.bossBars() + " 管血 " + f1.bossHp() + " HP)\n"
                + "· 个人记录：" + (hasClear ? "已攻略第 1 层" : "未通关") + " | 尾刀荣誉：" + (hasLa ? f1.laTrophy() : "未获得") + "\n"
                + "· " + monumentLine + "\n"
                + "· 当前武装：" + stats.shortSummary();

        List<ActionButton> buttons = plugin.isSpireWorld(p.getWorld())
                ? List.of(
                        button(id, token, "安全区整备（补满结晶）", () -> restockSafeZone(p)),
                        button(id, token, "攻略首杀碑", () -> plugin.openBoard(p, "conquest")),
                        button(id, token, "返回栖灯云城", () -> leaveToSky(p)),
                        button(id, token, "关闭", () -> {}))
                : List.of(
                        button(id, token, "踏入第 1 层 · 起始之镇", () -> enterFloor(p, 1)),
                        button(id, token, "攻略首杀碑", () -> plugin.openBoard(p, "conquest")),
                        button(id, token, "返回圣塔极速试炼", () -> plugin.openMenu(p, "spire")),
                        button(id, token, "关闭", () -> {}));

        p.showDialog(Dialog.create(factory -> factory.empty()
                .base(DialogBase.builder(Component.text("艾恩葛朗特 · 逐层攻略转移门", NamedTextColor.AQUA))
                        .pause(false).canCloseWithEscape(true)
                        .body(SkyUiCards.glazedOrNative(p, plugin.pack.active(p), SkyUiCards.BANNER_SPIRE,
                                "艾恩葛朗特 · 逐层攻略转移门", Material.NETHER_STAR, summary))
                        .build())
                .type(DialogType.multiAction(buttons, null, 2))));
    }

    void openBossDoorDialog(Player p) {
        SpireRun run = runs.get(p.getUniqueId());
        if (run == null || !eligibleDomain(p) || !plugin.isSpireWorld(p.getWorld())) return;
        if (!run.mechanismUnlocked) {
            p.sendMessage("第 1 层迷宫塔机关尚未解除，请先击败东侧「废墟狗头人精锐哨长」并启动迷宫机关台。");
            return;
        }
        if (run.bossActive) {
            p.sendMessage("领主战已在进行中，击败「" + run.spec.bossName() + "」即可突破第 1 层！");
            return;
        }
        if (run.bossCleared) {
            p.sendMessage("第 1 层头目已被击破！大殿北侧通往第 2 层「乌尔巴斯」的螺旋石阶已开启。");
            return;
        }
        UUID id = p.getUniqueId();
        UUID token = UUID.randomUUID();
        dialogTokens.put(id, token);
        String summary = "前方是「" + SpireWorld.Zone.BOSS_ROOM.label + "」，进入后：\n"
                + "· 转移结晶失效（反水晶空间），大殿巨门闭合直至决出胜负\n"
                + "· 守层领主「" + run.spec.bossName() + "」拥有 " + run.spec.bossBars() + " 管生命（" + run.spec.bossHp() + " HP），并率领 3 名废墟狗头人卫兵\n"
                + "· 阿尔戈封测情报：领主在最终红血槽可能改变武器；地面红黑蓄力预警可用 F 键闪避或格挡反制！";
        List<ActionButton> buttons = List.of(
                button(id, token, "推开巨门 · 迎战伊尔方", () -> startBossEncounter(p)),
                button(id, token, "再整备片刻", () -> {}));
        p.showDialog(Dialog.create(factory -> factory.empty()
                .base(DialogBase.builder(Component.text("第 1 层头目大殿巨门 · 攻略确认", NamedTextColor.RED))
                        .pause(false).canCloseWithEscape(true)
                        .body(SkyUiCards.glazedOrNative(p, plugin.pack.active(p), SkyUiCards.BANNER_SPIRE,
                                "第 1 层头目大殿巨门 · 攻略确认", Material.NETHERITE_AXE, summary))
                        .build())
                .type(DialogType.multiAction(buttons, null, 2))));
    }

    private ActionButton button(UUID id, UUID token, String label, Runnable action) {
        var click = DialogAction.customClick((view, audience) -> {
            if (!(audience instanceof Player player) || !player.getUniqueId().equals(id)) return;
            if (!plugin.isEnabled() || closed) return;
            Bukkit.getScheduler().runTask(plugin, () -> {
                if (!dialogTokens.remove(id, token) || !eligibleDomain(player)) return;
                action.run();
            });
        }, ClickCallback.Options.builder().uses(1).lifetime(Duration.ofSeconds(90)).build());
        return ActionButton.create(Component.text(label), null, 150, click);
    }

    void enterFloor(Player p, int floorId) {
        if (!eligibleDomain(p)) return;
        SpireFloorSpec.FloorSpec spec = specs.floor(floorId);
        if (spec == null) {
            p.sendMessage("艾恩葛朗特共有 1-" + specs.totalFloors() + " 层，目标楼层不存在。");
            return;
        }
        if (!spec.open()) {
            p.sendMessage("第 " + floorId + " 层（" + spec.theme() + "）目前处于封印状态，当前开放第 1-" + specs.openFloors() + " 层。");
            return;
        }
        if (plugin.isInDuel(p) || court.isBusy(p)) {
            p.sendMessage("请先结束当前东斗技场或圣塔极速试炼，再前往逐层攻略。");
            return;
        }
        if ((p.getGameMode() != GameMode.SURVIVAL && p.getGameMode() != GameMode.ADVENTURE)
                || p.isInsideVehicle() || !p.getItemOnCursor().isEmpty()) {
            p.sendMessage("请以生存或冒险模式步行并空出鼠标物品后再踏入攻略楼层。");
            return;
        }

        cleanupPlayer(p, false);
        // Exit any sky gear mode BEFORE changing world so PlayerChangedWorldEvent never strips the spire session.
        gear.exitSession(p);

        Location dest = SpireWorld.safePlazaLoc(spireWorld, spec);
        if (p.getWorld() == spireWorld) {
            p.teleport(dest);
            p.setFallDistance(0f);
            p.setVelocity(new Vector());
            initRunAfterArrival(p, spec);
            return;
        }
        spireWorld.getChunkAtAsync(dest, true).whenComplete((chunk, err) -> {
            if (!plugin.isEnabled() || closed) return;
            Bukkit.getScheduler().runTask(plugin, () -> {
                if (!p.isOnline() || p.isDead() || !Session.ready(p) || p.getWorld() != sky) return;
                if (err != null || chunk == null || !chunk.isLoaded() || !p.teleport(dest)) {
                    p.sendMessage("第 " + floorId + " 层转移门暂未就绪，请稍后再试。");
                    return;
                }
                p.setFallDistance(0f);
                p.setVelocity(new Vector());
                initRunAfterArrival(p, spec);
            });
        });
    }

    private void initRunAfterArrival(Player p, SpireFloorSpec.FloorSpec spec) {
        if (!p.isOnline() || p.isDead() || p.getWorld() != spireWorld) return;
        SkyMenus.ArenaStats stats = SkyMenus.computeStats(p, catalog, store);
        SpireRun run = new SpireRun(p, spec, stats);
        if (!gear.equipSpireLoadout(p, stats, run.healCharges, run.antidoteCharges, run.teleportCharges, false)) {
            p.teleport(plugin.plazaLocation());
            p.sendMessage("未能配置圣塔攻略武装，已安全送回星泉广场。");
            return;
        }
        runs.put(p.getUniqueId(), run);
        spawnShrines(run);
        applyBossBarrier(run);
        applyStairSeal(run);
        spawnFloorOneMobs(run);
        refreshPlayerCloak(run);
        p.showBossBar(run.bar);
        updateHudBar(run, System.currentTimeMillis());

        p.playSound(p, Sound.BLOCK_PORTAL_TRAVEL, 0.45f, 1.3f);
        p.showTitle(Title.title(
                Component.text("第 1 层 · " + spec.name(), NamedTextColor.AQUA),
                Component.text("起始之镇 · 圈内安全区 · 西赴霍伦卡 · 北征托尔巴纳", NamedTextColor.GOLD),
                Title.Times.times(Duration.ofMillis(200), Duration.ofMillis(2000), Duration.ofMillis(400))));
        p.sendMessage(Component.text("已抵达艾恩葛朗特第 1 层「起始之镇」！", NamedTextColor.AQUA)
                .append(Component.text(" 可西览黑铁宫生命之碑，北出起始原野（西拐霍伦卡村可接支线《森林的秘药》），或直上托尔巴纳与迷宫塔。", NamedTextColor.GRAY)));
    }

    void leaveToSky(Player p) {
        if (!p.isOnline() || p.isDead()) return;
        cleanupPlayer(p, false);
        gear.exitSession(p);
        if (p.getWorld() == spireWorld) {
            p.teleport(plugin.plazaLocation());
            p.setFallDistance(0f);
            p.setVelocity(new Vector());
        }
        p.sendMessage("已离开艾恩葛朗特第 1 层，返回栖灯云城星泉广场。");
    }

    void rescueVoid(Player p) {
        if (!p.isOnline() || p.isDead() || p.getWorld() != spireWorld) return;
        SpireRun run = runs.get(p.getUniqueId());
        Location safe = run == null
                ? SpireWorld.safePlazaLoc(spireWorld, specs.floor(1))
                : run.bossActive ? SpireWorld.bossEntryLoc(spireWorld, run.spec)
                : run.tolbanaReached ? SpireWorld.tolbanaPlazaLoc(spireWorld, run.spec)
                : SpireWorld.safePlazaLoc(spireWorld, run.spec);
        p.teleport(safe);
        p.setFallDistance(0f);
        p.setVelocity(new Vector());
        p.playSound(p, Sound.ENTITY_ENDERMAN_TELEPORT, 0.6f, 1.3f);
        p.sendActionBar(Component.text("星风托举 · 已送回层内安全立足点", NamedTextColor.AQUA));
    }

    void restockSafeZone(Player p) {
        SpireRun run = runs.get(p.getUniqueId());
        if (run == null || p.getWorld() != spireWorld) return;
        SpireWorld.Zone zone = SpireWorld.zoneAt(run.spec, p.getLocation());
        if (!zone.isSafeZone() || run.bossActive) {
            p.sendMessage("仅可在圈内安全区（起始之镇 / 霍伦卡村 / 托尔巴纳）补充结晶与生命。");
            return;
        }
        run.hp = run.maxHp;
        run.healCharges = Math.max(run.healCharges, 3);
        run.antidoteCharges = Math.max(run.antidoteCharges, 2);
        run.teleportCharges = Math.max(run.teleportCharges, 1);
        run.activeDebuff = null;
        run.debuffUntilMs = 0L;
        gear.syncSpireCrystals(p, run.healCharges, run.antidoteCharges, run.teleportCharges);
        updateHudBar(run, System.currentTimeMillis());
        p.playSound(p, Sound.BLOCK_AMETHYST_BLOCK_CHIME, 0.7f, 1.3f);
        p.sendMessage(zone.label + "整备完毕：生命已回满，回复/解毒/转移结晶已补足 ("
                + run.healCharges + "/" + run.antidoteCharges + "/" + run.teleportCharges + ")。");
    }

    void toggleCloak(Player p) {
        if (!eligibleDomain(p)) return;
        UUID id = p.getUniqueId();
        SpireRun run = runs.get(id);
        boolean unlocked = ownsFloor1LaTrophy(id) || (run != null && run.bossCleared);
        if (!unlocked) {
            p.sendMessage("你尚未夺取第 1 层 LA 战利品「午夜大衣」（需亲手终结狗头人领主·伊尔方）。");
            return;
        }
        if (run == null) {
            p.sendMessage("你已拥有第 1 层传奇披风「午夜大衣」！进入第 1 层并开启 /sky pack 时将自动披挂外观。");
            return;
        }
        run.cloakEnabled = !run.cloakEnabled;
        refreshPlayerCloak(run);
        if (!plugin.pack.active(p)) {
            p.sendMessage("已" + (run.cloakEnabled ? "开启" : "收起") + "「午夜大衣」外观偏好；开启 /sky pack 后即可显示立体黑衣。");
            return;
        }
        p.playSound(p, Sound.ITEM_ARMOR_EQUIP_LEATHER, 0.75f, 1.1f);
        p.sendMessage(run.cloakEnabled ? "✦ 已披上「午夜大衣」立体黑风衣外观！" : "已收起「午夜大衣」外观展示。");
    }

    void sendStatus(Player p) {
        SpireRun run = runs.get(p.getUniqueId());
        if (run == null) {
            HubStore.SpireConquestRecord rec = store.getSpireConquest(1);
            String monument = rec == null ? "尚无首杀记录" : "首杀留名 " + rec.firstLaName() + " (" + rec.durationSec() + "s)";
            p.sendMessage("当前未在艾恩葛朗特第 1 层内。" + specs.floor(1).name() + "：" + monument + "。使用 /sky spire enter 1 进入。");
            return;
        }
        long aliveField = run.mobs.stream().filter(m -> m.alive && !m.body.isDead()).count();
        SpireWorld.Zone zone = SpireWorld.zoneAt(run.spec, p.getLocation());
        p.sendMessage("第 " + run.spec.floorId() + " 层状态 · 区域=" + zone.label
                + " | HP=" + run.hp + "/" + run.maxHp
                + " | 托尔巴纳=" + (run.tolbanaReached ? "已锚定" : "未抵达")
                + " | 秘药=" + (run.annealBladeEarned ? "韧炼之剑已获" : run.nepenthesKilled + "/2")
                + " | 机关=" + (run.mechanismUnlocked ? "已开启" : "封印中")
                + " | 活跃魔物=" + aliveField
                + " | 结晶 愈" + run.healCharges + "/解" + run.antidoteCharges + "/转" + run.teleportCharges);
    }

    void refreshPackVisuals(Player p) {
        SpireRun run = runs.get(p.getUniqueId());
        if (run == null || p.getWorld() != spireWorld) return;
        boolean packLoaded = plugin.pack.active(p);
        gear.equipSpireLoadout(p, run.stats, run.healCharges, run.antidoteCharges, run.teleportCharges, run.annealBladeEarned);
        refreshPlayerCloak(run);
        for (MobUnit u : List.copyOf(run.mobs)) {
            if (!u.alive || !u.body.isValid()) continue;
            if (u.role == Role.BOSS) {
                applyBossVisuals(p, u, run.spec, run.bossPhase3Swapped);
            } else if (u.role == Role.FOREST_NEPENTHES) {
                applyNepenthesFallbackEquipment(u, !packLoaded);
                attachOrRefreshRig(p, u, run.spec, false);
            } else if (u.role == Role.FIELD_BOAR || u.role == Role.LAB_CAPTAIN) {
                attachOrRefreshRig(p, u, run.spec, false);
            }
        }
    }

    boolean isInSpireRun(Player p) {
        return p != null && runs.containsKey(p.getUniqueId());
    }

    private void refreshPlayerCloak(SpireRun run) {
        if (run.playerCloakRig != null) {
            run.playerCloakRig.destroy();
            run.playerCloakRig = null;
        }
        Player p = run.player;
        boolean ownsCloak = run.bossCleared || ownsFloor1LaTrophy(p.getUniqueId());
        if (ownsCloak && run.cloakEnabled && plugin.pack.active(p) && p.getWorld() == spireWorld) {
            run.playerCloakRig = SkyBossRig.attachPlayerCloakRig(plugin, p, p);
        }
    }

    private void spawnShrines(SpireRun run) {
        spawnShrine(run, SpireWorld.gateShrineLoc(spireWorld, run.spec), "gate",
                Material.NETHER_STAR, "起始之镇 · 转移门控制碑");
        spawnShrine(run, SpireWorld.monumentShrineLoc(spireWorld, run.spec), "monument",
                Material.OBSIDIAN, "黑铁宫 · 生命之碑与首杀碑");
        spawnShrine(run, SpireWorld.horunkaQuestLoc(spireWorld, run.spec), "horunka_quest",
                Material.LILY_OF_THE_VALLEY, "霍伦卡药师 · 支线《森林的秘药》");
        spawnShrine(run, SpireWorld.tolbanaGateLoc(spireWorld, run.spec), "tolbana_gate",
                Material.AMETHYST_CLUSTER, "托尔巴纳 · 转移门整备台");
        spawnShrine(run, SpireWorld.diavelShrineLoc(spireWorld, run.spec), "diavel",
                Material.IRON_SWORD, "迪亚贝尔 · 攻略会议动员");
        spawnShrine(run, SpireWorld.argoShrineLoc(spireWorld, run.spec), "argo",
                Material.WRITABLE_BOOK, "「鼠」阿尔戈 · 封测攻略书");
        spawnShrine(run, SpireWorld.mechanismLoc(spireWorld, run.spec), "mechanism",
                Material.BEACON, "迷宫机关台 · 击破精锐哨长开启");
        spawnShrine(run, SpireWorld.bossDoorLoc(spireWorld, run.spec), "boss_door",
                Material.NETHERITE_AXE, "第 1 层头目大殿巨门 · 迎战伊尔方");
    }

    private void spawnShrine(SpireRun run, Location base, String role, Material icon, String title) {
        Player p = run.player;
        Interaction inter = spireWorld.spawn(base, Interaction.class, i -> {
            i.setVisibleByDefault(false);
            i.setPersistent(false);
            i.setInteractionWidth(1.4f);
            i.setInteractionHeight(2.1f);
            i.addScoreboardTag("qd_spire_shrine");
        });
        ItemDisplay item = spireWorld.spawn(base.clone().add(0, 1.3, 0), ItemDisplay.class, d -> {
            d.setVisibleByDefault(false);
            d.setPersistent(false);
            d.setInvulnerable(true);
            d.setGravity(false);
            d.setBillboard(Display.Billboard.CENTER);
            d.setItemStack(ItemStack.of(icon));
            d.setTransformation(new Transformation(new Vector3f(), new Quaternionf(), new Vector3f(0.85f), new Quaternionf()));
        });
        TextDisplay label = spireWorld.spawn(base.clone().add(0, 2.2, 0), TextDisplay.class, d -> {
            d.setVisibleByDefault(false);
            d.setPersistent(false);
            d.setInvulnerable(true);
            d.setGravity(false);
            d.setBillboard(Display.Billboard.CENTER);
            d.setShadowed(true);
            d.setBackgroundColor(Color.fromARGB(130, 14, 18, 30));
            d.setBrightness(new Display.Brightness(15, 15));
            d.text(Component.text(title, NamedTextColor.AQUA));
        });
        run.shrineRoles.put(inter.getUniqueId(), role);
        run.shrineEntities.add(inter);
        run.shrineEntities.add(item);
        run.shrineEntities.add(label);
        ownerByEntity.put(inter.getUniqueId(), run);
        p.showEntity(plugin, inter);
        p.showEntity(plugin, item);
        p.showEntity(plugin, label);
    }

    private void spawnFloorOneMobs(SpireRun run) {
        int gx = run.spec.gridX(), gz = run.spec.gridZ();
        double y = SpireWorld.FLOOR_Y;
        // Origin Plains: Frenzy Boars + Dire Wolf
        spawnMob(run, "f1_boar_west", "狂暴野猪", Role.FIELD_BOAR,
                gx - 7.5, y, gz + 2.5, 4.5, 11.0, 2.8, 0.17, false, 75, 5, 12,
                "zuri", false, Material.IRON_AXE, null, Material.LEATHER_CHESTPLATE, 0x4b3022, 1.0);
        spawnMob(run, "f1_boar_east", "狂暴野猪", Role.FIELD_BOAR,
                gx + 8.5, y, gz - 7.5, 4.5, 11.0, 2.8, 0.17, false, 75, 5, 12,
                "zuri", false, Material.IRON_AXE, null, Material.LEATHER_CHESTPLATE, 0x4b3022, 1.0);
        spawnMob(run, "f1_dire_wolf", "恐狼", Role.FIELD_WOLF,
                gx + 6.5, y, gz - 15.5, 4.5, 11.0, 2.9, 0.19, false, 85, 6, 14,
                "noor", false, Material.IRON_SWORD, null, Material.LEATHER_CHESTPLATE, 0x495360, 0.96);
        // Forest of Wandering: Little Nepenthes (Side quest "Secret Medicine of the Forest")
        spawnMob(run, "f1_nepenthes_north", "小捕人草", Role.FOREST_NEPENTHES,
                gx - 48.5, y, gz - 11.5, 3.8, 10.5, 9.5, 0.12, true, 85, 4, 12,
                "ari", true, Material.STICK, null, Material.LEATHER_CHESTPLATE, 0x2e7d46, 0.95);
        spawnMob(run, "f1_nepenthes_south", "小捕人草", Role.FOREST_NEPENTHES,
                gx - 54.5, y, gz + 2.5, 3.8, 10.5, 9.5, 0.12, true, 85, 4, 12,
                "ari", true, Material.STICK, null, Material.LEATHER_CHESTPLATE, 0x2e7d46, 0.95);
        // Labyrinth Tower: Ruin Kobold Troopers, Archer, and Sentinel Captain
        spawnMob(run, "f1_kobold_trooper_c", "废墟狗头人步兵", Role.LAB_KOBOLD,
                gx + 4.5, y, gz - 62.5, 4.8, 12.0, 3.0, 0.17, false, 110, 10, 15,
                "noor", false, Material.IRON_SWORD, Material.SHIELD, Material.IRON_CHESTPLATE, null, 1.05);
        spawnMob(run, "f1_kobold_trooper_w", "废墟狗头人步兵", Role.LAB_KOBOLD,
                gx - 9.5, y, gz - 74.5, 4.8, 12.0, 3.0, 0.17, false, 110, 10, 15,
                "noor", false, Material.IRON_AXE, Material.SHIELD, Material.IRON_CHESTPLATE, null, 1.05);
        spawnMob(run, "f1_kobold_archer", "废墟狗头人弓哨", Role.LAB_ARCHER,
                gx + 12.5, SpireWorld.BASE_Y + 3.0, gz - 79.5, 2.0, 3.5, 13.0, 0.08, true, 90, 6, 14,
                "ari", true, Material.BOW, null, Material.LEATHER_CHESTPLATE, 0x54b8a6, 1.0);
        spawnMob(run, "f1_kobold_captain", "废墟狗头人精锐哨长", Role.LAB_CAPTAIN,
                gx + 5.5, y, gz - 95.5, 5.0, 13.0, 3.2, 0.19, false, 155, 14, 18,
                "kai", false, Material.NETHERITE_AXE, Material.SHIELD, Material.DIAMOND_CHESTPLATE, null, 1.15);
    }

    private MobUnit spawnMob(
            SpireRun run, String id, String name, Role role,
            double x, double y, double z, double patrolRadius, double leashRadius, double reach, double speed,
            boolean ranged, int maxHp, int arm, int damage,
            String skinName, boolean slim, Material hand, Material offHand, Material chest, Integer chestDye, double scale) {
        Location at = new Location(spireWorld, x, y, z, 0f, 0f);
        Mannequin body = court.spawnMannequinBody(at, id, skinName, slim, hand, offHand, chest, chestDye, true, "qd_spire_mob", scale);
        MobUnit unit = new MobUnit(id, name, role, body, x, y, z, patrolRadius, leashRadius, reach, speed, ranged, maxHp, arm, damage);
        run.mobs.add(unit);
        mobByEntity.put(body.getUniqueId(), unit);
        ownerByEntity.put(body.getUniqueId(), run);
        refreshMobLabel(unit, run.spec.bossBars(), System.currentTimeMillis());
        run.player.showEntity(plugin, body);
        if (role == Role.FOREST_NEPENTHES && plugin.pack.active(run.player)) {
            applyNepenthesFallbackEquipment(unit, false);
        }
        attachOrRefreshRig(run.player, unit, run.spec, false);
        return unit;
    }

    private void applyNepenthesFallbackEquipment(MobUnit plant, boolean visibleFallback) {
        if (!plant.body.isValid()) return;
        plant.body.setInvisible(!visibleFallback);
        var eq = plant.body.getEquipment();
        eq.clear();
        if (visibleFallback) {
            eq.setItemInMainHand(ItemStack.of(Material.STICK));
            ItemStack chest = ItemStack.of(Material.LEATHER_CHESTPLATE);
            if (chest.getItemMeta() instanceof LeatherArmorMeta lam) {
                lam.setColor(Color.fromRGB(0x2e7d46));
                chest.setItemMeta(lam);
            }
            eq.setChestplate(chest);
        }
    }

    private void attachOrRefreshRig(Player viewer, MobUnit unit, SpireFloorSpec.FloorSpec spec, boolean phase3) {
        if (unit.rig != null) {
            unit.rig.destroy();
            unit.rig = null;
        }
        if (!unit.alive || !unit.body.isValid() || !plugin.pack.active(viewer)) return;
        unit.rig = switch (unit.role) {
            case BOSS -> SkyBossRig.attachBossRig(plugin, viewer, unit.body, spec.bossScale(), phase3);
            case FIELD_BOAR -> SkyBossRig.attachBoarRig(plugin, viewer, unit.body, 1.0);
            case FOREST_NEPENTHES -> SkyBossRig.attachNepenthesRig(plugin, viewer, unit.body, 0.95);
            case LAB_CAPTAIN -> SkyBossRig.attachWardenRig(plugin, viewer, unit.body, 1.15);
            default -> null;
        };
    }

    private void disposeMobEntity(MobUnit u) {
        if (u.rig != null) {
            u.rig.destroy();
            u.rig = null;
        }
        mobByEntity.remove(u.body.getUniqueId());
        ownerByEntity.remove(u.body.getUniqueId());
        court.removeMannequinBody(u.body);
    }

    private MobUnit spawnBoss(SpireRun run) {
        Location at = SpireWorld.bossSpawnLoc(spireWorld, run.spec);
        SpireFloorSpec.FloorSpec spec = run.spec;
        Mannequin body = spireWorld.spawn(at, Mannequin.class, m -> {
            m.setDescription(null);
            m.setImmovable(true);
            m.setInvulnerable(false);
            m.setGravity(false);
            m.setSilent(true);
            m.setCollidable(true);
            m.setVisibleByDefault(false);
            m.setPersistent(false);
            m.addScoreboardTag("qd_spire_boss");
            m.setCustomNameVisible(true);
        });
        var sc = body.getAttribute(Attribute.SCALE);
        if (sc != null) sc.setBaseValue(spec.bossScale());
        Team team = court.collisionTeam(true);
        if (team != null) team.addEntity(body);

        MobUnit boss = new MobUnit(
                "f1_boss", spec.bossName(), Role.BOSS, body,
                at.getX(), at.getY(), at.getZ(),
                13.5, 17.0, 3.8, 0.20, false,
                spec.bossHp(), spec.bossArm(), spec.bossDamage());
        run.mobs.add(boss);
        run.bossUnit = boss;
        mobByEntity.put(body.getUniqueId(), boss);
        ownerByEntity.put(body.getUniqueId(), run);
        applyBossVisuals(run.player, boss, spec, false);
        refreshMobLabel(boss, spec.bossBars(), System.currentTimeMillis());
        run.player.showEntity(plugin, body);
        return boss;
    }

    private void spawnBossGuard(SpireRun run, String id, String label, double x, double z, String skin) {
        spawnMob(run, id, label, Role.BOSS_GUARD,
                x, SpireWorld.FLOOR_Y, z, 6.0, 14.5, 3.0, 0.16, false, 80, 8, 12,
                skin, false, Material.IRON_SWORD, Material.SHIELD, Material.IRON_CHESTPLATE, null, 1.0);
    }

    private void applyBossVisuals(Player viewer, MobUnit boss, SpireFloorSpec.FloorSpec spec, boolean phase3) {
        Mannequin m = boss.body;
        if (!m.isValid()) return;
        boolean packLoaded = plugin.pack.active(viewer);
        UUID skinId = UUID.nameUUIDFromBytes(("qideng:spire:boss:" + spec.floorId()).getBytes(StandardCharsets.UTF_8));
        Key bodyKey = packLoaded
                ? Key.key("qideng_sky:entity/boss/" + spec.bossSkin())
                : Key.key("minecraft:entity/player/wide/kai");
        m.setProfile(ResolvableProfile.resolvableProfile()
                .name("qd_boss_f" + spec.floorId())
                .uuid(skinId)
                .skinPatch(b -> b.body(bodyKey).model(PlayerTextures.SkinModel.CLASSIC))
                .build());

        var eq = m.getEquipment();
        eq.clear();
        if (!packLoaded) {
            eq.setHelmet(ItemStack.of(Material.DIAMOND_HELMET));
            eq.setChestplate(ItemStack.of(Material.IRON_CHESTPLATE));
            eq.setLeggings(ItemStack.of(Material.IRON_LEGGINGS));
            eq.setBoots(ItemStack.of(Material.IRON_BOOTS));
        }
        ItemStack main = ItemStack.of(phase3 ? Material.NETHERITE_SWORD : Material.NETHERITE_AXE);
        SkyPack.applySpireModel(packLoaded, main, phase3 ? "boss/f1_nodachi" : "boss/f1_axe");
        eq.setItemInMainHand(main);
        if (!phase3) {
            ItemStack shield = ItemStack.of(Material.SHIELD);
            SkyPack.applySpireModel(packLoaded, shield, "boss/f1_shield");
            eq.setItemInOffHand(shield);
        }
        attachOrRefreshRig(viewer, boss, spec, phase3);
    }

    private void applyBossBarrier(SpireRun run) {
        if (run.mechanismUnlocked) return;
        int gx = run.spec.gridX(), gz = run.spec.gridZ();
        BlockData glass = Material.PURPLE_STAINED_GLASS.createBlockData();
        for (int x = gx - 2; x <= gx + 2; x++) {
            for (int y = SpireWorld.BASE_Y + 1; y <= SpireWorld.BASE_Y + 4; y++) {
                Location loc = new Location(spireWorld, x, y, gz - 106);
                run.gateBarrierBlocks.add(new BlockVector(x, y, gz - 106));
                run.player.sendBlockChange(loc, glass);
            }
        }
    }

    private void clearBossBarrier(SpireRun run) {
        restoreBlockChanges(run.player, run.gateBarrierBlocks);
    }

    private void applyChamberSeal(SpireRun run) {
        int gx = run.spec.gridX(), gz = run.spec.gridZ();
        BlockData bars = Material.IRON_BARS.createBlockData();
        for (int x = gx - 2; x <= gx + 2; x++) {
            for (int y = SpireWorld.BASE_Y + 1; y <= SpireWorld.BASE_Y + 5; y++) {
                Location loc = new Location(spireWorld, x, y, gz - 111);
                run.chamberDoorBlocks.add(new BlockVector(x, y, gz - 111));
                run.player.sendBlockChange(loc, bars);
            }
        }
    }

    private void applyStairSeal(SpireRun run) {
        if (run.bossCleared || !run.stairSealBlocks.isEmpty()) return;
        int gx = run.spec.gridX(), gz = run.spec.gridZ();
        BlockData bars = Material.IRON_BARS.createBlockData();
        for (int x = gx - 2; x <= gx + 2; x++) {
            for (int y = SpireWorld.BASE_Y + 1; y <= SpireWorld.BASE_Y + 5; y++) {
                Location loc = new Location(spireWorld, x, y, gz - 144);
                run.stairSealBlocks.add(new BlockVector(x, y, gz - 144));
                run.player.sendBlockChange(loc, bars);
            }
        }
    }

    private void restoreBlockChanges(Player p, Set<BlockVector> vectors) {
        if (vectors.isEmpty()) return;
        if (p != null && p.isOnline() && p.getWorld() == spireWorld) {
            for (BlockVector v : vectors) {
                Block b = spireWorld.getBlockAt(v.getBlockX(), v.getBlockY(), v.getBlockZ());
                p.sendBlockChange(b.getLocation(), b.getBlockData());
            }
        }
        vectors.clear();
    }

    private void startBossEncounter(Player p) {
        SpireRun run = runs.get(p.getUniqueId());
        if (run == null || run.bossActive || run.bossCleared || !run.mechanismUnlocked || p.getWorld() != spireWorld) return;
        run.bossActive = true;
        run.bossReinforced = false;
        run.bossLeapTelegraph = false;
        run.lastBossBar = run.spec.bossBars();
        run.bossStartedMs = System.currentTimeMillis();
        if (!SpireWorld.insideBossChamber(run.spec, p.getLocation())) {
            p.teleport(SpireWorld.bossEntryLoc(spireWorld, run.spec));
            p.setFallDistance(0f);
            p.setVelocity(new Vector());
        }
        applyChamberSeal(run);
        applyStairSeal(run);
        MobUnit boss = spawnBoss(run);
        int gx = run.spec.gridX(), gz = run.spec.gridZ();
        spawnBossGuard(run, "f1_guard_west", "废墟狗头人卫兵 · 左翼", gx - 5.5, gz - 130.5, "noor");
        spawnBossGuard(run, "f1_guard_east", "废墟狗头人卫兵 · 右翼", gx + 5.5, gz - 130.5, "noor");
        spawnBossGuard(run, "f1_guard_rear", "废墟狗头人卫兵 · 后阵", gx + 0.5, gz - 137.5, "zuri");
        boss.nextAttackAge = run.age + 42;

        for (int bx : new int[]{gx - 7, gx + 7}) {
            for (int bz : new int[]{gz - 117, gz - 123, gz - 133}) {
                p.spawnParticle(Particle.FLAME, new Location(spireWorld, bx + 0.5, SpireWorld.BASE_Y + 3.2, bz + 0.5),
                        16, 0.25, 0.35, 0.25, 0.03);
            }
        }
        p.playSound(p, Sound.ENTITY_WITHER_SPAWN, 0.55f, 1.1f);
        p.showTitle(Title.title(
                Component.text(run.spec.bossName(), NamedTextColor.RED),
                Component.text("反水晶空间 · 第 1 层头目大厅（转移结晶已封锁）", NamedTextColor.LIGHT_PURPLE),
                Title.Times.times(Duration.ofMillis(180), Duration.ofMillis(1800), Duration.ofMillis(350))));
        p.sendMessage(Component.text("【头目降临】" + run.spec.bossName() + "（" + run.spec.bossBars()
                + " 管血）现身！大殿处于反水晶空间，唯有击破伊尔方或战败方可离场。", NamedTextColor.RED));
        updateHudBar(run, run.bossStartedMs);
    }

    void useCrystalCommand(Player p, String rawKind) {
        if (!p.isOnline() || p.getWorld() != spireWorld) {
            p.sendMessage("圣塔结晶仅在艾恩葛朗特攻略楼层内有效。");
            return;
        }
        String k = rawKind == null ? "" : rawKind.toLowerCase(Locale.ROOT);
        switch (k) {
            case "heal" -> useCrystal(p, "spire_crystal_heal");
            case "antidote" -> useCrystal(p, "spire_crystal_antidote");
            case "teleport", "tp" -> useCrystal(p, "spire_crystal_teleport");
            default -> p.sendMessage("用法：/sky spire crystal <heal|antidote|teleport>");
        }
    }

    void useCrystal(Player p, String role) {
        SpireRun run = runs.get(p.getUniqueId());
        if (run == null || p.getWorld() != spireWorld) return;
        long now = System.currentTimeMillis();
        switch (role) {
            case "spire_crystal_heal" -> {
                if (run.healCharges <= 0) {
                    p.sendActionBar(Component.text("回复结晶已耗尽 · 返回安全区可重新补给", NamedTextColor.GRAY));
                    return;
                }
                int cd = p.getCooldown(SkyGear.CD_CRYSTAL_HEAL);
                if (cd > 0) {
                    p.sendActionBar(Component.text("回复结晶冷却中 · " + String.format(Locale.ROOT, "%.1fs", cd / 20.0), NamedTextColor.GRAY));
                    return;
                }
                run.healCharges--;
                int heal = Math.max(1, (int) Math.round(run.maxHp * 0.35));
                run.hp = Math.min(run.maxHp, run.hp + heal);
                p.setCooldown(SkyGear.CD_CRYSTAL_HEAL, 240);
                gear.syncSpireCrystals(p, run.healCharges, run.antidoteCharges, run.teleportCharges);
                p.playSound(p, Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.7f, 1.4f);
                p.spawnParticle(Particle.HEART, p.getLocation().add(0, 1.4, 0), 8, 0.35, 0.3, 0.35, 0.02);
                p.sendActionBar(Component.text("✦ 回复结晶生效！HP +" + heal + "（" + run.hp + "/" + run.maxHp + "）", NamedTextColor.GREEN));
            }
            case "spire_crystal_antidote" -> {
                if (run.antidoteCharges <= 0) {
                    p.sendActionBar(Component.text("解毒结晶已耗尽 · 返回安全区可重新补给", NamedTextColor.GRAY));
                    return;
                }
                int cd = p.getCooldown(SkyGear.CD_CRYSTAL_ANTIDOTE);
                if (cd > 0) {
                    p.sendActionBar(Component.text("解毒结晶冷却中 · " + String.format(Locale.ROOT, "%.1fs", cd / 20.0), NamedTextColor.GRAY));
                    return;
                }
                run.antidoteCharges--;
                boolean clearedDebuff = run.activeDebuff != null && now < run.debuffUntilMs;
                run.activeDebuff = null;
                run.debuffUntilMs = 0L;
                run.debuffImmuneUntilMs = now + 4_000L;
                int bonusHeal = Math.max(1, (int) Math.round(run.maxHp * 0.10));
                run.hp = Math.min(run.maxHp, run.hp + bonusHeal);
                p.setCooldown(SkyGear.CD_CRYSTAL_ANTIDOTE, 200);
                gear.syncSpireCrystals(p, run.healCharges, run.antidoteCharges, run.teleportCharges);
                p.playSound(p, Sound.BLOCK_AMETHYST_BLOCK_CHIME, 0.75f, 1.5f);
                p.spawnParticle(Particle.HAPPY_VILLAGER, p.getLocation().add(0, 1.2, 0), 10, 0.35, 0.3, 0.35, 0.02);
                p.sendActionBar(Component.text(
                        (clearedDebuff ? "✦ 解毒结晶净化负面并获 4s 免疫" : "✦ 解毒结晶生效（4s 负面免疫）") + " · HP +" + bonusHeal,
                        NamedTextColor.AQUA));
            }
            case "spire_crystal_teleport" -> {
                SpireWorld.Zone zone = SpireWorld.zoneAt(run.spec, p.getLocation());
                if (isAntiCrystalBlocked(run.bossActive, zone)) {
                    p.playSound(p, Sound.BLOCK_GLASS_BREAK, 0.75f, 0.7f);
                    court.spawnAccentDust(p, p.getLocation().add(0, 1.1, 0), SkyCombatRules.COLOR_STAR_VIOLET, 1.4f, 8, 0.45);
                    p.sendActionBar(Component.text("✖ 反水晶空间！转移结晶在此失效，唯有击破领主或战败方可离场", NamedTextColor.LIGHT_PURPLE));
                    p.sendMessage(Component.text("反水晶空间封印已激活：转移结晶无法在此发动，不消耗使用次数。", NamedTextColor.LIGHT_PURPLE));
                    return;
                }
                if (run.teleportCharges <= 0) {
                    p.sendActionBar(Component.text("转移结晶已用尽 · 前往安全区整备可重新领取", NamedTextColor.GRAY));
                    return;
                }
                int cd = p.getCooldown(SkyGear.CD_CRYSTAL_TELEPORT);
                if (cd > 0) {
                    p.sendActionBar(Component.text("转移结晶冷却中 · " + String.format(Locale.ROOT, "%.1fs", cd / 20.0), NamedTextColor.GRAY));
                    return;
                }
                run.teleportCharges--;
                run.activeDebuff = null;
                run.debuffUntilMs = 0L;
                run.hp = run.maxHp;
                p.setCooldown(SkyGear.CD_CRYSTAL_TELEPORT, 400);
                gear.syncSpireCrystals(p, run.healCharges, run.antidoteCharges, run.teleportCharges);
                Location anchor = run.tolbanaReached
                        ? SpireWorld.tolbanaPlazaLoc(spireWorld, run.spec)
                        : SpireWorld.safePlazaLoc(spireWorld, run.spec);
                String anchorName = run.tolbanaReached ? "托尔巴纳" : "起始之镇";
                p.teleport(anchor);
                p.setFallDistance(0f);
                p.setVelocity(new Vector());
                p.playSound(p, Sound.ENTITY_ENDERMAN_TELEPORT, 0.7f, 1.25f);
                p.sendMessage("✦ 转移结晶发动！已瞬移返回「" + anchorName + "」转移门广场，生命值已回复。");
            }
            default -> {}
        }
        updateHudBar(run, now);
    }

    @EventHandler(priority = EventPriority.NORMAL)
    public void interactShrine(PlayerInteractEntityEvent e) {
        Player p = e.getPlayer();
        Entity clicked = e.getRightClicked();
        SpireRun owner = ownerByEntity.get(clicked.getUniqueId());
        if (owner == null || owner.player != p) return;
        String role = owner.shrineRoles.get(clicked.getUniqueId());
        if (role == null) return;
        e.setCancelled(true);
        owner.suppressSkillUntilMs = System.currentTimeMillis() + 250L;
        switch (role) {
            case "gate", "tolbana_gate" -> openGateDialog(p);
            case "monument" -> {
                p.playSound(p, Sound.BLOCK_ENCHANTMENT_TABLE_USE, 0.55f, 1.15f);
                p.sendMessage(Component.text("【黑铁宫 · 生命之碑】", NamedTextColor.GOLD)
                        .append(Component.text(" 刻有艾恩葛朗特开拓者之名的宏伟石碑。打开首杀碑即可查阅第 1 层征服纪要。", NamedTextColor.GRAY)));
                plugin.openBoard(p, "conquest");
            }
            case "horunka_quest" -> handleHorunkaQuest(owner);
            case "diavel" -> {
                p.playSound(p, Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.7f, 1.1f);
                owner.hp = owner.maxHp;
                owner.healCharges = Math.max(owner.healCharges, 3);
                owner.antidoteCharges = Math.max(owner.antidoteCharges, 2);
                owner.teleportCharges = Math.max(owner.teleportCharges, 1);
                gear.syncSpireCrystals(p, owner.healCharges, owner.antidoteCharges, owner.teleportCharges);
                updateHudBar(owner, System.currentTimeMillis());
                p.sendMessage(Component.text("【迪亚贝尔 · 托尔巴纳攻略会议】", NamedTextColor.AQUA)
                        .append(Component.text(" 「各位先锋！穿过前方第 1 层迷宫塔便是狗头人领主·伊尔方！请检查补给与解毒结晶，互相使用 Switch 配合拿下首层突破！」", NamedTextColor.GRAY)));
            }
            case "argo" -> {
                owner.intelRead = true;
                p.playSound(p, Sound.BLOCK_ENCHANTMENT_TABLE_USE, 0.6f, 1.4f);
                p.sendMessage(Component.text("【「鼠」阿尔戈 · 封测第 1 层攻略书】", NamedTextColor.GOLD)
                        .append(Component.text(" 「狗头人领主·伊尔方」共 4 管血（800 HP），初战使用骨斧与圆盾，并召 3 名废墟狗头人卫兵；"
                                + "据封测攻略书记载，血量跌入第 4 管红血（25%）时会弃去斧盾换持『弯刀（Talwar）』……"
                                + "（不过正式开服后好像有些不对劲？看见红黑预警环时，按 F 键翻滚或格挡可破防触发 SWITCH!）」", NamedTextColor.GRAY)));
            }
            case "mechanism" -> {
                MobUnit captain = findMob(owner, "f1_kobold_captain");
                if (captain != null && captain.alive) {
                    p.playSound(p, Sound.BLOCK_IRON_DOOR_CLOSE, 0.6f, 0.8f);
                    p.sendMessage(Component.text("机关锁死中：请先击败迷宫北侧的「废墟狗头人精锐哨长」（剩余 " + captain.hp + " HP）！", NamedTextColor.YELLOW));
                    return;
                }
                if (owner.mechanismUnlocked) {
                    p.sendMessage("迷宫机关已启动，第 1 层头目大殿封印已解除，直接北行推开巨门即可挑战伊尔方！");
                    return;
                }
                owner.mechanismUnlocked = true;
                clearBossBarrier(owner);
                p.playSound(p, Sound.BLOCK_BEACON_ACTIVATE, 0.85f, 1.25f);
                p.showTitle(Title.title(
                        Component.text("迷宫机关启动", NamedTextColor.GOLD),
                        Component.text("第 1 层头目大殿紫晶封印已解除", NamedTextColor.AQUA),
                        Title.Times.times(Duration.ofMillis(150), Duration.ofMillis(1500), Duration.ofMillis(300))));
                p.sendMessage(Component.text("★ 迷宫机关已启动！第 1 层头目大殿封印已解除，前往北侧头目巨门即可迎战伊尔方。", NamedTextColor.GOLD));
            }
            case "boss_door" -> openBossDoorDialog(p);
            case "floor2_gate" -> {
                p.playSound(p, Sound.BLOCK_PORTAL_TRIGGER, 0.55f, 1.35f);
                p.sendMessage(Component.text("通往第 2 层「乌尔巴斯」的螺旋石阶已点亮！当前版本开放第 1 层完全攻略，可先返回云城整备或查阅首杀碑。", NamedTextColor.AQUA)
                        .append(Component.text(" 〔返回云城〕", NamedTextColor.GREEN).clickEvent(ClickEvent.runCommand("/sky spire leave"))));
            }
            default -> {}
        }
    }

    private void handleHorunkaQuest(SpireRun run) {
        Player p = run.player;
        if (run.annealBladeEarned) {
            p.sendMessage("霍伦卡药师：「多亏了你的『食人花花蕾』！佩好『韧炼之剑』向托尔巴纳前进吧！」");
            return;
        }
        if (run.nepenthesKilled >= 2) {
            run.annealBladeEarned = true;
            run.healCharges++;
            run.antidoteCharges++;
            gear.applyAnnealBladeUpgrade(p, run.stats, plugin.pack.active(p));
            gear.syncSpireCrystals(p, run.healCharges, run.antidoteCharges, run.teleportCharges);
            p.playSound(p, Sound.UI_TOAST_CHALLENGE_COMPLETE, 0.75f, 1.25f);
            p.spawnParticle(Particle.END_ROD, p.getLocation().add(0, 1.2, 0), 20, 0.5, 0.4, 0.5, 0.04);
            p.showTitle(Title.title(
                    Component.text("支线完成：《森林的秘药》", NamedTextColor.GOLD),
                    Component.text("获得第 1 层名剑「韧炼之剑」（圣塔伤害 +18%）", NamedTextColor.AQUA),
                    Title.Times.times(Duration.ofMillis(150), Duration.ofMillis(1800), Duration.ofMillis(350))));
            p.sendMessage(Component.text("★ 交付「食人花花蕾」完成《森林的秘药》！获得名剑「韧炼之剑」（第 1 层全伤害 +18%），并额外获赠回复/解毒结晶各 1 枚！", NamedTextColor.GOLD));
            updateHudBar(run, System.currentTimeMillis());
            return;
        }
        run.horunkaQuestAccepted = true;
        p.playSound(p, Sound.ENTITY_VILLAGER_AMBIENT, 0.7f, 1.15f);
        p.sendMessage(Component.text("【支线《森林的秘药》 · 霍伦卡药师】", NamedTextColor.GREEN)
                .append(Component.text(" 「西边彷徨之森的『小捕人草』能采集珍贵的食人花花蕾！击破 2 株小捕人草（当前 "
                        + run.nepenthesKilled + "/2）回来找我，我就把前排剑士的宝剑『韧炼之剑』赠予你！」", NamedTextColor.GRAY)));
    }

    @EventHandler(priority = EventPriority.NORMAL, ignoreCancelled = true)
    public void hitMob(EntityDamageByEntityEvent e) {
        MobUnit unit = mobByEntity.get(e.getEntity().getUniqueId());
        if (unit == null) return;
        e.setCancelled(true);
        if (e.getCause() != EntityDamageEvent.DamageCause.ENTITY_ATTACK) return;
        SpireRun run = ownerByEntity.get(unit.body.getUniqueId());
        if (run == null || e.getDamager() != run.player) return;
        performPrimaryHit(run, unit, false);
    }

    void handleRangedLeftClick(Player p) {
        SpireRun run = runs.get(p.getUniqueId());
        if (run == null || p.getWorld() != spireWorld) return;
        if (!"STAFF".equals(run.archetype) && !"CROSSBOW".equals(run.archetype)) return;
        MobUnit target = pickTarget(run, run.archetype, true);
        if (target != null) performPrimaryHit(run, target, true);
    }

    void triggerSkill(Player p) {
        SpireRun run = runs.get(p.getUniqueId());
        if (run == null || p.getWorld() != spireWorld) return;
        long now = System.currentTimeMillis();
        if (now < run.suppressSkillUntilMs) return;
        Key cdKey = SkyGear.cooldownKey(run.archetype);
        int rem = p.getCooldown(cdKey);
        if (rem > 0) {
            p.sendActionBar(Component.text("剑技冷却中 · 剩余 " + String.format(Locale.ROOT, "%.1fs", rem / 20.0), NamedTextColor.GRAY));
            p.playSound(p, Sound.UI_BUTTON_CLICK, 0.3f, 0.7f);
            return;
        }
        int cdTicks = switch (run.archetype) {
            case "SPEAR" -> 80;
            case "STAFF" -> 90;
            case "CROSSBOW" -> 60;
            default -> 100;
        };
        p.setCooldown(cdKey, cdTicks);
        p.swingMainHand();
        run.skillRecoveryUntilMs = now + 450L;
        if (SkyCombatRules.onSkillCast(run.combatProfile, run.combat, now)) {
            p.spawnParticle(Particle.ENCHANT, p.getLocation().add(0, 1.2, 0), 12, 0.35, 0.35, 0.35, 0.12);
        }
        if ("SPEAR".equals(run.archetype)) {
            Vector fwd = p.getLocation().getDirection().setY(0);
            if (fwd.lengthSquared() > 1e-4) p.setVelocity(fwd.normalize().multiply(0.85).setY(0.10));
        }
        MobUnit target = pickSkillTarget(run, run.archetype);
        if (target == null) {
            p.playSound(p, Sound.ENTITY_PLAYER_ATTACK_SWEEP, 0.5f, 1.3f);
            p.sendActionBar(Component.text("剑技收招 · 按 F 闪避可取消硬直触发 SWITCH!", NamedTextColor.YELLOW));
            return;
        }
        double mult = switch (run.archetype) {
            case "GREATSWORD" -> 1.75;
            case "SPEAR" -> 1.45;
            case "STAFF" -> 1.65;
            case "CROSSBOW" -> 1.55;
            default -> 1.50;
        };
        executeStrike(run, target, mult, false, false, true);
    }

    void triggerParry(Player p) {
        SpireRun run = runs.get(p.getUniqueId());
        if (run == null || p.getWorld() != spireWorld || !"GREATSWORD".equals(run.archetype)) return;
        long now = System.currentTimeMillis();
        if (now < run.suppressSkillUntilMs) return;
        run.parryUntilMs = now + 500L;
        if (run.bossUnit != null && run.bossUnit.alive && run.bossUnit.impactAge > 0
                && p.getLocation().distanceSquared(run.bossUnit.body.getLocation()) <= 36.0) {
            staggerBoss(run, run.bossUnit, now, "星盾弹反");
        }
    }

    void handleWeaponRightClick(Player p, org.bukkit.event.player.PlayerInteractEvent e) {
        SpireRun run = runs.get(p.getUniqueId());
        if (run == null || p.getWorld() != spireWorld) return;
        if ("GREATSWORD".equals(run.archetype)) {
            triggerParry(p);
            return;
        }
        e.setUseItemInHand(org.bukkit.event.Event.Result.DENY);
        triggerSkill(p);
    }

    void triggerDodge(Player p) {
        SpireRun run = runs.get(p.getUniqueId());
        if (run == null || p.getWorld() != spireWorld) return;
        int rem = p.getCooldown(SkyGear.CD_DODGE);
        if (rem > 0) {
            p.sendActionBar(Component.text("翻滚冷却中 · 剩余 " + String.format(Locale.ROOT, "%.1fs", rem / 20.0), NamedTextColor.GRAY));
            return;
        }
        var input = p.getCurrentInput();
        int fwd = (input.isForward() ? 1 : 0) - (input.isBackward() ? 1 : 0);
        int strafe = (input.isRight() ? 1 : 0) - (input.isLeft() ? 1 : 0);
        if (fwd == 0 && strafe == 0) fwd = -1;
        double rad = Math.toRadians(p.getLocation().getYaw());
        double fx = -Math.sin(rad), fz = Math.cos(rad);
        double rx = -Math.cos(rad), rz = -Math.sin(rad);
        double vx = fwd * fx + strafe * rx, vz = fwd * fz + strafe * rz;
        double len = Math.hypot(vx, vz);
        if (len > 1e-4) {
            vx = (vx / len) * 0.78;
            vz = (vz / len) * 0.78;
        }
        p.setVelocity(new Vector(vx, 0.12, vz));
        p.setCooldown(SkyGear.CD_DODGE, SkyCombatRules.dodgeCooldownTicks(run.combatProfile));
        run.dodgeUntilAge = run.age + 12;
        long now = System.currentTimeMillis();
        court.playDodgeAccent(p, run.combatProfile, p.getLocation().add(0, 0.9, 0));
        p.playSound(p, Sound.ENTITY_BREEZE_WIND_BURST, 0.6f, 1.25f);

        boolean nearTelegraph = run.bossUnit != null && run.bossUnit.alive
                && run.bossUnit.impactAge > 0 && (run.bossUnit.impactAge - run.age) <= 24;
        if (now <= run.skillRecoveryUntilMs || nearTelegraph) {
            run.skillRecoveryUntilMs = 0L;
            run.switchWindowUntilMs = now + 2_500L;
            p.playSound(p, Sound.BLOCK_NOTE_BLOCK_CHIME, 0.8f, 1.8f);
            p.spawnParticle(Particle.END_ROD, p.getLocation().add(0, 1.1, 0), 12, 0.4, 0.3, 0.4, 0.05);
            p.sendActionBar(Component.text("⚡ SWITCH! 取消收招硬直 · 下一击破防增伤 +25%", NamedTextColor.GOLD));
            if (nearTelegraph) {
                staggerBoss(run, run.bossUnit, now, "极限闪避");
            }
        } else {
            p.sendActionBar(Component.text("轻风翻滚！", NamedTextColor.AQUA));
        }
    }

    private void snapBossToFloor(MobUnit boss) {
        if (boss == null || !boss.body.isValid()) return;
        Location loc = boss.body.getLocation();
        if (Math.abs(loc.getY() - SpireWorld.FLOOR_Y) > 0.05) {
            loc.setY(SpireWorld.FLOOR_Y);
            boss.body.teleport(loc);
        }
    }

    private void staggerBoss(SpireRun run, MobUnit boss, long now, String source) {
        boss.staggerUntilMs = now + 3_000L;
        boss.impactAge = 0;
        boss.nextAttackAge = run.age + 60;
        run.bossLeapTelegraph = false;
        snapBossToFloor(boss);
        clearBossTelegraph(run);
        refreshMobLabel(boss, run.spec.bossBars(), now);
        if (boss.rig != null) {
            boss.rig.tick(boss.body.getLocation(), boss.body.getLocation().getYaw(), run.age, SkyBossRig.RigState.STAGGERED);
        }
        run.player.playSound(run.player, Sound.ITEM_SHIELD_BREAK, 0.8f, 1.25f);
        court.spawnDamagePopup(run.player, boss.body.getLocation(), "✦破防失衡 +25%", NamedTextColor.GOLD, true);
        run.player.sendActionBar(Component.text("✦ " + source + "命中要害！伊尔方失衡破防（3.0s · 易伤 +25%）", NamedTextColor.GOLD));
    }

    private void performPrimaryHit(SpireRun run, MobUnit target, boolean rangedCheck) {
        Player p = run.player;
        long now = System.currentTimeMillis();
        if (now < run.skillRecoveryUntilMs) {
            p.sendActionBar(Component.text("剑技收招硬直中 · 按 F 闪避可触发 SWITCH!", NamedTextColor.YELLOW));
            return;
        }
        if (now < run.nextHitMs || !target.alive || !SkyCourt.checkPrimaryTarget(p, target.body, run.archetype, rangedCheck)) {
            return;
        }
        run.nextHitMs = now + SkyCourt.attackIntervalMs(run.archetype);
        if (rangedCheck) {
            SkyCourt.spawnRangedTrail(p, p.getEyeLocation(), target.body.getLocation().add(0, 1.1, 0), run.archetype, false);
        }
        boolean finisher = (run.hits % 3) == 2;
        executeStrike(run, target, finisher ? 1.35 : 1.0, true, finisher, false);
    }

    private void executeStrike(SpireRun run, MobUnit target, double baseMult, boolean isPrimary, boolean isFinisher, boolean isSkill) {
        Player p = run.player;
        long now = System.currentTimeMillis();
        boolean switchActive = now < run.switchWindowUntilMs;
        boolean staggered = now < target.staggerUntilMs;
        if (switchActive) run.switchWindowUntilMs = 0L;
        double extraMult = computeSwitchBonus(switchActive)
                * computeStaggerBonus(staggered)
                * computeAnnealBonus(run.annealBladeEarned);

        run.hits++;
        SkyCombatRules.StrikeResult res = SkyCombatRules.resolveOffensiveStrike(
                run.combatProfile, run.combat, target.baseArm, baseMult, isPrimary, isFinisher, isSkill,
                false, run.hp < run.maxHp, extraMult, now, ThreadLocalRandom.current().nextDouble());

        int totalDealt = applyDamageToMob(run, target, res.mainDamage(), now);
        if (res.vampHeal() > 0 && run.hp > 0 && run.hp < run.maxHp) {
            run.hp = Math.min(run.maxHp, run.hp + res.vampHeal());
        }
        int ember = res.emberBurn() > 0 ? applyDamageToMob(run, target, res.emberBurn(), now) : 0;
        int quake = res.quakeDamage() > 0 ? applyDamageToMob(run, target, res.quakeDamage(), now) : 0;
        int star = res.starChainDamage() > 0 ? applyDamageToMob(run, target, res.starChainDamage(), now) : 0;
        int orbit = res.orbitEchoDamage() > 0 ? applyDamageToMob(run, target, res.orbitEchoDamage(), now) : 0;

        court.playCombatVfx(p, target.body.getLocation(), run.archetype, isSkill, isSkill || isFinisher || switchActive);
        court.spawnDamagePopup(p, target.body.getLocation(),
                (switchActive ? "⚡SWITCH -" : res.crit() ? "★ -" : "-") + (totalDealt + ember + quake + star + orbit),
                switchActive ? NamedTextColor.GOLD : res.crit() ? NamedTextColor.GOLD : isSkill ? NamedTextColor.LIGHT_PURPLE : NamedTextColor.WHITE,
                switchActive || res.crit() || isSkill);
        if (target.alive) {
            target.body.playHurtAnimation(0f);
            court.triggerStrikeExtrasVfx(p, target.body, res, ember, quake, star, orbit, true);
            if (target.role == Role.BOSS) {
                int barIdx = bossBarIndex(target.hp, target.maxHp, run.spec.bossBars());
                if (barIdx < run.lastBossBar) {
                    run.lastBossBar = barIdx;
                    p.playSound(p, Sound.BLOCK_GLASS_BREAK, 0.7f, 1.15f);
                    p.sendActionBar(Component.text("✦ 击穿伊尔方第 " + (barIdx + 1) + " 管血槽！剩余 " + barIdx + "/" + run.spec.bossBars() + " 管", NamedTextColor.GOLD));
                }
                if (barIdx <= 2 && !run.bossReinforced) {
                    run.bossReinforced = true;
                    long aliveGuards = run.mobs.stream()
                            .filter(u -> u.alive && u.role == Role.BOSS_GUARD)
                            .count();
                    int toSpawn = (int) Math.min(2L, Math.max(0L, 3L - aliveGuards));
                    int gx = run.spec.gridX(), gz = run.spec.gridZ();
                    for (int s = 0; s < toSpawn; s++) {
                        int seq = ++run.guardSpawnSeq;
                        spawnBossGuard(run, "f1_guard_rein_" + seq, "废墟狗头人卫兵 · 增援",
                                gx + (s == 0 ? -6.5 : 6.5), gz - 122.5, s == 0 ? "noor" : "zuri");
                    }
                    if (toSpawn > 0) {
                        p.playSound(p, Sound.ITEM_GOAT_HORN_SOUND_0, 0.65f, 1.1f);
                        p.sendMessage(Component.text("⚠ 伊尔方战嚎呼援！废墟狗头人卫兵再度列阵入场！", NamedTextColor.YELLOW));
                    }
                }
                if (shouldTriggerPhase3(target.hp, target.maxHp, run.spec.swapThreshold(), run.bossPhase3Swapped)) {
                    run.bossPhase3Swapped = true;
                    applyBossVisuals(p, target, run.spec, true);
                    target.telegraphRadius = 4.8;
                    Location fxAt = target.body.getLocation().add(0, 1.4, 0);
                    p.spawnParticle(Particle.FLAME, fxAt, 26, 0.55, 0.65, 0.55, 0.08);
                    p.spawnParticle(Particle.CRIT, fxAt, 18, 0.5, 0.6, 0.5, 0.12);
                    plugin.pack.playSequence(p, fxAt, target.body.getLocation().getYaw(), 0f, 2.2f,
                            List.of("sr_slash_f0", "sr_slash_f1", "sr_slash_f2"), 2);
                    p.playSound(p, Sound.ENTITY_ENDER_DRAGON_GROWL, 0.65f, 1.35f);
                    p.showTitle(Title.title(
                            Component.text("情报偏差！不是弯刀——是野太刀！", NamedTextColor.RED),
                            Component.text("伊尔方舍弃骨斧与圆盾，解放野太刀凌空连斩！", NamedTextColor.GOLD),
                            Title.Times.times(Duration.ofMillis(120), Duration.ofMillis(1700), Duration.ofMillis(300))));
                    p.sendMessage(Component.text("⚠ 封测情报失效！伊尔方拔出的并非弯刀，而是巨大的「野太刀」！小心高跃居合斩！", NamedTextColor.RED));
                }
            }
            refreshMobLabel(target, run.spec.bossBars(), now);
        }
        updateHudBar(run, now);
        if (run.bossCleared) return;
        String suffix = (switchActive ? " ⚡SWITCH" : "") + (staggered ? " ✦破防" : "") + SkyCourt.strikeTags(false, res);
        p.sendActionBar(Component.text((isSkill ? "剑技命中 " : "命中 ") + target.name + " -" + (totalDealt + ember + quake + star + orbit) + suffix,
                switchActive ? NamedTextColor.GOLD : NamedTextColor.AQUA));
    }

    private int applyDamageToMob(SpireRun run, MobUnit unit, int raw, long now) {
        if (!unit.alive || raw <= 0) return 0;
        int dealt = Math.min(unit.hp, raw);
        unit.hp -= dealt;
        if (unit.hp == 0) {
            killMob(run, unit, now);
        }
        return dealt;
    }

    private void killMob(SpireRun run, MobUnit unit, long now) {
        unit.alive = false;
        if (unit.role == Role.BOSS) {
            run.bossLeapTelegraph = false;
            clearBossTelegraph(run);
        }
        disposeMobEntity(unit);
        Player p = run.player;
        p.playSound(p, Sound.ENTITY_PLAYER_LEVELUP, 0.55f, 1.4f);
        SkyCombatRules.onEnemyDefeated(run.combatProfile, run.combat, now);

        if (unit.role == Role.FOREST_NEPENTHES) {
            run.nepenthesKilled++;
            if (run.nepenthesKilled >= 2 && !run.annealBladeEarned) {
                p.sendMessage(Component.text("★ 已采齐 2 份「食人花花蕾」！返回东侧「霍伦卡村」找药师交付，即可获赠第 1 层名剑「韧炼之剑」！", NamedTextColor.GREEN));
            } else {
                p.sendMessage(Component.text("获得「食人花花蕾」(" + run.nepenthesKilled + "/2)，集齐后可前往霍伦卡村兑换名剑「韧炼之剑」。", NamedTextColor.GREEN));
            }
        } else if (unit.role == Role.LAB_CAPTAIN) {
            p.sendMessage(Component.text("★ 已击破「废墟狗头人精锐哨长」！前往东侧「迷宫机关台」右键即可解除头目大殿紫晶封印。", NamedTextColor.GOLD));
        } else if (unit.role == Role.BOSS) {
            onBossDefeated(run, now);
        }
    }

    private void onBossDefeated(SpireRun run, long now) {
        if (run.bossCleared) return;
        run.bossActive = false;
        run.bossCleared = true;
        run.bossLeapTelegraph = false;
        clearBossTelegraph(run);
        restoreBlockChanges(run.player, run.chamberDoorBlocks);
        restoreBlockChanges(run.player, run.stairSealBlocks);
        spawnShrine(run, SpireWorld.floor2GateLoc(spireWorld, run.spec), "floor2_gate",
                Material.AMETHYST_CLUSTER, "通往第 2 层 · 乌尔巴斯的螺旋石阶");
        for (MobUnit u : List.copyOf(run.mobs)) {
            if (u.alive && u.role == Role.BOSS_GUARD) {
                u.alive = false;
                disposeMobEntity(u);
            }
        }
        Player p = run.player;
        UUID id = p.getUniqueId();
        SpireFloorSpec.FloorSpec spec = run.spec;
        int durationSec = Math.max(1, (int) ((now - Math.max(run.startedMs, run.bossStartedMs)) / 1000L));

        boolean serverFirst = store.recordSpireFirstClear(
                spec.floorId(), spec.name(), "[\"" + p.getName() + "\"]", id, p.getName(), durationSec);
        double speedScore = 1000.0 - Math.min(999.0, durationSec);
        store.upsertCodexBest(id, "spire_conquest", "spire_floor:f" + spec.floorId(), speedScore);
        store.upsertCodexBest(id, "spire_la", "spire_la:f" + spec.floorId(), 1.0);

        String today = store.getProfile(id).lastEnergyDay();
        store.applyCurrencyDeltaAtomic(id, spec.rewardCoins(), spec.rewardTokens(),
                "spire_conquest_f" + spec.floorId(), "spire:f" + spec.floorId() + ":" + today + ":" + id);
        store.applyCurrencyDeltaAtomic(id, 0, spec.laBonusTokens(),
                "spire_la_f" + spec.floorId(), "spire_la:f" + spec.floorId() + ":" + id);
        store.applyArenaOutcome(id, spec.rewardElo(), 15);
        store.recordArenaMatch(id, UUID.nameUUIDFromBytes(("spire_boss:f" + spec.floorId()).getBytes(StandardCharsets.UTF_8)),
                "SPIRE_CONQUEST_F" + spec.floorId(), "ATTACKER", spec.rewardElo(),
                "{\"floor\":" + spec.floorId() + ",\"durationSec\":" + durationSec + ",\"hits\":" + run.hits + ",\"result\":\"WIN\"}");
        store.recordCommissionProgress(id, "m1_training", 80);

        refreshPlayerCloak(run);
        p.playSound(p, Sound.UI_TOAST_CHALLENGE_COMPLETE, 0.85f, 1.0f);
        p.spawnParticle(Particle.END_ROD, p.getLocation().add(0, 1.4, 0), 28, 0.7, 0.6, 0.7, 0.06);
        court.spawnAccentDust(p, p.getLocation().add(0, 1.2, 0), SkyCombatRules.COLOR_BRASS_GOLD, 1.5f, 8, 0.6);
        p.showTitle(Title.title(
                Component.text("FIRST FLOOR CLEARED!", NamedTextColor.GOLD),
                Component.text("LA 终结荣誉：" + spec.laTrophy() + " · 称号「" + spec.laTitle() + "」", NamedTextColor.AQUA),
                Title.Times.times(Duration.ofMillis(200), Duration.ofMillis(2600), Duration.ofMillis(500))));
        p.sendMessage(Component.text("★ 艾恩葛朗特第 1 层攻略成功！用时 " + durationSec
                + "s，斩获 Last Attack 战利品「" + spec.laTrophy() + "」与称号「" + spec.laTitle() + "」！", NamedTextColor.GOLD)
                .append(Component.text(" 〔攻略首杀碑〕", NamedTextColor.AQUA).clickEvent(ClickEvent.runCommand("/sky board conquest")))
                .append(Component.text(" 〔切换大衣〕", NamedTextColor.LIGHT_PURPLE).clickEvent(ClickEvent.runCommand("/sky spire cloak")))
                .append(Component.text(" 〔返回云城〕", NamedTextColor.GREEN).clickEvent(ClickEvent.runCommand("/sky spire leave"))));
        p.sendMessage(Component.text("★ 通往第 2 层「乌尔巴斯」的螺旋石阶已在大殿北侧开启！（/sky spire cloak 可随时穿脱「午夜大衣」）", NamedTextColor.AQUA));
        if (serverFirst) {
            Bukkit.broadcast(Component.text("【全服攻略通告】玩家 " + p.getName() + " 斩获第 " + spec.floorId()
                    + " 层「" + spec.name() + "」首杀并留名黑铁宫与攻略首杀碑（LA 称号：" + spec.laTitle() + "）！", NamedTextColor.GOLD));
        }
        updateHudBar(run, now);
    }

    private void onPlayerDefeated(SpireRun run) {
        Player p = run.player;
        cleanupBossOnly(run);
        run.hp = run.maxHp;
        run.healCharges = Math.max(run.healCharges, 3);
        run.antidoteCharges = Math.max(run.antidoteCharges, 2);
        run.teleportCharges = Math.max(run.teleportCharges, 1);
        run.activeDebuff = null;
        run.debuffUntilMs = 0L;
        gear.syncSpireCrystals(p, run.healCharges, run.antidoteCharges, run.teleportCharges);
        Location anchor = run.tolbanaReached
                ? SpireWorld.tolbanaPlazaLoc(spireWorld, run.spec)
                : SpireWorld.safePlazaLoc(spireWorld, run.spec);
        p.teleport(anchor);
        p.setFallDistance(0f);
        p.setVelocity(new Vector());
        p.playSound(p, Sound.BLOCK_BEACON_DEACTIVATE, 0.7f, 0.8f);
        p.sendMessage(Component.text("体力耗尽，已由圣塔安全机制传回「"
                + (run.tolbanaReached ? "托尔巴纳" : "起始之镇") + "」转移门广场并重置头目战（零物品掉落）。", NamedTextColor.YELLOW));
        updateHudBar(run, System.currentTimeMillis());
    }

    private void tick() {
        if (closed || runs.isEmpty()) return;
        long now = System.currentTimeMillis();
        for (SpireRun run : List.copyOf(runs.values())) {
            Player p = run.player;
            if (!p.isOnline() || p.isDead() || !Session.ready(p) || p.getWorld() != spireWorld) {
                cleanupPlayer(p, false);
                continue;
            }
            run.age += 2;
            Location loc = p.getLocation();
            int gx = run.spec.gridX(), gz = run.spec.gridZ();

            if (!run.mechanismUnlocked && loc.getZ() < gz - 105.6) {
                p.teleport(SpireWorld.labyrinthReturnLoc(spireWorld, run.spec));
                p.setVelocity(new Vector());
                p.sendActionBar(Component.text("紫晶封印未解：请先击败废墟狗头人精锐哨长并启动迷宫机关台", NamedTextColor.LIGHT_PURPLE));
                continue;
            }
            if (run.mechanismUnlocked && !run.bossActive && !run.bossCleared && loc.getZ() < gz - 111.5) {
                startBossEncounter(p);
                if (!runs.containsKey(p.getUniqueId())) continue;
            } else if (run.bossActive && loc.getZ() > gz - 112.2) {
                p.teleport(SpireWorld.bossEntryLoc(spireWorld, run.spec));
                p.setVelocity(new Vector());
                p.sendActionBar(Component.text("反水晶大殿巨门已闭合，无法半途退回迷宫", NamedTextColor.RED));
            } else if (!run.bossCleared && loc.getZ() < gz - 143.6) {
                p.teleport(SpireWorld.bossSpawnLoc(spireWorld, run.spec));
                p.setVelocity(new Vector());
                p.sendActionBar(Component.text("击败狗头人领主·伊尔方后方可通行通往第 2 层的螺旋石阶", NamedTextColor.LIGHT_PURPLE));
            }

            if (run.playerCloakRig != null) {
                run.playerCloakRig.tick(loc, loc.getYaw(), run.age, SkyBossRig.RigState.IDLE);
            }

            SpireWorld.Zone zone = SpireWorld.zoneAt(run.spec, loc);
            if (zone != run.lastZone) {
                run.lastZone = zone;
                if (zone == SpireWorld.Zone.TOLBANA && !run.tolbanaReached) {
                    run.tolbanaReached = true;
                    p.playSound(p, Sound.BLOCK_AMETHYST_BLOCK_CHIME, 0.7f, 1.35f);
                    p.sendMessage(Component.text("✦ 已抵达前进基地：托尔巴纳！转移结晶与复活锚点已更新至此。", NamedTextColor.AQUA));
                }
                if (zone != SpireWorld.Zone.VOID) {
                    p.sendActionBar(Component.text("进入区域：" + zone.label, NamedTextColor.AQUA));
                }
            }

            if (zone.isSafeZone() && !run.bossActive && run.age % 10 == 0) {
                if (run.hp < run.maxHp) run.hp = Math.min(run.maxHp, run.hp + Math.max(2, run.maxHp / 20));
                run.activeDebuff = null;
                run.debuffUntilMs = 0L;
            } else if (run.activeDebuff != null && now < run.debuffUntilMs && now >= run.nextDebuffTickMs) {
                run.nextDebuffTickMs = now + 1_500L;
                run.hp = Math.max(1, run.hp - 4);
                p.sendActionBar(Component.text(run.activeDebuff + "持续 -4（可用 5 号格解毒结晶净化）", NamedTextColor.RED));
            } else if (run.activeDebuff != null && now >= run.debuffUntilMs) {
                run.activeDebuff = null;
            }

            if (run.age % 20 == 0) {
                int regen = SkyCombatRules.tickRegen(run.combatProfile, run.combat, run.hp, now);
                if (regen > 0) run.hp = Math.min(run.maxHp, run.hp + regen);
            }

            for (MobUnit mob : List.copyOf(run.mobs)) {
                if (!mob.alive || !mob.body.isValid()) continue;
                tickMob(run, mob, loc, now);
                if (run.hp <= 0) {
                    onPlayerDefeated(run);
                    break;
                }
            }
            if (runs.containsKey(p.getUniqueId())) {
                updateHudBar(run, now);
            }
        }
    }

    private SkyBossRig.RigState resolveRigState(SpireRun run, MobUnit mob, long now) {
        if (now < mob.staggerUntilMs) return SkyBossRig.RigState.STAGGERED;
        if (mob.role == Role.BOSS && mob.impactAge > 0) return SkyBossRig.RigState.TELEGRAPH;
        if (mob.role == Role.FIELD_BOAR && run.age % 28 < 6) return SkyBossRig.RigState.TELEGRAPH;
        if (mob.role == Role.BOSS && run.bossPhase3Swapped) return SkyBossRig.RigState.PHASE3;
        return SkyBossRig.RigState.IDLE;
    }

    private void tickMob(SpireRun run, MobUnit mob, Location playerLoc, long now) {
        SkyBossRig.RigState rigState = resolveRigState(run, mob, now);
        if (mob.rig != null) {
            mob.rig.tick(mob.body.getLocation(), mob.body.getLocation().getYaw(), run.age, rigState);
        }
        if (now < mob.staggerUntilMs) {
            if (mob.role == Role.BOSS && run.age % 6 == 0) {
                mob.body.setGlowing(false);
                refreshMobLabel(mob, run.spec.bossBars(), now);
            }
            return;
        }
        Location mLoc = mob.body.getLocation();
        double distToPlayer = mLoc.distance(playerLoc);
        double distToHome = Math.hypot(playerLoc.getX() - mob.homeX, playerLoc.getZ() - mob.homeZ);
        if (distToHome > mob.leashRadius && mob.role != Role.BOSS && mob.role != Role.BOSS_GUARD) {
            moveMobToward(mob, mob.homeX, mob.homeY, mob.homeZ, playerLoc);
            if (mob.rig != null) mob.rig.tick(mob.body.getLocation(), mob.body.getLocation().getYaw(), run.age, rigState);
            return;
        }
        if (mob.role == Role.BOSS && mob.impactAge > 0) {
            tickBossTelegraph(run, mob, playerLoc, now);
            return;
        }
        if (mob.role == Role.BOSS && run.age >= mob.nextAttackAge && distToPlayer <= (run.bossPhase3Swapped ? 11.5 : 8.5)) {
            beginBossTelegraph(run, mob);
            return;
        }
        if (distToPlayer <= mob.reach && run.age >= mob.nextAttackAge && mob.body.hasLineOfSight(run.player)) {
            mob.attackCount++;
            mob.nextAttackAge = run.age + (mob.role == Role.BOSS ? 26 : mob.ranged ? 34 : 28);
            mob.body.swingMainHand();
            if (mob.role == Role.FIELD_BOAR && (mob.attackCount & 1) == 0) {
                moveMobToward(mob, playerLoc.getX(), mob.homeY, playerLoc.getZ(), playerLoc);
            }
            if (mob.ranged) {
                SkyCourt.spawnRangedTrail(run.player, mLoc.clone().add(0, 1.4, 0), playerLoc.clone().add(0, 1.0, 0), "CROSSBOW", false);
            }
            String debuffName = mob.role == Role.FOREST_NEPENTHES ? "毒伤" : null;
            applyIncomingMobHit(run, mob, mob.hitDamage, debuffName, now);
            return;
        }
        if (distToPlayer > 1.75 && distToPlayer <= mob.leashRadius) {
            moveMobToward(mob, playerLoc.getX(), mob.homeY, playerLoc.getZ(), playerLoc);
            if (mob.rig != null) mob.rig.tick(mob.body.getLocation(), mob.body.getLocation().getYaw(), run.age, rigState);
        }
    }

    private void beginBossTelegraph(SpireRun run, MobUnit boss) {
        Player p = run.player;
        Location center = p.getLocation().clone();
        double gx = run.spec.gridX(), gz = run.spec.gridZ();
        double rx = center.getX() - gx;
        double rz = center.getZ() - (gz - 128.0);
        double rr = Math.hypot(rx, rz);
        if (rr > 13.5) {
            rx *= 13.5 / rr;
            rz *= 13.5 / rr;
        }
        double clampedX = SpireWorld.clampBossX(run.spec, gx + rx);
        double clampedZ = SpireWorld.clampBossZ(run.spec, gz - 128.0 + rz);
        boss.markX = clampedX;
        boss.markZ = clampedZ;
        Location bLoc = boss.body.getLocation();
        boss.leapStartX = bLoc.getX();
        boss.leapStartZ = bLoc.getZ();
        boss.telegraphRadius = run.bossPhase3Swapped ? 4.8 : 3.4;
        boss.impactAge = run.age + 30;
        run.telegraphStartAge = run.age;
        run.bossLeapTelegraph = run.bossPhase3Swapped;
        boss.body.setGlowing(true);

        BlockData red = Material.RED_CONCRETE.createBlockData();
        BlockData black = Material.BLACK_CONCRETE.createBlockData();
        int rCeil = (int) Math.ceil(boss.telegraphRadius);
        int cx = (int) Math.floor(clampedX), cz = (int) Math.floor(clampedZ);
        for (int dx = -rCeil; dx <= rCeil; dx++) {
            for (int dz = -rCeil; dz <= rCeil; dz++) {
                double d = Math.hypot(dx, dz);
                if (d > boss.telegraphRadius + 0.35) continue;
                int bx = cx + dx, bz = cz + dz;
                Location blockLoc = new Location(spireWorld, bx, SpireWorld.BASE_Y, bz);
                if (SpireWorld.zoneAt(run.spec, blockLoc) != SpireWorld.Zone.BOSS_ROOM) continue;
                run.telegraphBlocks.add(new BlockVector(bx, SpireWorld.BASE_Y, bz));
                boolean checker = ((bx + bz) & 1) == 0 || d >= boss.telegraphRadius - 0.85;
                p.sendBlockChange(blockLoc, checker ? black : red);
            }
        }
        if (run.telegraphText != null && run.telegraphText.isValid()) run.telegraphText.remove();
        String banner = run.bossPhase3Swapped
                ? "⚠ 野太刀凌空跃斩 (1.5s) · F 键闪避或格挡破防！"
                : "⚠ 领主蓄力重击 (1.5s) · F 键闪避或撤离红黑圈！";
        run.telegraphText = spireWorld.spawn(new Location(spireWorld, clampedX, SpireWorld.FLOOR_Y + 2.3, clampedZ), TextDisplay.class, td -> {
            td.setVisibleByDefault(false);
            td.setPersistent(false);
            td.setInvulnerable(true);
            td.setGravity(false);
            td.setBillboard(Display.Billboard.CENTER);
            td.setBackgroundColor(Color.fromARGB(160, 120, 15, 25));
            td.text(Component.text(banner, NamedTextColor.RED));
        });
        p.showEntity(plugin, run.telegraphText);
        if (boss.rig != null) {
            boss.rig.tick(boss.body.getLocation(), boss.body.getLocation().getYaw(), run.age, SkyBossRig.RigState.TELEGRAPH);
        }
        p.playSound(p, Sound.BLOCK_NOTE_BLOCK_CHIME, 0.8f, run.bossPhase3Swapped ? 0.55f : 0.65f);
        p.sendActionBar(Component.text("⚠ 红黑预警：1.5s 后" + (run.bossPhase3Swapped ? "野太刀凌空跃斩！" : "落下重斩！") + " F 键闪避触发 SWITCH", NamedTextColor.RED));
    }

    private void tickBossTelegraph(SpireRun run, MobUnit boss, Location playerLoc, long now) {
        if (run.age < boss.impactAge) {
            if (run.bossLeapTelegraph) {
                double progress = Math.clamp((run.age - run.telegraphStartAge) / 30.0, 0.0, 1.0);
                double arcY = SpireWorld.FLOOR_Y + 2.2 * Math.sin(progress * Math.PI);
                double dx = boss.markX - boss.leapStartX, dz = boss.markZ - boss.leapStartZ;
                double dist = Math.hypot(dx, dz);
                double factor = dist > 2.6 ? (dist - 2.6) / dist : 0.0;
                double nx = boss.leapStartX + dx * factor * progress;
                double nz = boss.leapStartZ + dz * factor * progress;
                float yaw = (float) Math.toDegrees(Math.atan2(boss.markX - nx, -(boss.markZ - nz))) + 180f;
                boss.body.teleport(new Location(spireWorld, nx, arcY, nz, yaw, 0f));
                run.player.spawnParticle(Particle.FLAME, nx, arcY + 0.3, nz, 4, 0.2, 0.2, 0.2, 0.02);
                if (boss.rig != null) {
                    boss.rig.tick(boss.body.getLocation(), yaw, run.age, SkyBossRig.RigState.TELEGRAPH);
                }
            }
            if (run.age % 4 == 0) {
                SkyCourt.spawnDustRing(run.player, boss.markX, SpireWorld.FLOOR_Y + 0.15, boss.markZ,
                        boss.telegraphRadius, DUST_GOLD, RING_COS, RING_SIN);
            }
            return;
        }
        boss.impactAge = 0;
        boss.nextAttackAge = run.age + (run.bossPhase3Swapped ? 42 : 52);
        run.bossLeapTelegraph = false;
        snapBossToFloor(boss);
        clearBossTelegraph(run);
        boss.body.swingMainHand();
        Location impactAt = new Location(spireWorld, boss.markX, SpireWorld.FLOOR_Y + 0.35, boss.markZ);
        run.player.spawnParticle(Particle.EXPLOSION, impactAt.clone().add(0, 0.4, 0), 3, 0.5, 0.2, 0.5, 0.02);
        plugin.pack.playSequence(run.player, impactAt, 0f, 0f, (float) (boss.telegraphRadius * 0.65),
                List.of("gs_shock_f0", "gs_shock_f1", "gs_shock_f2"), 2);
        run.player.playSound(run.player, Sound.ENTITY_GENERIC_EXPLODE, 0.6f, 0.9f);

        boolean inZone = Math.hypot(playerLoc.getX() - boss.markX, playerLoc.getZ() - boss.markZ) <= boss.telegraphRadius;
        boolean dodged = run.age <= run.dodgeUntilAge;
        boolean parried = !dodged && (now <= run.parryUntilMs || run.player.isBlocking()
                || (run.player.isHandRaised() && "GREATSWORD".equals(run.archetype)));
        if (!inZone || dodged) {
            run.player.sendActionBar(Component.text("成功闪避领主重击！", NamedTextColor.AQUA));
            return;
        }
        if (parried) {
            staggerBoss(run, boss, now, "精准格挡");
            return;
        }
        int dmg = (int) Math.round(boss.hitDamage * (run.bossPhase3Swapped ? 1.55 : 1.35));
        applyIncomingMobHit(run, boss, dmg, "流血", now);
    }

    private void applyIncomingMobHit(SpireRun run, MobUnit mob, int rawDamage, String debuffName, long now) {
        if (run.age <= run.dodgeUntilAge) {
            run.player.sendActionBar(Component.text("轻风闪避！", NamedTextColor.AQUA));
            return;
        }
        Player p = run.player;
        int mitigated = SkyCombatRules.mitigateIncoming(rawDamage, run.stats.arm());
        SkyCombatRules.IncomingResult in = SkyCombatRules.resolveIncomingDamage(
                run.combatProfile, run.combat, run.hp, mitigated, now, ThreadLocalRandom.current().nextDouble());
        if (in.dodgedByCloak()) {
            p.sendActionBar(Component.text("遁影闪避！", NamedTextColor.LIGHT_PURPLE));
            return;
        }
        if (in.finalHpLoss() > 0) {
            run.hp = Math.max(0, run.hp - in.finalHpLoss());
            p.playSound(p, Sound.ENTITY_PLAYER_ATTACK_STRONG, 0.65f, 0.8f);
            p.sendActionBar(Component.text(mob.name + " 命中 -" + in.finalHpLoss() + " HP", NamedTextColor.RED));
            if (debuffName != null && run.hp > 0 && now >= run.debuffImmuneUntilMs) {
                run.activeDebuff = debuffName;
                run.debuffUntilMs = now + 6_000L;
                run.nextDebuffTickMs = now + 1_500L;
            }
        } else {
            p.playSound(p, Sound.ITEM_SHIELD_BLOCK, 0.65f, 1.2f);
        }
    }

    private void moveMobToward(MobUnit mob, double tx, double ty, double tz, Location lookTarget) {
        Location cur = mob.body.getLocation();
        double dx = tx - cur.getX(), dz = tz - cur.getZ();
        double dist = Math.hypot(dx, dz);
        float yaw = (float) Math.toDegrees(Math.atan2(lookTarget.getX() - cur.getX(), -(lookTarget.getZ() - cur.getZ()))) + 180f;
        if (dist < 0.08) {
            mob.body.setRotation(yaw, 0f);
            return;
        }
        double nx = cur.getX() + (dx / dist) * mob.moveSpeed;
        double nz = cur.getZ() + (dz / dist) * mob.moveSpeed;
        if (Math.hypot(nx - mob.homeX, nz - mob.homeZ) > mob.patrolRadius) {
            mob.body.setRotation(yaw, 0f);
            return;
        }
        mob.body.teleport(new Location(spireWorld, nx, ty, nz, yaw, 0f));
    }

    private MobUnit findMob(SpireRun run, String id) {
        for (MobUnit u : run.mobs) if (id.equals(u.id)) return u;
        return null;
    }

    private MobUnit pickTarget(SpireRun run, String archetype, boolean ranged) {
        Player p = run.player;
        MobUnit best = null;
        double bestDistSq = Double.MAX_VALUE;
        for (MobUnit u : run.mobs) {
            if (!u.alive || !u.body.isValid()) continue;
            if (!SkyCourt.checkPrimaryTarget(p, u.body, archetype, ranged)) continue;
            double d = p.getLocation().distanceSquared(u.body.getLocation());
            if (d < bestDistSq) {
                bestDistSq = d;
                best = u;
            }
        }
        return best;
    }

    private MobUnit pickSkillTarget(SpireRun run, String archetype) {
        double maxDist = switch (archetype) {
            case "CROSSBOW" -> 14.5;
            case "STAFF" -> 12.5;
            case "SPEAR" -> 6.5;
            default -> 4.8;
        };
        double minDot = switch (archetype) {
            case "CROSSBOW" -> 0.72;
            case "STAFF" -> 0.68;
            case "SPEAR" -> 0.45;
            default -> 0.25;
        };
        Player p = run.player;
        Location eye = p.getEyeLocation();
        MobUnit best = null;
        double bestDist = Double.MAX_VALUE;
        for (MobUnit u : run.mobs) {
            if (!u.alive || !u.body.isValid() || !p.hasLineOfSight(u.body)) continue;
            Vector toTarget = u.body.getLocation().add(0, 1.0, 0).subtract(eye).toVector();
            double dist = toTarget.length();
            double dot = dist > 1e-4 ? eye.getDirection().normalize().dot(toTarget.clone().normalize()) : 1.0;
            if (dist <= maxDist && dot >= minDot && dist < bestDist) {
                bestDist = dist;
                best = u;
            }
        }
        return best;
    }

    private void refreshMobLabel(MobUnit mob, int totalBars, long now) {
        if (!mob.body.isValid()) return;
        String prefix = mob.role == Role.BOSS
                ? ("[BOSS " + bossBarIndex(mob.hp, mob.maxHp, totalBars) + "/" + totalBars + "] ")
                : mob.role == Role.LAB_CAPTAIN ? "[精英] " : "";
        String state = now < mob.staggerUntilMs ? " [破防]" : "";
        NamedTextColor color = mob.role == Role.BOSS ? NamedTextColor.RED
                : mob.role == Role.LAB_CAPTAIN ? NamedTextColor.GOLD : NamedTextColor.YELLOW;
        mob.body.customName(Component.text(prefix + mob.name + " " + mob.hp + "/" + mob.maxHp + state, color));
    }

    private void updateHudBar(SpireRun run, long now) {
        if (run.bossActive && run.bossUnit != null && run.bossUnit.alive) {
            MobUnit boss = run.bossUnit;
            int barIdx = bossBarIndex(boss.hp, boss.maxHp, run.spec.bossBars());
            String debuff = run.activeDebuff != null ? " [" + run.activeDebuff + "]" : "";
            String sw = now < run.switchWindowUntilMs ? " | ⚡SWITCH就绪" : "";
            run.bar.name(Component.text(boss.name + " [Bar " + barIdx + "/" + run.spec.bossBars() + "] "
                    + boss.hp + "/" + boss.maxHp + " | 我方 " + run.hp + "/" + run.maxHp + debuff + sw));
            run.bar.progress(bossBarProgress(boss.hp, boss.maxHp, run.spec.bossBars()));
            run.bar.color(bossBarColor(barIdx, run.spec.bossBars()));
            return;
        }
        SpireWorld.Zone zone = SpireWorld.zoneAt(run.spec, run.player.getLocation());
        String goal = run.bossCleared ? "已突破第 1 层 · 北行登2F或 /sky spire leave"
                : run.mechanismUnlocked ? "封印已解 · 北行推门迎战伊尔方"
                : !run.tolbanaReached ? "经起始原野/霍伦卡前往托尔巴纳"
                : "穿行第 1 层迷宫塔并击破精锐哨长";
        String swordTag = run.annealBladeEarned ? " | 韧炼之剑" : "";
        run.bar.name(Component.text("F1 " + run.spec.name() + " · " + zone.label
                + " | HP " + run.hp + "/" + run.maxHp
                + " | 药 " + run.healCharges + "/" + run.antidoteCharges + "/" + run.teleportCharges
                + swordTag + " | " + goal));
        run.bar.progress(Math.clamp((float) run.hp / run.maxHp, 0f, 1f));
        run.bar.color(run.bossCleared ? BossBar.Color.PURPLE : BossBar.Color.BLUE);
    }

    private void clearBossTelegraph(SpireRun run) {
        if (run.bossUnit != null && run.bossUnit.body.isValid()) {
            run.bossUnit.body.setGlowing(false);
        }
        if (run.telegraphText != null && run.telegraphText.isValid()) {
            run.telegraphText.remove();
        }
        run.telegraphText = null;
        restoreBlockChanges(run.player, run.telegraphBlocks);
    }

    private void cleanupBossOnly(SpireRun run) {
        run.bossActive = false;
        run.bossPhase3Swapped = false;
        run.bossReinforced = false;
        run.bossLeapTelegraph = false;
        run.lastBossBar = run.spec.bossBars();
        clearBossTelegraph(run);
        restoreBlockChanges(run.player, run.chamberDoorBlocks);
        for (MobUnit u : List.copyOf(run.mobs)) {
            if (u.role == Role.BOSS || u.role == Role.BOSS_GUARD) {
                u.alive = false;
                disposeMobEntity(u);
                run.mobs.remove(u);
            }
        }
        run.bossUnit = null;
    }

    void cleanupPlayer(Player p, boolean unused) {
        if (p == null) return;
        UUID id = p.getUniqueId();
        dialogTokens.remove(id);
        SpireRun run = runs.remove(id);
        if (run == null) return;
        p.hideBossBar(run.bar);
        if (run.playerCloakRig != null) {
            run.playerCloakRig.destroy();
            run.playerCloakRig = null;
        }
        clearBossTelegraph(run);
        clearBossBarrier(run);
        restoreBlockChanges(p, run.chamberDoorBlocks);
        restoreBlockChanges(p, run.stairSealBlocks);
        for (MobUnit u : run.mobs) {
            disposeMobEntity(u);
        }
        for (Entity e : run.shrineEntities) {
            ownerByEntity.remove(e.getUniqueId());
            if (e.isValid()) e.remove();
        }
        run.mobs.clear();
        run.shrineEntities.clear();
    }

    @EventHandler(priority = EventPriority.NORMAL)
    public void nonAttackMobDamage(EntityDamageEvent e) {
        UUID id = e.getEntity().getUniqueId();
        if (mobByEntity.containsKey(id) && !(e instanceof EntityDamageByEntityEvent)) {
            e.setCancelled(true);
            return;
        }
        if (e.getEntity() instanceof Player p && plugin.isSpireWorld(p.getWorld())) {
            e.setCancelled(true);
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void durability(PlayerItemDamageEvent e) {
        if (plugin.isSpireWorld(e.getPlayer().getWorld())) e.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void mount(EntityMountEvent e) {
        if (mobByEntity.containsKey(e.getEntity().getUniqueId())) e.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void transform(EntityTransformEvent e) {
        if (mobByEntity.containsKey(e.getEntity().getUniqueId())) e.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void target(EntityTargetLivingEntityEvent e) {
        if (mobByEntity.containsKey(e.getEntity().getUniqueId())) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void death(EntityDeathEvent e) {
        MobUnit u = mobByEntity.get(e.getEntity().getUniqueId());
        if (u != null) {
            e.getDrops().clear();
            e.setDroppedExp(0);
            SpireRun run = ownerByEntity.get(u.body.getUniqueId());
            if (run != null) killMob(run, u, System.currentTimeMillis());
        }
    }

    @EventHandler public void quit(PlayerQuitEvent e) { cleanupPlayer(e.getPlayer(), false); }

    @EventHandler public void changeWorld(PlayerChangedWorldEvent e) {
        if (plugin.isSpireWorld(e.getFrom())) cleanupPlayer(e.getPlayer(), false);
    }

    @EventHandler public void playerDeath(PlayerDeathEvent e) { cleanupPlayer(e.getEntity(), false); }

    void close() {
        closed = true;
        ticker.cancel();
        for (SpireRun run : List.copyOf(runs.values())) {
            cleanupPlayer(run.player, false);
        }
        dialogTokens.clear();
    }

    private static void require(boolean cond, String msg) {
        if (!cond) throw new AssertionError(msg);
    }

    public static void main(String[] args) {
        require(bossBarIndex(800, 800, 4) == 4 && bossBarColor(4, 4) == BossBar.Color.GREEN, "bar 4 top");
        require(bossBarIndex(601, 800, 4) == 4 && bossBarProgress(601, 800, 4) > 0f, "bar 4 low");
        require(bossBarIndex(600, 800, 4) == 3 && bossBarColor(3, 4) == BossBar.Color.YELLOW, "bar 3 top");
        require(bossBarIndex(400, 800, 4) == 2 && bossBarColor(2, 4) == BossBar.Color.PINK, "bar 2 pink");
        require(bossBarIndex(200, 800, 4) == 1 && bossBarColor(1, 4) == BossBar.Color.RED, "bar 1 red");
        require(shouldTriggerPhase3(200, 800, 0.25, false), "phase 3 trigger <= 25%");
        require(!shouldTriggerPhase3(210, 800, 0.25, false), "no phase 3 > 25%");
        require(!shouldTriggerPhase3(100, 800, 0.25, true), "no duplicate phase 3");
        require(isAntiCrystalBlocked(true, SpireWorld.Zone.BOSS_ROOM), "boss blocks crystal");
        require(isAntiCrystalBlocked(false, SpireWorld.Zone.BOSS_ROOM), "boss chamber blocks crystal");
        require(!isAntiCrystalBlocked(false, SpireWorld.Zone.ORIGIN_PLAINS), "origin plains allows crystal");
        require(!isAntiCrystalBlocked(false, SpireWorld.Zone.TOLBANA), "tolbana allows crystal");
        require(computeSwitchBonus(true) == 1.25 && computeStaggerBonus(true) == 1.25, "switch & stagger multipliers");
        require(computeAnnealBonus(true) == 1.18 && computeAnnealBonus(false) == 1.0, "anneal blade bonus");
        System.out.println("SPIRE_CONQUEST_TESTS_PASSED");
    }
}
