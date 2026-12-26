/*
 * ZeroRoadExtract - 《零号公路：迷雾撤离》
 * Copyright (c) 2026 ZeroRoadExtract Contributors
 * Licensed under the Server Side Public License, Version 1 (SSPL-1.0). See LICENSE file in the project root.
 */
package com.zeroroad.extract;

import cn.nukkit.Player;
import cn.nukkit.blockentity.BlockEntity;
import cn.nukkit.blockentity.BlockEntityChest;
import cn.nukkit.inventory.ChestInventory;
import cn.nukkit.inventory.Inventory;
import cn.nukkit.inventory.PlayerInventory;
import cn.nukkit.item.Item;
import cn.nukkit.level.Level;
import cn.nukkit.level.sound.AnvilUseSound;
import cn.nukkit.level.sound.ClickSound;
import cn.nukkit.math.Vector3;
import cn.nukkit.utils.Config;

import java.io.File;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 房车内三分类实体箱子 GUI 商店引擎 v2.1：
 * - 商店防误触机制：官方商店与玩家黑市均为【点击物品两下确认购买/交易】（第一下预览提示，5秒内再点同一格成交）
 * - 1. 出售商店箱 (sell-chest)  ：按品质分类回收（白/绿普通货、蓝/紫高价货、金色文物、一键全卖）
 * - 2. 官方商店箱 (shop-chest)  ：武器防具 / 医疗抗雾 / 永久套装升级
 * - 3. 玩家黑市箱 (market-chest)：全服共享玩家交易市场（blackmarket.yml 持久化）
 */
public final class ChestShopManager {

    public static final class ShopOffer {
        public final int slot;
        public final String title;
        public final int price;
        public final int itemId;
        public final int meta;
        public final int count;
        public final String giveName;
        public final boolean isLoadoutUpgrade;

        public ShopOffer(int slot, String title, int price, int itemId, int meta, int count, String giveName, boolean isLoadoutUpgrade) {
            this.slot = slot;
            this.title = title;
            this.price = price;
            this.itemId = itemId;
            this.meta = meta;
            this.count = count;
            this.giveName = giveName;
            this.isLoadoutUpgrade = isLoadoutUpgrade;
        }
    }

    public static final class MarketListing {
        public final String id;
        public final String seller;
        public final int itemId;
        public final int meta;
        public final int count;
        public final String itemName;
        public final int price;

        public MarketListing(String id, String seller, int itemId, int meta, int count, String itemName, int price) {
            this.id = id;
            this.seller = seller;
            this.itemId = itemId;
            this.meta = meta;
            this.count = count;
            this.itemName = itemName;
            this.price = price;
        }
    }

    private static final class PendingClick {
        final String shopType;
        final int slot;
        final long expireMs;

        PendingClick(String shopType, int slot, long expireMs) {
            this.shopType = shopType;
            this.slot = slot;
            this.expireMs = expireMs;
        }
    }

    private final ZeroRoadExtractPlugin plugin;
    private final PlayerDataStore store;
    private final Config marketConfig;

    private Vector3 sellChestPos;
    private Vector3 shopChestPos;
    private Vector3 marketChestPos;

    private final Map<Integer, ShopOffer> officialOffers = new LinkedHashMap<>();
    private final List<MarketListing> listings = new ArrayList<>();
    private final Map<String, PendingClick> pendingConfirm = new ConcurrentHashMap<>();
    private int nextListingId = 1;

    public ChestShopManager(ZeroRoadExtractPlugin plugin, PlayerDataStore store) {
        this.plugin = plugin;
        this.store = store;
        this.marketConfig = new Config(new File(plugin.getDataFolder(), "blackmarket.yml"), Config.YAML);
        initOfficialOffers();
        loadMarket();
    }

    public void setPositions(Vector3 sellPos, Vector3 shopPos, Vector3 marketPos) {
        this.sellChestPos = sellPos;
        this.shopChestPos = shopPos;
        this.marketChestPos = marketPos;
    }

    public boolean isSellChest(Vector3 pos) { return sameBlock(sellChestPos, pos); }
    public boolean isShopChest(Vector3 pos) { return sameBlock(shopChestPos, pos); }
    public boolean isMarketChest(Vector3 pos) { return sameBlock(marketChestPos, pos); }

    private boolean sameBlock(Vector3 a, Vector3 b) {
        if (a == null || b == null) return false;
        return a.getFloorX() == b.getFloorX()
                && a.getFloorY() == b.getFloorY()
                && a.getFloorZ() == b.getFloorZ();
    }

