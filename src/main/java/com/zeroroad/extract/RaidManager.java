/*
 * ZeroRoadExtract - 《零号公路：迷雾撤离》
 * Copyright (c) 2026 ZeroRoadExtract Contributors
 * Licensed under the Server Side Public License, Version 1 (SSPL-1.0). See LICENSE file in the project root.
 */
package com.zeroroad.extract;

import cn.nukkit.Player;
import cn.nukkit.block.Block;
import cn.nukkit.blockentity.BlockEntity;
import cn.nukkit.blockentity.BlockEntityChest;
import cn.nukkit.inventory.Inventory;
import cn.nukkit.inventory.PlayerInventory;
import cn.nukkit.item.Item;
import cn.nukkit.level.Level;
import cn.nukkit.level.Location;
import cn.nukkit.level.particle.CriticalParticle;
import cn.nukkit.level.particle.EnchantParticle;
import cn.nukkit.level.particle.FlameParticle;
import cn.nukkit.level.particle.HappyVillagerParticle;
import cn.nukkit.level.sound.AnvilFallSound;
import cn.nukkit.level.sound.AnvilUseSound;
import cn.nukkit.level.sound.ClickSound;
import cn.nukkit.level.sound.DoorCrashSound;
import cn.nukkit.level.sound.PopSound;
import cn.nukkit.math.Vector3;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 零号公路 v2.0 PvP 对抗搜打撤战局核心引擎：
 * - 玩家对抗玩家（PvP）：支持多人同图对抗、击杀爆装备供舔包、击杀赏金 +300 金币
 * - 严格退出惩罚：中途退出/掉线一律判定撤离失败，不保留任何战利品，直接传送回房车安全屋
 * - 严格状态校验：未开始行动的玩家严禁搜索副本箱子、严禁触发撤离点
 * - 开箱读条系统：LOW 2秒 / MID 3秒 / HIGH 5秒（高危惊动守卫）+ 移动中断 + 完成后自动开箱
 * - 进图自动保留并装备商店/黑市购入的武器、防具、药品与纳米医疗箱
 */
public final class RaidManager {

    public static final class ChestPoint {
        public final int x, y, z;
        public final String tier;
        public final String label;

        public ChestPoint(int x, int y, int z, String tier, String label) {
            this.x = x;
            this.y = y;
            this.z = z;
            this.tier = tier;
            this.label = label;
        }

        public String key() {
            return x + ":" + y + ":" + z;
        }
    }

    public static final class ExtractZone {
        public final String name;
        public final double x, y, z, radius;

        public ExtractZone(String name, double x, double y, double z, double radius) {
            this.name = name;
            this.x = x;
            this.y = y;
            this.z = z;
            this.radius = radius;
        }
    }

    private static final class ChestSearchState {
        final ChestPoint chest;
        final int totalSteps; // 每步 0.5 秒
        int elapsedSteps;

        ChestSearchState(ChestPoint chest, int totalSteps) {
            this.chest = chest;
            this.totalSteps = totalSteps;
            this.elapsedSteps = 0;
        }
    }

    private final ZeroRoadExtractPlugin plugin;
    private final PlayerDataStore store;
    private final GuardianManager guardians;
    private final StoryDirector story;
    private final Random rng = new Random();

    private String worldName = "zeroroad";
    private int durationSeconds = 600;
    private int fogStartRemaining = 150;
    private int extractBaseSeconds = 8;
    private int extractPoweredSeconds = 4;

    private Location campLocation;
    private Vector3 signalTowerSwitch;
    private Vector3 signalTowerLamp;
    private final List<Vector3> highwayLamps = new ArrayList<>();
    private final List<Vector3> raidSpawns = new ArrayList<>();
    private final List<ExtractZone> extractZones = new ArrayList<>();
    private final List<ChestPoint> chestPoints = new ArrayList<>();
    private final Map<String, ChestPoint> chestIndex = new HashMap<>();

    // 当前战局状态
    private boolean raidActive = false;
    private int remainingSeconds = 0;
    private boolean signalTowerPowered = false;
    private boolean fogStarted = false;

    private final Set<String> activeMembers = ConcurrentHashMap.newKeySet();
    private final Map<String, Integer> extractProgress = new ConcurrentHashMap<>();
    private final Map<String, String> extractZoneName = new ConcurrentHashMap<>();
    private final Map<String, Long> pvpHitCooldown = new ConcurrentHashMap<>();
    private final Map<String, Long> knifeCooldown = new ConcurrentHashMap<>();

    // 本局开箱读条与已解锁箱子
    private final Set<String> openedChestsThisRaid = ConcurrentHashMap.newKeySet();
    private final Map<String, ChestSearchState> searchingPlayers = new ConcurrentHashMap<>();

    public RaidManager(ZeroRoadExtractPlugin plugin, PlayerDataStore store,
                       GuardianManager guardians, StoryDirector story) {
        this.plugin = plugin;
        this.store = store;
        this.guardians = guardians;
        this.story = story;
    }

    // ==================== 配置装载 ====================

    public void configure(String worldName, int durationSeconds, int fogStartRemaining,
                          int extractBaseSeconds, int extractPoweredSeconds,
                          Location campLocation, Vector3 signalTowerSwitch, Vector3 signalTowerLamp,
                          List<Vector3> highwayLamps, List<Vector3> raidSpawns,
                          List<ExtractZone> extractZones, List<ChestPoint> chestPoints) {
        this.worldName = worldName;
        this.durationSeconds = durationSeconds;
        this.fogStartRemaining = fogStartRemaining;
        this.extractBaseSeconds = extractBaseSeconds;
        this.extractPoweredSeconds = extractPoweredSeconds;
        this.campLocation = campLocation;
        this.signalTowerSwitch = signalTowerSwitch;
        this.signalTowerLamp = signalTowerLamp;

        this.highwayLamps.clear();
        this.highwayLamps.addAll(highwayLamps);
        this.raidSpawns.clear();
        this.raidSpawns.addAll(raidSpawns);
        this.extractZones.clear();
        this.extractZones.addAll(extractZones);
        this.chestPoints.clear();
        this.chestPoints.addAll(chestPoints);
        this.chestIndex.clear();
        for (ChestPoint cp : chestPoints) {
            this.chestIndex.put(cp.key(), cp);
        }
    }

