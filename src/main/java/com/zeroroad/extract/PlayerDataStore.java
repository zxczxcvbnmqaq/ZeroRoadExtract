/*
 * ZeroRoadExtract - 《零号公路：迷雾撤离》
 * Copyright (c) 2026 ZeroRoadExtract Contributors
 * Licensed under the Server Side Public License, Version 1 (SSPL-1.0). See LICENSE file in the project root.
 */
package com.zeroroad.extract;

import cn.nukkit.utils.Config;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

/**
 * 纯 YAML 持久化玩家资产（初始赠送 1000 金币）、撤离/击杀战绩、套装、8 盘记忆磁带、不重复对话进度与断线失败标记。
 */
public final class PlayerDataStore {

    public static final int INITIAL_CREDITS = 1000;
    private final Config data;

    public PlayerDataStore(File dataFolder) {
        if (!dataFolder.exists()) {
            dataFolder.mkdirs();
        }
        this.data = new Config(new File(dataFolder, "players.yml"), Config.YAML);
    }

    private String key(String playerName, String field) {
        return playerName.toLowerCase().replace(".", "_") + "." + field;
    }

    /** 新玩家首次进服自动初始化 1000 初始金币 */
    public boolean ensureInitialized(String name) {
        String k = key(name, "initialized");
        if (!data.getBoolean(k, false)) {
            data.set(k, true);
            if (!data.exists(key(name, "credits"))) {
                data.set(key(name, "credits"), INITIAL_CREDITS);
            }
            data.save();
            return true;
        }
        return false;
    }

    public int getCredits(String name) {
        return data.getInt(key(name, "credits"), INITIAL_CREDITS);
    }

    public void addCredits(String name, int delta) {
        int next = Math.max(0, getCredits(name) + delta);
        data.set(key(name, "credits"), next);
        data.save();
    }

    public boolean spendCredits(String name, int cost) {
        int cur = getCredits(name);
        if (cur < cost) return false;
        data.set(key(name, "credits"), cur - cost);
        data.save();
        return true;
    }

    public int getExtractions(String name) {
        return data.getInt(key(name, "extractions"), 0);
    }

    public void incrementExtractions(String name) {
        data.set(key(name, "extractions"), getExtractions(name) + 1);
        data.save();
    }

    public int getKills(String name) {
        return data.getInt(key(name, "kills"), 0);
    }

    public void incrementKills(String name) {
        data.set(key(name, "kills"), getKills(name) + 1);
        data.save();
    }

    public int getLoadoutTier(String name) {
        return data.getInt(key(name, "loadout"), 0);
    }

    public void setLoadoutTier(String name, int tier) {
        data.set(key(name, "loadout"), tier);
        data.save();
    }

    public int getStoryChoice(String name) {
        return data.getInt(key(name, "storyChoice"), 0);
    }

    public void setStoryChoice(String name, int choice) {
        data.set(key(name, "storyChoice"), choice);
        data.save();
    }

    public boolean hasWatchedFinale(String name) {
        return data.getBoolean(key(name, "watchedFinale"), false);
    }

    public void setWatchedFinale(String name, boolean watched) {
        data.set(key(name, "watchedFinale"), watched);
        data.save();
    }

    public boolean isPendingQuitFail(String name) {
        return data.getBoolean(key(name, "pendingQuitFail"), false);
    }

    public void setPendingQuitFail(String name, boolean flag) {
        data.set(key(name, "pendingQuitFail"), flag);
        data.save();
    }

    public int getTalkIndex(String name) {
        return data.getInt(key(name, "talkIndex"), 0);
    }

    public void incrementTalkIndex(String name) {
        data.set(key(name, "talkIndex"), getTalkIndex(name) + 1);
        data.save();
    }

    public boolean hasSeenEvent(String name, String eventId) {
        return data.getBoolean(key(name, "events." + eventId), false);
    }

    public void markSeenEvent(String name, String eventId) {
        data.set(key(name, "events." + eventId), true);
        data.save();
    }

    @SuppressWarnings("unchecked")
    public List<Integer> getUnlockedRelics(String name) {
        List<?> raw = data.getList(key(name, "relics"), new ArrayList<>());
        List<Integer> out = new ArrayList<>();
        for (Object o : raw) {
            if (o instanceof Number) {
                int v = ((Number) o).intValue();
                if (!out.contains(v)) out.add(v);
            }
        }
        return out;
    }

    public boolean unlockRelic(String name, int relicId) {
        List<Integer> list = getUnlockedRelics(name);
        if (list.contains(relicId)) return false;
        list.add(relicId);
        data.set(key(name, "relics"), list);
        data.save();
        return true;
    }

    public void save() {
        data.save();
    }
}
