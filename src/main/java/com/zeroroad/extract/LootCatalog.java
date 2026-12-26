/*
 * ZeroRoadExtract - 《零号公路：迷雾撤离》
 * Copyright (c) 2026 ZeroRoadExtract Contributors
 * Licensed under the Server Side Public License, Version 1 (SSPL-1.0). See LICENSE file in the project root.
 */
package com.zeroroad.extract;

import cn.nukkit.item.Item;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * ZeroRoadExtract v2.0 多品质随机战利品、装备与 8 盘不重复记忆磁带目录（零 NBT 依赖）。
 * 两阶段抽卡机制：先按箱子危险等级抽品质，再从该品质的多样化物品池随机抽取，杜绝固定高爆率单调掉落。
 */
public final class LootCatalog {

    public static final class LootEntry {
        public final int itemId;
        public final int meta;
        public final int count;
        public final String displayName;
        public final int value;
        public final String rarity; // COMMON(白/绿), RARE(蓝/紫), GOLD(金), RELIC(磁带), SUPPLY(补给)
        public final int relicIndex; // 0 = 非磁带, 1..8 = 记忆磁带编号

        public LootEntry(int itemId, int meta, int count, String displayName, int value, String rarity, int relicIndex) {
            this.itemId = itemId;
            this.meta = meta;
            this.count = count;
            this.displayName = displayName;
            this.value = value;
            this.rarity = rarity;
            this.relicIndex = relicIndex;
        }

        public Item createItem() {
            Item item = Item.get(itemId, meta, count);
            item.setCustomName(displayName);
            return item;
        }
    }

    public static final class LoadoutTier {
        public final int id;
        public final String name;
        public final int cost;
        public final int weaponId;
        public final String weaponName;
        public final int helmetId;
        public final int chestplateId;
        public final int leggingsId;
        public final int bootsId;
        public final int medkitCount;
        public final int foodCount;

        public LoadoutTier(int id, String name, int cost, int weaponId, String weaponName,
                           int helmetId, int chestplateId, int leggingsId, int bootsId,
                           int medkitCount, int foodCount) {
            this.id = id;
            this.name = name;
            this.cost = cost;
            this.weaponId = weaponId;
            this.weaponName = weaponName;
            this.helmetId = helmetId;
            this.chestplateId = chestplateId;
            this.leggingsId = leggingsId;
            this.bootsId = bootsId;
            this.medkitCount = medkitCount;
            this.foodCount = foodCount;
        }
    }

    public static final String MEDKIT_NAME = "§a[急救绷带] §7右键瞬回6点生命";
    public static final String STIM_NAME = "§b[抗雾肾上腺素] §7右键疾跑8秒";
    public static final String FOOD_NAME = "§a[补给] 压缩干粮";
    public static final String NANOKIT_NAME = "§6[特级] 战地纳米医疗箱";

    // 全 0 命令房车快捷栏菜单（含三分类商店直达）
    public static final String MENU_START  = "§a§l[出发行动] §7右键发车";
    public static final String MENU_SELL   = "§a§l[出售商店] §7右键分类卖货";
    public static final String MENU_SHOP   = "§b§l[官方商店] §7右键选购装备";
    public static final String MENU_MARKET = "§6§l[玩家黑市] §7右键自由交易";
    public static final String MENU_RADIO  = "§d§l[记忆电台] §7右键播磁带";
    public static final String MENU_STORY  = "§d§l[呼叫小雾] §7右键对话";
    public static final String MENU_STATS  = "§e§l[旅人档案] §7右键查看";
    public static final String MENU_LEAVE  = "§c§l[退出队列] §7右键取消";
    public static final String MENU_CHOICE_1 = "§6§l[抉择1: 留灯给后来者] §7右键确认";
    public static final String MENU_CHOICE_2 = "§b§l[抉择2: 全速冲出迷雾] §7右键确认";