    public String getWorldName() {
        return worldName;
    }

    public Location getCampLocation() {
        return campLocation;
    }

    public boolean isRaidActive() {
        return raidActive;
    }

    public boolean isInRaid(Player p) {
        return p != null && activeMembers.contains(p.getName());
    }

    public Level getRaidLevel() {
        return plugin.getServer().getLevelByName(worldName);
    }

    // ==================== 房车营地与 MCPE 0.14.3 快捷栏绑定 ====================

    public void sendToCamp(Player p) {
        if (campLocation != null && campLocation.getLevel() != null) {
            p.teleport(campLocation);
        }
        p.setHealth(p.getMaxHealth());
        p.getFoodData().setLevel(20);
        p.removeAllEffects();
        giveCampMenuItems(p);
    }

    /** 房车安全屋快捷栏（0~8 格），保留玩家 9~35 格背包战利品与已购装备 */
    public void giveCampMenuItems(Player p) {
        if (p == null || !p.isOnline()) return;
        PlayerInventory inv = p.getInventory();
        for (int i = 0; i < 9; i++) {
            inv.setItem(i, Item.get(0));
        }

        inv.setItem(0, namedItem(Item.EMERALD, LootCatalog.MENU_START));
        inv.setItem(1, namedItem(Item.IRON_INGOT, LootCatalog.MENU_SELL));
        inv.setItem(2, namedItem(Item.GOLD_INGOT, LootCatalog.MENU_SHOP));
        inv.setItem(3, namedItem(Item.DIAMOND, LootCatalog.MENU_MARKET));
        inv.setItem(4, namedItem(Item.REDSTONE, LootCatalog.MENU_RADIO));
        inv.setItem(5, namedItem(Item.PAPER, LootCatalog.MENU_STORY));
        inv.setItem(6, namedItem(Item.COMPASS, LootCatalog.MENU_STATS));
        inv.setItem(8, namedItem(Item.TORCH, LootCatalog.MENU_LEAVE));

        bindHotbar(p, 0);
    }

    /** 关键兼容修复：为 MCPE 0.14.3 与 Java 26.3 显式绑定 0~8 快捷栏槽位偏移 */
    public static void bindHotbar(Player p, int heldSlot) {
        if (p == null || !p.isOnline()) return;
        PlayerInventory inv = p.getInventory();
        for (int i = 0; i < 9; i++) {
            inv.setHotbarSlotIndex(i, i);
        }
        inv.setHeldItemIndex(heldSlot);
        inv.sendContents(p);
        inv.sendHeldItem(p);
    }

    private static Item namedItem(int id, String name) {
        Item it = Item.get(id, 0, 1);
        it.setCustomName(name);
        return it;
    }

    // ==================== PvP 搜打撤入场与中途退出失败 ====================

    public void joinOrStartRaid(Player p) {
        if (isInRaid(p)) {
            p.sendMessage("§e[零号公路] 你已经在 PvP 搜打撤战局中了！");
            return;
        }
        Level level = getRaidLevel();
        if (level == null) return;

        if (!raidActive) {
            // 开启新一局对抗战局
            raidActive = true;
            remainingSeconds = durationSeconds;
            signalTowerPowered = false;
            fogStarted = false;
            activeMembers.clear();
            extractProgress.clear();
            extractZoneName.clear();
            openedChestsThisRaid.clear();
            searchingPlayers.clear();

            setHighwayLights(level, false);
            refillDungeonChests(level);
            guardians.spawnForRaid(level, Math.max(2, plugin.getServer().getOnlinePlayers().size()));
        } else if (remainingSeconds <= fogStartRemaining) {
            p.sendMessage("§c[零号公路] 当前战局已进入迷雾暴走收尾阶段，请等待本局结束后再出发！");
            return;
        }

        // 将玩家分散空降到离现有对手最远的出生点
        Vector3 sp = pickFarthestSpawn(level);
        activeMembers.add(p.getName());
        p.teleport(new Location(sp.x, sp.y, sp.z, 0.0, 0.0, level));
        p.setHealth(p.getMaxHealth());
        p.getFoodData().setLevel(20);
        p.removeAllEffects();
        equipLoadoutForRaid(p);

        p.sendMessage("§c§l========== 零号公路 · PvP 对抗搜打撤开始 ==========");
        p.sendMessage("§f规则：本局为 §c玩家对抗玩家 (PvP) §f模式！其他掠夺者可以击杀你并掠夺你的全部物资！");
        p.sendMessage("§7注意：中途退出/断线将直接判为【撤离失败】且不保留任何物品；激活中央信号塔可使撤离缩短至 4 秒！");
        broadcastRaid("§e[战局播报] §f掠夺者 §c" + p.getName() + " §f已空降进入零号公路！（当前场内 " + activeMembers.size() + " 人对抗）");
        story.triggerDungeonMilestone(p, "first_entry");
    }

    /** 选择离当前战局内其他玩家最远的出生点，避免贴脸出生 */
    private Vector3 pickFarthestSpawn(Level level) {
        if (raidSpawns.isEmpty()) return new Vector3(177.5, 65.0, 296.5);
        if (activeMembers.isEmpty()) return raidSpawns.get(rng.nextInt(raidSpawns.size()));

        Vector3 best = raidSpawns.get(0);
        double bestMinDist = -1.0;
        for (Vector3 cand : raidSpawns) {
            double minDist = Double.MAX_VALUE;
            for (String name : activeMembers) {
                Player other = plugin.getServer().getPlayerExact(name);
                if (other != null && other.isOnline() && other.getLevel() == level) {
                    double d = other.distance(cand);
                    if (d < minDist) minDist = d;
                }
            }
            if (minDist > bestMinDist) {
                bestMinDist = minDist;
                best = cand;
            }
        }
        return best;
    }

