package com.tideledger.mobile.game.ui;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.view.MotionEvent;
import android.view.View;

import com.tideledger.mobile.game.economy.Stash;
import com.tideledger.mobile.game.inventory.Grid;
import com.tideledger.mobile.game.items.ItemDb;
import com.tideledger.mobile.game.items.ItemDef;

/** 仓库：画 10x20 网格，点物品选中，可卖。 */
public final class StashPanel extends View {

    public interface Listener {
        void onClose();
        void onSold(ItemDef item, int price);
    }

    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint t = new Paint(Paint.ANTI_ALIAS_FLAG);
    private Stash stash;
    private ItemDb db;
    private Listener listener;

    private float cell, gridX, gridY;
    private int selX = -1, selY = -1;
    private String message = "";

    private final float[] backBtn = new float[4];
    private final float[] sellBtn = new float[4];

    public StashPanel(Context c) {
        super(c);
        t.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        setBackgroundColor(Theme.BG);
    }

    public void bind(Stash stash, ItemDb db, Listener l) {
        this.stash = stash;
        this.db = db;
        this.listener = l;
        this.selX = this.selY = -1;
        this.message = "";
        invalidate();
    }

    public void flash(String msg) { message = msg == null ? "" : msg; invalidate(); }

    @Override protected void onSizeChanged(int w, int h, int ow, int oh) {
        super.onSizeChanged(w, h, ow, oh);
        float pad = Math.max(16f, w * 0.04f);
        float top = h * 0.16f;
        float availW = w * 0.62f;
        float availH = h * 0.72f;
        cell = Math.min(availW / Stash.W, availH / Stash.H);
        gridX = pad;
        gridY = top;
        backBtn[0] = pad; backBtn[1] = h * 0.055f; backBtn[2] = pad + 110f; backBtn[3] = h * 0.055f + Theme.BTN * 0.8f;
        float rx = gridX + cell * Stash.W + pad;
        sellBtn[0] = rx; sellBtn[1] = top + h * 0.2f; sellBtn[2] = w - pad; sellBtn[3] = top + h * 0.2f + Theme.BTN;
    }

