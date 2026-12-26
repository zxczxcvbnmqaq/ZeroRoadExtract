# ZeroRoadExtract World Builder
# Copyright (c) 2026 ZeroRoadExtract Contributors
# Licensed under the Server Side Public License, Version 1 (SSPL-1.0). See LICENSE file in the project root.
#!/usr/bin/env python3
"""
ZeroRoadExtract v2.0 超级地图生成器（适配 LegacyNukkit / MCPE 0.14.3 + Java 26.3 互通）
- 安全区：停靠在零号公路荒野休息区的真实巨型改装房车（车厢内配齐 3 个分类商店箱：出售商店箱 / 官方商店箱 / 玩家黑市箱）
- 第一站副本《黄昏加油站与断桥遗迹》大幅扩建至 200x200：
  1) 西侧低危区：双色精细加油站 + 路边双坡木屋 + 荒野露营地
  2) 北侧中危区：大型废弃公路超市（含冷库/经理室）+ 废弃公路急救诊所
  3) 南侧中危区：双层工业维修车库（楼梯上二楼）+ 军事检查站沙袋碉堡
  4) 中央高危区：立体高架断桥 + 事故翻车 + 高耸铁桁架通讯信号塔 + 6个高危金库箱
  5) 3 个撤离点：西侧接应房车 / 东侧断桥信标 / 北侧直升机停机坪
  6) 26 个分级物资箱 + 10 个强化 AI 守卫巡逻点 + 16 盏波浪点亮路灯
"""
import gzip
import math
import os
import struct
import zlib
from collections import defaultdict

TAG_END = 0
TAG_BYTE = 1
TAG_SHORT = 2
TAG_INT = 3
TAG_LONG = 4
TAG_FLOAT = 5
TAG_DOUBLE = 6
TAG_BYTE_ARRAY = 7
TAG_STRING = 8
TAG_LIST = 9
TAG_COMPOUND = 10
TAG_INT_ARRAY = 11


def nbt_str(s: str) -> bytes:
    b = s.encode("utf-8")
    return struct.pack(">H", len(b)) + b


def write_tag(tag_type: int, name: str | None, value) -> bytes:
    out = bytearray()
    if name is not None:
        out.append(tag_type)
        out.extend(nbt_str(name))
    if tag_type == TAG_BYTE:
        out.extend(struct.pack(">b", value))
    elif tag_type == TAG_SHORT:
        out.extend(struct.pack(">h", value))
    elif tag_type == TAG_INT:
        out.extend(struct.pack(">i", value))
    elif tag_type == TAG_LONG:
        out.extend(struct.pack(">q", value))
    elif tag_type == TAG_FLOAT:
        out.extend(struct.pack(">f", value))
    elif tag_type == TAG_DOUBLE:
        out.extend(struct.pack(">d", value))
    elif tag_type == TAG_BYTE_ARRAY:
        out.extend(struct.pack(">i", len(value)))
        out.extend(value)
    elif tag_type == TAG_STRING:
        out.extend(nbt_str(value))
    elif tag_type == TAG_LIST:
        elem_type, elems = value
        out.append(elem_type)
        out.extend(struct.pack(">i", len(elems)))
        for e in elems:
            out.extend(write_tag(elem_type, None, e))
    elif tag_type == TAG_COMPOUND:
        for k, (t, v) in value.items():
            out.extend(write_tag(t, k, v))
        out.append(TAG_END)
    elif tag_type == TAG_INT_ARRAY:
        out.extend(struct.pack(">i", len(value)))
        for iv in value:
            out.extend(struct.pack(">i", iv))
    return bytes(out)


def hash_noise(x: int, z: int) -> float:
    n = (x * 374761393 + z * 668265263) ^ 0x5BF03635
    n = (n ^ (n >> 13)) * 1274126177
    return ((n ^ (n >> 16)) & 0xFFFF) / 65535.0


