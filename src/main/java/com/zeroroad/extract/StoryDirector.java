/*
 * ZeroRoadExtract - 《零号公路：迷雾撤离》
 * Copyright (c) 2026 ZeroRoadExtract Contributors
 * Licensed under the Server Side Public License, Version 1 (SSPL-1.0). See LICENSE file in the project root.
 */
package com.zeroroad.extract;

import cn.nukkit.Player;
import cn.nukkit.block.Block;
import cn.nukkit.entity.Entity;
import cn.nukkit.inventory.PlayerInventory;
import cn.nukkit.item.Item;
import cn.nukkit.level.Level;
import cn.nukkit.level.format.FullChunk;
import cn.nukkit.level.particle.EnchantParticle;
import cn.nukkit.level.particle.FlameParticle;
import cn.nukkit.level.particle.HappyVillagerParticle;
import cn.nukkit.level.sound.AnvilUseSound;
import cn.nukkit.level.sound.ClickSound;
import cn.nukkit.level.sound.PopSound;
import cn.nukkit.math.Vector3;
import cn.nukkit.nbt.tag.CompoundTag;
import cn.nukkit.nbt.tag.DoubleTag;
import cn.nukkit.nbt.tag.FloatTag;
import cn.nukkit.nbt.tag.ListTag;
import cn.nukkit.scheduler.Task;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 零号公路 v2.0 深度不重复剧情导演：
 * - 10 段完全不重复的副驾小雾连续章节对话（talkIndex 持久化，不会反复说同一句话）
 * - 8 盘记忆磁带定时演出 + 房车营地 4 盏灯依次亮起光浪
 * - 4 个副本一次性剧情里程碑触发（首次踏入雾区、首次抵达中央断桥、首次点亮信号塔、首次遭遇迷雾暴走）
 * - 集齐 8/8 磁带触发终局演出《替你点亮的夏天》与快捷栏双路线抉择 + 终局后记对话
 */
public final class StoryDirector {

    private final ZeroRoadExtractPlugin plugin;
    private final PlayerDataStore store;
    private final List<Vector3> campLamps = new ArrayList<>();
    private final Map<String, Boolean> waitingChoice = new ConcurrentHashMap<>();
    private Entity companionNpc;

    // 10 段完全不重复的副驾小雾连续故事章节
    private static final String[][] SEQUENTIAL_TALKS = {
            {
                    "§d[副驾·小雾 · 第1章] §f“欢迎登上零号改装房车。外面那条公路曾通往南海岸，现在却被白雾吞没了。”",
                    "§7“别急着冲进核心区，先去加油站和路边木屋摸几个低危箱子，熟悉一下开箱读条的节奏。”"
            },
            {
                    "§d[副驾·小雾 · 第2章] §f“房车里我给你准备了三只分类箱子：绿色箱子按品质卖货，蓝色箱子买官方装备，金色箱子连着全服黑市。”",
                    "§7“在商店里买到的护甲、武器和纳米箱，下次发车都会直接带进副本，不会白花钱的。”"
            },
            {
                    "§d[副驾·小雾 · 第3章] §f“你注意到没？背包里的绷带最多只能叠 4 个，肾上腺素最多 2 个，战利品全都是单格存放。”",
                    "§7“空间很金贵，所以进图前要想好带多少补给，别等摸到金货却装不下了。”"
            },
            {
                    "§d[副驾·小雾 · 第4章] §f“东北边那间路边急救诊所，以前是一位林医生在守着。听说雾潮来的时候，她把药柜留给了所有过路人。”",
                    "§7“如果你在诊所摸到了第 4 盘磁带，记得带回来放进电台听听。”"
            },
            {
                    "§d[副驾·小雾 · 第5章] §f“东南边的军事检查站和二楼维修车库里，游荡着会猛扑的重装守卫。它们挨打会叫来 14 格内的同伴。”",
                    "§7“听到猛扑警告别硬扛，拉扯走位或者和队友背靠背集火，会轻松很多。”"
            },
            {
                    "§d[副驾·小雾 · 第6章] §f“中央断桥的高危金库箱上了电子锁，撬开需要整整 5 秒，而且动静会惊动周围的精英守卫。”",
                    "§7“最好先清掉附近的守卫，或者让队友帮你架枪掩护再动手！”"
            },
            {
                    "§d[副驾·小雾 · 第7章] §f“断桥中间那座铁架信号塔还剩一点备用电。只要右键拉下塔基的铁块开关，整条公路 16 盏路灯都会亮起来。”",
                    "§7“通电之后，西侧房车、东侧断桥和北侧停机坪的撤离读条都会从 8 秒缩减到 4 秒！”"
            },
            {
                    "§d[副驾·小雾 · 第8章] §f“其实这台改装房车原本是我爸和几位修车师傅一起焊出来的。他们说，只要车灯还亮着，迷雾就赢不了。”",
                    "§7“每当你带回一盘新磁带，营地外面的灯柱就会跟着亮起来，就像他们在回应我们一样。”"
            },
            {
                    "§d[副驾·小雾 · 第9章] §f“我们离集齐 8 盘磁带越来越近了。有时候深夜我坐在车顶，觉得雾后面隐约能听见海浪的声音。”",
                    "§7“等你听完所有人的故事，我们就该决定这台房车下一站往哪儿开了。”"
            },
            {
                    "§d[副驾·小雾 · 第10章] §f“谢谢你一直带我跑完这么多趟零号公路。不管你是单人潜行还是和队友并肩撤离——”",
                    "§e“只要你回头，这台亮着暖光的房车永远都在这里等你安全归来。”"
            }
    };