    public String identifyShopInventory(Inventory inv) {
        if (!(inv instanceof ChestInventory)) return null;
        Object holder = ((ChestInventory) inv).getHolder();
        if (!(holder instanceof BlockEntityChest)) return null;
        BlockEntityChest be = (BlockEntityChest) holder;
        if (isSellChest(be)) return "SELL";
        if (isShopChest(be)) return "SHOP";
        if (isMarketChest(be)) return "MARKET";
        return null;
    }

    private void initOfficialOffers() {
        officialOffers.clear();
        // 第一行（0~8）：武器与护甲专柜
        addOffer(new ShopOffer(1, "§e铁制开山刀 §7[近战8.5/飞刀6.5] §6650金币", 650, Item.IRON_SWORD, 0, 1, "§e[精良] 铁制开山刀", false));
        addOffer(new ShopOffer(2, "§b破雾钢刃 §7[近战11/飞刀8.5] §61800金币", 1800, Item.DIAMOND_SWORD, 0, 1, "§b[军用] 破雾钢刃", false));
        addOffer(new ShopOffer(3, "§6零号斩雾刃 §7[近战15/飞刀11.5] §64200金币", 4200, Item.DIAMOND_SWORD, 0, 1, "§6[传奇] 零号斩雾刃", false));
        addOffer(new ShopOffer(5, "§a防弹铁胸甲 §7[+11%减伤] §6700金币", 700, Item.IRON_CHESTPLATE, 0, 1, "§a[防具] 防弹铁胸甲", false));
        addOffer(new ShopOffer(6, "§b钻石特勤胸甲 §7[+16%减伤] §61900金币", 1900, Item.DIAMOND_CHESTPLATE, 0, 1, "§b[防具] 钻石特勤胸甲", false));
        addOffer(new ShopOffer(7, "§b钻石特勤头盔 §7[+16%减伤] §61500金币", 1500, Item.DIAMOND_HELMET, 0, 1, "§b[防具] 钻石特勤头盔", false));

        // 第二行（9~17）：医疗与抗雾补给专柜
        addOffer(new ShopOffer(10, "§a急救绷带 x2 §7(上限4) §6180金币", 180, Item.APPLE, 0, 2, LootCatalog.MEDKIT_NAME, false));
        addOffer(new ShopOffer(12, "§b抗雾肾上腺素 x1 §7(上限2) §6260金币", 260, Item.BLAZE_POWDER, 0, 1, LootCatalog.STIM_NAME, false));
        addOffer(new ShopOffer(14, "§a压缩干粮 x4 §7(上限6) §6120金币", 120, Item.BREAD, 0, 4, LootCatalog.FOOD_NAME, false));
        addOffer(new ShopOffer(16, "§6战地纳米医疗箱 x1 §7(满血+抗性) §6850金币", 850, Item.GOLDEN_APPLE, 0, 1, LootCatalog.NANOKIT_NAME, false));

        // 第三行（18~26）：永久出击套装升级
        addOffer(new ShopOffer(22, "§d§l[升级永久出击套装] §7点击两下确认升级", 0, Item.EMERALD, 0, 1, "", true));
    }

    private void addOffer(ShopOffer o) {
        officialOffers.put(o.slot, o);
    }

    /** 二次点击校验：第一次点击返回 false 并提示再点一次，5 秒内第二次点同一格返回 true */
    private boolean checkDoubleClickConfirm(Player p, String shopType, int slot, String promptMsg) {
        long now = System.currentTimeMillis();
        PendingClick prev = pendingConfirm.get(p.getName());
        if (prev != null && prev.shopType.equals(shopType) && prev.slot == slot && now <= prev.expireMs) {
            pendingConfirm.remove(p.getName());
            return true;
        }
        pendingConfirm.put(p.getName(), new PendingClick(shopType, slot, now + 5000L));
        p.getLevel().addSound(new ClickSound(p), p);
        p.sendPopup(promptMsg);
        p.sendMessage(promptMsg);
        return false;
    }

    // ==================== 1. 打开三类箱子 GUI ====================

    public void openSellChest(Player p) {
        pendingConfirm.remove(p.getName());
        BlockEntityChest be = getChestEntity(p.getLevel(), sellChestPos);
        if (be == null) {
            p.sendMessage("§c[出售商店] 未在房车内找到出售箱坐标，请检查世界配置。");
            return;
        }
        renderSellChest(be.getInventory());
        p.addWindow(be.getInventory());
        p.sendPopup("§a§l[出售商店] §7点击两下分类按钮确认回收变现");
    }