class WorldBuilder:
    def __init__(self):
        self.chunks = defaultdict(dict)
        self.tile_entities = defaultdict(list)

    def set_block(self, x: int, y: int, z: int, bid: int, meta: int = 0):
        if y < 0 or y >= 128:
            return
        if bid == 95:
            bid = 20
        cx, cz = x >> 4, z >> 4
        lx, lz = x & 15, z & 15
        if bid == 0:
            self.chunks[(cx, cz)].pop((lx, y, lz), None)
        else:
            self.chunks[(cx, cz)][(lx, y, lz)] = (bid & 0xFF, meta & 0x0F)

    def fill(self, x1: int, y1: int, z1: int, x2: int, y2: int, z2: int, bid: int, meta: int = 0):
        xa, xb = min(x1, x2), max(x1, x2)
        ya, yb = min(y1, y2), max(y1, y2)
        za, zb = min(z1, z2), max(z1, z2)
        for x in range(xa, xb + 1):
            for y in range(ya, yb + 1):
                for z in range(za, zb + 1):
                    self.set_block(x, y, z, bid, meta)

    def hollow_box(self, x1: int, y1: int, z1: int, x2: int, y2: int, z2: int, bid: int, meta: int = 0):
        xa, xb = min(x1, x2), max(x1, x2)
        ya, yb = min(y1, y2), max(y1, y2)
        za, zb = min(z1, z2), max(z1, z2)
        for x in range(xa, xb + 1):
            for y in range(ya, yb + 1):
                for z in range(za, zb + 1):
                    if x in (xa, xb) or y in (ya, yb) or z in (za, zb):
                        self.set_block(x, y, z, bid, meta)

    def add_wall_sign(self, x: int, y: int, z: int, facing_meta: int, lines: tuple[str, str, str, str]):
        self.set_block(x, y, z, 68, facing_meta)
        cx, cz = x >> 4, z >> 4
        self.tile_entities[(cx, cz)].append({
            "id": (TAG_STRING, "Sign"),
            "x": (TAG_INT, x),
            "y": (TAG_INT, y),
            "z": (TAG_INT, z),
            "Text1": (TAG_STRING, lines[0]),
            "Text2": (TAG_STRING, lines[1]),
            "Text3": (TAG_STRING, lines[2]),
            "Text4": (TAG_STRING, lines[3]),
        })

    def add_chest(self, x: int, y: int, z: int, facing_meta: int = 2):
        self.set_block(x, y, z, 54, facing_meta)
        cx, cz = x >> 4, z >> 4
        self.tile_entities[(cx, cz)].append({
            "id": (TAG_STRING, "Chest"),
            "x": (TAG_INT, x),
            "y": (TAG_INT, y),
            "z": (TAG_INT, z),
            "Items": (TAG_LIST, (TAG_COMPOUND, [])),
        })

    def build_pine_tree(self, x: int, y: int, z: int, height: int = 7):
        for dy in range(height):
            self.set_block(x, y + dy, z, 17, 1)
        layers = [(2, 2), (3, 2), (4, 1), (5, 2), (6, 1), (7, 0)]
        for offset, rad in layers:
            ly = y + height - 5 + offset
            if ly <= y + 1:
                continue
            for dx in range(-rad, rad + 1):
                for dz in range(-rad, rad + 1):
                    if rad == 2 and abs(dx) == 2 and abs(dz) == 2:
                        continue
                    if dx == 0 and dz == 0 and ly < y + height:
                        continue
                    self.set_block(x + dx, ly, z + dz, 18, 1)

    def build_boulder(self, x: int, y: int, z: int):
        self.fill(x - 1, y, z - 1, x + 1, y, z + 1, 4, 0)
        self.set_block(x, y + 1, z, 1, 0)
        self.set_block(x + 1, y + 1, z, 4, 0)
        self.set_block(x - 1, y, z - 1, 48, 0)

    def build_lamp(self, x: int, y: int, z: int, height: int = 5):
        self.set_block(x, y, z, 98, 0)
        for dy in range(1, height):
            self.set_block(x, y + dy, z, 85, 0)
        self.set_block(x, y + height, z, 89, 0)
        self.set_block(x, y + height + 1, z, 44, 0)

    def ensure_chunk_padding(self, center_x: int, center_z: int, radius_chunks: int = 4):
        ccx, ccz = center_x >> 4, center_z >> 4
        for dx in range(-radius_chunks, radius_chunks + 1):
            for dz in range(-radius_chunks, radius_chunks + 1):
                _ = self.chunks[(ccx + dx, ccz + dz)]

    def export_mcregion(self, world_dir: str, level_name: str, spawn_xyz: tuple[int, int, int]):
        region_dir = os.path.join(world_dir, "region")
        os.makedirs(region_dir, exist_ok=True)
        for fn in os.listdir(region_dir):
            if fn.endswith(".mcr") or fn.endswith(".mca"):
                os.remove(os.path.join(region_dir, fn))

        regions = defaultdict(dict)
        total_blocks = 0
        for (cx, cz), bmap in self.chunks.items():
            total_blocks += len(bmap)
            blocks = bytearray(32768)
            data = bytearray(16384)
            sky_light = bytearray([0xFF] * 16384)
            block_light = bytearray(16384)
            height_map = bytearray(256)

            for (lx, y, lz), (bid, meta) in bmap.items():
                idx = (lx << 11) | (lz << 7) | y
                blocks[idx] = bid
                nidx = idx >> 1
                if idx & 1:
                    data[nidx] = (data[nidx] & 0x0F) | ((meta & 0x0F) << 4)
                else:
                    data[nidx] = (data[nidx] & 0xF0) | (meta & 0x0F)
                if bid in (50, 89, 91, 169, 138, 124, 51):
                    if idx & 1:
                        block_light[nidx] = (block_light[nidx] & 0x0F) | 0xF0
                    else:
                        block_light[nidx] = (block_light[nidx] & 0xF0) | 0x0F
                h_idx = (lz << 4) | lx
                if y + 1 > height_map[h_idx]:
                    height_map[h_idx] = min(255, y + 1)

            te_list = self.tile_entities.get((cx, cz), [])
            level_compound = {
                "xPos": (TAG_INT, cx),
                "zPos": (TAG_INT, cz),
                "LastUpdate": (TAG_LONG, 0),
                "TerrainPopulated": (TAG_BYTE, 1),
                "Blocks": (TAG_BYTE_ARRAY, bytes(blocks)),
                "Data": (TAG_BYTE_ARRAY, bytes(data)),
                "SkyLight": (TAG_BYTE_ARRAY, bytes(sky_light)),
                "BlockLight": (TAG_BYTE_ARRAY, bytes(block_light)),
                "HeightMap": (TAG_BYTE_ARRAY, bytes(height_map)),
                "Entities": (TAG_LIST, (TAG_COMPOUND, [])),
                "TileEntities": (TAG_LIST, (TAG_COMPOUND, te_list)),
            }
            root = {"Level": (TAG_COMPOUND, level_compound)}
            raw_nbt = write_tag(TAG_COMPOUND, "", root)
            compressed = zlib.compress(raw_nbt, level=6)
            rx, rz = cx >> 5, cz >> 5
            regions[(rx, rz)][(cx & 31, cz & 31)] = compressed

        for (rx, rz), cmap in regions.items():
            rpath = os.path.join(region_dir, f"r.{rx}.{rz}.mcr")
            locations = bytearray(4096)
            timestamps = bytearray(4096)
            body = bytearray()
            sector_offset = 2
            for (lx, lz), cbytes in cmap.items():
                payload = struct.pack(">IB", len(cbytes) + 1, 2) + cbytes
                sectors = (len(payload) + 4095) // 4096
                padded = payload + bytes(sectors * 4096 - len(payload))
                body.extend(padded)
                hdr_idx = 4 * ((lx & 31) + (lz & 31) * 32)
                val = (sector_offset << 8) | (sectors & 0xFF)
                struct.pack_into(">I", locations, hdr_idx, val)
                sector_offset += sectors
            with open(rpath, "wb") as f:
                f.write(locations)
                f.write(timestamps)
                f.write(body)

        sx, sy, sz = spawn_xyz
        level_dat_root = {
            "Data": (TAG_COMPOUND, {
                "LevelName": (TAG_STRING, level_name),
                "version": (TAG_INT, 19132),
                "initialized": (TAG_BYTE, 1),
                "GameType": (TAG_INT, 2),
                "Difficulty": (TAG_INT, 2),
                "SpawnX": (TAG_INT, sx),
                "SpawnY": (TAG_INT, sy),
                "SpawnZ": (TAG_INT, sz),
                "Time": (TAG_LONG, 12500),
                "DayTime": (TAG_LONG, 12500),
                "RandomSeed": (TAG_LONG, 20750000),
                "generatorName": (TAG_STRING, "flat"),
                "generatorOptions": (TAG_STRING, "2;0;1"),
                "raining": (TAG_BYTE, 0),
                "rainTime": (TAG_INT, 999999),
                "thundering": (TAG_BYTE, 0),
                "thunderTime": (TAG_INT, 999999),
            })
        }
        ldat_bytes = write_tag(TAG_COMPOUND, "", level_dat_root)
        with gzip.open(os.path.join(world_dir, "level.dat"), "wb") as f:
            f.write(ldat_bytes)
        print(f"Exported McRegion world '{level_name}' -> {world_dir} ({len(self.chunks)} chunks, {total_blocks} blocks)")


