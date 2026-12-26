/*
 * ZeroRoadExtract - 《零号公路：迷雾撤离》
 * Copyright (c) 2026 ZeroRoadExtract Contributors
 * Licensed under the Server Side Public License, Version 1 (SSPL-1.0). See LICENSE file in the project root.
 */
package com.zeroroad.extract;

import cn.nukkit.Player;
import cn.nukkit.block.Block;
import cn.nukkit.entity.Entity;
import cn.nukkit.level.Level;
import cn.nukkit.level.Location;
import cn.nukkit.level.format.FullChunk;
import cn.nukkit.level.particle.CriticalParticle;
import cn.nukkit.level.particle.ExplodeParticle;
import cn.nukkit.level.particle.FlameParticle;
import cn.nukkit.level.sound.AnvilFallSound;
import cn.nukkit.level.sound.AnvilUseSound;
import cn.nukkit.level.sound.DoorCrashSound;
import cn.nukkit.level.sound.PopSound;
import cn.nukkit.math.Vector3;
import cn.nukkit.nbt.tag.CompoundTag;
import cn.nukkit.nbt.tag.DoubleTag;
import cn.nukkit.nbt.tag.FloatTag;
import cn.nukkit.nbt.tag.ListTag;
import cn.nukkit.potion.Effect;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 平衡版实战 AI 引擎 v2.1：
 * - 严禁穿墙：脚部+头部四点碰撞箱检测（canStandAt）+ 远程攻击视线遮挡检测（hasLineOfSight）
 * - 适中移速：LOW 0.30 / MID 0.36 / HIGH BOSS 0.40（突进分步碰撞检测，绝不穿墙）
 * - 合理强度：LOW 48HP/5.0伤、MID 82HP/7.0伤、HIGH BOSS 150~185HP/9.5~10.5伤，玩家配合剑飞刀与走位完全可战
 * - 保留完整战斗手感：0.28s受击无敌帧、真实攻击音效与击退、近身侧步、远程震荡波（不穿墙）、BOSS震地AOE与半血二阶段
 */
public final class GuardianManager {

    public static final class Anchor {
        public final String name;
        public final String tier;
        public final double x, y, z;

        public Anchor(String name, String tier, double x, double y, double z) {
            this.name = name;
            this.tier = tier;
            this.x = x;
            this.y = y;
            this.z = z;
        }
    }

    public static final class ActiveGuardian {
        public final Entity entity;
        public final Anchor anchor;
        public final int maxHp;
        public int hp;
        public float attackDamage;
        public double moveSpeed;
        public final double aggroRange;
        public final int rewardCredits;
        public final long attackCooldownMs;
        public final double knockbackResist;

        public long lastHurtMs;
        public long lastAttackMs;
        public long lastLungeMs;
        public long lastRangedMs;
        public long lastSlamMs;
        public long slamChargeUntilMs;
        public boolean enraged;
        public int strafeDir;
        public long lastStrafeFlipMs;

        public String forcedTarget;
        public long forcedUntilMs;

        public ActiveGuardian(Entity entity, Anchor anchor, int maxHp, float attackDamage,
                              double moveSpeed, double aggroRange, int rewardCredits,
                              long attackCooldownMs, double knockbackResist) {
            this.entity = entity;
            this.anchor = anchor;
            this.maxHp = maxHp;
            this.hp = maxHp;
            this.attackDamage = attackDamage;
            this.moveSpeed = moveSpeed;
            this.aggroRange = aggroRange;
            this.rewardCredits = rewardCredits;
            this.attackCooldownMs = attackCooldownMs;
            this.knockbackResist = knockbackResist;
            this.strafeDir = 1;
        }
    }

    private final List<Anchor> anchors = new ArrayList<>();
    private final Map<Long, ActiveGuardian> active = new ConcurrentHashMap<>();
    private final Random rng = new Random();

    public void setAnchors(List<Anchor> list) {
        anchors.clear();
        anchors.addAll(list);
    }

    public boolean isGuardian(Entity e) {
        return e != null && active.containsKey(e.getId());
    }

    public Collection<ActiveGuardian> getActiveGuardians() {
        return active.values();
    }

    public void spawnForRaid(Level level, int playerCount) {
        clearAll();
        if (level == null || anchors.isEmpty()) return;
        int limit = playerCount <= 1 ? Math.min(7, anchors.size()) : anchors.size();
        int spawned = 0;
        for (Anchor a : anchors) {
            if ("HIGH".equalsIgnoreCase(a.tier)) {
                spawnOne(level, a);
                spawned++;
            }
        }
        for (Anchor a : anchors) {
            if (!"HIGH".equalsIgnoreCase(a.tier) && spawned < limit) {
                spawnOne(level, a);
                spawned++;
            }
        }
    }