    public static boolean isMenuItem(Item item) {
        if (item == null || item.getId() == 0) return false;
        String n = item.getCustomName();
        if (n == null || n.isEmpty()) return false;
        return MENU_START.equals(n) || MENU_SELL.equals(n) || MENU_SHOP.equals(n)
                || MENU_MARKET.equals(n) || MENU_RADIO.equals(n) || MENU_STORY.equals(n)
                || MENU_STATS.equals(n) || MENU_LEAVE.equals(n)
                || MENU_CHOICE_1.equals(n) || MENU_CHOICE_2.equals(n);
    }

    public static final int TOTAL_RELICS = 8;

    public static final String[] RELIC_TITLES = {
            "",
            "§d[记忆磁带#1] 雾来之前的最后一场雨",
            "§d[记忆磁带#2] 加油站收银台下的车票",
            "§d[记忆磁带#3] 没寄出去的生日歌",
            "§d[记忆磁带#4] 诊所值班表上的名字",
            "§d[记忆磁带#5] 维修车库里的半封家书",
            "§d[记忆磁带#6] 军事检查站的最后广播",
            "§d[记忆磁带#7] 断桥路灯下的守夜人",
            "§d[记忆磁带#8] 开往没有雾的夏天"
    };

    public static final String[][] RELIC_STORIES = {
            {},
            {
                    "§d[记忆电台 #1 · 细雨与电流声...]",
                    "§7“雾潮前夜，广播催着所有人立刻撤离。",
                    "§7 但加油站的老周还是把最后一盏棚灯留着了——",
                    "§7 他说，万一还有走丢的车，至少能看见回家的路。”"
            },
            {
                    "§d[记忆电台 #2 · 纸页翻动的声音...]",
                    "§7“两张发往南海岸的旧车票，被压在收银机底下。",
                    "§7 背面用圆珠笔写着：『车位只剩一个，先送妹妹走，",
                    "§7 我修好这台旧皮卡就追上来。别回头，一直往有海的地方开。』”"
            },
            {
                    "§d[记忆电台 #3 · 跑调的八音盒旋律...]",
                    "§7“磁带只有半段，录着一段沙哑却认真的生日快乐歌。",
                    "§7 末尾有轻轻的笑声：『今年信号不好，不知道你听不听得到，",
                    "§7 但只要公路还在往前延伸，我们就一定还能在下一站重逢。』”"
            },
            {
                    "§d[记忆电台 #4 · 听诊器与风声...]",
                    "§7“急救诊所的林医生在最后一批伤员上车后，自己留在了药柜旁。",
                    "§7 她把所有绷带分门别类塞进急救箱，贴上便签：",
                    "§7 『如果后来的人在雾里受了伤，请放心拿走，不用付钱。』”"
            },
            {
                    "§d[记忆电台 #5 · 扳手敲击钢板的声音...]",
                    "§7“二楼维修台下压着半张沾满机油的明信片：",
                    "§7 『爸，我们把那台老房车的底盘焊牢了，车顶还加了太阳能板。",
                    "§7 它现在能扛住十级大风，一定能带着后来的人安安稳稳开出去。』”"
            },
            {
                    "§d[记忆电台 #6 · 军用电台忙音...]",
                    "§7“东南检查站的最后一条频段记录：",
                    "§7 『迷雾里的东西不怕普通子弹，但只要小队背靠背守住撤离点，",
                    "§7 它们就拦不住我们。全体注意——掩护平民车队优先通过！』”"
            },
            {
                    "§d[记忆电台 #7 · 铁塔狂风呼啸...]",
                    "§7“中央信号塔的操作日志最后一行写着：",
                    "§7 『电量只够点亮最后一次撤离信标。我们把开关留在塔下，",
                    "§7 后来的人啊，请替我们把这盏灯，一直传到雾散的那天。』”"
            },
            {
                    "§d[记忆电台 #8 · 副驾微弱却温柔的声音...]",
                    "§e“你集齐了这一站全部 8 盘旧磁带呢。其实我早就想告诉你——",
                    "§e 这条零号公路上从来没有孤独的逃亡者，",
                    "§e 每一个留下路标、绷带和火光的人，都在陪你一起开往没有雾的夏天。”"
            }
    };