def build_rv_safe_camp(wb: WorldBuilder, cx: int = 32, y: int = 64, cz: int = 32):
    """真正的巨型改装房车安全区（内置 3 个分类商店箱：出售商店箱 / 官方商店箱 / 玩家黑市箱）"""
    half = 26
    wb.ensure_chunk_padding(cx, cz, 3)

    for dx in range(-half, half + 1):
        for dz in range(-half, half + 1):
            x, z = cx + dx, cz + dz
            wb.set_block(x, y - 2, z, 7, 0)
            wb.set_block(x, y - 1, z, 1, 0)
            n = hash_noise(x, z)
            if -14 <= dz <= -7:
                if dz == -10 and (x % 6) < 3:
                    wb.set_block(x, y, z, 35, 4)
                elif dz in (-14, -7):
                    wb.set_block(x, y, z, 43, 0)
                else:
                    wb.set_block(x, y, z, 35, 7)
            elif -6 <= dz <= 10 and -14 <= dx <= 14:
                wb.set_block(x, y, z, 13 if n > 0.35 else 4, 0)
            else:
                wb.set_block(x, y, z, 2 if n < 0.7 else 3, 0)

    for d in range(-half, half + 1):
        for dy in range(1, 5):
            bid = 85 if dy == 1 else 20
            wb.set_block(cx + d, y + dy, cz - half, bid, 0)
            wb.set_block(cx + d, y + dy, cz + half, bid, 0)
            wb.set_block(cx - half, y + dy, cz + d, bid, 0)
            wb.set_block(cx + half, y + dy, cz + d, bid, 0)

    for dx in range(-half + 2, half - 1):
        wb.set_block(cx + dx, y + 1, cz - 15, 101 if dx % 2 == 1 else 85, 0)

    rx, rz = cx, cz - 2
    for wx in (rx - 7, rx - 4, rx + 5):
        for wz in (rz - 3, rz + 3):
            wb.fill(wx - 1, y + 1, wz, wx, y + 2, wz, 35, 15)
            wb.set_block(wx, y + 1, wz, 44, 0)

    wb.fill(rx - 9, y + 1, rz - 2, rx + 8, y + 1, rz + 2, 42, 0)
    wb.fill(rx - 10, y + 1, rz - 2, rx - 10, y + 1, rz + 2, 98, 0)
    wb.fill(rx + 9, y + 1, rz - 2, rx + 9, y + 1, rz + 2, 98, 0)
    wb.fill(rx - 10, y + 2, rz - 1, rx - 10, y + 3, rz + 1, 35, 15)
    wb.set_block(rx - 10, y + 2, rz, 42, 0)

    wb.fill(rx - 9, y + 2, rz - 3, rx + 6, y + 2, rz + 3, 5, 1)
    wb.fill(rx + 7, y + 2, rz - 2, rx + 8, y + 2, rz + 2, 35, 7)

    for x in range(rx - 9, rx + 6):
        wb.set_block(x, y + 2, rz - 3, 35, 7)
        wb.set_block(x, y + 2, rz + 3, 35, 7)
        wb.set_block(x, y + 3, rz - 3, 35, 14)
        wb.set_block(x, y + 3, rz + 3, 35, 14)
        is_win = x in (rx - 7, rx - 6, rx - 3, rx - 2, rx + 1, rx + 2, rx + 4)
        wb.set_block(x, y + 4, rz - 3, 20 if is_win else 155, 0)
        wb.set_block(x, y + 4, rz + 3, 20 if is_win else 155, 0)
        wb.set_block(x, y + 5, rz - 3, 155, 0)
        wb.set_block(x, y + 5, rz + 3, 155, 0)

    wb.fill(rx - 9, y + 3, rz - 2, rx - 9, y + 5, rz + 2, 155, 0)
    wb.set_block(rx - 9, y + 3, rz - 2, 35, 14)
    wb.set_block(rx - 9, y + 3, rz + 2, 35, 14)
    wb.fill(rx - 9, y + 4, rz - 1, rx - 9, y + 4, rz + 1, 20, 0)

    wb.fill(rx + 6, y + 3, rz - 3, rx + 8, y + 3, rz + 3, 35, 14)
    wb.fill(rx + 6, y + 4, rz - 2, rx + 6, y + 5, rz + 2, 20, 0)
    wb.set_block(rx + 6, y + 4, rz - 3, 155, 0)
    wb.set_block(rx + 6, y + 4, rz + 3, 155, 0)
    wb.set_block(rx + 6, y + 5, rz - 3, 155, 0)
    wb.set_block(rx + 6, y + 5, rz + 3, 155, 0)
    wb.set_block(rx + 9, y + 2, rz - 2, 89, 0)
    wb.set_block(rx + 9, y + 2, rz + 2, 89, 0)
    wb.fill(rx + 9, y + 2, rz - 1, rx + 9, y + 2, rz + 1, 101, 0)

    wb.fill(rx - 9, y + 6, rz - 3, rx + 6, y + 6, rz + 3, 44, 7)
    wb.fill(rx - 7, y + 7, rz - 2, rx - 2, y + 7, rz + 2, 35, 11)
    wb.fill(rx + 1, y + 7, rz - 2, rx + 4, y + 7, rz + 2, 85, 0)
    wb.fill(rx + 2, y + 7, rz - 1, rx + 3, y + 7, rz + 1, 5, 0)
    wb.set_block(rx + 6, y + 6, rz - 1, 89, 0)
    wb.set_block(rx + 6, y + 6, rz + 1, 89, 0)

    wb.fill(rx - 8, y + 3, rz - 2, rx + 5, y + 5, rz + 2, 0, 0)
    wb.fill(rx - 1, y + 3, rz + 3, rx + 1, y + 4, rz + 3, 0, 0)
    wb.fill(rx - 1, y + 1, rz + 4, rx + 1, y + 1, rz + 4, 44, 0)
    wb.fill(rx - 1, y + 2, rz + 3, rx + 1, y + 2, rz + 3, 44, 0)

    for lx in (rx - 6, rx - 2, rx + 2):
        wb.set_block(lx, y + 5, rz, 89, 0)
    wb.set_block(rx + 4, y + 3, rz - 1, 53, 0)
    wb.set_block(rx + 4, y + 3, rz + 1, 53, 0)
    wb.fill(rx + 5, y + 3, rz - 2, rx + 5, y + 3, rz + 2, 98, 0)
    wb.set_block(rx + 5, y + 4, rz - 1, 101, 0)
    wb.fill(rx - 8, y + 3, rz - 2, rx - 6, y + 3, rz - 1, 35, 14)
    wb.set_block(rx - 8, y + 3, rz - 2, 35, 0)
    wb.fill(rx - 8, y + 3, rz + 2, rx - 7, y + 4, rz + 2, 47, 0)
    wb.set_block(rx - 5, y + 3, rz - 2, 58, 0)

    # 房车内三大分类实体商店箱：出售商店箱 + 官方商店箱 + 玩家黑市箱
    sell_chest_pos = {"x": rx - 3, "y": y + 3, "z": rz - 2}
    shop_chest_pos = {"x": rx - 1, "y": y + 3, "z": rz - 2}
    market_chest_pos = {"x": rx + 1, "y": y + 3, "z": rz - 2}
    wb.add_chest(sell_chest_pos["x"], sell_chest_pos["y"], sell_chest_pos["z"], 3)
    wb.add_chest(shop_chest_pos["x"], shop_chest_pos["y"], shop_chest_pos["z"], 3)
    wb.add_chest(market_chest_pos["x"], market_chest_pos["y"], market_chest_pos["z"], 3)
    wb.add_wall_sign(rx - 3, y + 4, rz - 2, 3, ("§a§l[出售商店箱]", "§f分类回收战利品", "§7按品质/一键变现", "§e点击打开GUI"))
    wb.add_wall_sign(rx - 1, y + 4, rz - 2, 3, ("§b§l[官方商店箱]", "§f武器/护甲/药品", "§7单件购买/升套装", "§e点击打开GUI"))
    wb.add_wall_sign(rx + 1, y + 4, rz - 2, 3, ("§6§l[玩家黑市箱]", "§f玩家自由交易", "§7挂单/捡漏/下架", "§e点击打开GUI"))

    for x in range(rx - 6, rx + 5):
        wb.fill(x, y + 5, rz + 4, x, y + 5, rz + 8, 35, 14 if (x % 2 == 0) else 0)
    for px in (rx - 6, rx + 4):
        wb.fill(px, y + 1, rz + 8, px, y + 4, rz + 8, 85, 0)
    wb.fill(rx - 1, y, rz + 10, rx + 1, y, rz + 12, 44, 0)
    wb.set_block(rx, y, rz + 11, 87, 0)
    wb.set_block(rx, y + 1, rz + 11, 51, 0)
    wb.fill(rx - 4, y + 1, rz + 11, rx - 3, y + 1, rz + 11, 53, 0)
    wb.fill(rx + 3, y + 1, rz + 11, rx + 4, y + 1, rz + 11, 53, 1)

    signs_cfg = {}
    sign_defs = [
        ("start",  rx - 6, y + 3, rz + 4, ("§a§l[出发行动]", "§f200x200大副本", "§7单人/合作", "§e点击发车")),
        ("sell",   rx - 5, y + 3, rz + 4, ("§a§l[出售商店]", "§f打开出售GUI", "§7分类/一键回收", "§e点击打开")),
        ("shop",   rx - 4, y + 3, rz + 4, ("§b§l[官方商店]", "§f打开官方GUI", "§7武器护甲药品", "§e点击打开")),
        ("market", rx - 3, y + 3, rz + 4, ("§6§l[玩家黑市]", "§f打开黑市GUI", "§7全服玩家交易", "§e点击打开")),
        ("radio",  rx + 3, y + 3, rz + 4, ("§d§l[记忆电台]", "§f8盘独立磁带", "§7逐盏点灯演出", "§e点击播放")),
        ("stats",  rx + 4, y + 3, rz + 4, ("§f§l[旅人档案]", "§f资产与称号", "§7撤离与救人", "§e点击查看")),
    ]
    for stype, sx, sy, sz, lines in sign_defs:
        wb.add_wall_sign(sx, sy, sz, 3, lines)
        signs_cfg[stype] = {"x": sx, "y": sy, "z": sz}

    camp_lamps = [(rx - 9, y + 5, rz + 8), (rx + 7, y + 5, rz + 8), (rx - 9, y + 5, rz - 6), (rx + 7, y + 5, rz - 6)]
    for lx, ly, lz in camp_lamps:
        wb.build_lamp(lx, y + 1, lz, height=4)

    for tx, tz, h in [
        (cx - 18, cz + 14, 7), (cx - 12, cz + 18, 6), (cx + 15, cz + 15, 7), (cx + 20, cz + 8, 6),
        (cx - 20, cz - 19, 7), (cx - 8, cz - 20, 6), (cx + 10, cz - 20, 7), (cx + 20, cz - 18, 6),
    ]:
        wb.build_pine_tree(tx, y + 1, tz, height=h)
    wb.build_boulder(cx - 15, y + 1, cz + 6)
    wb.build_boulder(cx + 14, y + 1, cz + 10)

    return {
        "camp_spawn": {"x": rx + 0.5, "y": y + 1.0, "z": rz + 7.5, "yaw": 180.0, "pitch": 0.0},
        "signs": signs_cfg,
        "sell_chest": sell_chest_pos,
        "shop_chest": shop_chest_pos,
        "market_chest": market_chest_pos,
        "camp_lamps": camp_lamps,
        "npc": {"x": rx + 3.5, "y": y + 1.0, "z": rz + 9.5},
    }