    private void spawnOne(Level level, Anchor a) {
        int cx = ((int) Math.floor(a.x)) >> 4;
        int cz = ((int) Math.floor(a.z)) >> 4;
        level.loadChunk(cx, cz, true);
        FullChunk chunk = level.getChunk(cx, cz, true);
        if (chunk == null) return;

        CompoundTag nbt = new CompoundTag()
                .putList(new ListTag<DoubleTag>("Pos")
                        .add(new DoubleTag("", a.x + 0.5))
                        .add(new DoubleTag("", a.y))
                        .add(new DoubleTag("", a.z + 0.5)))
                .putList(new ListTag<DoubleTag>("Motion")
                        .add(new DoubleTag("", 0))
                        .add(new DoubleTag("", 0))
                        .add(new DoubleTag("", 0)))
                .putList(new ListTag<FloatTag>("Rotation")
                        .add(new FloatTag("", 0f))
                        .add(new FloatTag("", 0f)));

        Entity entity = Entity.createEntity("Creeper", chunk, nbt);
        if (entity == null) return;

        int maxHp;
        float dmg;
        double speed;
        double aggro;
        int reward;
        long cdMs;
        double kbResist;

        if ("HIGH".equalsIgnoreCase(a.tier)) {
            boolean isFinalBoss = a.name.contains("终极");
            maxHp = isFinalBoss ? 185 : 150;
            dmg = isFinalBoss ? 10.5f : 9.5f;
            speed = 0.40;
            aggro = 26.0;
            reward = isFinalBoss ? 1200 : 900;
            cdMs = 1000L;
            kbResist = 0.60;
        } else if ("MID".equalsIgnoreCase(a.tier)) {
            maxHp = 82;
            dmg = 7.0f;
            speed = 0.36;
            aggro = 22.0;
            reward = 450;
            cdMs = 1050L;
            kbResist = 0.35;
        } else {
            maxHp = 48;
            dmg = 5.0f;
            speed = 0.30;
            aggro = 18.0;
            reward = 220;
            cdMs = 1100L;
            kbResist = 0.15;
        }

        entity.setMaxHealth(maxHp);
        entity.setHealth(maxHp);
        entity.setNameTagVisible(true);
        entity.spawnToAll();

        ActiveGuardian g = new ActiveGuardian(entity, a, maxHp, dmg, speed, aggro, reward, cdMs, kbResist);
        updateNameTag(g);
        active.put(entity.getId(), g);
    }

    public void updateNameTag(ActiveGuardian g) {
        String prefix;
        if ("HIGH".equalsIgnoreCase(g.anchor.tier)) {
            prefix = g.enraged ? "§4§l[狂暴BOSS·" : "§6§l[BOSS·";
        } else if ("MID".equalsIgnoreCase(g.anchor.tier)) {
            prefix = "§c§l[精英·";
        } else {
            prefix = "§e[守卫·";
        }
        g.entity.setNameTag(prefix + g.anchor.name + "] §f" + Math.max(0, g.hp) + "/" + g.maxHp);
    }

    public void alertNearby(Vector3 center, Player target, double radius) {
        long until = System.currentTimeMillis() + 12000L;
        for (ActiveGuardian g : active.values()) {
            if (g.entity != null && !g.entity.closed && g.entity.distance(center) <= radius) {
                g.forcedTarget = target.getName();
                g.forcedUntilMs = until;
            }
        }
    }

