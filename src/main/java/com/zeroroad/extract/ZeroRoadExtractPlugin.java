/*
 * ZeroRoadExtract - 《零号公路：迷雾撤离》
 * Copyright (c) 2026 ZeroRoadExtract Contributors
 * Licensed under the Server Side Public License, Version 1 (SSPL-1.0). See LICENSE file in the project root.
 */
package com.zeroroad.extract;

import cn.nukkit.Player;
import cn.nukkit.block.Block;
import cn.nukkit.command.Command;
import cn.nukkit.command.CommandSender;
import cn.nukkit.entity.Entity;
import cn.nukkit.event.EventHandler;
import cn.nukkit.event.EventPriority;
import cn.nukkit.event.Listener;
import cn.nukkit.event.block.BlockBreakEvent;
import cn.nukkit.event.block.BlockPlaceEvent;
import cn.nukkit.event.entity.EntityDamageByEntityEvent;
import cn.nukkit.event.entity.EntityDamageEvent;
import cn.nukkit.event.inventory.InventoryPickupItemEvent;
import cn.nukkit.event.inventory.InventoryTransactionEvent;
import cn.nukkit.event.player.PlayerDropItemEvent;
import cn.nukkit.event.player.PlayerInteractEvent;
import cn.nukkit.event.player.PlayerJoinEvent;
import cn.nukkit.event.player.PlayerQuitEvent;
import cn.nukkit.inventory.Inventory;
import cn.nukkit.inventory.PlayerInventory;
import cn.nukkit.inventory.SimpleTransactionGroup;
import cn.nukkit.inventory.Transaction;
import cn.nukkit.inventory.TransactionGroup;
import cn.nukkit.item.Item;
import cn.nukkit.level.Level;
import cn.nukkit.level.Location;
import cn.nukkit.level.particle.HappyVillagerParticle;
import cn.nukkit.level.sound.AnvilUseSound;
import cn.nukkit.level.sound.ClickSound;
import cn.nukkit.level.sound.PopSound;
import cn.nukkit.math.Vector3;
import cn.nukkit.plugin.PluginBase;
import cn.nukkit.potion.Effect;
import cn.nukkit.scheduler.Task;
import cn.nukkit.utils.ConfigSection;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 《零号公路：迷雾撤离》 ZeroRoadExtract v2.0 主插件入口（PvP 玩家对抗搜打撤版）。
 * 100% 兼容 LegacyNukkit (MCPE 0.14.3) + 内置 Java 26.3 Bridge。
 */
public final class ZeroRoadExtractPlugin extends PluginBase implements Listener {

    private PlayerDataStore store;
    private GuardianManager guardians;
    private StoryDirector story;
    private ChestShopManager chestShop;
    private RaidManager raidManager;

    private final Map<String, Vector3> campSigns = new HashMap<>();
    private final Map<String, Long> interactCooldown = new HashMap<>();

    @Override
    public void onEnable() {
        saveDefaultConfig();
        reloadConfig();

        this.store = new PlayerDataStore(getDataFolder());
        this.guardians = new GuardianManager();
        this.story = new StoryDirector(this, store);
        this.chestShop = new ChestShopManager(this, store);
        this.raidManager = new RaidManager(this, store, guardians, story);

        loadAllConfig();

        getServer().getPluginManager().registerEvents(this, this);

        // 1 秒主战局 & 堆叠上限守护任务
        getServer().getScheduler().scheduleRepeatingTask(new Task() {
            @Override
            public void onRun(int currentTick) {
                raidManager.tickOneSecond();
            }
        }, 20);

        // 0.5 秒（10 tick）开箱读条进度驱动任务
        getServer().getScheduler().scheduleRepeatingTask(new Task() {
            @Override
            public void onRun(int currentTick) {
                raidManager.tickChestSearchHalfSecond();
            }
        }, 10);

        // 3 tick 强化人机守卫高频 AI 驱动任务
        getServer().getScheduler().scheduleRepeatingTask(new Task() {
            @Override
            public void onRun(int currentTick) {
                raidManager.tickGuardians();
            }
        }, 3);

        getLogger().info("§a[ZeroRoadExtract v2.1.0] 零号公路改装房车与 200x200 PvP 对抗搜打撤副本已就绪！");
    }