    public void openOfficialShop(Player p) {
        pendingConfirm.remove(p.getName());
        BlockEntityChest be = getChestEntity(p.getLevel(), shopChestPos);
        if (be == null) {
            p.sendMessage("§c[官方商店] 未在房车内找到官方商店箱，请检查世界配置。");
            return;
        }
        renderOfficialShop(be.getInventory());
        p.addWindow(be.getInventory());
        p.sendPopup("§b§l[官方商店] §7余额: §6" + store.getCredits(p.getName()) + " 金币 §7| §e点击商品两下购买");
    }

    public void openBlackMarket(Player p) {
        pendingConfirm.remove(p.getName());
        BlockEntityChest be = getChestEntity(p.getLevel(), marketChestPos);
        if (be == null) {
            p.sendMessage("§c[玩家黑市] 未在房车内找到黑市交易箱，请检查世界配置。");
            return;
        }
        renderBlackMarket(be.getInventory());
        p.addWindow(be.getInventory());
        p.sendPopup("§6§l[玩家黑市] §7点击两下买货/下架 | 右下角绿宝石上架");
    }

    private BlockEntityChest getChestEntity(Level level, Vector3 pos) {
        if (level == null || pos == null) return null;
        level.loadChunk(pos.getFloorX() >> 4, pos.getFloorZ() >> 4, true);
        BlockEntity be = level.getBlockEntity(pos);
        return (be instanceof BlockEntityChest) ? (BlockEntityChest) be : null;
    }

    // ==================== 2. 渲染箱子界面 ====================

    public void renderSellChest(Inventory inv) {
        inv.clearAll();
        Item pane = Item.get(Item.IRON_BARS, 0, 1);
        pane.setCustomName("§8§l[ 房车物资回收站 · 点击两下确认出售 ]");
        for (int i = 0; i < 9; i++) inv.setItem(i, pane.clone());

        Item sellCommon = Item.get(Item.IRON_INGOT, 0, 1);
        sellCommon.setCustomName("§a§l[出售: 白/绿 普通货] §7点击两下回收普通战利品");
        inv.setItem(11, sellCommon);

        Item sellRare = Item.get(Item.GOLD_INGOT, 0, 1);
        sellRare.setCustomName("§b§l[出售: 蓝/紫 高价货] §7点击两下回收稀有/史诗货");
        inv.setItem(13, sellRare);

        Item sellGold = Item.get(Item.DIAMOND, 0, 1);
        sellGold.setCustomName("§6§l[出售: 金色文物] §7点击两下回收全部传说金货");
        inv.setItem(15, sellGold);

        Item sellAll = Item.get(Item.EMERALD, 0, 1);
        sellAll.setCustomName("§e§l[一键全卖全部战利品] §7点击两下确认（保护磁带）");
        inv.setItem(22, sellAll);
    }

    public void renderOfficialShop(Inventory inv) {
        inv.clearAll();
        for (ShopOffer o : officialOffers.values()) {
            Item icon = Item.get(o.itemId, o.meta, Math.max(1, o.count));
            icon.setCustomName(o.title);
            inv.setItem(o.slot, icon);
        }
        Item tip1 = Item.get(Item.SIGN, 0, 1);
        tip1.setCustomName("§e[购买方式] §7点第1下查看，再点第2下确认购买！");
        inv.setItem(18, tip1);
    }

    public void renderBlackMarket(Inventory inv) {
        inv.clearAll();
        int slot = 0;
        for (MarketListing ml : listings) {
            if (slot >= 25) break;
            Item icon = Item.get(ml.itemId, ml.meta, Math.max(1, ml.count));
            icon.setCustomName(ml.itemName + " §6[" + ml.price + "金币] §7卖家:" + ml.seller);
            inv.setItem(slot++, icon);
        }
        Item info = Item.get(Item.PAPER, 0, 1);
        info.setCustomName("§e[黑市规则] §7点击两下确认购买他人货品，或下架自己货品");
        inv.setItem(25, info);

        Item listBtn = Item.get(Item.EMERALD, 0, 1);
        listBtn.setCustomName("§a§l[一键上架背包物品] §7点击两下按1.25倍高价上架");
        inv.setItem(26, listBtn);
    }

    // ==================== 3. 点击事件处理（全商店点击两下确认） ====================

    public void handleSellClick(Player p, int slot, RaidManager raid) {
        String rarity = null;
        String label = null;
        if (slot == 11) { rarity = "COMMON"; label = "白/绿 普通货"; }
        else if (slot == 13) { rarity = "RARE"; label = "蓝/紫 高价货"; }
        else if (slot == 15) { rarity = "GOLD"; label = "金色文物"; }
        else if (slot == 22) { rarity = "ALL"; label = "全部可售战利品"; }
        if (rarity == null) return;

        if (!checkDoubleClickConfirm(p, "SELL", slot, "§e[再次点击确认] §f再点一次将回收背包中所有【" + label + "】！")) {
            return;
        }
        raid.sellLootByRarity(p, rarity);
        BlockEntityChest be = getChestEntity(p.getLevel(), sellChestPos);
        if (be != null) renderSellChest(be.getInventory());
    }