    /** 玩家在战局中主动放弃/点击退出 -> 撤离失败，清空物品，立刻传回房车 */
    public void abortRaidAsFail(Player p) {
        if (!isInRaid(p)) {
            p.sendMessage("§7[零号公路] 你当前在安全房车内，无需退出战局。");
            return;
        }
        failPlayer(p, "主动放弃行动，判定为撤离失败（物品不保留）！", false);
    }

    /** 玩家中途断线/退出游戏 -> 立刻判为撤离失败，清空所有物品，下次上线直接传回房车 */
    public void handlePlayerQuit(Player p) {
        String name = p.getName();
        searchingPlayers.remove(name);
        if (activeMembers.remove(name)) {
            extractProgress.remove(name);
            extractZoneName.remove(name);

            // 中途退出视为撤离失败：掉落身上的战利品/装备在原地，并彻底清空背包不保留任何物品
            dropLootOnGround(p);
            p.getInventory().clearAll();
            p.getInventory().setHelmet(Item.get(0));
            p.getInventory().setChestplate(Item.get(0));
            p.getInventory().setLeggings(Item.get(0));
            p.getInventory().setBoots(Item.get(0));
            if (campLocation != null && campLocation.getLevel() != null) {
                p.teleport(campLocation);
            }
            store.setPendingQuitFail(name, true);
            broadcastRaid("§c[撤离失败] §f掠夺者 §e" + name + " §f在行动中途退出，已判定撤离失败并掉落全部物资！");
            checkRaidEnd();
        }
    }

    /** 进图装备发放：完整保留玩家在商店/黑市购入的武器、护甲、纳米箱和药品，自动穿上最强装备 */
    private void equipLoadoutForRaid(Player p) {
        PlayerInventory inv = p.getInventory();
        LootCatalog.LoadoutTier tier = LootCatalog.getLoadout(store.getLoadoutTier(p.getName()));

        Item bestWeapon = namedItem(tier.weaponId, tier.weaponName);
        Item bestHelmet = Item.get(tier.helmetId, 0, 1);
        Item bestChest = Item.get(tier.chestplateId, 0, 1);
        Item bestLegs = Item.get(tier.leggingsId, 0, 1);
        Item bestBoots = Item.get(tier.bootsId, 0, 1);

        List<Item> carriedExtras = new ArrayList<>();
        int carriedMedkits = 0;
        int carriedFood = 0;
        int carriedStims = 0;

        bestHelmet = pickBetterArmor(bestHelmet, inv.getHelmet());
        bestChest = pickBetterArmor(bestChest, inv.getChestplate());
        bestLegs = pickBetterArmor(bestLegs, inv.getLeggings());
        bestBoots = pickBetterArmor(bestBoots, inv.getBoots());

        for (int i = 0; i < 36; i++) {
            Item it = inv.getItem(i);
            if (it == null || it.getId() == 0) continue;
            if (LootCatalog.isMenuItem(it)) continue;

            if (LootCatalog.isWeapon(it)) {
                if (LootCatalog.computeWeaponDamage(it) > LootCatalog.computeWeaponDamage(bestWeapon)) {
                    bestWeapon = it.clone();
                } else if (!sameName(it, bestWeapon)) {
                    carriedExtras.add(it.clone());
                }
            } else if (LootCatalog.isHelmet(it)) {
                bestHelmet = pickBetterArmor(bestHelmet, it);
            } else if (LootCatalog.isChestplate(it)) {
                bestChest = pickBetterArmor(bestChest, it);
            } else if (LootCatalog.isLeggings(it)) {
                bestLegs = pickBetterArmor(bestLegs, it);
            } else if (LootCatalog.isBoots(it)) {
                bestBoots = pickBetterArmor(bestBoots, it);
            } else if (LootCatalog.isMedkit(it)) {
                carriedMedkits += it.getCount();
            } else if (LootCatalog.isStim(it)) {
                carriedStims += it.getCount();
            } else if (it.getCustomName() != null && it.getCustomName().contains("压缩干粮")) {
                carriedFood += it.getCount();
            } else if (LootCatalog.isNanokit(it)) {
                carriedExtras.add(it.clone());
            }
        }

        inv.clearAll();
        inv.setHelmet(bestHelmet);
        inv.setChestplate(bestChest);
        inv.setLeggings(bestLegs);
        inv.setBoots(bestBoots);

        inv.setItem(0, bestWeapon);

        int finalMed = Math.max(tier.medkitCount, carriedMedkits);
        Item medItem = Item.get(Item.APPLE, 0, Math.min(4, finalMed));
        medItem.setCustomName(LootCatalog.MEDKIT_NAME);
        inv.setItem(1, medItem);
        if (finalMed > 4) {
            Item extraMed = Item.get(Item.APPLE, 0, finalMed - 4);
            extraMed.setCustomName(LootCatalog.MEDKIT_NAME);
            carriedExtras.add(extraMed);
        }

        int finalFood = Math.max(tier.foodCount, carriedFood);
        Item foodItem = Item.get(Item.BREAD, 0, Math.min(6, finalFood));
        foodItem.setCustomName(LootCatalog.FOOD_NAME);
        inv.setItem(2, foodItem);
        if (finalFood > 6) {
            Item extraFood = Item.get(Item.BREAD, 0, finalFood - 6);
            extraFood.setCustomName(LootCatalog.FOOD_NAME);
            carriedExtras.add(extraFood);
        }

        if (carriedStims > 0) {
            Item stimItem = Item.get(Item.BLAZE_POWDER, 0, Math.min(2, carriedStims));
            stimItem.setCustomName(LootCatalog.STIM_NAME);
            inv.setItem(3, stimItem);
            if (carriedStims > 2) {
                Item extraStim = Item.get(Item.BLAZE_POWDER, 0, carriedStims - 2);
                extraStim.setCustomName(LootCatalog.STIM_NAME);
                carriedExtras.add(extraStim);
            }
        }

        for (Item extra : carriedExtras) {
            StackLimiter.giveRespectingLimit(p, extra, 4);
        }

        bindHotbar(p, 0);
        inv.sendArmorContents(p);
    }