    public StoryDirector(ZeroRoadExtractPlugin plugin, PlayerDataStore store) {
        this.plugin = plugin;
        this.store = store;
    }

    public void setCampLamps(List<Vector3> lamps) {
        campLamps.clear();
        campLamps.addAll(lamps);
    }

    public boolean isCompanionNpc(Entity e) {
        return companionNpc != null && e != null && companionNpc.getId() == e.getId();
    }

    public boolean isWaitingFinaleChoice(Player p) {
        return p != null && waitingChoice.containsKey(p.getName());
    }

    /** 使用安全的 EntityVillager 生成副驾小雾（彻底规避 MCPE 0.14.3 EntityHuman 皮肤包闪退） */
    public void spawnCompanionNpc(Level level, double x, double y, double z) {
        despawnCompanionNpc();
        if (level == null) return;
        int cx = ((int) Math.floor(x)) >> 4;
        int cz = ((int) Math.floor(z)) >> 4;
        level.loadChunk(cx, cz, true);
        FullChunk chunk = level.getChunk(cx, cz, true);
        if (chunk == null) return;

        CompoundTag nbt = new CompoundTag()
                .putList(new ListTag<DoubleTag>("Pos")
                        .add(new DoubleTag("", x))
                        .add(new DoubleTag("", y))
                        .add(new DoubleTag("", z)))
                .putList(new ListTag<DoubleTag>("Motion")
                        .add(new DoubleTag("", 0))
                        .add(new DoubleTag("", 0))
                        .add(new DoubleTag("", 0)))
                .putList(new ListTag<FloatTag>("Rotation")
                        .add(new FloatTag("", 180f))
                        .add(new FloatTag("", 0f)));

        Entity npc = Entity.createEntity("Villager", chunk, nbt);
        if (npc == null) return;
        npc.setNameTag("§d§l[副驾 · 小雾] §f点击推进剧情");
        npc.setNameTagVisible(true);
        npc.spawnToAll();
        this.companionNpc = npc;
    }

    public void despawnCompanionNpc() {
        if (companionNpc != null && !companionNpc.closed) {
            companionNpc.close();
        }
        companionNpc = null;
    }

    /** 与副驾小雾对话：优先推进不重复章节；若已集齐 8/8 磁带则触发终局演出 */
    public void talkToCompanion(Player p) {
        List<Integer> relics = store.getUnlockedRelics(p.getName());
        p.getLevel().addParticle(new HappyVillagerParticle(p.add(0, 1.5, 0)));
        p.getLevel().addSound(new PopSound(p, 1.1f), p);

        if (relics.size() >= LootCatalog.TOTAL_RELICS && !store.hasWatchedFinale(p.getName())) {
            playFinaleSequence(p);
            return;
        }

        if (store.hasWatchedFinale(p.getName())) {
            int ch = store.getStoryChoice(p.getName());
            if (ch == 1) {
                p.sendMessage("§d[副驾·小雾 · 终局后记] §f“你留下的暖灯还在亮着。昨天又有新车队顺着光摸到了房车，我们真的成了后来者的灯塔。”");
            } else {
                p.sendMessage("§d[副驾·小雾 · 终局后记] §f“油箱已经加满，南海岸的路线也标好了。随时准备再次发车，领航者！”");
            }
            p.sendPopup("§d[小雾] §e磁带收集 8/8 · 旅途仍在继续");
            return;
        }

        int idx = store.getTalkIndex(p.getName());
        if (idx < SEQUENTIAL_TALKS.length) {
            String[] lines = SEQUENTIAL_TALKS[idx];
            for (String line : lines) {
                p.sendMessage(line);
            }
            store.incrementTalkIndex(p.getName());
            p.sendPopup("§d[小雾对话 " + (idx + 1) + "/" + SEQUENTIAL_TALKS.length + "] §f磁带进度: " + relics.size() + "/8");
        } else {
            // 10 章听完后，动态提示当前还缺哪几盘磁带（绝不重复死板台词）
            StringBuilder missing = new StringBuilder();
            for (int i = 1; i <= LootCatalog.TOTAL_RELICS; i++) {
                if (!relics.contains(i)) {
                    if (missing.length() > 0) missing.append("、");
                    missing.append("#").append(i);
                }
            }
            p.sendMessage("§d[副驾·小雾] §f“我的备忘录里还差这几盘磁带：§d" + missing + "§f。每多听一盘，我们就离雾散更近一步！”");
            p.sendPopup("§d[小雾] §7已解锁磁带 " + relics.size() + "/8");
        }
    }