    // 按品质独立分池，每个品质包含 6~8 种不同物品（全部采用 MCPE 0.14.3 原生安全物品 ID）
    private static final List<LootEntry> WHITE_POOL  = new ArrayList<>();
    private static final List<LootEntry> GREEN_POOL  = new ArrayList<>();
    private static final List<LootEntry> BLUE_POOL   = new ArrayList<>();
    private static final List<LootEntry> PURPLE_POOL = new ArrayList<>();
    private static final List<LootEntry> GOLD_POOL   = new ArrayList<>();
    private static final List<LootEntry> LOW_SUPPLY  = new ArrayList<>();
    private static final List<LootEntry> MID_SUPPLY  = new ArrayList<>();
    private static final List<LootEntry> HIGH_SUPPLY = new ArrayList<>();
    private static final List<LootEntry> LOW_RELICS  = new ArrayList<>();
    private static final List<LootEntry> MID_RELICS  = new ArrayList<>();
    private static final List<LootEntry> HIGH_RELICS = new ArrayList<>();
    private static final List<LootEntry> ALL_LOOT    = new ArrayList<>();

    public static final List<LoadoutTier> LOADOUTS = new ArrayList<>();

    static {
        // ===== 白色品质（8 种）=====
        add(WHITE_POOL, new LootEntry(Item.COAL, 0, 1, "§7[白] 废弃蓄电池 §8(120银币)", 120, "COMMON", 0));
        add(WHITE_POOL, new LootEntry(Item.PAPER, 0, 1, "§7[白] 公路通行证 §8(150银币)", 150, "COMMON", 0));
        add(WHITE_POOL, new LootEntry(Item.STRING, 0, 1, "§7[白] 绝缘铜线束 §8(140银币)", 140, "COMMON", 0));
        add(WHITE_POOL, new LootEntry(Item.STICK, 0, 1, "§7[白] 折断车载天线 §8(130银币)", 130, "COMMON", 0));
        add(WHITE_POOL, new LootEntry(Item.FLINT, 0, 1, "§7[白] 便携打火石 §8(160银币)", 160, "COMMON", 0));
        add(WHITE_POOL, new LootEntry(Item.BRICK, 0, 1, "§7[白] 工业陶瓷电容 §8(170银币)", 170, "COMMON", 0));
        add(WHITE_POOL, new LootEntry(Item.LEATHER, 0, 1, "§7[白] 旧式驾驶手套 §8(190银币)", 190, "COMMON", 0));
        add(WHITE_POOL, new LootEntry(Item.BOWL, 0, 1, "§7[白] 军用铝制饭盒 §8(165银币)", 165, "COMMON", 0));

        // ===== 绿色品质（8 种）=====
        add(GREEN_POOL, new LootEntry(Item.IRON_INGOT, 0, 1, "§a[绿] 完好引擎零件 §7(320银币)", 320, "COMMON", 0));
        add(GREEN_POOL, new LootEntry(Item.REDSTONE, 0, 1, "§a[绿] 高纯度电路板 §7(360银币)", 360, "COMMON", 0));
        add(GREEN_POOL, new LootEntry(Item.SLIMEBALL, 0, 1, "§a[绿] 工业密封胶管 §7(340银币)", 340, "COMMON", 0));
        add(GREEN_POOL, new LootEntry(Item.NETHER_QUARTZ, 0, 1, "§a[绿] 车载石英谐振器 §7(410银币)", 410, "COMMON", 0));
        add(GREEN_POOL, new LootEntry(Item.GLOWSTONE_DUST, 0, 1, "§a[绿] 荧光路标粉罐 §7(380银币)", 380, "COMMON", 0));
        add(GREEN_POOL, new LootEntry(Item.GUNPOWDER, 0, 1, "§a[绿] 信号弹火药包 §7(420银币)", 420, "COMMON", 0));
        add(GREEN_POOL, new LootEntry(Item.CLAY, 0, 1, "§a[绿] 医用无菌纱布卷 §7(350银币)", 350, "COMMON", 0));
        add(GREEN_POOL, new LootEntry(Item.NETHER_BRICK, 0, 1, "§a[绿] 耐高温刹车片 §7(390银币)", 390, "COMMON", 0));

        // ===== 蓝色品质（7 种）=====
        add(BLUE_POOL, new LootEntry(Item.GOLD_INGOT, 0, 1, "§b[蓝] 军用加密硬盘 §7(680银币)", 680, "RARE", 0));
        add(BLUE_POOL, new LootEntry(Item.COMPASS, 0, 1, "§b[蓝] 车载GPS导航仪 §7(750银币)", 750, "RARE", 0));
        add(BLUE_POOL, new LootEntry(Item.BOOK, 0, 1, "§b[蓝] 绝密路段勘测志 §7(720银币)", 720, "RARE", 0));
        add(BLUE_POOL, new LootEntry(Item.DYE, 4, 1, "§b[蓝] 蓝宝石光学镜片 §7(820银币)", 820, "RARE", 0));
        add(BLUE_POOL, new LootEntry(Item.MAGMA_CREAM, 0, 1, "§b[蓝] 航空级润滑凝胶 §7(790银币)", 790, "RARE", 0));
        add(BLUE_POOL, new LootEntry(Item.SHEARS, 0, 1, "§b[蓝] 特勤战术剪线钳 §7(850银币)", 850, "RARE", 0));
        add(BLUE_POOL, new LootEntry(Item.GLASS_BOTTLE, 0, 1, "§b[蓝] 迷雾样本采样瓶 §7(760银币)", 760, "RARE", 0));

        // ===== 紫色品质（7 种）=====
        add(PURPLE_POOL, new LootEntry(Item.CLOCK, 0, 1, "§5[紫] 旧时代机械怀表 §7(1250银币)", 1250, "RARE", 0));
        add(PURPLE_POOL, new LootEntry(Item.BLAZE_ROD, 0, 1, "§5[紫] 便携热能探测棒 §7(1380银币)", 1380, "RARE", 0));
        add(PURPLE_POOL, new LootEntry(Item.GHAST_TEAR, 0, 1, "§5[紫] 浓缩抗雾血清晶 §7(1520银币)", 1520, "RARE", 0));
        add(PURPLE_POOL, new LootEntry(Item.GOLD_NUGGET, 0, 1, "§5[紫] 黄金通信芯片组 §7(1420银币)", 1420, "RARE", 0));
        add(PURPLE_POOL, new LootEntry(Item.CAULDRON, 0, 1, "§5[紫] 航空黑匣子 §7(1600银币)", 1600, "RARE", 0));
        add(PURPLE_POOL, new LootEntry(Item.BREWING_STAND, 0, 1, "§5[紫] 便携生化分析仪 §7(1550银币)", 1550, "RARE", 0));
        add(PURPLE_POOL, new LootEntry(Item.SPIDER_EYE, 0, 1, "§5[紫] 红外热成像目镜 §7(1450银币)", 1450, "RARE", 0));

        // ===== 金色品质（6 种）=====
        add(GOLD_POOL, new LootEntry(Item.EMERALD, 0, 1, "§6[金] 零号反应堆核心 §e(2600银币)", 2600, "GOLD", 0));
        add(GOLD_POOL, new LootEntry(Item.DIAMOND, 0, 1, "§6[金] 绝密蓝图晶片 §e(3400银币)", 3400, "GOLD", 0));
        add(GOLD_POOL, new LootEntry(Item.GOLDEN_CARROT, 0, 1, "§6[金] 黄金纪念勋章 §e(2900银币)", 2900, "GOLD", 0));
        add(GOLD_POOL, new LootEntry(Item.ENCHANTED_BOOK, 0, 1, "§6[金] 首席工程师加密手稿 §e(3150银币)", 3150, "GOLD", 0));
        add(GOLD_POOL, new LootEntry(Item.REPEATER, 0, 1, "§6[金] 军用卫星加密主板 §e(2850银币)", 2850, "GOLD", 0));
        add(GOLD_POOL, new LootEntry(Item.COMPARATOR, 0, 1, "§6[金] 零号公路主控密钥 §e(3800银币)", 3800, "GOLD", 0));

        // ===== 各区补给与小概率实战装备 =====
        add(LOW_SUPPLY, new LootEntry(Item.BREAD, 0, 2, FOOD_NAME, 0, "SUPPLY", 0));
        add(LOW_SUPPLY, new LootEntry(Item.APPLE, 0, 1, MEDKIT_NAME, 0, "SUPPLY", 0));
        add(LOW_SUPPLY, new LootEntry(Item.IRON_HELMET, 0, 1, "§a[战利防具] 巡逻铁头盔", 0, "SUPPLY", 0));

        add(MID_SUPPLY, new LootEntry(Item.APPLE, 0, 2, MEDKIT_NAME, 0, "SUPPLY", 0));
        add(MID_SUPPLY, new LootEntry(Item.BLAZE_POWDER, 0, 1, STIM_NAME, 0, "SUPPLY", 0));
        add(MID_SUPPLY, new LootEntry(Item.BREAD, 0, 3, FOOD_NAME, 0, "SUPPLY", 0));
        add(MID_SUPPLY, new LootEntry(Item.IRON_SWORD, 0, 1, "§e[精良] 铁制开山刀", 0, "SUPPLY", 0));
        add(MID_SUPPLY, new LootEntry(Item.IRON_CHESTPLATE, 0, 1, "§a[战利防具] 防弹铁胸甲", 0, "SUPPLY", 0));

        add(HIGH_SUPPLY, new LootEntry(Item.GOLDEN_APPLE, 0, 1, NANOKIT_NAME, 0, "SUPPLY", 0));
        add(HIGH_SUPPLY, new LootEntry(Item.BLAZE_POWDER, 0, 1, STIM_NAME, 0, "SUPPLY", 0));
        add(HIGH_SUPPLY, new LootEntry(Item.APPLE, 0, 2, MEDKIT_NAME, 0, "SUPPLY", 0));
        add(HIGH_SUPPLY, new LootEntry(Item.DIAMOND_SWORD, 0, 1, "§b[军用] 破雾钢刃", 0, "SUPPLY", 0));
        add(HIGH_SUPPLY, new LootEntry(Item.DIAMOND_CHESTPLATE, 0, 1, "§b[战利防具] 钻石特勤胸甲", 0, "SUPPLY", 0));

        // ===== 8 盘不重复记忆磁带 =====
        add(LOW_RELICS, new LootEntry(Item.PAPER, 0, 1, RELIC_TITLES[1], 800, "RELIC", 1));
        add(LOW_RELICS, new LootEntry(Item.PAPER, 0, 1, RELIC_TITLES[2], 850, "RELIC", 2));

        add(MID_RELICS, new LootEntry(Item.PAPER, 0, 1, RELIC_TITLES[3], 950, "RELIC", 3));
        add(MID_RELICS, new LootEntry(Item.PAPER, 0, 1, RELIC_TITLES[4], 1000, "RELIC", 4));
        add(MID_RELICS, new LootEntry(Item.PAPER, 0, 1, RELIC_TITLES[5], 1050, "RELIC", 5));
        add(MID_RELICS, new LootEntry(Item.PAPER, 0, 1, RELIC_TITLES[6], 1100, "RELIC", 6));

        add(HIGH_RELICS, new LootEntry(Item.PAPER, 0, 1, RELIC_TITLES[7], 1600, "RELIC", 7));
        add(HIGH_RELICS, new LootEntry(Item.PAPER, 0, 1, RELIC_TITLES[8], 2000, "RELIC", 8));

        // 4 档可升级默认出击套装
        LOADOUTS.add(new LoadoutTier(
                0, "§f新兵拾荒套 (免费)", 0,
                Item.IRON_SWORD, "§f[制式] 锈迹工兵刃",
                298, 299, 300, 301, 2, 4
        ));
        LOADOUTS.add(new LoadoutTier(
                1, "§a公路巡逻套 (1200银币)", 1200,
                Item.IRON_SWORD, "§e[精良] 铁制开山刀",
                Item.IRON_HELMET, Item.IRON_CHESTPLATE, Item.IRON_LEGGINGS, Item.IRON_BOOTS, 3, 4
        ));
        LOADOUTS.add(new LoadoutTier(
                2, "§b特勤破雾套 (3500银币)", 3500,
                Item.DIAMOND_SWORD, "§b[军用] 破雾钢刃",
                Item.IRON_HELMET, Item.DIAMOND_CHESTPLATE, Item.IRON_LEGGINGS, Item.DIAMOND_BOOTS, 4, 6
        ));
        LOADOUTS.add(new LoadoutTier(
                3, "§6零号先锋套 (8000银币)", 8000,
                Item.DIAMOND_SWORD, "§6[传奇] 零号斩雾刃",
                Item.DIAMOND_HELMET, Item.DIAMOND_CHESTPLATE, Item.DIAMOND_LEGGINGS, Item.DIAMOND_BOOTS, 4, 6
        ));
    }

