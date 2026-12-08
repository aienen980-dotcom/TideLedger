package com.tideledger.mobile.game.ui;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.view.View;

/**
 * 新大厅：显示资金、仓库件数、战绩，提供「出击 / 仓库 / 商人」三个动作。
 * 只画，不碰引擎；动作通过 Listener 交回上层。
 */
public final class LobbyView extends View {

    public interface Listener {
        void onDeploy();
        void onStash();
        void onTrader();
    }

    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint t = new Paint(Paint.ANTI_ALIAS_FLAG);
    private Listener listener;

    private String title = "TIDELEDGER";
    private String subtitle = "撤离射击 · 重构版";
    private long money;
    private int stashCount, raids, extracts, deaths;
    private String hint = "";

    private final float[] btnX = new float[3], btnY = new float[3], btnW = new float[3], btnH = new float[3];

    public LobbyView(Context c) {
        super(c);
        t.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        setBackgroundColor(Theme.BG);
    }

    public void setListener(Listener l) { listener = l; }

    public void setState(long money, int stashCount, int raids, int extracts, int deaths) {
        this.money = money;
        this.stashCount = stashCount;
        this.raids = raids;
        this.extracts = extracts;
        this.deaths = deaths;
        invalidate();
    }

    public void setHint(String hint) { this.hint = hint == null ? "" : hint; invalidate(); }

    @Override protected void onSizeChanged(int w, int h, int ow, int oh) {
        super.onSizeChanged(w, h, ow, oh);
        float m = Math.max(24f, w * 0.06f);
        float bw = Math.min(w - 2 * m, 420f);
        float bh = Theme.BTN;
        float baseY = h * 0.62f;
        for (int i = 0; i < 3; i++) {
            btnX[i] = (w - bw) / 2f;
            btnY[i] = baseY + i * (bh + Theme.S3);
            btnW[i] = bw;
            btnH[i] = bh;
        }
    }

    @Override protected void onDraw(Canvas c) {
        int w = getWidth(), h = getHeight();
        float cx = w / 2f;

        // 顶栏
        p.setColor(Theme.SURFACE);
        c.drawRect(0, 0, w, h * 0.09f, p);
        t.setColor(Theme.GOLD);
        t.setTextSize(h * 0.026f);
        t.setTextAlign(Paint.Align.LEFT);
        c.drawText(money + " ₽", w * 0.05f, h * 0.058f, t);

        t.setColor(Theme.DIM);
        t.setTextSize(h * 0.018f);
        t.setTextAlign(Paint.Align.RIGHT);
        c.drawText("撤离 " + extracts + " · 阵亡 " + deaths + " · 战局 " + raids, w * 0.95f, h * 0.056f, t);

        // 标题
        t.setColor(Theme.TEXT);
        t.setTextAlign(Paint.Align.CENTER);
        t.setTextSize(h * 0.055f);
        c.drawText(title, cx, h * 0.24f, t);

        t.setColor(Theme.DIM);
        t.setTextSize(h * 0.02f);
        c.drawText(subtitle, cx, h * 0.29f, t);

        // 仓库信息卡
        float cardW = Math.min(w * 0.72f, 420f), cardH = h * 0.13f;
        float cardX = cx - cardW / 2f, cardY = h * 0.35f;
        p.setColor(Theme.SURFACE);
        c.drawRoundRect(cardX, cardY, cardX + cardW, cardY + cardH, Theme.R_L, Theme.R_L, p);
        p.setStyle(Paint.Style.STROKE);
        p.setColor(Theme.BORDER);
        p.setStrokeWidth(2f);
        c.drawRoundRect(cardX, cardY, cardX + cardW, cardY + cardH, Theme.R_L, Theme.R_L, p);
        p.setStyle(Paint.Style.FILL);

        t.setColor(Theme.TEXT);
        t.setTextSize(h * 0.024f);
        c.drawText("仓库  " + stashCount + " 类物品", cx, cardY + cardH * 0.44f, t);
        t.setColor(Theme.MUTE);
        t.setTextSize(h * 0.018f);
        c.drawText("进图前请确认装备", cx, cardY + cardH * 0.78f, t);

        // 按钮
        String[] labels = {"出击", "仓库", "商人"};
        int[] colors = {Theme.GOLD, Theme.ACCENT, Theme.ACCENT};
        int[] textColors = {0xff10161a, 0xff07110f, 0xff07110f};
        for (int i = 0; i < 3; i++) {
            p.setColor(colors[i]);
            c.drawRoundRect(btnX[i], btnY[i], btnX[i] + btnW[i], btnY[i] + btnH[i], Theme.R_M, Theme.R_M, p);
            t.setColor(i == 0 ? textColors[0] : textColors[1]);
            t.setTextSize(h * 0.03f);
            t.setTextAlign(Paint.Align.CENTER);
            c.drawText(labels[i], btnX[i] + btnW[i] / 2f, btnY[i] + btnH[i] / 2f + h * 0.011f, t);
        }

        if (!hint.isEmpty()) {
            t.setColor(Theme.DANGER);
            t.setTextSize(h * 0.019f);
            c.drawText(hint, cx, h * 0.95f, t);
        }
    }

    @Override public boolean onTouchEvent(android.view.MotionEvent e) {
        if (e.getAction() != android.view.MotionEvent.ACTION_DOWN) return true;
        float x = e.getX(), y = e.getY();
        for (int i = 0; i < 3; i++) {
            if (x >= btnX[i] && x <= btnX[i] + btnW[i] && y >= btnY[i] && y <= btnY[i] + btnH[i]) {
                if (listener == null) return true;
                if (i == 0) listener.onDeploy();
                else if (i == 1) listener.onStash();
                else listener.onTrader();
                return true;
            }
        }
        return true;
    }
}