    /** 副本内一次性里程碑剧情触发（每个事件每位玩家只播一次，不刷屏） */
    public void triggerDungeonMilestone(Player p, String eventId) {
        if (p == null || !p.isOnline()) return;
        if (store.hasSeenEvent(p.getName(), eventId)) return;
        store.markSeenEvent(p.getName(), eventId);

        if ("first_entry".equals(eventId)) {
            scheduleLine(p, 35, "§d[车载无线电 · 小雾] §f“信号接通了！你现在位于零号公路外围，先搜刮低危区，摸到好货就找撤离点！”");
            scheduleLine(p, 90, "§7[提示] §f靠近战利品箱点击即可开始读条搜刮；按住节奏别贪箱，迷雾随时会加深。");
        } else if ("first_core".equals(eventId)) {
            p.getLevel().addSound(new ClickSound(p), p);
            p.sendMessage("§d[车载无线电 · 小雾] §f“你已经踏入中央断桥核心区了！这里有 6 只高危金库箱，但精英守卫随时会猛扑，千万小心！”");
            p.sendPopup("§6§l[剧情触发] §f抵达中央断桥核心区");
        } else if ("first_tower".equals(eventId)) {
            p.sendMessage("§d[车载无线电 · 小雾] §f“太棒了！你重新点亮了整条零号公路的 16 盏路灯！这是雾潮以来，公路第一次亮得像白天一样！”");
            p.sendPopup("§e§l[剧情触发] §f零号公路全线复电！");
        } else if ("first_fog".equals(eventId)) {
            p.sendMessage("§c[车载无线电 · 小雾] §f“警报！白雾开始剧烈收缩了！听我的，立刻放弃贪箱，往最近的绿光撤离点全速冲刺！”");
            p.sendPopup("§c§l[剧情触发] §f迷雾暴走来临！");
        }
    }

    private void scheduleLine(Player p, int delayTicks, String msg) {
        plugin.getServer().getScheduler().scheduleDelayedTask(new Task() {
            @Override
            public void onRun(int currentTick) {
                if (p.isOnline()) {
                    p.sendMessage(msg);
                }
            }
        }, delayTicks);
    }

    /** 记忆电台：定时逐行播放最新磁带 + 房车营地路灯依次点亮 */
    public void playRadio(Player p) {
        List<Integer> relics = store.getUnlockedRelics(p.getName());
        if (relics.isEmpty()) {
            p.sendMessage("§d[记忆电台] §7滋滋……电台里目前只有白噪音。去零号公路搜出【记忆磁带 #1~#8】并安全带回房车吧！");
            p.getLevel().addSound(new ClickSound(p), p);
            return;
        }
        int latest = relics.get(relics.size() - 1);
        String[] lines = LootCatalog.RELIC_STORIES[latest];
        p.sendMessage("§e========== 房车记忆电台 (" + relics.size() + "/8 盘已收集) ==========");
        for (int i = 0; i < lines.length; i++) {
            final String line = lines[i];
            plugin.getServer().getScheduler().scheduleDelayedTask(new Task() {
                @Override
                public void onRun(int currentTick) {
                    if (!p.isOnline()) return;
                    p.sendMessage(line);
                    p.sendPopup(line);
                    p.getLevel().addSound(new ClickSound(p), p);
                    p.getLevel().addParticle(new EnchantParticle(p.add(0, 1.4, 0)));
                }
            }, i * 50);
        }
        lightCampLampsWave(p.getLevel(), relics.size());

        if (relics.size() >= LootCatalog.TOTAL_RELICS && !store.hasWatchedFinale(p.getName())) {
            plugin.getServer().getScheduler().scheduleDelayedTask(new Task() {
                @Override
                public void onRun(int currentTick) {
                    if (p.isOnline()) playFinaleSequence(p);
                }
            }, lines.length * 50 + 30);
        }
    }

