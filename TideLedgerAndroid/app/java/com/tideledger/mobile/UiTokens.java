package com.tideledger.mobile;

/**
 * Design tokens for the Canvas HUD. Every page reads spacing, type, radius, colour and touch sizes
 * from here so the interface stays consistent; individual pages must not invent their own values.
 */
final class UiTokens {
    // Spacing scale (virtual units, 1 unit = 1/720 of screen height at scale 1).
    static final float S1 = 4f, S2 = 8f, S3 = 12f, S4 = 16f, S5 = 24f, S6 = 32f;
    // Type scale.
    static final float T_XS = 11f, T_S = 13f, T_M = 15f, T_L = 18f, T_XL = 22f, T_2XL = 28f, T_3XL = 36f;
    // Corner radius.
    static final float R_S = 6f, R_M = 10f, R_L = 14f;
    // Minimum touch target; the preview linter warns about anything smaller.
    static final float TOUCH = 44f;
    // Control heights.
    static final float BTN_S = 36f, BTN_M = 44f, BTN_L = 52f, TAB_H = 40f, ROW_H = 44f;

    // Colour roles (dark tactical palette).
    static final int BG = 0xff0a1116;          // page backdrop
    static final int SURFACE = 0xf0141d23;     // cards and panels
    static final int RAISED = 0xf01c2830;      // controls inside a card
    static final int SUNKEN = 0xe00e161b;      // wells, grids, inputs
    static final int BORDER = 0xff2b3c43;
    static final int BORDER_STRONG = 0xff3d565f;
    static final int TEXT = 0xffeef2ee;
    static final int TEXT_DIM = 0xff93a6a3;
    static final int TEXT_MUTE = 0xff63767a;
    static final int ACCENT = 0xff4fb8a6;      // selection, progress, links
    static final int ACCENT_DIM = 0xff245a52;
    static final int GOLD = 0xffe0a94a;        // primary action, money
    static final int DANGER = 0xffd9534f;
    static final int WARN = 0xffe0a94a;
    static final int OK = 0xff6cc48f;

    // Button kinds.
    static final int BTN_PRIMARY = 0, BTN_ACCENT = 1, BTN_GHOST = 2, BTN_DANGER = 3;

    private UiTokens() {}
}