    /** 玩家近战或飞刀攻击守卫 */
    public boolean handlePlayerHitGuardian(Player attacker, Entity target, float customDamage, RaidManager raid) {
        ActiveGuardian g = active.get(target.getId());
        if (g == null) return false;

        long now = System.currentTimeMillis();
        if (now - g.lastHurtMs < 280L) {
            return true;
        }
        g.lastHurtMs = now;

        int dmgInt = Math.max(1, Math.round(customDamage));
        g.hp -= dmgInt;
        g.forcedTarget = attacker.getName();
        g.forcedUntilMs = now + 12000L;
        alertNearby(target, attacker, 14.0);

        Level level = target.getLevel();
        level.addParticle(new CriticalParticle(target.add(0, 1.1, 0)));
        level.addSound(new PopSound(target, 0.85f), attacker);
        level.addSound(new AnvilFallSound(target, 1.4f), attacker);

        // 受击击退也走严格防穿墙检测！
        double kbFactor = 1.0 - g.knockbackResist;
        if (kbFactor > 0.05) {
            double dx = target.x - attacker.x;
            double dz = target.z - attacker.z;
            double len = Math.hypot(dx, dz);
            if (len > 0.01) {
                tryStepSafe(level, target, (dx / len) * 0.48 * kbFactor, (dz / len) * 0.48 * kbFactor, target.yaw);
            }
        }

        // BOSS 半血狂暴二阶段（已平衡削弱）
        if ("HIGH".equalsIgnoreCase(g.anchor.tier) && !g.enraged && g.hp > 0 && g.hp <= g.maxHp / 2) {
            g.enraged = true;
            int heal = (int) Math.round(g.maxHp * 0.10);
            g.hp = Math.min(g.maxHp, g.hp + heal);
            g.attackDamage = g.attackDamage * 1.18f;
            g.moveSpeed = g.moveSpeed * 1.15;
            level.addParticle(new ExplodeParticle(target.add(0, 1.2, 0)));
            level.addParticle(new FlameParticle(target.add(0, 1.0, 0)));
            level.addSound(new DoorCrashSound(target, 0.6f), attacker);
            level.addSound(new AnvilUseSound(target), attacker);
            attacker.sendMessage("§4§l[BOSS 狂暴] §c" + g.anchor.name + " §f进入二阶段！回复 +" + heal + " 生命，攻击略微提升！");
            attacker.sendPopup("§4§l[注意] BOSS 进入狂暴二阶段！");
        }

        if (g.hp <= 0) {
            active.remove(target.getId());
            level.addParticle(new ExplodeParticle(target.add(0, 1.0, 0)));
            level.addParticle(new FlameParticle(target.add(0, 1.0, 0)));
            level.addSound(new AnvilUseSound(target));
            target.close();

            raid.onGuardianKilled(attacker, g);
            int drops = "HIGH".equalsIgnoreCase(g.anchor.tier) ? 2 : 1;
            for (int i = 0; i < drops; i++) {
                LootCatalog.LootEntry bonus = LootCatalog.roll(g.anchor.tier, rng);
                StackLimiter.giveRespectingLimit(attacker, bonus.createItem(), 0);
                attacker.sendMessage("§a[击败强敌] §f击倒 §c" + g.anchor.name + "§f，获得战利品: " + bonus.displayName);
            }
        } else {
            g.entity.setHealth(Math.max(1, g.hp));
            updateNameTag(g);
            attacker.sendPopup("§c" + g.anchor.name + (g.enraged ? " §4[狂暴]" : "") + " §fHP: " + g.hp + "/" + g.maxHp);
        }
        return true;
    }