def build_vehicle(wb: WorldBuilder, x: int, y: int, z: int, color_meta: int = 14, truck: bool = False):
    length = 3 if truck else 2
    for dx in (-length, length):
        for dz in (-1, 1):
            wb.set_block(x + dx, y, z + dz, 35, 15)
    wb.fill(x - length, y, z, x + length, y, z, 44, 0)
    wb.fill(x - length, y + 1, z - 1, x + length, y + 1, z + 1, 35, color_meta)
    if truck:
        wb.fill(x - length, y + 2, z - 1, x, y + 3, z + 1, 155, 0)
        wb.fill(x + 1, y + 2, z - 1, x + 2, y + 2, z + 1, 20, 0)
        wb.fill(x + 1, y + 3, z - 1, x + 2, y + 3, z + 1, 35, color_meta)
    else:
        wb.fill(x - 1, y + 2, z - 1, x + 1, y + 2, z + 1, 20, 0)
        wb.fill(x - 1, y + 2, z, x + 1, y + 2, z, 35, color_meta)
    wb.set_block(x + length, y + 1, z - 1, 89, 0)
    wb.set_block(x + length, y + 1, z + 1, 89, 0)


def build_mini_extract_rv(wb: WorldBuilder, x: int, y: int, z: int):
    for dx in (-3, 3):
        for dz in (-2, 2):
            wb.set_block(x + dx, y, z + dz, 35, 15)
    wb.fill(x - 4, y + 1, z - 2, x + 4, y + 1, z + 2, 35, 11)
    wb.fill(x - 4, y + 2, z - 2, x + 3, y + 3, z + 2, 155, 0)
    wb.fill(x - 3, y + 2, z - 1, x + 2, y + 3, z + 1, 0, 0)
    wb.fill(x - 2, y + 2, z - 2, x + 1, y + 2, z - 2, 20, 0)
    wb.fill(x - 2, y + 2, z + 2, x + 1, y + 2, z + 2, 20, 0)
    wb.fill(x - 4, y + 4, z - 2, x + 3, y + 4, z + 2, 44, 0)
    wb.set_block(x + 4, y + 1, z - 1, 89, 0)
    wb.set_block(x + 4, y + 1, z + 1, 89, 0)


