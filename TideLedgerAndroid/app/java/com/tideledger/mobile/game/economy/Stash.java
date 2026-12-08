package com.tideledger.mobile.game.economy;

import com.tideledger.mobile.game.items.ItemDef;
import com.tideledger.mobile.game.items.ItemDb;
import com.tideledger.mobile.game.inventory.Grid;

import java.util.ArrayList;
import java.util.List;

/**
 * 局外状态：仓库、金钱、装备。纯逻辑，不含 UI。
 * 存档由 SaveStore 负责序列化。
 */
public final class Stash {
    public static final int W = 10, H = 20;

    public final Grid grid = new Grid(W, H);
    public long money;
    public int raids, extracts, deaths;

    /** 仓库里塞一件物品，满了返回 false。 */
    public boolean add(ItemDef item) {
        int[] spot = grid.findSpot(item);
        if (spot == null) return false;
        return grid.place(item, spot[0], spot[1], false);
    }

    /** 卖掉一件物品（按定义价），成功返回获得金额。 */
    public int sell(ItemDef item, int x, int y) {
        if (!item.id.equals(grid.at(x, y))) return 0;
        grid.remove(x, y);
        money += item.price;
        return item.price;
    }

    public boolean buy(ItemDef item, int price) {
        if (money < price) return false;
        if (!add(item)) return false;
        money -= price;
        return true;
    }

    /** 当前仓库物品清单，供 UI 或存档使用。 */
    public List<String> contents() {
        List<String> ids = new ArrayList<>();
        for (int y = 0; y < H; y++)
            for (int x = 0; x < W; x++) {
                String id = grid.at(x, y);
                if (id != null && !ids.contains(id)) ids.add(id);
            }
        return ids;
    }

    public String describe(ItemDb db) {
        StringBuilder b = new StringBuilder();
        b.append("资金 ").append(money).append(" | 战局 ").append(raids)
                .append(" 撤离 ").append(extracts).append(" 阵亡 ").append(deaths)
                .append(" | 仓库 ").append(contents().size()).append(" 类");
        return b.toString();
    }
}