    private static Item pickBetterArmor(Item base, Item candidate) {
        if (candidate == null || candidate.getId() == 0) return base;
        return LootCatalog.getArmorScore(candidate) > LootCatalog.getArmorScore(base) ? candidate.clone() : base;
    }

    private static boolean sameName(Item a, Item b) {
        String na = a.getCustomName() == null ? "" : a.getCustomName();
        String nb = b.getCustomName() == null ? "" : b.getCustomName();
        return na.equals(nb);
    }

    // ==================== 战利品箱多样性填充 & 严格校验开箱读条 ====================

    private void refillDungeonChests(Level level) {
        for (ChestPoint cp : chestPoints) {
            level.loadChunk(cp.x >> 4, cp.z >> 4, true);
            BlockEntity be = level.getBlockEntity(new Vector3(cp.x, cp.y, cp.z));
            if (!(be instanceof BlockEntityChest)) continue;
            Inventory inv = ((BlockEntityChest) be).getInventory();
            inv.clearAll();

            int count = "HIGH".equalsIgnoreCase(cp.tier) ? (4 + rng.nextInt(2))
                    : ("MID".equalsIgnoreCase(cp.tier) ? (3 + rng.nextInt(2)) : (2 + rng.nextInt(2)));

            Set<Integer> usedSlots = new HashSet<>();
            Set<String> usedNames = new HashSet<>();
            for (int i = 0; i < count; i++) {
                LootCatalog.LootEntry entry = LootCatalog.roll(cp.tier, rng);
                int retries = 0;
                while (usedNames.contains(entry.displayName) && retries < 4) {
                    entry = LootCatalog.roll(cp.tier, rng);
                    retries++;
                }
                usedNames.add(entry.displayName);

                int slot = rng.nextInt(27);
                while (usedSlots.contains(slot)) {
                    slot = (slot + 1) % 27;
                }
                usedSlots.add(slot);
                inv.setItem(slot, entry.createItem());
            }
        }
    }

    /**
     * 玩家点击副本内战利品箱时严格校验：
     * 1. 未开始行动的玩家严禁打开/搜索任何副本战利品箱（强制取消并提示）
     * 2. 已在战局中的玩家：未解锁箱子进入读条搜索（LOW 2s / MID 3s / HIGH 5s+警报）；已解锁则放行打开
     */
    public boolean handleLootChestInteract(Player p, Block block) {
        if (block == null) return false;
        String key = block.getFloorX() + ":" + block.getFloorY() + ":" + block.getFloorZ();
        ChestPoint cp = chestIndex.get(key);
        if (cp == null) return false; // 非配置战利品箱

        // 严格校验：没有开始行动的玩家严禁搜索或打开副本物资箱！
        if (!raidActive || !isInRaid(p)) {
            p.sendPopup("§c[拒绝搜刮] 你尚未开始搜打撤行动，无法搜索物资箱！");
            p.getLevel().addSound(new ClickSound(p), p);
            return true;
        }

        if (openedChestsThisRaid.contains(key)) {
            return false; // 本局已解锁，直接秒开
        }

        ChestSearchState cur = searchingPlayers.get(p.getName());
        if (cur != null && cur.chest.key().equals(key)) {
            p.sendPopup("§e[正在搜索] §f" + cp.label + " §7请保持原地等待读条完成...");
            return true;
        }

        int totalSteps = "HIGH".equalsIgnoreCase(cp.tier) ? 10
                : ("MID".equalsIgnoreCase(cp.tier) ? 6 : 4); // 每步 0.5 秒 -> 5s / 3s / 2s
        searchingPlayers.put(p.getName(), new ChestSearchState(cp, totalSteps));

        p.getLevel().addSound(new ClickSound(p), p);
        if ("HIGH".equalsIgnoreCase(cp.tier)) {
            guardians.alertNearby(block, p, 20.0);
            p.sendMessage("§c§l[高危警报] §f正在撬开 §6" + cp.label + " §f(需 5.0 秒)，警报已惊动附近精英守卫，小心其他玩家偷袭！");
        } else {
            double sec = totalSteps * 0.5;
            p.sendPopup("§e[开始搜刮] §f" + cp.label + " §7(" + sec + "秒，请勿远离)");
        }
        return true;
    }

