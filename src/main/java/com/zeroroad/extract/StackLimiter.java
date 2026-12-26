/*
 * ZeroRoadExtract - 《零号公路：迷雾撤离》
 * Copyright (c) 2026 ZeroRoadExtract Contributors
 * Licensed under the Server Side Public License, Version 1 (SSPL-1.0). See LICENSE file in the project root.
 */
package com.zeroroad.extract;

import cn.nukkit.Player;
import cn.nukkit.inventory.PlayerInventory;
import cn.nukkit.item.Item;

import java.util.ArrayList;
import java.util.List;

/**
 * 自定义物品堆叠上限控制（零 NBT，兼容 PE 0.14.3 与 Java 26.3）：
 * - 急救绷带：最多堆叠 4 个
 * - 抗雾肾上腺素：最多堆叠 2 个
 * - 压缩干粮：最多堆叠 6 个
 * - 战利品文物 / 记忆磁带 / 纳米医疗箱：最多堆叠 1 个（不可堆叠）
 */
public final class StackLimiter {

    public static int getMaxStack(Item item) {
        if (item == null || item.getId() == 0) return 64;
        if (LootCatalog.isMenuItem(item)) return 1;
        if (LootCatalog.isMedkit(item)) return 4;
        if (LootCatalog.isStim(item)) return 2;

        String name = item.getCustomName();
        if (name != null && !name.isEmpty()) {
            if (name.contains("压缩干粮")) return 6;
            if (name.contains("战地纳米医疗箱")) return 1;
            if (LootCatalog.getRelicIndex(item) > 0) return 1;
            if (LootCatalog.getLootUnitValue(item) > 0) return 1;
        }
        return 64;
    }

    /** 扫描玩家背包（0..35），将超过自定义上限的物品自动拆堆到空位；满包则掉落在脚下 */
    public static boolean enforce(Player p) {
        if (p == null || !p.isOnline()) return false;
        PlayerInventory inv = p.getInventory();
        boolean changed = false;
        List<Item> overflow = new ArrayList<>();
        String warnedName = null;
        int warnedLimit = 0;

        for (int slot = 0; slot < 36; slot++) {
            Item it = inv.getItem(slot);
            if (it == null || it.getId() == 0) continue;
            int max = getMaxStack(it);
            if (it.getCount() > max) {
                int extra = it.getCount() - max;
                Item kept = it.clone();
                kept.setCount(max);
                inv.setItem(slot, kept);
                changed = true;
                warnedName = (it.getCustomName() != null && !it.getCustomName().isEmpty()) ? it.getCustomName() : it.getName();
                warnedLimit = max;

                while (extra > 0) {
                    int take = Math.min(max, extra);
                    Item piece = it.clone();
                    piece.setCount(take);
                    overflow.add(piece);
                    extra -= take;
                }
            }
        }

        if (!overflow.isEmpty()) {
            for (Item piece : overflow) {
                int emptySlot = findEmptySlot(inv);
                if (emptySlot >= 0) {
                    inv.setItem(emptySlot, piece);
                } else {
                    p.getLevel().dropItem(p.add(0, 0.5, 0), piece);
                }
            }
        }

        if (changed) {
            inv.sendContents(p);
            if (warnedName != null) {
                p.sendPopup("§e[堆叠上限] §f" + warnedName + " §e最多堆叠 " + warnedLimit + " 个！");
            }
        }
        return changed;
    }

    /** 向玩家背包安全添加物品（自动遵守自定义堆叠上限，不与普通槽位超堆） */
    public static boolean giveRespectingLimit(Player p, Item toGive, int startSlot) {
        if (p == null || toGive == null || toGive.getId() == 0) return false;
        PlayerInventory inv = p.getInventory();
        int max = getMaxStack(toGive);
        int remaining = toGive.getCount();

        // 先尝试合并到未满的同类格
        if (max > 1) {
            for (int slot = startSlot; slot < 36 && remaining > 0; slot++) {
                Item cur = inv.getItem(slot);
                if (cur != null && cur.getId() == toGive.getId()
                        && cur.getDamage() == toGive.getDamage()
                        && sameCustomName(cur, toGive)
                        && cur.getCount() < max) {
                    int canAdd = Math.min(max - cur.getCount(), remaining);
                    cur.setCount(cur.getCount() + canAdd);
                    inv.setItem(slot, cur);
                    remaining -= canAdd;
                }
            }
        }

        // 剩余放入空格
        while (remaining > 0) {
            int empty = findEmptySlotFrom(inv, startSlot);
            if (empty < 0) {
                inv.sendContents(p);
                return false;
            }
            int put = Math.min(max, remaining);
            Item piece = toGive.clone();
            piece.setCount(put);
            inv.setItem(empty, piece);
            remaining -= put;
        }
        inv.sendContents(p);
        return true;
    }

    private static boolean sameCustomName(Item a, Item b) {
        String na = a.getCustomName() == null ? "" : a.getCustomName();
        String nb = b.getCustomName() == null ? "" : b.getCustomName();
        return na.equals(nb);
    }

    private static int findEmptySlot(PlayerInventory inv) {
        return findEmptySlotFrom(inv, 0);
    }

    private static int findEmptySlotFrom(PlayerInventory inv, int start) {
        for (int i = start; i < 36; i++) {
            Item it = inv.getItem(i);
            if (it == null || it.getId() == 0) return i;
        }
        return -1;
    }
}