    @Override
    public void onDisable() {
        if (guardians != null) guardians.clearAll();
        if (story != null) story.despawnCompanionNpc();
        if (store != null) store.save();
    }

    private void loadAllConfig() {
        String worldName = getConfig().getString("world", "zeroroad");
        if (!getServer().isLevelLoaded(worldName)) {
            getServer().loadLevel(worldName);
        }
        Level level = getServer().getLevelByName(worldName);
        if (level == null) {
            level = getServer().getDefaultLevel();
            worldName = level.getFolderName();
        }

        int duration = getConfig().getInt("raid.duration-seconds", 600);
        int fogStart = getConfig().getInt("raid.fog-start-remaining-seconds", 150);
        int exBase = getConfig().getInt("raid.extract-seconds-base", 8);
        int exPow = getConfig().getInt("raid.extract-seconds-powered", 4);

        Location camp = new Location(
                getConfig().getDouble("camp.x", 32.5),
                getConfig().getDouble("camp.y", 65.0),
                getConfig().getDouble("camp.z", 37.5),
                getConfig().getDouble("camp.yaw", 180.0),
                getConfig().getDouble("camp.pitch", 0.0),
                level
        );

        Vector3 sellChest = readVec("sell-chest", 29, 67, 28);
        Vector3 shopChest = readVec("shop-chest", 31, 67, 28);
        Vector3 marketChest = readVec("market-chest", 33, 67, 28);
        chestShop.setPositions(sellChest, shopChest, marketChest);

        Vector3 towerSwitch = readVec("signal-tower", 256, 68, 259);
        Vector3 towerLamp = new Vector3(
                getConfig().getDouble("signal-tower.lamp-x", 256),
                getConfig().getDouble("signal-tower.lamp-y", 81),
                getConfig().getDouble("signal-tower.lamp-z", 256)
        );

        campSigns.clear();
        ConfigSection signSec = getConfig().getSection("signs");
        if (signSec != null) {
            for (String k : signSec.getKeys(false)) {
                ConfigSection s = signSec.getSection(k);
                campSigns.put(k, new Vector3(s.getInt("x"), s.getInt("y"), s.getInt("z")));
            }
        }

        List<Vector3> campLamps = new ArrayList<>();
        ConfigSection clSec = getConfig().getSection("camp-lamps");
        if (clSec != null) {
            for (String k : clSec.getKeys(false)) {
                ConfigSection s = clSec.getSection(k);
                campLamps.add(new Vector3(s.getInt("x"), s.getInt("y"), s.getInt("z")));
            }
        }
        story.setCampLamps(campLamps);

        List<Vector3> hwLamps = new ArrayList<>();
        ConfigSection hwSec = getConfig().getSection("highway-lamps");
        if (hwSec != null) {
            for (String k : hwSec.getKeys(false)) {
                ConfigSection s = hwSec.getSection(k);
                hwLamps.add(new Vector3(s.getInt("x"), s.getInt("y"), s.getInt("z")));
            }
        }

        List<Vector3> spawns = new ArrayList<>();
        ConfigSection spSec = getConfig().getSection("spawns");
        if (spSec != null) {
            for (String k : spSec.getKeys(false)) {
                ConfigSection s = spSec.getSection(k);
                spawns.add(new Vector3(s.getDouble("x"), s.getDouble("y"), s.getDouble("z")));
            }
        }

        List<RaidManager.ExtractZone> extracts = new ArrayList<>();
        ConfigSection exSec = getConfig().getSection("extracts");
        if (exSec != null) {
            for (String k : exSec.getKeys(false)) {
                ConfigSection s = exSec.getSection(k);
                extracts.add(new RaidManager.ExtractZone(
                        s.getString("name", "撤离点"),
                        s.getDouble("x"), s.getDouble("y"), s.getDouble("z"),
                        s.getDouble("radius", 5.0)
                ));
            }
        }

        List<RaidManager.ChestPoint> chests = new ArrayList<>();
        ConfigSection chSec = getConfig().getSection("chests");
        if (chSec != null) {
            for (String k : chSec.getKeys(false)) {
                ConfigSection s = chSec.getSection(k);
                chests.add(new RaidManager.ChestPoint(
                        s.getInt("x"), s.getInt("y"), s.getInt("z"),
                        s.getString("tier", "LOW"),
                        s.getString("label", "物资箱")
                ));
            }
        }

        List<GuardianManager.Anchor> anchorList = new ArrayList<>();
        ConfigSection gSec = getConfig().getSection("guardians");
        if (gSec != null) {
            for (String k : gSec.getKeys(false)) {
                ConfigSection s = gSec.getSection(k);
                anchorList.add(new GuardianManager.Anchor(
                        s.getString("name", "迷雾守卫"),
                        s.getString("tier", "LOW"),
                        s.getDouble("x"), s.getDouble("y"), s.getDouble("z")
                ));
            }
        }
        guardians.setAnchors(anchorList);

        raidManager.configure(worldName, duration, fogStart, exBase, exPow,
                camp, towerSwitch, towerLamp, hwLamps, spawns, extracts, chests);

        double npcX = getConfig().getDouble("npc.x", 35.5);
        double npcY = getConfig().getDouble("npc.y", 65.0);
        double npcZ = getConfig().getDouble("npc.z", 39.5);
        story.spawnCompanionNpc(level, npcX, npcY, npcZ);
    }