    /** 每 3 tick 驱动一次防穿墙平衡 AI */
    public void tickAI(Level level, List<Player> aliveTargets, RaidManager raid) {
        if (level == null || active.isEmpty()) return;
        long now = System.currentTimeMillis();

        Iterator<Map.Entry<Long, ActiveGuardian>> it = active.entrySet().iterator();
        while (it.hasNext()) {
            ActiveGuardian g = it.next().getValue();
            Entity e = g.entity;
            if (e == null || e.closed || !e.isAlive()) {
                it.remove();
                continue;
            }

            // 1. 索敌逻辑
            Player nearest = null;
            double bestDist = g.aggroRange;
            if (g.forcedTarget != null && now < g.forcedUntilMs) {
                for (Player p : aliveTargets) {
                    if (p != null && p.isOnline() && p.getName().equals(g.forcedTarget) && p.getLevel() == level) {
                        double d = e.distance(p);
                        if (d < g.aggroRange * 1.4) {
                            nearest = p;
                            bestDist = d;
                        }
                        break;
                    }
                }
            }
            if (nearest == null) {
                for (Player p : aliveTargets) {
                    if (p == null || !p.isOnline() || p.getLevel() != level) continue;
                    double d = e.distance(p);
                    if (d < bestDist) {
                        bestDist = d;
                        nearest = p;
                    }
                }
            }

            // 2. 处理 BOSS 蓄力震地 AOE（0.95 秒红字预警）
            if (g.slamChargeUntilMs > 0) {
                level.addParticle(new FlameParticle(e.add(0, 1.0, 0)));
                if (now >= g.slamChargeUntilMs) {
                    g.slamChargeUntilMs = 0;
                    executeBossGroundSlam(level, g, aliveTargets, raid);
                }
                continue;
            }

            double tx, ty, tz;
            if (nearest != null) {
                tx = nearest.x;
                ty = nearest.y;
                tz = nearest.z;
            } else {
                tx = g.anchor.x + 0.5;
                ty = g.anchor.y;
                tz = g.anchor.z + 0.5;
                if (e.distance(new Vector3(tx, ty, tz)) < 1.5) continue;
            }

            double dx = tx - e.x;
            double dy = ty - e.y;
            double dz = tz - e.z;
            double horiz = Math.hypot(dx, dz);
            double yaw = Math.toDegrees(Math.atan2(-dx, dz));
            e.setRotation(yaw, 0.0);

            if (nearest != null) {
                boolean hasLos = hasLineOfSight(level, e.add(0, 1.2, 0), nearest.add(0, 1.2, 0));

                // 3. BOSS 蓄力震地冲击波（距离 <= 4.5 格且有视线，冷却 10s / 狂暴 7.5s）
                long slamCd = g.enraged ? 7500L : 10000L;
                if ("HIGH".equalsIgnoreCase(g.anchor.tier) && hasLos && bestDist <= 4.5 && now - g.lastSlamMs >= slamCd) {
                    g.lastSlamMs = now;
                    g.slamChargeUntilMs = now + 950L;
                    level.addSound(new AnvilUseSound(e), nearest);
                    level.addParticle(new FlameParticle(e.add(0, 1.2, 0)));
                    nearest.sendPopup("§4§l[BOSS 蓄力] §c" + g.anchor.name + " 即将震地重砸，快后退躲避！");
                    continue;
                }

                // 4. 近战攻击（必须无墙阻挡且距离 <= 2.75 格）
                long atkCd = g.enraged ? (long) (g.attackCooldownMs * 0.85) : g.attackCooldownMs;
                if (bestDist <= 2.75 && Math.abs(dy) <= 2.4 && hasLos) {
                    if (now - g.lastAttackMs >= atkCd) {
                        g.lastAttackMs = now;
                        level.addSound(new DoorCrashSound(nearest, 0.85f), nearest);
                        level.addSound(new AnvilFallSound(nearest, 0.75f), nearest);
                        level.addParticle(new CriticalParticle(nearest.add(0, 1.1, 0)));
                        level.addParticle(new FlameParticle(nearest.add(0, 0.8, 0)));

                        if (horiz > 0.01) {
                            double kbPower = "HIGH".equalsIgnoreCase(g.anchor.tier) ? 0.68
                                    : ("MID".equalsIgnoreCase(g.anchor.tier) ? 0.55 : 0.45);
                            nearest.setMotion(new Vector3((dx / horiz) * kbPower, 0.35, (dz / horiz) * kbPower));
                        }
                        raid.applyGuardianDamageToPlayer(nearest, g);
                    }
                    applyStrafeStep(level, g, dx, dz, horiz, yaw, now, 0.22);
                    continue;
                }

                // 5. 防风筝远程迷雾震荡波（必须有直线视线，绝不穿墙打人！）
                long rangedCd = "HIGH".equalsIgnoreCase(g.anchor.tier) ? 5500L
                        : ("MID".equalsIgnoreCase(g.anchor.tier) ? 6000L : 6500L);
                if (hasLos && ((bestDist >= 6.5 && bestDist <= 14.0) || (Math.abs(dy) > 2.2 && bestDist <= 12.0))
                        && now - g.lastRangedMs >= rangedCd) {
                    g.lastRangedMs = now;
                    fireAntiKiteWave(level, g, nearest, dx, dz, horiz, raid);
                }

                // 6. 中危/BOSS 温和突进（仅在无墙直视时触发，且分步校验防穿墙）
                double curSpeed = g.moveSpeed;
                long lungeCd = g.enraged ? 5000L : 6500L;
                if (!"LOW".equalsIgnoreCase(g.anchor.tier) && hasLos && bestDist >= 4.5 && bestDist <= 9.5
                        && now - g.lastLungeMs >= lungeCd) {
                    g.lastLungeMs = now;
                    curSpeed = g.moveSpeed * 1.65;
                    level.addSound(new DoorCrashSound(e, 1.35f), nearest);
                    level.addParticle(new FlameParticle(e.add(0, 1.0, 0)));
                    nearest.sendPopup("§c[突进警告] §f" + g.anchor.name + " 正在加速扑来！");
                }

                if (horiz > 0.35) {
                    moveTowardWithStrafe(level, g, dx, dz, horiz, curSpeed, yaw, now, bestDist < 5.0 && hasLos);
                }
            } else if (horiz > 0.35) {
                moveTowardWithStrafe(level, g, dx, dz, horiz, g.moveSpeed * 0.75, yaw, now, false);
            }
        }
    }

