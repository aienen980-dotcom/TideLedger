package com.tideledger.mobile.game.inventory;

import com.tideledger.mobile.game.items.ItemDef;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * 网格背包：纯逻辑，不碰 UI。
 * 格子里存 itemId（null 表示空）。
 */
public final class Grid {
    /** 一件物品在网格中的位置（含朝向），存档用。 */
    public static final class Placement {
        public final String id; public final int x, y; public final boolean rot;
        Placement(String id, int x, int y, boolean rot) { this.id = id; this.x = x; this.y = y; this.rot = rot; }
    }

    public final int w, h;
    private final String[] cells;
    private final List<Placement> placements = new ArrayList<>();

    public Grid(int w, int h) {
        if (w <= 0 || h <= 0) throw new IllegalArgumentException("网格尺寸非法 " + w + "x" + h);
        this.w = w;
        this.h = h;
        this.cells = new String[w * h];
    }

    public String at(int x, int y) {
        check(x, y);
        return cells[y * w + x];
    }

    public boolean canPlace(ItemDef item, int x, int y, boolean rotated) {
        int iw = rotated ? item.h : item.w;
        int ih = rotated ? item.w : item.h;
        if (x < 0 || y < 0 || x + iw > w || y + ih > h) return false;
        for (int dy = 0; dy < ih; dy++)
            for (int dx = 0; dx < iw; dx++)
                if (cells[(y + dy) * w + (x + dx)] != null) return false;
        return true;
    }

    public boolean place(ItemDef item, int x, int y, boolean rotated) {
        if (!canPlace(item, x, y, rotated)) return false;
        int iw = rotated ? item.h : item.w;
        int ih = rotated ? item.w : item.h;
        for (int dy = 0; dy < ih; dy++)
            for (int dx = 0; dx < iw; dx++)
                cells[(y + dy) * w + (x + dx)] = item.id;
        placements.add(new Placement(item.id, x, y, rotated));
        return true;
    }

    /** 找第一个能放下的位置（不做旋转），失败返回 null。 */
    public int[] findSpot(ItemDef item) {
        for (int y = 0; y + item.h <= h; y++)
            for (int x = 0; x + item.w <= w; x++)
                if (canPlace(item, x, y, false)) return new int[]{x, y};
        return null;
    }

    /** 取走 (x,y) 所在的整件物品，返回其 id；空格返回 null。 */
    public String remove(int x, int y) {
        check(x, y);
        String id = cells[y * w + x];
        if (id == null) return null;
        for (int i = 0; i < cells.length; i++) if (id.equals(cells[i])) cells[i] = null;
        for (int i = placements.size() - 1; i >= 0; i--)
            if (placements.get(i).id.equals(id)) { placements.remove(i); break; }
        return id;
    }

    public List<Placement> placements() { return Collections.unmodifiableList(placements); }

    public int usedCells() {
        int n = 0;
        for (String c : cells) if (c != null) n++;
        return n;
    }

    public boolean isEmpty() { return usedCells() == 0; }

    private void check(int x, int y) {
        if (x < 0 || y < 0 || x >= w || y >= h) throw new IndexOutOfBoundsException(x + "," + y);
    }
}