    private Vector3 readVec(String path, int dx, int dy, int dz) {
        return new Vector3(
                getConfig().getInt(path + ".x", dx),
                getConfig().getInt(path + ".y", dy),
                getConfig().getInt(path + ".z", dz)
        );
    }

    // ==================== 玩家进服：强制回房车 + 断线失败清理 + 快捷栏重同步 ====================

    @EventHandler
    public void onJoin(PlayerJoinEvent e) {
        Player p = e.getPlayer();
        final boolean isNewPlayer = store.ensureInitialized(p.getName());
        boolean quitFailed = store.isPendingQuitFail(p.getName());
        if (quitFailed) {
            store.setPendingQuitFail(p.getName(), false);
            PlayerInventory inv = p.getInventory();
            inv.clearAll();
            inv.setHelmet(Item.get(0));
            inv.setChestplate(Item.get(0));
            inv.setLeggings(Item.get(0));
            inv.setBoots(Item.get(0));
            inv.sendArmorContents(p);
        }

        // 无论上次下线在哪，进服直接传送回改装房车安全屋，绝不滞留搜打撤地图
        raidManager.sendToCamp(p);

        getServer().getScheduler().scheduleDelayedTask(new Task() {
            @Override
            public void onRun(int currentTick) {
                if (p.isOnline() && !raidManager.isInRaid(p)) {
                    raidManager.sendToCamp(p);
                    if (quitFailed) {
                        p.sendMessage("§c§l[撤离失败结算] §f你上次在搜打撤行动中途退出，已判定为撤离失败，物品未保留，已自动传回改装房车！");
                    } else {
                        p.sendMessage("§e§l[零号公路：迷雾撤离 v2.1 · PvP对抗版] §f欢迎来到改装房车安全屋！");
                        if (isNewPlayer) p.sendMessage("§6§l[新手启动资金] §f已为你发放初始 §61000 金币§f，可在房车官方商店点击商品两下购买装备！");
                        p.sendMessage("§7直接点击快捷栏或房车内三只分类箱子即可发车对抗、分类卖货、买装备、逛黑市与推进剧情。");
                    }
                }
            }
        }, 5);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        raidManager.handlePlayerQuit(e.getPlayer());
        interactCooldown.remove(e.getPlayer().getName());
    }

    // ==================== 交互：三分类商店箱、开箱读条校验、信号塔、道具与菜单 ====================

