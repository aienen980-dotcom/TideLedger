# 当前冲刺：第 1 周（2026-12-08 起）

## 目标
划边界、立数据表、空壳跑通。

## 任务
- [x] 复制工程到 TideLedger2，重建 git
- [x] ARCHITECTURE.md / INTERFACE.md
- [x] 四张数据表：guns / ammo / armor / loot
- [x] 数据校验测试（口径引用、格子合法性、价格为正）
- [ ] ItemDb 加载器（Java，从 assets/data 读 JSON）
- [ ] 空壳流程：大厅 → 灰盒战局 → 结算 → 大厅
- [ ] 原有五套引擎回归测试保持全绿

## 验收
1. `python3 tests/headless/test_data.py` 通过
2. 改 data/guns.json 里 AK 的 rpm 重启生效
3. 手机能从大厅进灰盒再退回，不崩