    private static void add(List<LootEntry> list, LootEntry entry) {
        list.add(entry);
        ALL_LOOT.add(entry);
    }

    /**
     * 两阶段品质抽卡：
     * - LOW  箱：白 36% | 绿 28% | 蓝 10% | 紫 2% | 补给 18% | 磁带 6%
     * - MID  箱：白 6%  | 绿 18% | 蓝 30% | 紫 20% | 金 4% | 补给 15% | 磁带 7%
     * - HIGH 箱：蓝 12% | 紫 32% | 金 28% | 补给 18% | 磁带 10%
     */
    public static LootEntry roll(String tier, Random rng) {
        int r = rng.nextInt(100);
        if ("HIGH".equalsIgnoreCase(tier)) {
            if (r < 12) return pick(BLUE_POOL, rng);
            if (r < 44) return pick(PURPLE_POOL, rng);
            if (r < 72) return pick(GOLD_POOL, rng);
            if (r < 90) return pick(HIGH_SUPPLY, rng);
            return pick(HIGH_RELICS, rng);
        } else if ("MID".equalsIgnoreCase(tier)) {
            if (r < 6)  return pick(WHITE_POOL, rng);
            if (r < 24) return pick(GREEN_POOL, rng);
            if (r < 54) return pick(BLUE_POOL, rng);
            if (r < 74) return pick(PURPLE_POOL, rng);
            if (r < 78) return pick(GOLD_POOL, rng);
            if (r < 93) return pick(MID_SUPPLY, rng);
            return pick(MID_RELICS, rng);
        } else {
            if (r < 36) return pick(WHITE_POOL, rng);
            if (r < 64) return pick(GREEN_POOL, rng);
            if (r < 74) return pick(BLUE_POOL, rng);
            if (r < 76) return pick(PURPLE_POOL, rng);
            if (r < 94) return pick(LOW_SUPPLY, rng);
            return pick(LOW_RELICS, rng);
        }
    }