    @EventHandler(priority = EventPriority.HIGH)
    public void onInteract(PlayerInteractEvent e) {
        Player p = e.getPlayer();
        Block block = e.getBlock();
        Item hand = e.getItem();

        // 1. 房车内三只实体商店箱子点击
        if (block != null && block.getId() == Block.CHEST) {
            if (chestShop.isSellChest(block)) {
                e.setCancelled(true);
                chestShop.openSellChest(p);
                return;
            }
            if (chestShop.isShopChest(block)) {
                e.setCancelled(true);
                chestShop.openOfficialShop(p);
                return;
            }
            if (chestShop.isMarketChest(block)) {
                e.setCancelled(true);
                chestShop.openBlackMarket(p);
                return;
            }
            // 2. 副本内战利品箱 -> 严格校验是否已开局 + 启动读条搜索
            if (raidManager.handleLootChestInteract(p, block)) {
                e.setCancelled(true);
                return;
            }
        }

        // 3. 中央信号塔开关
        if (block != null && raidManager.tryActivateSignalTower(p, block)) {
            e.setCancelled(true);
            return;
        }

        // 4. 房车外木牌点击
        if (block != null && !campSigns.isEmpty()) {
            for (Map.Entry<String, Vector3> en : campSigns.entrySet()) {
                Vector3 sv = en.getValue();
                if (block.getFloorX() == sv.getFloorX() && block.getFloorY() == sv.getFloorY() && block.getFloorZ() == sv.getFloorZ()) {
                    e.setCancelled(true);
                    if (!checkCooldown(p, 350L)) return;
                    String key = en.getKey();
                    if ("start".equals(key)) raidManager.joinOrStartRaid(p);
                    else if ("sell".equals(key)) chestShop.openSellChest(p);
                    else if ("shop".equals(key)) chestShop.openOfficialShop(p);
                    else if ("market".equals(key)) chestShop.openBlackMarket(p);
                    else if ("radio".equals(key)) story.playRadio(p);
                    else if ("stats".equals(key)) raidManager.showStats(p);
                    return;
                }
            }
        }

        // 5. 手持菜单道具或战地消耗品
        if (hand == null || hand.getId() == 0) return;
        int action = e.getAction();
        if (action != PlayerInteractEvent.RIGHT_CLICK_AIR && action != PlayerInteractEvent.RIGHT_CLICK_BLOCK) {
            return;
        }

        // 战局内手持任意剑长按/右键 -> 发射远程破雾飞刀！
        if (raidManager.isInRaid(p) && LootCatalog.isWeapon(hand)) {
            e.setCancelled(true);
            raidManager.fireSwordThrowingKnife(p, hand);
            return;
        }

        String name = hand.getCustomName();
        if (name == null || name.isEmpty()) return;

        if (LootCatalog.isMenuItem(hand)) {
            e.setCancelled(true);
            if (!checkCooldown(p, 350L)) return;

            if (LootCatalog.MENU_START.equals(name)) raidManager.joinOrStartRaid(p);
            else if (LootCatalog.MENU_SELL.equals(name)) chestShop.openSellChest(p);
            else if (LootCatalog.MENU_SHOP.equals(name)) chestShop.openOfficialShop(p);
            else if (LootCatalog.MENU_MARKET.equals(name)) chestShop.openBlackMarket(p);
            else if (LootCatalog.MENU_RADIO.equals(name)) story.playRadio(p);
            else if (LootCatalog.MENU_STORY.equals(name)) story.talkToCompanion(p);
            else if (LootCatalog.MENU_STATS.equals(name)) raidManager.showStats(p);
            else if (LootCatalog.MENU_LEAVE.equals(name)) raidManager.abortRaidAsFail(p);
            else if (LootCatalog.MENU_CHOICE_1.equals(name) && story.isWaitingFinaleChoice(p)) {
                story.commitFinaleChoice(p, 1, raidManager);
            } else if (LootCatalog.MENU_CHOICE_2.equals(name) && story.isWaitingFinaleChoice(p)) {
                story.commitFinaleChoice(p, 2, raidManager);
            }
            return;
        }

        // 战地消耗品使用
        if (LootCatalog.isMedkit(hand)) {
            e.setCancelled(true);
            if (!checkCooldown(p, 600L)) return;
            if (p.getHealth() >= p.getMaxHealth()) {
                p.sendPopup("§e你的生命值已满！");
                return;
            }
            consumeOneInHand(p, hand);
            p.setHealth(Math.min(p.getMaxHealth(), p.getHealth() + 6));
            p.getLevel().addSound(new PopSound(p, 1.2f), p);
            p.getLevel().addParticle(new HappyVillagerParticle(p.add(0, 1.3, 0)));
            p.sendPopup("§a[急救绷带] §f恢复 +6 生命值！");
        } else if (LootCatalog.isStim(hand)) {
            e.setCancelled(true);
            if (!checkCooldown(p, 600L)) return;
            consumeOneInHand(p, hand);
            p.addEffect(Effect.getEffect(Effect.SPEED).setDuration(160).setAmplifier(1));
            p.getLevel().addSound(new ClickSound(p), p);
            p.sendPopup("§b[抗雾肾上腺素] §f疾跑 II 已激活 (8秒)！");
        } else if (LootCatalog.isNanokit(hand)) {
            e.setCancelled(true);
            if (!checkCooldown(p, 800L)) return;
            consumeOneInHand(p, hand);
            p.setHealth(p.getMaxHealth());
            p.addEffect(Effect.getEffect(Effect.DAMAGE_RESISTANCE).setDuration(200).setAmplifier(1));
            p.addEffect(Effect.getEffect(Effect.REGENERATION).setDuration(120).setAmplifier(1));
            p.getLevel().addSound(new AnvilUseSound(p), p);
            p.getLevel().addParticle(new HappyVillagerParticle(p.add(0, 1.4, 0)));
            p.sendPopup("§6[战地纳米医疗箱] §f生命全满 + 抗性提升 II (10秒)！");
        }
    }

