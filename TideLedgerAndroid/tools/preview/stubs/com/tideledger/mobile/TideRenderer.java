package com.tideledger.mobile;
import android.content.Context;
/** Host preview stub: the HUD only needs command plumbing and two readouts. */
public class TideRenderer {
    public TideRenderer() {}
    public void command(int what, int a, int b, int c) {}
    public int measuredFps() { return 60; }
    public float measuredFrameMs() { return 16.6f; }
    public boolean postActive() { return true; }
    public boolean postFailed() { return false; }
    public String resolution() { return "2560 × 1170"; }
}