    private static LootEntry pick(List<LootEntry> pool, Random rng) {
        return pool.get(rng.nextInt(pool.size()));
    }

    public static LootEntry findLootEntry(Item item) {
        if (item == null || item.getId() == 0) return null;
        String name = item.getCustomName();
        if (name == null || name.isEmpty()) return null;
        for (LootEntry e : ALL_LOOT) {
            if (e.displayName.equals(name)) return e;
        }
        return null;
    }

    public static int getLootUnitValue(Item item) {
        LootEntry e = findLootEntry(item);
        return (e != null && e.value > 0) ? e.value : 0;
    }

    public static String getLootRarity(Item item) {
        LootEntry e = findLootEntry(item);
        return e != null ? e.rarity : "";
    }

    public static int getRelicIndex(Item item) {
        if (item == null || item.getId() != Item.PAPER) return 0;
        String name = item.getCustomName();
        if (name == null || name.isEmpty()) return 0;
        for (int i = 1; i < RELIC_TITLES.length; i++) {
            if (RELIC_TITLES[i].equals(name)) return i;
        }
        return 0;
    }

    public static boolean isMedkit(Item item) {
        return item != null && item.getId() == Item.APPLE && MEDKIT_NAME.equals(item.getCustomName());
    }

    public static boolean isStim(Item item) {
        return item != null && item.getId() == Item.BLAZE_POWDER && STIM_NAME.equals(item.getCustomName());
    }