    private void consumeOneInHand(Player p, Item hand) {
        if (hand.getCount() <= 1) {
            p.getInventory().setItemInHand(Item.get(0));
        } else {
            hand.setCount(hand.getCount() - 1);
            p.getInventory().setItemInHand(hand);
        }
        p.getInventory().sendContents(p);
    }

    private boolean checkCooldown(Player p, long ms) {
        long now = System.currentTimeMillis();
        Long last = interactCooldown.get(p.getName());
        if (last != null && now - last < ms) return false;
        interactCooldown.put(p.getName(), now);
        return true;
    }

    // ==================== 箱子 GUI 点击拦截 + 自定义堆叠上限强制检查 ====================

    @EventHandler(priority = EventPriority.HIGH)
    public void onInventoryTransaction(InventoryTransactionEvent e) {
        TransactionGroup group = e.getTransaction();
        if (!(group instanceof SimpleTransactionGroup)) return;
        SimpleTransactionGroup stg = (SimpleTransactionGroup) group;
        Player p = stg.getSource();
        if (p == null) return;

        for (Transaction t : stg.getTransactions()) {
            Inventory inv = t.getInventory();
            String shopType = chestShop.identifyShopInventory(inv);
            if (shopType != null) {
                e.setCancelled(true);
                final int clickedSlot = t.getSlot();
                if (!checkCooldown(p, 250L)) return;

                getServer().getScheduler().scheduleDelayedTask(new Task() {
                    @Override
                    public void onRun(int currentTick) {
                        if (!p.isOnline()) return;
                        if ("SELL".equals(shopType)) {
                            chestShop.handleSellClick(p, clickedSlot, raidManager);
                        } else if ("SHOP".equals(shopType)) {
                            chestShop.handleShopClick(p, clickedSlot, raidManager);
                        } else if ("MARKET".equals(shopType)) {
                            chestShop.handleMarketClick(p, clickedSlot);
                        }
                    }
                }, 1);
                return;
            }
        }

        getServer().getScheduler().scheduleDelayedTask(new Task() {
            @Override
            public void onRun(int currentTick) {
                if (p.isOnline()) StackLimiter.enforce(p);
            }
        }, 1);
    }

    @EventHandler
    public void onPickup(InventoryPickupItemEvent e) {
        if (e.getInventory() != null && e.getInventory().getHolder() instanceof Player) {
            final Player p = (Player) e.getInventory().getHolder();
            getServer().getScheduler().scheduleDelayedTask(new Task() {
                @Override
                public void onRun(int currentTick) {
                    if (p.isOnline()) StackLimiter.enforce(p);
                }
            }, 1);
        }
    }

    // ==================== PvP 伤害、守卫战斗、副驾 NPC 交互、防破坏与防丢弃 ====================