def build_highway_dungeon_large(wb: WorldBuilder, cx: int = 256, y: int = 64, cz: int = 256):
    """200x200 扩展版高细节搜打撤大副本《黄昏加油站与断桥遗迹》"""
    half = 96  # 193x193 实际可探索区域，近 3 倍旧图面积！
    wb.ensure_chunk_padding(cx, cz, 7)

    # 1. 大尺度地表与十字公路网（东西主干道 + 南北支路）
    for dx in range(-half, half + 1):
        for dz in range(-half, half + 1):
            x, z = cx + dx, cz + dz
            wb.set_block(x, y - 2, z, 7, 0)
            wb.set_block(x, y - 1, z, 1, 0)
            n = hash_noise(x, z)
            on_ew = abs(dz) <= 7
            on_ns = abs(dx) <= 5 and abs(dz) > 7
            if on_ew:
                if dz == 0 and (x % 6) < 3:
                    wb.set_block(x, y, z, 35, 4)
                elif abs(dz) == 7:
                    wb.set_block(x, y, z, 43, 0)
                else:
                    wb.set_block(x, y, z, 4 if n > 0.86 else (13 if n < 0.08 else 35), 0 if (n > 0.86 or n < 0.08) else 7)
            elif on_ns:
                if dx == 0 and (z % 6) < 3:
                    wb.set_block(x, y, z, 35, 0)
                elif abs(dx) == 5:
                    wb.set_block(x, y, z, 43, 0)
                else:
                    wb.set_block(x, y, z, 4 if n > 0.85 else 35, 0 if n > 0.85 else 7)
            else:
                if n < 0.56:
                    wb.set_block(x, y, z, 2, 0)
                elif n < 0.83:
                    wb.set_block(x, y, z, 3, 0)
                else:
                    wb.set_block(x, y, z, 13, 0)

    # 破损公路护栏
    for dx in range(-half + 5, half - 4):
        if abs(dx) < 16 or (dx % 13) in (0, 1, 2):
            continue
        wb.set_block(cx + dx, y + 1, cz - 8, 101 if dx % 2 == 0 else 85, 0)
        wb.set_block(cx + dx, y + 1, cz + 8, 101 if dx % 2 == 0 else 85, 0)

    # 外围封闭高墙
    for d in range(-half, half + 1):
        for dy in range(1, 13):
            bid = (48 if (d + dy) % 7 == 0 else 98) if dy <= 4 else 20
            wb.set_block(cx + d, y + dy, cz - half, bid, 0)
            wb.set_block(cx + d, y + dy, cz + half, bid, 0)
            wb.set_block(cx - half, y + dy, cz + d, bid, 0)
            wb.set_block(cx + half, y + dy, cz + d, bid, 0)

    # 16 盏波浪点亮公路路灯
    highway_lamps = []
    for dx in range(-75, 76, 20):
        for dz in (-9, 9):
            wb.build_lamp(cx + dx, y + 1, cz + dz, height=5)
            highway_lamps.append((cx + dx, y + 6, cz + dz))

    chests = []

    def place_loot_chest(x: int, py: int, z: int, tier: str, label: str, facing: int = 2):
        wb.add_chest(x, py, z, facing)
        chests.append({"x": x, "y": py, "z": z, "tier": tier, "label": label})

    # === 区域 1：西侧精细化黄昏加油站 (cx - 52, cz - 32) [LOW] ===
    gx, gz = cx - 52, cz - 32
    wb.fill(gx - 11, y, gz - 8, gx + 11, y, gz + 8, 98, 0)
    wb.fill(gx + 2, y, gz + 1, gx + 4, y, gz + 2, 35, 15)
    for px in (gx - 10, gx + 10):
        for pz in (gz - 7, gz + 7):
            wb.fill(px, y + 1, pz, px, y + 7, pz, 155, 0)
            wb.set_block(px, y + 1, pz, 42, 0)
    wb.fill(gx - 11, y + 7, gz - 8, gx + 11, y + 7, gz + 8, 35, 14)
    wb.fill(gx - 10, y + 8, gz - 7, gx + 10, y + 8, gz + 7, 155, 0)
    wb.fill(gx - 6, y + 7, gz + 8, gx + 6, y + 7, gz + 8, 89, 0)
    wb.hollow_box(gx - 10, y + 1, gz - 7, gx - 1, y + 6, gz + 1, 45, 0)
    wb.fill(gx - 6, y + 1, gz + 1, gx - 4, y + 3, gz + 1, 0, 0)
    wb.fill(gx - 9, y + 2, gz + 1, gx - 7, y + 4, gz + 1, 20, 0)
    wb.fill(gx - 3, y + 2, gz + 1, gx - 2, y + 4, gz + 1, 20, 0)
    wb.fill(gx - 9, y + 1, gz - 2, gx - 4, y + 1, gz - 2, 5, 1)
    wb.fill(gx - 2, y + 1, gz - 6, gx - 2, y + 3, gz - 3, 47, 0)
    wb.set_block(gx - 5, y + 5, gz - 3, 89, 0)
    for ox in (3, 7):
        wb.fill(gx + ox - 1, y + 1, gz - 4, gx + ox + 1, y + 1, gz + 2, 44, 0)
        wb.fill(gx + ox, y + 1, gz - 2, gx + ox, y + 2, gz - 2, 35, 14 if ox == 3 else 11)
        wb.set_block(gx + ox, y + 3, gz - 2, 89, 0)
    place_loot_chest(gx - 8, y + 1, gz - 5, "LOW", "加油站收银台")
    place_loot_chest(gx - 3, y + 1, gz - 5, "LOW", "加油站后仓")
    place_loot_chest(gx + 7, y + 1, gz + 4, "LOW", "加油岛工具箱")

    # 公路上 6 台废弃车辆
    build_vehicle(wb, cx - 56, y + 1, cz - 3, 14, truck=False)
    place_loot_chest(cx - 59, y + 1, cz - 3, "LOW", "红轿车后备箱")
    build_vehicle(wb, cx - 32, y + 1, cz + 3, 4, truck=True)
    place_loot_chest(cx - 36, y + 1, cz + 3, "LOW", "黄货车尾箱")
    build_vehicle(wb, cx + 36, y + 1, cz - 3, 11, truck=True)
    place_loot_chest(cx + 32, y + 1, cz - 3, "LOW", "蓝厢货车补给")
    build_vehicle(wb, cx + 60, y + 1, cz + 3, 0, truck=False)
    place_loot_chest(cx + 57, y + 1, cz + 3, "LOW", "白轿车后备箱")

    # === 区域 2：东侧双坡屋顶废弃木屋 + 露营地 (cx + 56, cz - 36) [LOW] ===
    hx, hz = cx + 56, cz - 36
    wb.fill(hx - 6, y, hz - 6, hx + 6, y, hz + 6, 4, 0)
    wb.hollow_box(hx - 5, y + 1, hz - 5, hx + 5, y + 5, hz + 5, 5, 1)
    for px in (hx - 5, hx + 5):
        for pz in (hz - 5, hz + 5):
            wb.fill(px, y + 1, pz, px, y + 5, pz, 17, 1)
    for step in range(4):
        wb.fill(hx - 6 + step, y + 5 + step, hz - 6, hx + 6 - step, y + 5 + step, hz + 6, 44, 2)
    wb.fill(hx - 1, y + 1, hz + 5, hx + 1, y + 3, hz + 5, 0, 0)
    wb.set_block(hx, y + 4, hz, 89, 0)
    place_loot_chest(hx - 3, y + 1, hz - 3, "LOW", "路边木屋旧箱")
    place_loot_chest(hx + 3, y + 1, hz - 3, "LOW", "木屋阁楼杂物")
    # 路边露营帐篷
    wb.fill(hx - 14, y + 1, hz + 2, hx - 10, y + 3, hz + 6, 35, 13)
    wb.fill(hx - 13, y + 1, hz + 3, hx - 11, y + 2, hz + 6, 0, 0)
    place_loot_chest(hx - 12, y + 1, hz + 3, "LOW", "荒野帐篷背包")

    # === 区域 3：北侧大型废弃公路超市 (cx - 24, cz - 54) [MID] ===
    mx, mz = cx - 24, cz - 54
    wb.fill(mx - 13, y, mz - 8, mx + 13, y, mz + 8, 98, 0)
    wb.hollow_box(mx - 13, y + 1, mz - 8, mx + 13, y + 7, mz + 8, 155, 0)
    wb.fill(mx - 13, y + 6, mz + 9, mx + 13, y + 7, mz + 9, 35, 3)
    wb.fill(mx - 7, y + 6, mz + 9, mx + 7, y + 6, mz + 9, 89, 0)
    wb.fill(mx - 3, y + 1, mz + 8, mx + 3, y + 4, mz + 8, 0, 0)
    wb.fill(mx - 11, y + 2, mz + 8, mx - 5, y + 4, mz + 8, 20, 0)
    wb.fill(mx + 5, y + 2, mz + 8, mx + 11, y + 4, mz + 8, 20, 0)
    for sx, col in [(-8, 14), (0, 4), (8, 5)]:
        wb.fill(mx + sx, y + 1, mz - 3, mx + sx, y + 3, mz + 3, 47, 0)
        wb.set_block(mx + sx, y + 4, mz, 35, col)
    wb.fill(mx - 12, y + 1, mz - 4, mx - 4, y + 5, mz - 4, 79, 0)
    wb.fill(mx - 9, y + 1, mz - 4, mx - 7, y + 3, mz - 4, 0, 0)
    wb.set_block(mx - 6, y + 6, mz, 89, 0)
    wb.set_block(mx + 6, y + 6, mz, 89, 0)
    place_loot_chest(mx - 11, y + 1, mz - 6, "MID", "超市冷链库")
    place_loot_chest(mx, y + 1, mz - 6, "MID", "超市经理室")
    place_loot_chest(mx + 11, y + 1, mz - 6, "MID", "超市储备柜")

    # === 区域 4：全新！东北废弃公路急救诊所 (cx + 28, cz - 54) [MID] ===
    dx, dz = cx + 28, cz - 54
    wb.fill(dx - 9, y, dz - 7, dx + 9, y, dz + 7, 155, 0)
    wb.hollow_box(dx - 9, y + 1, dz - 7, dx + 9, y + 6, dz + 7, 155, 0)
    # 醒目红十字医疗标志
    wb.fill(dx - 2, y + 4, dz + 8, dx + 2, y + 4, dz + 8, 35, 14)
    wb.fill(dx, y + 2, dz + 8, dx, y + 6, dz + 8, 35, 14)
    wb.fill(dx - 2, y + 1, dz + 7, dx + 2, y + 3, dz + 7, 0, 0)
    # 病房隔间与病床
    wb.fill(dx - 7, y + 1, dz - 4, dx - 5, y + 1, dz - 3, 35, 0)
    wb.fill(dx + 5, y + 1, dz - 4, dx + 7, y + 1, dz - 3, 35, 0)
    wb.set_block(dx, y + 5, dz, 89, 0)
    place_loot_chest(dx - 7, y + 1, dz - 5, "MID", "诊所急救药柜")
    place_loot_chest(dx + 7, y + 1, dz - 5, "MID", "诊所手术室补给")

    # === 区域 5：南侧双层工业维修车库 (cx - 26, cz + 48) [MID] ===
    rx, rz = cx - 26, cz + 48
    wb.fill(rx - 11, y, rz - 8, rx + 11, y, rz + 8, 4, 0)
    wb.hollow_box(rx - 11, y + 1, rz - 8, rx + 11, y + 8, rz + 8, 98, 0)
    wb.fill(rx - 11, y + 4, rz - 8, rx + 11, y + 4, rz - 8, 45, 0)
    wb.fill(rx - 11, y + 4, rz + 8, rx + 11, y + 4, rz + 8, 45, 0)
    wb.fill(rx - 4, y + 1, rz - 8, rx + 4, y + 5, rz - 8, 0, 0)
    wb.fill(rx - 4, y + 5, rz - 8, rx + 4, y + 5, rz - 8, 101, 0)
    build_vehicle(wb, rx - 3, y + 1, rz, 1, truck=False)
    wb.fill(rx - 10, y + 4, rz + 3, rx + 10, y + 4, rz + 7, 5, 1)
    wb.fill(rx - 10, y + 5, rz + 3, rx + 6, y + 5, rz + 3, 101, 0)
    for step in range(4):
        wb.fill(rx + 7, y + 1 + step, rz - 1 + step, rx + 9, y + 1 + step, rz - 1 + step, 67, 2)
    wb.set_block(rx - 5, y + 7, rz, 89, 0)
    wb.set_block(rx + 5, y + 7, rz, 89, 0)
    place_loot_chest(rx - 9, y + 1, rz + 6, "MID", "车库底层零件柜")
    place_loot_chest(rx, y + 5, rz + 6, "MID", "车库二楼军用箱")
    place_loot_chest(rx + 9, y + 5, rz + 6, "MID", "二楼维修台工具箱")

    # === 区域 6：全新！东南军事检查站与沙袋碉堡 (cx + 34, cz + 48) [MID/HIGH] ===
    bx, bz = cx + 34, cz + 48
    wb.fill(bx - 10, y, bz - 10, bx + 10, y, bz + 10, 4, 0)
    # 沙袋掩体环绕（砂岩 24）
    wb.hollow_box(bx - 10, y + 1, bz - 10, bx + 10, y + 2, bz + 10, 24, 0)
    wb.fill(bx - 3, y + 1, bz - 10, bx + 3, y + 2, bz - 10, 0, 0)
    wb.fill(bx - 10, y + 1, bz - 3, bx - 10, y + 2, bz + 3, 0, 0)
    # 岗哨瞭望碉堡
    wb.hollow_box(bx - 5, y + 1, bz - 5, bx + 5, y + 6, bz + 5, 98, 0)
    wb.fill(bx - 1, y + 1, bz - 5, bx + 1, y + 3, bz - 5, 0, 0)
    wb.fill(bx - 4, y + 3, bz - 5, bx - 3, y + 4, bz - 5, 101, 0)
    wb.fill(bx + 3, y + 3, bz - 5, bx + 4, y + 4, bz - 5, 101, 0)
    wb.set_block(bx, y + 5, bz, 89, 0)
    place_loot_chest(bx - 3, y + 1, bz + 3, "MID", "检查站军械库")
    place_loot_chest(bx + 3, y + 1, bz + 3, "HIGH", "碉堡指挥官密箱")

    # === 区域 7：中央宏伟立体高架断桥 + 桁架信号塔 (cx, cz) [HIGH] ===
    for px in (cx - 12, cx + 12):
        for pz in (cz - 12, cz + 12):
            wb.fill(px - 1, y + 1, pz - 1, px + 1, y + 6, pz + 1, 98, 0)
            wb.set_block(px, y + 7, pz, 89, 0)
    wb.fill(cx - 13, y + 1, cz - 13, cx + 13, y + 2, cz + 13, 98, 0)
    wb.fill(cx - 12, y + 2, cz - 12, cx + 12, y + 2, cz + 12, 4, 0)
    for d in range(-5, 6):
        wb.set_block(cx + d, y + 1, cz - 14, 44, 0)
        wb.set_block(cx + d, y + 2, cz - 13, 44, 0)
        wb.set_block(cx + d, y + 1, cz + 14, 44, 0)
        wb.set_block(cx + d, y + 2, cz + 13, 44, 0)
        wb.set_block(cx - 14, y + 1, cz + d, 44, 0)
        wb.set_block(cx - 13, y + 2, cz + d, 44, 0)
        wb.set_block(cx + 14, y + 1, cz + d, 44, 0)
        wb.set_block(cx + 13, y + 2, cz + d, 44, 0)
    # 立体铁桁架通讯信号塔
    wb.fill(cx - 2, y + 3, cz - 2, cx + 2, y + 3, cz + 2, 42, 0)
    for dy in range(4, 17):
        wb.set_block(cx, y + dy, cz, 42 if dy % 3 == 0 else 101, 0)
        if dy <= 12:
            for ox, oz in [(-1, -1), (1, -1), (-1, 1), (1, 1)]:
                wb.set_block(cx + ox, y + dy, cz + oz, 101, 0)
    wb.fill(cx - 1, y + 17, cz - 1, cx + 1, y + 17, cz + 1, 123, 0)
    wb.add_wall_sign(cx, y + 4, cz + 3, 3, ("§e§l[通讯信号塔]", "§f状态: §c未激活", "§7点击合作点亮", "§a撤离读秒减半!"))

    # 6 个核心高危金库箱
    for ox, oz, lbl in [
        (-9, -9, "核心金库·西北"), (9, -9, "核心金库·东北"),
        (-9, 9, "核心金库·西南"),  (9, 9, "核心金库·东南"),
        (0, -10, "断桥主控密箱"),  (0, 10, "信号塔机房金箱"),
    ]:
        place_loot_chest(cx + ox, y + 3, cz + oz, "HIGH", lbl)

    # === 3 个大地图撤离点 ===
    extract_points = [
        {"name": "西侧接应房车撤离点", "x": cx - 80, "y": y + 1, "z": cz, "radius": 5.0},
        {"name": "东侧断桥信标撤离点", "x": cx + 80, "y": y + 1, "z": cz, "radius": 5.0},
        {"name": "北侧停机坪撤离点",   "x": cx,      "y": y + 1, "z": cz - 80, "radius": 5.0},
    ]
    for ep in extract_points:
        ex, ez = ep["x"], ep["z"]
        wb.fill(ex - 4, y, ez - 4, ex + 4, y, ez + 4, 41, 0)
        wb.fill(ex - 3, y, ez - 3, ex + 3, y, ez + 3, 89, 0)
        for ox, oz in [(-4, -4), (4, -4), (-4, 4), (4, 4)]:
            wb.fill(ex + ox, y + 1, ez + oz, ex + ox, y + 5, ez + oz, 85, 0)
            wb.set_block(ex + ox, y + 6, ez + oz, 89, 0)
    build_mini_extract_rv(wb, cx - 80, y + 1, cz - 9)

    # 丰富的荒野松树林与巨石掩体
    for tx, tz, h in [
        (cx - 78, cz - 64, 8), (cx - 52, cz - 72, 7), (cx - 16, cz - 78, 7), (cx + 24, cz - 76, 8), (cx + 68, cz - 70, 7),
        (cx - 78, cz + 62, 8), (cx - 48, cz + 72, 7), (cx + 12, cz + 76, 7), (cx + 58, cz + 70, 8), (cx + 80, cz + 42, 6),
        (cx - 76, cz + 26, 6), (cx + 76, cz - 24, 6), (cx - 34, cz + 18, 6), (cx + 36, cz + 18, 6),
    ]:
        wb.build_pine_tree(tx, y + 1, tz, height=h)
    for bx, bz in [(cx - 22, cz + 20), (cx + 22, cz + 20), (cx - 22, cz - 20), (cx + 22, cz - 20), (cx - 64, cz + 38), (cx + 64, cz + 26)]:
        wb.build_boulder(bx, y + 1, bz)

    spawns = [
        {"x": cx - 78.5, "y": y + 1.0, "z": cz + 40.5},
        {"x": cx - 75.5, "y": y + 1.0, "z": cz + 43.5},
        {"x": cx - 72.5, "y": y + 1.0, "z": cz + 40.5},
        {"x": cx - 69.5, "y": y + 1.0, "z": cz + 43.5},
    ]
    # 10 个强化 AI 守卫巡逻锚点
    guardians = [
        {"name": "加油站游荡者",   "tier": "LOW",  "x": gx + 2, "y": y + 1, "z": gz + 5},
        {"name": "公路潜伏者",     "tier": "LOW",  "x": cx - 42, "y": y + 1, "z": cz + 4},
        {"name": "木屋巡逻兵",     "tier": "LOW",  "x": hx - 2, "y": y + 1, "z": hz + 9},
        {"name": "超市重装守卫",   "tier": "MID",  "x": mx,     "y": y + 1, "z": mz + 2},
        {"name": "诊所感染守卫",   "tier": "MID",  "x": dx,     "y": y + 1, "z": dz + 2},
        {"name": "车库扳手屠夫",   "tier": "MID",  "x": rx,     "y": y + 1, "z": rz - 2},
        {"name": "碉堡哨兵队长",   "tier": "MID",  "x": bx,     "y": y + 1, "z": bz - 4},
        {"name": "断桥精英·东",    "tier": "HIGH", "x": cx + 8, "y": y + 3, "z": cz},
        {"name": "断桥精英·西",    "tier": "HIGH", "x": cx - 8, "y": y + 3, "z": cz},
        {"name": "信号塔终极守卫", "tier": "HIGH", "x": cx,     "y": y + 3, "z": cz - 8},
    ]

    return {
        "spawns": spawns,
        "signal_tower": {"x": cx, "y": y + 4, "z": cz + 3, "lamp_x": cx, "lamp_y": y + 17, "lamp_z": cz},
        "extracts": extract_points,
        "chests": chests,
        "guardians": guardians,
        "highway_lamps": highway_lamps,
        "core_center": {"x": cx, "y": y + 3, "z": cz},
    }