    private void executeBossGroundSlam(Level level, ActiveGuardian g, List<Player> aliveTargets, RaidManager raid) {
        Entity e = g.entity;
        level.addParticle(new ExplodeParticle(e.add(0, 0.8, 0)));
        for (int deg = 0; deg < 360; deg += 45) {
            double rad = Math.toRadians(deg);
            level.addParticle(new FlameParticle(e.add(Math.cos(rad) * 2.5, 0.6, Math.sin(rad) * 2.5)));
        }
        level.addSound(new AnvilFallSound(e, 0.55f));
        level.addSound(new DoorCrashSound(e, 0.65f));

        float oldDmg = g.attackDamage;
        g.attackDamage = g.enraged ? 12.0f : 10.0f;
        for (Player p : aliveTargets) {
            if (p == null || !p.isOnline() || p.getLevel() != level) continue;
            double d = e.distance(p);
            if (d <= 5.0 && hasLineOfSight(level, e.add(0, 1.0, 0), p.add(0, 1.0, 0))) {
                double dx = p.x - e.x;
                double dz = p.z - e.z;
                double h = Math.max(0.01, Math.hypot(dx, dz));
                p.setMotion(new Vector3((dx / h) * 0.78, 0.46, (dz / h) * 0.78));
                p.addEffect(Effect.getEffect(Effect.SLOWNESS).setDuration(45).setAmplifier(0));
                p.sendPopup("§4§l[震地重砸] §c被 " + g.anchor.name + " 震飞！");
                raid.applyGuardianDamageToPlayer(p, g);
            }
        }
        g.attackDamage = oldDmg;
    }

    private void fireAntiKiteWave(Level level, ActiveGuardian g, Player target,
                                  double dx, double dz, double horiz, RaidManager raid) {
        Entity e = g.entity;
        for (int s = 1; s <= 5; s++) {
            double ratio = s / 5.0;
            level.addParticle(new FlameParticle(new Vector3(
                    e.x + dx * ratio,
                    e.y + 1.0 + (target.y - e.y) * ratio,
                    e.z + dz * ratio
            )));
        }
        level.addSound(new PopSound(target, 0.7f), target);
        level.addSound(new DoorCrashSound(target, 1.2f), target);

        float oldDmg = g.attackDamage;
        g.attackDamage = "HIGH".equalsIgnoreCase(g.anchor.tier) ? 6.0f
                : ("MID".equalsIgnoreCase(g.anchor.tier) ? 4.5f : 3.0f);
        if (horiz > 0.01) {
            target.setMotion(new Vector3((dx / horiz) * 0.35, 0.22, (dz / horiz) * 0.35));
        }
        target.sendPopup("§c[迷雾震荡波] §f" + g.anchor.name + " 远程击中了你！");
        raid.applyGuardianDamageToPlayer(target, g);
        g.attackDamage = oldDmg;
    }

    private void applyStrafeStep(Level level, ActiveGuardian g, double dx, double dz,
                                 double horiz, double yaw, long now, double speed) {
        if (now - g.lastStrafeFlipMs > 1500L) {
            g.lastStrafeFlipMs = now;
            g.strafeDir = rng.nextBoolean() ? 1 : -1;
        }
        if (horiz < 0.01) return;
        double sx = (-dz / horiz) * g.strafeDir * speed;
        double sz = (dx / horiz) * g.strafeDir * speed;
        tryStepSafe(level, g.entity, sx, sz, yaw);
    }

    private void moveTowardWithStrafe(Level level, ActiveGuardian g, double dx, double dz,
                                      double horiz, double speed, double yaw, long now, boolean strafe) {
        double fwdX = (dx / horiz) * speed;
        double fwdZ = (dz / horiz) * speed;
        if (strafe) {
            if (now - g.lastStrafeFlipMs > 1400L) {
                g.lastStrafeFlipMs = now;
                g.strafeDir = rng.nextBoolean() ? 1 : -1;
            }
            double side = speed * 0.35 * g.strafeDir;
            fwdX += (-dz / horiz) * side;
            fwdZ += (dx / horiz) * side;
        }
        // 大步幅拆成最多 0.35 格一小步，彻底杜绝跨格穿薄墙
        int subSteps = Math.max(1, (int) Math.ceil(Math.hypot(fwdX, fwdZ) / 0.32));
        double sx = fwdX / subSteps;
        double sz = fwdZ / subSteps;
        for (int i = 0; i < subSteps; i++) {
            if (!tryStepSafe(level, g.entity, sx, sz, yaw)) break;
        }
    }