    public void handleShopClick(Player p, int slot, RaidManager raid) {
        ShopOffer offer = officialOffers.get(slot);
        if (offer == null) return;

        if (offer.isLoadoutUpgrade) {
            int cur = store.getLoadoutTier(p.getName());
            if (cur + 1 >= LootCatalog.LOADOUTS.size()) {
                p.sendMessage("§6[官方商店] 你的永久出击套装已达最高档【零号先锋套】！");
                return;
            }
            LootCatalog.LoadoutTier next = LootCatalog.getLoadout(cur + 1);
            if (!checkDoubleClickConfirm(p, "SHOP", slot,
                    "§e[确认购买] §f再点一次花费 §6" + next.cost + " 金币 §f永久升级 " + next.name + "！")) {
                return;
            }
            raid.tryUpgradeLoadout(p);
            return;
        }

        if (!checkDoubleClickConfirm(p, "SHOP", slot,
                "§e[确认购买] §f再点一次花费 §6" + offer.price + " 金币 §f购买 " + offer.giveName + " §7(余额:" + store.getCredits(p.getName()) + ")")) {
            return;
        }

        int credits = store.getCredits(p.getName());
        if (credits < offer.price) {
            p.sendMessage("§c[官方商店] 金币不足！需要 §6" + offer.price + " §c金币，当前余额 §6" + credits + "§c。");
            p.getLevel().addSound(new ClickSound(p), p);
            return;
        }

        Item item = Item.get(offer.itemId, offer.meta, offer.count);
        item.setCustomName(offer.giveName);
        boolean added = StackLimiter.giveRespectingLimit(p, item, 9);
        if (!added) {
            p.sendMessage("§c[官方商店] 背包空间不足，请先清理空位再购买！");
            return;
        }

        store.spendCredits(p.getName(), offer.price);
        p.getLevel().addSound(new AnvilUseSound(p), p);
        p.sendMessage("§a[官方商店] §f成功购入 " + offer.giveName + " §7(花费 §6" + offer.price + " 金币§7，余额 §6" + store.getCredits(p.getName()) + "§7)。进图时会自动携带！");
    }

    public void handleMarketClick(Player p, int slot) {
        BlockEntityChest be = getChestEntity(p.getLevel(), marketChestPos);
        if (be == null) return;

        if (slot == 26) {
            if (!checkDoubleClickConfirm(p, "MARKET", slot, "§e[确认上架] §f再点一次将把背包中第一件可售物资挂入黑市！")) {
                return;
            }
            listFirstBackpackItem(p);
            renderBlackMarket(be.getInventory());
            return;
        }
        if (slot < 0 || slot >= listings.size() || slot >= 25) return;

        MarketListing ml = listings.get(slot);
        if (ml.seller.equalsIgnoreCase(p.getName())) {
            if (!checkDoubleClickConfirm(p, "MARKET", slot, "§e[确认下架] §f再点一次免费下架并取回 " + ml.itemName + "！")) {
                return;
            }
            Item back = Item.get(ml.itemId, ml.meta, ml.count);
            back.setCustomName(ml.itemName);
            if (!StackLimiter.giveRespectingLimit(p, back, 9)) {
                p.sendMessage("§c[玩家黑市] 背包已满，无法取回下架物品！");
                return;
            }
            listings.remove(slot);
            saveMarket();
            renderBlackMarket(be.getInventory());
            p.getLevel().addSound(new ClickSound(p), p);
            p.sendMessage("§e[玩家黑市] §f已免费下架并取回: " + ml.itemName);
            return;
        }

        if (!checkDoubleClickConfirm(p, "MARKET", slot,
                "§e[确认购买] §f再点一次花费 §6" + ml.price + " 金币 §f向 " + ml.seller + " 购买 " + ml.itemName + "！")) {
            return;
        }

        int credits = store.getCredits(p.getName());
        if (credits < ml.price) {
            p.sendMessage("§c[玩家黑市] 金币不足！需要 §6" + ml.price + " §c金币，当前余额 §6" + credits + "§c。");
            return;
        }

        Item bought = Item.get(ml.itemId, ml.meta, ml.count);
        bought.setCustomName(ml.itemName);
        if (!StackLimiter.giveRespectingLimit(p, bought, 9)) {
            p.sendMessage("§c[玩家黑市] 背包空间不足，请先清理空位！");
            return;
        }

        store.spendCredits(p.getName(), ml.price);
        store.addCredits(ml.seller, ml.price);
        listings.remove(slot);
        saveMarket();
        renderBlackMarket(be.getInventory());

        p.getLevel().addSound(new AnvilUseSound(p), p);
        p.sendMessage("§a[玩家黑市] §f以 §6" + ml.price + " 金币 §f买下 " + ml.itemName + " §7(卖家: " + ml.seller + ")！");
        Player sellerPlayer = plugin.getServer().getPlayerExact(ml.seller);
        if (sellerPlayer != null && sellerPlayer.isOnline()) {
            sellerPlayer.sendMessage("§6[黑市成交] §f你的 " + ml.itemName + " §f已被 §e" + p.getName() + " §f买走，进账 §6+" + ml.price + " 金币§f！");
            sellerPlayer.getLevel().addSound(new AnvilUseSound(sellerPlayer), sellerPlayer);
        }
    }