    /** 房车营地 4 盏灯依次点亮光浪 */
    public void lightCampLampsWave(Level level, int unlockedCount) {
        if (level == null || campLamps.isEmpty()) return;
        int toLight = Math.min(campLamps.size(), Math.max(1, (unlockedCount + 1) / 2));
        for (int i = 0; i < toLight; i++) {
            final Vector3 lamp = campLamps.get(i);
            plugin.getServer().getScheduler().scheduleDelayedTask(new Task() {
                @Override
                public void onRun(int currentTick) {
                    level.setBlock(lamp, Block.get(Block.GLOWSTONE), true, false);
                    level.addParticle(new FlameParticle(lamp.add(0.5, 1.0, 0.5)));
                    level.addParticle(new HappyVillagerParticle(lamp.add(0.5, 0.8, 0.5)));
                }
            }, i * 12);
        }
    }

    /** 8/8 终局演出《替你点亮的夏天》 + 快捷栏 0 命令二选一 */
    public void playFinaleSequence(Player p) {
        if (waitingChoice.containsKey(p.getName())) return;
        waitingChoice.put(p.getName(), true);
        lightCampLampsWave(p.getLevel(), LootCatalog.TOTAL_RELICS);

        String[] script = {
                "§e§l========== 终局章节：《替你点亮的夏天》 ==========",
                "§d[副驾·小雾] §f“8 盘磁带全部拼接完了……你听，房车外的迷雾正在慢慢退散。”",
                "§d[副驾·小雾] §f“老周、林医生、修车师傅和检查站的战士，他们留下的不是废墟，是一整条通往夏天的路标。”",
                "§d[副驾·小雾] §e“现在由你来决定这台改装房车的终点——请直接点击快捷栏中的两个抉择道具：”",
                "§6  [槽位 7] 留灯给后来者 —— 成为【零号公路守灯人】（解锁专属称号）",
                "§b  [槽位 8] 全速冲出迷雾 —— 成为【零号领航者】（立刻获得 +500 银币补给）"
        };
        for (int i = 0; i < script.length; i++) {
            final String line = script[i];
            plugin.getServer().getScheduler().scheduleDelayedTask(new Task() {
                @Override
                public void onRun(int currentTick) {
                    if (!p.isOnline()) return;
                    p.sendMessage(line);
                    p.sendPopup(line);
                    p.getLevel().addSound(new AnvilUseSound(p), p);
                    p.getLevel().addParticle(new HappyVillagerParticle(p.add(0, 1.8, 0)));
                }
            }, i * 50);
        }

        plugin.getServer().getScheduler().scheduleDelayedTask(new Task() {
            @Override
            public void onRun(int currentTick) {
                if (!p.isOnline()) return;
                PlayerInventory inv = p.getInventory();
                Item c1 = Item.get(Item.TORCH, 0, 1);
                c1.setCustomName(LootCatalog.MENU_CHOICE_1);
                Item c2 = Item.get(Item.COMPASS, 0, 1);
                c2.setCustomName(LootCatalog.MENU_CHOICE_2);
                inv.setItem(6, c1);
                inv.setItem(7, c2);
                inv.setHotbarSlotIndex(6, 6);
                inv.setHotbarSlotIndex(7, 7);
                inv.sendContents(p);
                inv.sendHeldItem(p);
            }
        }, script.length * 50);
    }

    public void commitFinaleChoice(Player p, int choice, RaidManager raid) {
        waitingChoice.remove(p.getName());
        store.setStoryChoice(p.getName(), choice);
        store.setWatchedFinale(p.getName(), true);
        p.getLevel().addSound(new AnvilUseSound(p), p);
        p.getLevel().addParticle(new HappyVillagerParticle(p.add(0, 1.5, 0)));

        if (choice == 1) {
            p.sendMessage("§6§l[终局达成 · 守灯人] §f你把房车车灯调到最亮，为后来驶入迷雾的每一辆车留下了永不熄灭的坐标。");
        } else {
            store.addCredits(p.getName(), 500);
            p.sendMessage("§b§l[终局达成 · 领航者] §f引擎轰鸣着冲破白雾，海风迎面吹来！获得远航补给 §6+500 银币§f！");
        }
        raid.giveCampMenuItems(p);
    }
}
