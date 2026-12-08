# 引擎 ↔ 游戏层 接口

## 1. 事件通道（JNI 单向，事件名定死）

### Java → C++（指令）
| 事件 | 字段 | 说明 |
|---|---|---|
| `cmd.equip` | slot, itemId | 换装（0 主武器 1 副武器 2 护甲 3 头盔） |
| `cmd.reload` | | 换弹（弹药从弹挂扣） |
| `cmd.loot` | containerId, slotIndex | 从容器取物 |
| `cmd.interact` | objectId | 开箱/开门/撤离 |
| `cmd.start_raid` | mapId, loadoutJson | 开局，携带玩家装备 |
| `cmd.abort` | | 主动退出 |

### C++ → Java（事件）
| 事件 | 字段 | 说明 |
|---|---|---|
| `evt.raid_started` | raidId, mapId | 战局开始 |
| `evt.hit` | targetId, part(0头1身), damage, penetrated, armorDamage | 命中 |
| `evt.killed` | killerId, victimId | 击杀 |
| `evt.container_open` | containerId, items[] | 容器内容（延迟搜索后） |
| `evt.looted` | containerId, slotIndex, itemId | 取走 |
| `evt.extract_ready` | extractId, seconds | 撤离点可用 |
| `evt.raid_ended` | result(0撤离/1死亡/2超时), survivedItems[] | 结算 |

## 2. 数据结构（Java 侧，单一事实来源）

```java
// 物品定义，从 data/*.json 加载，只读
class ItemDef {
  String id;          // "ammo_545_bs"
  String name;        // "5.45 BS"
  int w, h;           // 占格
  int price;          // 商人收购价
  String[] tags;      // "ammo","armor","weapon","loot"
}

// 背包网格
class Grid {
  int w, h;
  String[] cells;     // itemId 或 null
  boolean canPlace(ItemDef it, int x, int y, boolean rot);
  boolean place(ItemDef it, int x, int y, boolean rot);
  String[] remove(int x, int y);
}
```

## 3. 快照约定（不改）

- C++ 每帧写 8192 float，布局见 `TideLedger/README`（引擎侧已有）。
- 游戏层**只读**其中已定义的字段；新增字段必须走事件，不进快照。

## 4. 存档

- `stash.json`：仓库物品、金钱、商人库存、玩家等级。
- 原子写：写 `stash.json.tmp` 后 rename。
- 版本字段 `schema`，不匹配时迁移或丢弃并提示。
