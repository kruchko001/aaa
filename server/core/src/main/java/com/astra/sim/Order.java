package com.astra.sim;

/** One player command. It takes effect in the step numbered {@code tick}. */
public final class Order {
    public static final String DEPLOY = "deploy";
    public static final String INVOKE = "invoke";
    public static final String RETREAT = "retreat";
    /** Everybody on the ground goes to that building or place; since version 11 only a detachment, if the slot has its number. */
    public static final String RALLY = "rally";
    /** A detachment, by its number, comes onto the field there. */
    public static final String DETACH = "detach";
    /** The drone flies there. */
    public static final String FLY = "fly";

    public int tick;
    public String kind = "";
    public int slot;
    public int x;
    public int y;

    public Order() {}

    public Order(int tick, String kind, int slot, int x, int y) {
        this.tick = tick;
        this.kind = kind;
        this.slot = slot;
        this.x = x;
        this.y = y;
    }
}