def write_config_yml(path: str, camp: dict, dungeon: dict):
    os.makedirs(os.path.dirname(path), exist_ok=True)
    sp = camp["camp_spawn"]
    slc = camp["sell_chest"]
    sc = camp["shop_chest"]
    mc = camp["market_chest"]
    npc = camp["npc"]
    st = dungeon["signal_tower"]

    lines = [
        "# ZeroRoadExtract v2.0 自动生成的真实改装房车营地与 200x200 扩展副本配置",
        "world: zeroroad",
        "raid:",
        "  duration-seconds: 600",
        "  fog-start-remaining-seconds: 150",
        "  extract-seconds-base: 8",
        "  extract-seconds-powered: 4",
        "  downed-seconds: 25",
        "  revive-seconds: 3",
        "  safe-box-slots: 1",
        "camp:",
        f"  x: {sp['x']}",
        f"  y: {sp['y']}",
        f"  z: {sp['z']}",
        f"  yaw: {sp['yaw']}",
        f"  pitch: {sp['pitch']}",
        "sell-chest:",
        f"  x: {slc['x']}",
        f"  y: {slc['y']}",
        f"  z: {slc['z']}",
        "shop-chest:",
        f"  x: {sc['x']}",
        f"  y: {sc['y']}",
        f"  z: {sc['z']}",
        "market-chest:",
        f"  x: {mc['x']}",
        f"  y: {mc['y']}",
        f"  z: {mc['z']}",
        "npc:",
        f"  x: {npc['x']}",
        f"  y: {npc['y']}",
        f"  z: {npc['z']}",
        "signs:",
    ]
    for k, v in camp["signs"].items():
        lines += [f"  {k}:", f"    x: {v['x']}", f"    y: {v['y']}", f"    z: {v['z']}"]

    lines += [
        "signal-tower:",
        f"  x: {st['x']}",
        f"  y: {st['y']}",
        f"  z: {st['z']}",
        f"  lamp-x: {st['lamp_x']}",
        f"  lamp-y: {st['lamp_y']}",
        f"  lamp-z: {st['lamp_z']}",
        "camp-lamps:",
    ]
    for i, (lx, ly, lz) in enumerate(camp["camp_lamps"]):
        lines += [f"  l{i}:", f"    x: {lx}", f"    y: {ly}", f"    z: {lz}"]

    lines.append("highway-lamps:")
    for i, (lx, ly, lz) in enumerate(dungeon["highway_lamps"]):
        lines += [f"  h{i}:", f"    x: {lx}", f"    y: {ly}", f"    z: {lz}"]

    lines.append("spawns:")
    for i, s in enumerate(dungeon["spawns"]):
        lines += [f"  s{i}:", f"    x: {s['x']}", f"    y: {s['y']}", f"    z: {s['z']}"]

    lines.append("extracts:")
    for i, ep in enumerate(dungeon["extracts"]):
        lines += [
            f"  e{i}:",
            f"    name: \"{ep['name']}\"",
            f"    x: {ep['x']}",
            f"    y: {ep['y']}",
            f"    z: {ep['z']}",
            f"    radius: {ep['radius']}",
        ]

    lines.append("chests:")
    for i, ch in enumerate(dungeon["chests"]):
        lines += [
            f"  c{i}:",
            f"    x: {ch['x']}",
            f"    y: {ch['y']}",
            f"    z: {ch['z']}",
            f"    tier: {ch['tier']}",
            f"    label: \"{ch['label']}\"",
        ]

    lines.append("guardians:")
    for i, g in enumerate(dungeon["guardians"]):
        lines += [
            f"  g{i}:",
            f"    name: \"{g['name']}\"",
            f"    tier: {g['tier']}",
            f"    x: {g['x']}",
            f"    y: {g['y']}",
            f"    z: {g['z']}",
        ]

    with open(path, "w", encoding="utf-8") as f:
        f.write("\n".join(lines) + "\n")
    print(f"Exported v2.0 large config -> {path} ({len(dungeon['chests'])} chests, {len(dungeon['guardians'])} guardians)")


def main():
    base_dir = os.path.dirname(os.path.abspath(__file__))
    out_world = os.path.join(base_dir, "worlds", "zeroroad")
    out_cfg = os.path.join(base_dir, "plugins", "ZeroRoadExtract", "config.yml")

    wb = WorldBuilder()
    camp = build_rv_safe_camp(wb, cx=32, y=64, cz=32)
    dungeon = build_highway_dungeon_large(wb, cx=256, y=64, cz=256)

    sp = camp["camp_spawn"]
    wb.export_mcregion(out_world, "zeroroad", (int(sp["x"]), int(sp["y"]), int(sp["z"])))
    write_config_yml(out_cfg, camp, dungeon)


if __name__ == "__main__":
    main()