    public static boolean isNanokit(Item item) {
        return item != null && item.getId() == Item.GOLDEN_APPLE && NANOKIT_NAME.equals(item.getCustomName());
    }

    /** 判断是否是装备或武器（用于进图保留玩家从商店/黑市买的装备） */
    public static boolean isWeapon(Item item) {
        if (item == null || item.getId() == 0) return false;
        int id = item.getId();
        return id == Item.DIAMOND_SWORD || id == Item.IRON_SWORD || id == Item.GOLD_SWORD || id == Item.STONE_SWORD;
    }

    public static boolean isHelmet(Item item) {
        if (item == null) return false;
        int id = item.getId();
        return id == 298 || id == 302 || id == 306 || id == 310 || id == 314;
    }

    public static boolean isChestplate(Item item) {
        if (item == null) return false;
        int id = item.getId();
        return id == 299 || id == 303 || id == 307 || id == 311 || id == 315;
    }

    public static boolean isLeggings(Item item) {
        if (item == null) return false;
        int id = item.getId();
        return id == 300 || id == 304 || id == 308 || id == 312 || id == 316;
    }

    public static boolean isBoots(Item item) {
        if (item == null) return false;
        int id = item.getId();
        return id == 301 || id == 305 || id == 309 || id == 313 || id == 317;
    }