    /** 严格防穿墙移动：检测脚部+头部四点碰撞箱；撞墙时自动尝试跨 1 格台阶或单轴贴墙滑行，绝不穿墙 */
    private boolean tryStepSafe(Level level, Entity e, double stepX, double stepZ, double yaw) {
        double curY = e.y;
        double nx = e.x + stepX;
        double nz = e.z + stepZ;

        // 1. 平地直行
        if (canStandAt(level, nx, curY, nz)) {
            double ny = applyGravityY(level, nx, curY, nz);
            e.teleport(new Location(nx, ny, nz, yaw, 0.0, level));
            return true;
        }
        // 2. 跨 1 格台阶
        if (canStandAt(level, nx, curY + 1.0, nz) && isGroundSolid(level, nx, curY + 1.0, nz)) {
            e.teleport(new Location(nx, curY + 1.0, nz, yaw, 0.0, level));
            return true;
        }
        // 3. 仅沿 X 轴贴墙滑行
        if (Math.abs(stepX) > 0.02 && canStandAt(level, nx, curY, e.z)) {
            double ny = applyGravityY(level, nx, curY, e.z);
            e.teleport(new Location(nx, ny, e.z, yaw, 0.0, level));
            return true;
        }
        // 4. 仅沿 Z 轴贴墙滑行
        if (Math.abs(stepZ) > 0.02 && canStandAt(level, e.x, curY, nz)) {
            double ny = applyGravityY(level, e.x, curY, nz);
            e.teleport(new Location(e.x, ny, nz, yaw, 0.0, level));
            return true;
        }
        return false;
    }

    /** 实体四点碰撞箱检测（半径 0.32，脚部 y 与头部 y+1 均不可有实心方块） */
    private static boolean canStandAt(Level level, double x, double y, double z) {
        double r = 0.32;
        int footY = (int) Math.floor(y);
        int headY = footY + 1;
        double[][] pts = {{x - r, z - r}, {x + r, z - r}, {x - r, z + r}, {x + r, z + r}};
        for (double[] pt : pts) {
            int bx = (int) Math.floor(pt[0]);
            int bz = (int) Math.floor(pt[1]);
            Block bFoot = level.getBlock(new Vector3(bx, footY, bz));
            Block bHead = level.getBlock(new Vector3(bx, headY, bz));
            if ((bFoot != null && bFoot.isSolid()) || (bHead != null && bHead.isSolid())) {
                return false;
            }
        }
        return true;
    }

    private static boolean isGroundSolid(Level level, double x, double y, double z) {
        Block below = level.getBlock(new Vector3(Math.floor(x), Math.floor(y) - 1, Math.floor(z)));
        return below != null && below.isSolid();
    }

    private static double applyGravityY(Level level, double x, double y, double z) {
        if (!isGroundSolid(level, x, y, z) && y > 64.0) {
            double dropY = Math.max(64.0, y - 0.8);
            if (canStandAt(level, x, dropY, z)) return dropY;
        }
        return y;
    }

    /** 直线视线遮挡检测（防止穿墙近战或穿墙发射远程冲击波） */
    public static boolean hasLineOfSight(Level level, Vector3 from, Vector3 to) {
        double dx = to.x - from.x;
        double dy = to.y - from.y;
        double dz = to.z - from.z;
        double dist = Math.sqrt(dx * dx + dy * dy + dz * dz);
        if (dist < 0.5) return true;
        int steps = (int) Math.ceil(dist / 0.6);
        for (int i = 1; i < steps; i++) {
            double t = (double) i / steps;
            int bx = (int) Math.floor(from.x + dx * t);
            int by = (int) Math.floor(from.y + dy * t);
            int bz = (int) Math.floor(from.z + dz * t);
            Block b = level.getBlock(new Vector3(bx, by, bz));
            if (b != null && b.isSolid()) {
                return false;
            }
        }
        return true;
    }

    public void clearAll() {
        for (ActiveGuardian g : active.values()) {
            if (g.entity != null && !g.entity.closed) {
                g.entity.close();
            }
        }
        active.clear();
    }
}