    /** 每 10 tick (0.5 秒) 驱动一次开箱读条 */
    public void tickChestSearchHalfSecond() {
        if (!raidActive || searchingPlayers.isEmpty()) return;
        Level level = getRaidLevel();
        if (level == null) return;

        Iterator<Map.Entry<String, ChestSearchState>> it = searchingPlayers.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<String, ChestSearchState> e = it.next();
            String name = e.getKey();
            ChestSearchState st = e.getValue();
            Player p = plugin.getServer().getPlayerExact(name);
            if (p == null || !p.isOnline() || !isInRaid(p)) {
                it.remove();
                continue;
            }

            Vector3 chestCenter = new Vector3(st.chest.x + 0.5, st.chest.y + 0.5, st.chest.z + 0.5);
            if (p.distance(chestCenter) > 3.2) {
                it.remove();
                p.sendPopup("§c[开箱中断] 你移动太远，搜索已取消！");
                continue;
            }

            st.elapsedSteps++;
            level.addSound(new ClickSound(p), p);
            level.addParticle(new EnchantParticle(chestCenter.add(0, 0.6, 0)));

            String bar = buildProgressBar(st.elapsedSteps, st.totalSteps);
            double curSec = st.elapsedSteps * 0.5;
            double totSec = st.totalSteps * 0.5;
            p.sendPopup("§e[搜刮中] §f" + st.chest.label + " " + bar + " §f" + curSec + "s/" + totSec + "s");

            if (st.elapsedSteps >= st.totalSteps) {
                it.remove();
                openedChestsThisRaid.add(st.chest.key());
                level.addSound(new AnvilUseSound(p), p);
                level.addParticle(new HappyVillagerParticle(chestCenter.add(0, 0.7, 0)));
                p.sendPopup("§a§l[搜索完成] §f" + st.chest.label + " 已解锁！");

                BlockEntity be = level.getBlockEntity(new Vector3(st.chest.x, st.chest.y, st.chest.z));
                if (be instanceof BlockEntityChest) {
                    p.addWindow(((BlockEntityChest) be).getInventory());
                }
            }
        }
    }

    private static String buildProgressBar(int cur, int total) {
        StringBuilder sb = new StringBuilder("§a");
        for (int i = 0; i < total; i++) {
            if (i == cur) sb.append("§8");
            sb.append(i < cur ? "■" : "□");
        }
        return sb.toString();
    }

    // ==================== 信号塔 & 公路路灯 ====================

    public boolean tryActivateSignalTower(Player p, Block block) {
        if (signalTowerSwitch == null || block == null) return false;
        if (block.getFloorX() != signalTowerSwitch.getFloorX()
                || block.getFloorY() != signalTowerSwitch.getFloorY()
                || block.getFloorZ() != signalTowerSwitch.getFloorZ()) {
            return false;
        }
        if (!raidActive || !isInRaid(p)) {
            p.sendPopup("§c[未开始行动] 你尚未进入战局，无法启动信号塔！");
            return true;
        }
        if (signalTowerPowered) {
            p.sendPopup("§e[信号塔] 公路电力已恢复，撤离时间已缩短至 " + extractPoweredSeconds + " 秒！");
            return true;
        }
        signalTowerPowered = true;
        Level level = p.getLevel();
        setHighwayLights(level, true);
        broadcastRaid("§e§l[全线复电] §f" + p.getName() + " 激活了中央断桥信号塔！16 盏公路路灯亮起，撤离读条缩短至 §a" + extractPoweredSeconds + " 秒§f！");
        level.addSound(new AnvilUseSound(p));
        story.triggerDungeonMilestone(p, "first_tower");
        return true;
    }

    private void setHighwayLights(Level level, boolean on) {
        if (level == null) return;
        int blockId = on ? Block.GLOWSTONE : Block.REDSTONE_LAMP;
        if (signalTowerLamp != null) {
            level.setBlock(signalTowerLamp, Block.get(blockId), true, false);
        }
        for (Vector3 lamp : highwayLamps) {
            level.setBlock(lamp, Block.get(blockId), true, false);
            if (on) {
                level.addParticle(new FlameParticle(lamp.add(0.5, 0.9, 0.5)));
            }
        }
    }

    // ==================== PvP 玩家对抗 & 守卫战斗结算 ====================

    /** 手持剑长按/右键发射远程飞刀（最远 16 格，冷却 1.2 秒，不穿墙，可命中人机与 PvP 对手） */
    public void fireSwordThrowingKnife(Player attacker, Item weapon) {
        if (!raidActive || !isInRaid(attacker)) return;
        long now = System.currentTimeMillis();
        Long last = knifeCooldown.get(attacker.getName());
        if (last != null && now - last < 1200L) {
            double left = (1200L - (now - last)) / 1000.0;
            attacker.sendPopup("§7[飞刀冷却] §e" + String.format("%.1f", left) + "s");
            return;
        }
        knifeCooldown.put(attacker.getName(), now);

        Level level = attacker.getLevel();
        if (level == null) return;

        // 计算视线单位向量（MCPE/Nukkit 角度公式）
        double yawRad = Math.toRadians(attacker.yaw);
        double pitchRad = Math.toRadians(attacker.pitch);
        double dirX = -Math.sin(yawRad) * Math.cos(pitchRad);
        double dirY = -Math.sin(pitchRad);
        double dirZ = Math.cos(yawRad) * Math.cos(pitchRad);

        double startX = attacker.x;
        double startY = attacker.y + 1.45;
        double startZ = attacker.z;

        level.addSound(new PopSound(attacker, 1.35f), attacker);
        level.addSound(new ClickSound(attacker), attacker);

        float knifeDmg = Math.max(3.5f, LootCatalog.computeWeaponDamage(weapon) * 0.75f);
        double maxRange = 16.0;
        double step = 0.65;

        for (double dist = 1.0; dist <= maxRange; dist += step) {
            double px = startX + dirX * dist;
            double py = startY + dirY * dist;
            double pz = startZ + dirZ * dist;
            Vector3 pt = new Vector3(px, py, pz);

            // 撞墙即停（飞刀不穿墙）
            Block b = level.getBlock(new Vector3(Math.floor(px), Math.floor(py), Math.floor(pz)));
            if (b != null && b.isSolid()) {
                level.addParticle(new CriticalParticle(pt));
                break;
            }

            if (((int) (dist * 10)) % 2 == 0) {
                level.addParticle(new CriticalParticle(pt));
            } else {
                level.addParticle(new FlameParticle(pt));
            }

            // 1. 检测命中人机守卫
            for (GuardianManager.ActiveGuardian g : guardians.getActiveGuardians()) {
                if (g.entity == null || g.entity.closed || !g.entity.isAlive()) continue;
                double ex = g.entity.x;
                double ey = g.entity.y + 0.9;
                double ez = g.entity.z;
                if (Math.hypot(px - ex, pz - ez) <= 1.15 && Math.abs(py - ey) <= 1.25) {
                    guardians.handlePlayerHitGuardian(attacker, g.entity, knifeDmg, this);
                    attacker.sendPopup("§b[飞刀命中] §c" + g.anchor.name + " §f-" + Math.round(knifeDmg));
                    return;
                }
            }

            // 2. 检测命中 PvP 战局对手
            for (String targetName : activeMembers) {
                if (targetName.equals(attacker.getName())) continue;
                Player victim = plugin.getServer().getPlayerExact(targetName);
                if (victim == null || !victim.isOnline() || victim.getLevel() != level) continue;
                if (Math.hypot(px - victim.x, pz - victim.z) <= 1.05 && Math.abs(py - (victim.y + 1.0)) <= 1.25) {
                    handlePvpCustomDamage(attacker, victim, knifeDmg, "飞刀命中");
                    return;
                }
            }
        }
        attacker.sendPopup("§b[掷出飞刀] §7(1.2s冷却)");
    }

    /** 玩家攻击玩家（PvP 搜打撤对抗核心结算） */
    public void handlePvpHit(Player attacker, Player victim) {
        float rawDmg = LootCatalog.computeWeaponDamage(attacker.getInventory().getItemInHand());
        handlePvpCustomDamage(attacker, victim, rawDmg, "近战命中");
    }

    private void handlePvpCustomDamage(Player attacker, Player victim, float rawDmg, String tag) {
        if (!raidActive || !isInRaid(attacker) || !isInRaid(victim)) return;
        long now = System.currentTimeMillis();
        Long last = pvpHitCooldown.get(victim.getName());
        if (last != null && now - last < 400L) return;
        pvpHitCooldown.put(victim.getName(), now);
        PlayerInventory vInv = victim.getInventory();
        float red = LootCatalog.computeArmorReduction(
                vInv.getHelmet(), vInv.getChestplate(), vInv.getLeggings(), vInv.getBoots());
        float finalDmg = Math.max(1.5f, rawDmg * (1.0f - red));

        // 打断受害者开箱读条
        if (searchingPlayers.remove(victim.getName()) != null) {
            victim.sendPopup("§c[遭受攻击] 开箱读条已被打断！");
        }

        // 真实攻击音效、打击粒子与物理击退
        Level level = victim.getLevel();
        level.addSound(new PopSound(victim, 0.9f), attacker);
        level.addSound(new DoorCrashSound(victim, 0.85f), victim);
        level.addParticle(new CriticalParticle(victim.add(0, 1.1, 0)));

        double dx = victim.x - attacker.x;
        double dz = victim.z - attacker.z;
        double horiz = Math.hypot(dx, dz);
        if (horiz > 0.01) {
            victim.setMotion(new Vector3((dx / horiz) * 0.52, 0.34, (dz / horiz) * 0.52));
        }

        float nextHp = victim.getHealth() - finalDmg;
        if (nextHp <= 0.5f) {
            // PvP 击杀：受害者掉落全部战利品/装备 -> 判为撤离失败并传回房车；击杀者获赏金
            store.incrementKills(attacker.getName());
            store.addCredits(attacker.getName(), 300);
            level.addSound(new AnvilFallSound(victim, 1.0f), attacker);
            broadcastRaid("§c§l[PvP 淘汰] §e" + attacker.getName() + " §f击败了 §c" + victim.getName() + " §7(赏金 +300金币，物资已掉落在地！)");
            failPlayer(victim, "你被掠夺者 " + attacker.getName() + " 击败，全部物资已掉落！", true);
        } else {
            victim.setHealth(nextHp);
            attacker.sendPopup("§c[" + tag + "] " + victim.getName() + " §f-" + String.format("%.1f", finalDmg) + " §7(剩 " + String.format("%.1f", nextHp) + " HP)");
            victim.sendTip("§c遭到 " + attacker.getName() + " 攻击 -" + String.format("%.1f", finalDmg) + " HP §7(护甲减伤 " + Math.round(red * 100) + "%)");
        }
    }

    public void onGuardianKilled(Player killer, GuardianManager.ActiveGuardian g) {
        store.addCredits(killer.getName(), g.rewardCredits);
        killer.sendPopup("§a[击败守卫] §6+" + g.rewardCredits + " 金币");
    }

    public void applyGuardianDamageToPlayer(Player p, GuardianManager.ActiveGuardian g) {
        if (!isInRaid(p)) return;
        if (searchingPlayers.remove(p.getName()) != null) {
            p.sendPopup("§c[守卫袭击] 开箱读条已被打断！");
        }
        PlayerInventory inv = p.getInventory();
        float red = LootCatalog.computeArmorReduction(
                inv.getHelmet(), inv.getChestplate(), inv.getLeggings(), inv.getBoots());
        float finalDmg = Math.max(1.5f, g.attackDamage * (1.0f - red));
        float nextHp = p.getHealth() - finalDmg;
        if (nextHp <= 0.5f) {
            failPlayer(p, "被 " + g.anchor.name + " 击倒，全部物资已掉落！", true);
        } else {
            p.setHealth(nextHp);
            p.sendTip("§c受到 " + g.anchor.name + " 攻击 -" + String.format("%.1f", finalDmg) + " HP §7(护甲减伤 " + Math.round(red * 100) + "%)");
        }
    }

    /** 撤离失败统一结算：不保留任何战利品/装备，可选将物资掉落在原地供对手舔包，随后立刻传送回房车安全屋 */
    public void failPlayer(Player p, String reason, boolean dropLoot) {
        String name = p.getName();
        activeMembers.remove(name);
        extractProgress.remove(name);
        extractZoneName.remove(name);
        searchingPlayers.remove(name);

        if (dropLoot) {
            dropLootOnGround(p);
        }

        // 彻底清空背包与护甲，绝不保留战利品
        PlayerInventory inv = p.getInventory();
        inv.clearAll();
        inv.setHelmet(Item.get(0));
        inv.setChestplate(Item.get(0));
        inv.setLeggings(Item.get(0));
        inv.setBoots(Item.get(0));
        inv.sendArmorContents(p);

        p.sendMessage("§c§l[撤离失败] §f" + reason + " 物品未保留，已直接返回改装房车安全屋！");
        sendToCamp(p);
        checkRaidEnd();
    }

    /** 将玩家背包中的战利品、磁带、补给与装备掉落到当前位置（供其他 PvP 玩家舔包） */
    private void dropLootOnGround(Player p) {
        Level level = p.getLevel();
        if (level == null) return;
        PlayerInventory inv = p.getInventory();
        for (int i = 0; i < 36; i++) {
            Item it = inv.getItem(i);
            if (it == null || it.getId() == 0 || LootCatalog.isMenuItem(it)) continue;
            level.dropItem(p.add(0, 0.5, 0), it.clone());
        }
        Item[] armors = {inv.getHelmet(), inv.getChestplate(), inv.getLeggings(), inv.getBoots()};
        for (Item ar : armors) {
            if (ar != null && ar.getId() != 0 && LootCatalog.getArmorScore(ar) > 0.06f) {
                level.dropItem(p.add(0, 0.5, 0), ar.clone());
            }
        }
    }

    private void extractPlayerSuccess(Player p, String zone) {
        String name = p.getName();
        activeMembers.remove(name);
        extractProgress.remove(name);
        extractZoneName.remove(name);
        searchingPlayers.remove(name);

        store.incrementExtractions(name);

        List<Item> lootToKeep = new ArrayList<>();
        int newRelics = 0;
        PlayerInventory inv = p.getInventory();
        for (int i = 0; i < 36; i++) {
            Item it = inv.getItem(i);
            if (it == null || it.getId() == 0) continue;
            if (LootCatalog.isMenuItem(it)) continue;

            int relicId = LootCatalog.getRelicIndex(it);
            if (relicId > 0) {
                if (store.unlockRelic(name, relicId)) {
                    newRelics++;
                    p.sendMessage("§d§l[解锁新记忆磁带] §f已收录 " + LootCatalog.RELIC_TITLES[relicId] + " §7(回房车点【记忆电台】收听！)");
                }
                continue;
            }
            if (LootCatalog.getLootUnitValue(it) > 0 || LootCatalog.isNanokit(it)
                    || LootCatalog.isStim(it) || LootCatalog.isMedkit(it)
                    || LootCatalog.isWeapon(it) || LootCatalog.isArmor(it)) {
                lootToKeep.add(it.clone());
            }
        }

        inv.clearAll();
        for (Item kept : lootToKeep) {
            StackLimiter.giveRespectingLimit(p, kept, 9);
        }

        p.getLevel().addSound(new AnvilUseSound(p), p);
        p.sendMessage("§a§l[撤离成功] §f你已从 §e" + zone + " §f安全返回改装房车！带回物资 §e" + lootToKeep.size() + " §f件" + (newRelics > 0 ? "、新磁带 §d" + newRelics + " §f盘" : "") + "！");
        p.sendMessage("§7提示：使用房车里的【出售商店】分类变现，或挂到【玩家黑市】高价出售！");
        broadcastRaid("§a[撤离播报] §f掠夺者 §e" + name + " §f已从 " + zone + " 带着战利品成功脱身！");
        sendToCamp(p);
        checkRaidEnd();
    }

    private void checkRaidEnd() {
        if (raidActive && activeMembers.isEmpty()) {
            raidActive = false;
            guardians.clearAll();
            openedChestsThisRaid.clear();
            searchingPlayers.clear();
        }
    }

    // ==================== 1 秒主循环 & 3 tick 守卫驱动 ====================

    public void tickOneSecond() {
        Level raidLevel = getRaidLevel();

        // 在线玩家堆叠上限检查 + 校验未开始玩家不得在撤离点撤离
        for (Player online : plugin.getServer().getOnlinePlayers().values()) {
            StackLimiter.enforce(online);
            if (!isInRaid(online) && raidLevel != null && online.getLevel() == raidLevel) {
                ExtractZone z = findExtractZone(online);
                if (z != null) {
                    online.sendPopup("§c[无法撤离] 你尚未开始搜打撤行动，撤离点对你未激活！");
                }
            }
        }

        if (!raidActive) return;

        remainingSeconds--;
        if (remainingSeconds <= 0) {
            for (String name : new ArrayList<>(activeMembers)) {
                Player p = plugin.getServer().getPlayerExact(name);
                if (p != null && p.isOnline()) {
                    failPlayer(p, "撤离倒计时归零，整条公路被白雾吞没！", false);
                }
            }
            activeMembers.clear();
            checkRaidEnd();
            return;
        }

        if (!fogStarted && remainingSeconds <= fogStartRemaining) {
            fogStarted = true;
            broadcastRaid("§c§l[迷雾暴走] §f剩余 " + remainingSeconds + " 秒！白雾正在吞噬公路，每秒造成迷雾侵蚀，立刻抢占撤离点！");
            for (String name : activeMembers) {
                Player p = plugin.getServer().getPlayerExact(name);
                if (p != null && p.isOnline()) {
                    story.triggerDungeonMilestone(p, "first_fog");
                }
            }
        }

        int needExtractSec = signalTowerPowered ? extractPoweredSeconds : extractBaseSeconds;

        for (String name : new ArrayList<>(activeMembers)) {
            Player p = plugin.getServer().getPlayerExact(name);
            if (p == null || !p.isOnline()) {
                activeMembers.remove(name);
                continue;
            }

            if (signalTowerSwitch != null && p.distance(signalTowerSwitch) <= 18.0) {
                story.triggerDungeonMilestone(p, "first_core");
            }

            ExtractZone inZone = findExtractZone(p);
            if (fogStarted && inZone == null) {
                float nh = p.getHealth() - 1.0f;
                if (nh <= 0.5f) {
                    failPlayer(p, "在暴走白雾中倒下，未能及时撤离！", true);
                    continue;
                } else {
                    p.setHealth(nh);
                }
            }

            // 撤离区倒计时（仅限已开始行动的玩家）
            if (inZone != null) {
                int ep = extractProgress.getOrDefault(name, 0) + 1;
                extractProgress.put(name, ep);
                extractZoneName.put(name, inZone.name);
                p.getLevel().addParticle(new HappyVillagerParticle(p.add(0, 1.2, 0)));
                p.getLevel().addSound(new PopSound(p, 1.2f), p);
                p.sendTip("§a§l[正在撤离] §f" + inZone.name + " §e(" + ep + "/" + needExtractSec + "秒) §7小心对手伏击！");
                if (ep >= needExtractSec) {
                    extractPlayerSuccess(p, inZone.name);
                }
            } else {
                extractProgress.remove(name);
                extractZoneName.remove(name);
                if (!searchingPlayers.containsKey(name)) {
                    String status = (fogStarted ? "§c[迷雾暴走] " : "§c[PvP对抗] ")
                            + "§f剩余 §6" + formatTime(remainingSeconds)
                            + " §7| 场内: §e" + activeMembers.size() + "人"
                            + " §7| 撤离: " + (signalTowerPowered ? "§a4秒" : "§78秒");
                    p.sendTip(status);
                }
            }
        }
        checkRaidEnd();
    }

    public void tickGuardians() {
        if (!raidActive) return;
        Level level = getRaidLevel();
        if (level == null) return;
        List<Player> alive = new ArrayList<>();
        for (String name : activeMembers) {
            Player p = plugin.getServer().getPlayerExact(name);
            if (p != null && p.isOnline() && p.getLevel() == level) {
                alive.add(p);
            }
        }
        guardians.tickAI(level, alive, this);
    }

    private ExtractZone findExtractZone(Player p) {
        for (ExtractZone z : extractZones) {
            if (Math.hypot(p.x - z.x, p.z - z.z) <= z.radius && Math.abs(p.y - z.y) <= 4.0) {
                return z;
            }
        }
        return null;
    }

    // ==================== 三分类出售 / 升级 / 档案 ====================

    public void sellLootByRarity(Player p, String filterRarity) {
        PlayerInventory inv = p.getInventory();
        int totalEarned = 0;
        int itemCount = 0;

        for (int i = 0; i < 36; i++) {
            Item it = inv.getItem(i);
            if (it == null || it.getId() == 0) continue;
            if (LootCatalog.isMenuItem(it)) continue;
            if (LootCatalog.getRelicIndex(it) > 0) continue;

            int unit = LootCatalog.getLootUnitValue(it);
            if (unit <= 0) continue;
            String rar = LootCatalog.getLootRarity(it);
            boolean match = "ALL".equalsIgnoreCase(filterRarity) || filterRarity.equalsIgnoreCase(rar);
            if (!match) continue;

            totalEarned += unit * it.getCount();
            itemCount += it.getCount();
            inv.setItem(i, Item.get(0));
        }

        if (itemCount == 0) {
            String label = "COMMON".equals(filterRarity) ? "白/绿普通货"
                    : ("RARE".equals(filterRarity) ? "蓝/紫高价货"
                    : ("GOLD".equals(filterRarity) ? "金色文物" : "可售战利品"));
            p.sendMessage("§e[出售商店] 你的背包里没有【" + label + "】可以回收。");
            p.getLevel().addSound(new ClickSound(p), p);
            return;
        }

        inv.sendContents(p);
        store.addCredits(p.getName(), totalEarned);
        p.getLevel().addSound(new AnvilUseSound(p), p);
        p.sendMessage("§a[出售商店] §f成功回收 §e" + itemCount + " §f件物资，入账 §6+" + totalEarned + " 金币§f！当前余额: §6" + store.getCredits(p.getName()));
    }

    public void tryUpgradeLoadout(Player p) {
        int cur = store.getLoadoutTier(p.getName());
        if (cur + 1 >= LootCatalog.LOADOUTS.size()) {
            p.sendMessage("§6[官方商店] 你的永久出击套装已达最高档【零号先锋套】！");
            return;
        }
        LootCatalog.LoadoutTier next = LootCatalog.getLoadout(cur + 1);
        if (!store.spendCredits(p.getName(), next.cost)) {
            p.sendMessage("§c[官方商店] 升级 " + next.name + " 需要 §6" + next.cost + " 金币§c，当前余额 §6" + store.getCredits(p.getName()) + "§c。");
            return;
        }
        store.setLoadoutTier(p.getName(), next.id);
        p.getLevel().addSound(new AnvilUseSound(p), p);
        p.sendMessage("§a§l[套装升级成功] §f已永久解锁 " + next.name + "！下次发车自动装备！");
    }

    public void showStats(Player p) {
        String name = p.getName();
        LootCatalog.LoadoutTier lt = LootCatalog.getLoadout(store.getLoadoutTier(name));
        List<Integer> relics = store.getUnlockedRelics(name);
        int choice = store.getStoryChoice(name);
        String title = choice == 1 ? "§6[零号公路守灯人]" : (choice == 2 ? "§b[零号领航者]" : "§7[迷雾掠夺者]");

        p.sendMessage("§e========== 旅人档案 · " + name + " " + title + " §e==========");
        p.sendMessage("§f金币余额: §6" + store.getCredits(name) + " §7| §f当前默认套装: " + lt.name);
        p.sendMessage("§f成功撤离: §a" + store.getExtractions(name) + " 次 §7| §fPvP 击杀: §c" + store.getKills(name) + " 人");
        p.sendMessage("§f记忆磁带: §d" + relics.size() + "/" + LootCatalog.TOTAL_RELICS + " 盘 §7| §f小雾剧情章节: §d" + store.getTalkIndex(name) + "/10");
    }

    private void broadcastRaid(String msg) {
        for (String name : activeMembers) {
            Player p = plugin.getServer().getPlayerExact(name);
            if (p != null && p.isOnline()) {
                p.sendMessage(msg);
            }
        }
    }

    private static String formatTime(int sec) {
        int m = sec / 60;
        int s = sec % 60;
        return String.format("%02d:%02d", m, s);
    }
}