    private void listFirstBackpackItem(Player p) {
        if (listings.size() >= 25) {
            p.sendMessage("§c[玩家黑市] 货架已满 (25/25)，请稍后再上架！");
            return;
        }
        PlayerInventory inv = p.getInventory();
        for (int i = 9; i < 36; i++) {
            Item it = inv.getItem(i);
            if (it == null || it.getId() == 0) continue;
            if (LootCatalog.isMenuItem(it)) continue;
            if (LootCatalog.getRelicIndex(it) > 0) continue;

            int baseVal = LootCatalog.getLootUnitValue(it);
            if (baseVal <= 0) {
                if (LootCatalog.isNanokit(it)) baseVal = 800;
                else if (LootCatalog.isStim(it)) baseVal = 240;
                else if (LootCatalog.isMedkit(it)) baseVal = 90;
                else if (LootCatalog.isWeapon(it)) baseVal = 700;
                else if (LootCatalog.isArmor(it)) baseVal = 650;
            }
            if (baseVal <= 0) continue;

            int price = Math.max(100, (int) Math.round(baseVal * it.getCount() * 1.25));
            String itemName = (it.getCustomName() != null && !it.getCustomName().isEmpty()) ? it.getCustomName() : it.getName();
            MarketListing ml = new MarketListing(
                    "m" + (nextListingId++),
                    p.getName(),
                    it.getId(),
                    it.getDamage(),
                    it.getCount(),
                    itemName,
                    price
            );
            listings.add(ml);
            inv.setItem(i, Item.get(0));
            inv.sendContents(p);
            saveMarket();
            p.getLevel().addSound(new AnvilUseSound(p), p);
            p.sendMessage("§a[玩家黑市] §f已上架 " + itemName + " §7x" + it.getCount() + " §f售价 §6" + price + " 金币§f！");
            return;
        }
        p.sendMessage("§e[玩家黑市] 你的背包（非快捷栏区域）中没有可上架的战利品、补给或装备。");
    }

    @SuppressWarnings("unchecked")
    private void loadMarket() {
        listings.clear();
        nextListingId = marketConfig.getInt("nextId", 1);
        Object raw = marketConfig.get("listings");
        if (raw instanceof List) {
            for (Object obj : (List<?>) raw) {
                if (!(obj instanceof Map)) continue;
                Map<String, Object> m = (Map<String, Object>) obj;
                String id = String.valueOf(m.getOrDefault("id", "m" + (nextListingId++)));
                String seller = String.valueOf(m.getOrDefault("seller", "未知旅人"));
                int itemId = toInt(m.get("itemId"), Item.IRON_INGOT);
                int meta = toInt(m.get("meta"), 0);
                int count = toInt(m.get("count"), 1);
                String itemName = String.valueOf(m.getOrDefault("itemName", "未知物资"));
                int price = toInt(m.get("price"), 200);
                listings.add(new MarketListing(id, seller, itemId, meta, count, itemName, price));
            }
        }
    }

    private void saveMarket() {
        List<Map<String, Object>> out = new ArrayList<>();
        for (MarketListing ml : listings) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", ml.id);
            m.put("seller", ml.seller);
            m.put("itemId", ml.itemId);
            m.put("meta", ml.meta);
            m.put("count", ml.count);
            m.put("itemName", ml.itemName);
            m.put("price", ml.price);
            out.add(m);
        }
        marketConfig.set("nextId", nextListingId);
        marketConfig.set("listings", out);
        marketConfig.save();
    }

    private static int toInt(Object o, int def) {
        return (o instanceof Number) ? ((Number) o).intValue() : def;
    }
}