    public static boolean isArmor(Item item) {
        return isHelmet(item) || isChestplate(item) || isLeggings(item) || isBoots(item);
    }

    public static float getArmorScore(Item item) {
        return pieceReduction(item);
    }

    /** 手动结算四件套护甲减伤（最高 64%） */
    public static float computeArmorReduction(Item helmet, Item chest, Item legs, Item boots) {
        float red = pieceReduction(helmet) + pieceReduction(chest) + pieceReduction(legs) + pieceReduction(boots);
        return Math.min(0.64f, red);
    }

    private static float pieceReduction(Item armor) {
        if (armor == null || armor.getId() == 0) return 0f;
        int id = armor.getId();
        if (id >= 298 && id <= 301) return 0.05f;
        if (id >= 314 && id <= 317) return 0.07f;
        if (id >= 302 && id <= 309) return 0.11f;
        if (id >= 310 && id <= 313) return 0.16f;
        return 0f;
    }

    /** 手动结算武器档位伤害 */
    public static float computeWeaponDamage(Item weapon) {
        if (weapon == null || weapon.getId() == 0) return 2.5f;
        String name = weapon.getCustomName() == null ? "" : weapon.getCustomName();
        if (name.contains("零号斩雾刃")) return 15.0f;
        if (name.contains("破雾钢刃")) return 11.0f;
        if (name.contains("铁制开山刀")) return 8.5f;
        if (weapon.getId() == Item.DIAMOND_SWORD) return 9.0f;
        if (weapon.getId() == Item.IRON_SWORD) return 6.5f;
        if (weapon.getId() == Item.GOLD_SWORD) return 5.5f;
        return 3.5f;
    }

    public static LoadoutTier getLoadout(int tierId) {
        if (tierId < 0 || tierId >= LOADOUTS.size()) return LOADOUTS.get(0);
        return LOADOUTS.get(tierId);
    }
}