    @Override protected void onDraw(Canvas c) {
        int w = getWidth(), h = getHeight();
        if (stash == null || db == null) return;

        t.setColor(Theme.TEXT);
        t.setTextSize(h * 0.03f);
        t.setTextAlign(Paint.Align.LEFT);
        c.drawText("仓库", backBtn[0], h * 0.05f - 6 < 24 ? 30 : h * 0.05f - 6, t);

        // 关闭按钮
        p.setColor(Theme.RAISED);
        c.drawRoundRect(backBtn[0], backBtn[1], backBtn[2], backBtn[3], Theme.R_M, Theme.R_M, p);
        t.setColor(Theme.TEXT);
        t.setTextSize(h * 0.02f);
        t.setTextAlign(Paint.Align.CENTER);
        c.drawText("返回", (backBtn[0] + backBtn[2]) / 2, (backBtn[1] + backBtn[3]) / 2 + h * 0.007f, t);

        t.setColor(Theme.GOLD);
        t.setTextSize(h * 0.022f);
        t.setTextAlign(Paint.Align.RIGHT);
        c.drawText(stash.money + " ₽", w - 16, h * 0.05f, t);

        // 网格
        p.setColor(Theme.SUNKEN);
        c.drawRect(gridX, gridY, gridX + cell * Stash.W, gridY + cell * Stash.H, p);
        p.setColor(Theme.BORDER);
        p.setStrokeWidth(1.5f);
        for (int x = 0; x <= Stash.W; x++) c.drawLine(gridX + x * cell, gridY, gridX + x * cell, gridY + Stash.H * cell, p);
        for (int y = 0; y <= Stash.H; y++) c.drawLine(gridX, gridY + y * cell, gridX + Stash.W * cell, gridY + y * cell, p);
        p.setStrokeWidth(1f);

        // 物品
        t.setTextSize(Math.max(10f, cell * 0.30f));
        t.setTextAlign(Paint.Align.CENTER);
        for (Grid.Placement pl : stash.grid.placements()) {
            ItemDef def = db.get(pl.id);
            if (def == null) continue;
            int iw = pl.rot ? def.h : def.w, ih = pl.rot ? def.w : def.h;
            float x0 = gridX + pl.x * cell, y0 = gridY + pl.y * cell;
            float x1 = x0 + iw * cell, y1 = y0 + ih * cell;
            p.setColor(def.kind.equals("gun") ? 0xff2c3b46 : def.kind.equals("armor") ? 0xff33404a : 0xff2a3b36);
            c.drawRect(x0 + 2, y0 + 2, x1 - 2, y1 - 2, p);
            p.setColor(pl.x == selX && pl.y == selY ? Theme.GOLD : Theme.BORDER);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(2.5f);
            c.drawRect(x0 + 2, y0 + 2, x1 - 2, y1 - 2, p);
            p.setStyle(Paint.Style.FILL);
            t.setColor(Theme.TEXT);
            c.drawText(shortName(def), (x0 + x1) / 2f, (y0 + y1) / 2f + cell * 0.1f, t);
        }

        // 右侧详情
        float rx = gridX + cell * Stash.W + 20f;
        float ry = gridY + h * 0.02f;
        float rw = w - rx - 16f;
        ItemDef sel = selected();
        if (sel != null) {
            t.setTextAlign(Paint.Align.LEFT);
            t.setColor(Theme.TEXT);
            t.setTextSize(h * 0.026f);
            c.drawText(sel.name, rx, ry, t);
            t.setColor(Theme.DIM);
            t.setTextSize(h * 0.018f);
            c.drawText("类别 " + sel.kind + "  " + sel.w + "x" + sel.h, rx, ry + h * 0.032f, t);
            t.setColor(Theme.GOLD);
            c.drawText("售价 " + sel.price + " ₽", rx, ry + h * 0.06f, t);

            p.setColor(Theme.GOLD);
            c.drawRoundRect(sellBtn[0], sellBtn[1], sellBtn[2], sellBtn[3], Theme.R_M, Theme.R_M, p);
            t.setColor(0xff10161a);
            t.setTextSize(h * 0.022f);
            t.setTextAlign(Paint.Align.CENTER);
            c.drawText("卖出", (sellBtn[0] + sellBtn[2]) / 2, (sellBtn[1] + sellBtn[3]) / 2 + h * 0.008f, t);
        } else {
            t.setTextAlign(Paint.Align.LEFT);
            t.setColor(Theme.MUTE);
            t.setTextSize(h * 0.02f);
            c.drawText("点一个物品查看详情", rx, ry + h * 0.02f, t);
        }

        if (!message.isEmpty()) {
            t.setColor(Theme.ACCENT);
            t.setTextSize(h * 0.02f);
            t.setTextAlign(Paint.Align.LEFT);
            c.drawText(message, gridX, h * 0.94f, t);
        }
    }

    private String shortName(ItemDef d) {
        String n = d.name;
        return n.length() > 6 ? n.substring(0, 6) : n;
    }

    private ItemDef selected() {
        if (stash == null || selX < 0) return null;
        String id = stash.grid.at(selX, selY);
        return id == null ? null : db.get(id);
    }

    @Override public boolean onTouchEvent(MotionEvent e) {
        if (e.getAction() != MotionEvent.ACTION_DOWN || stash == null) return true;
        float x = e.getX(), y = e.getY();
        if (in(backBtn, x, y)) { if (listener != null) listener.onClose(); return true; }
        if (selected() != null && in(sellBtn, x, y)) {
            ItemDef def = selected();
            int got = stash.sell(def, selX, selY);
            selX = selY = -1;
            if (got > 0) {
                message = "卖出 " + def.name + "，+" + got + " ₽";
                if (listener != null) listener.onSold(def, got);
            }
            invalidate();
            return true;
        }
        int gx = (int) ((x - gridX) / cell), gy = (int) ((y - gridY) / cell);
        if (gx >= 0 && gy >= 0 && gx < Stash.W && gy < Stash.H) {
            if (stash.grid.at(gx, gy) != null) { selX = gx; selY = gy; }
            else { selX = selY = -1; }
            invalidate();
        }
        return true;
    }

    private static boolean in(float[] r, float x, float y) {
        return x >= r[0] && x <= r[2] && y >= r[1] && y <= r[3];
    }
}