    @EventHandler(priority = EventPriority.HIGH)
    public void onDamage(EntityDamageEvent e) {
        Entity victim = e.getEntity();

        // 副驾小雾无敌，点击触发不重复剧情对话
        if (story.isCompanionNpc(victim)) {
            e.setCancelled(true);
            if (e instanceof EntityDamageByEntityEvent) {
                Entity damager = ((EntityDamageByEntityEvent) e).getDamager();
                if (damager instanceof Player) {
                    Player p = (Player) damager;
                    if (checkCooldown(p, 450L)) {
                        story.talkToCompanion(p);
                    }
                }
            }
            return;
        }

        // 玩家攻击守卫
        if (guardians.isGuardian(victim)) {
            e.setCancelled(true);
            if (e instanceof EntityDamageByEntityEvent) {
                Entity damager = ((EntityDamageByEntityEvent) e).getDamager();
                if (damager instanceof Player) {
                    Player attacker = (Player) damager;
                    if (!raidManager.isInRaid(attacker)) return;
                    float dmg = LootCatalog.computeWeaponDamage(attacker.getInventory().getItemInHand());
                    guardians.handlePlayerHitGuardian(attacker, victim, dmg, raidManager);
                }
            }
            return;
        }

        // 玩家受击处理
        if (victim instanceof Player) {
            Player p = (Player) victim;
            // 安全房车内或未开局玩家一律无敌保护
            if (!raidManager.isInRaid(p)) {
                e.setCancelled(true);
                return;
            }
            if (e instanceof EntityDamageByEntityEvent) {
                Entity damager = ((EntityDamageByEntityEvent) e).getDamager();
                // PvP 玩家对抗玩家：走自定义武器伤害 + 护甲减伤 + 击退 + 击杀爆装结算！
                if (damager instanceof Player) {
                    e.setCancelled(true);
                    Player attacker = (Player) damager;
                    if (raidManager.isInRaid(attacker)) {
                        raidManager.handlePvpHit(attacker, p);
                    }
                    return;
                }
                // 守卫伤害由 GuardianManager 手动计算
                if (guardians.isGuardian(damager)) {
                    e.setCancelled(true);
                    return;
                }
            }
            // 其他环境伤害（摔落等）致死时判定撤离失败并爆装传回房车
            if (p.getHealth() - e.getFinalDamage() <= 0.5f) {
                e.setCancelled(true);
                raidManager.failPlayer(p, "遭遇致命环境伤害，全部物资已掉落！", true);
            }
        }
    }

    @EventHandler
    public void onBreak(BlockBreakEvent e) {
        if (e.getPlayer().getLevel().getFolderName().equalsIgnoreCase(raidManager.getWorldName())
                && !e.getPlayer().isOp()) {
            e.setCancelled(true);
        }
    }

    @EventHandler
    public void onPlace(BlockPlaceEvent e) {
        if (e.getPlayer().getLevel().getFolderName().equalsIgnoreCase(raidManager.getWorldName())
                && !e.getPlayer().isOp()) {
            e.setCancelled(true);
        }
    }

    @EventHandler
    public void onDrop(PlayerDropItemEvent e) {
        if (LootCatalog.isMenuItem(e.getItem())) {
            e.setCancelled(true);
        }
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player)) {
            sender.sendMessage("请在游戏内使用 /zr。");
            return true;
        }
        Player p = (Player) sender;
        String sub = args.length > 0 ? args[0].toLowerCase() : "help";
        if ("camp".equals(sub)) {
            if (raidManager.isInRaid(p)) {
                raidManager.abortRaidAsFail(p);
            } else {
                raidManager.sendToCamp(p);
            }
        } else if ("start".equals(sub)) {
            raidManager.joinOrStartRaid(p);
        } else if ("sell".equals(sub)) {
            chestShop.openSellChest(p);
        } else if ("shop".equals(sub)) {
            chestShop.openOfficialShop(p);
        } else if ("market".equals(sub)) {
            chestShop.openBlackMarket(p);
        } else if ("radio".equals(sub)) {
            story.playRadio(p);
        } else if ("stats".equals(sub)) {
            raidManager.showStats(p);
        } else {
            p.sendMessage("§e[ZeroRoadExtract v2.0 PvP] §f快捷栏与房车三只商店箱已支持全 0 命令游玩。备用指令: /zr <camp|start|sell|shop|market|radio|stats>");
        }
        return true;
    }
}
