package com.astra.sim;

/** Something worth showing. Positions in thousandths of a tile, durations in steps. Only for pictures and sound: no rule reads it. */
public final class BattleEvent {
    public final BattleEventKind kind;
    /** Index of the structure or unit it belongs to, -1 for none. */
    public final int who;
    public final int x;
    public final int y;
    public final int toX;
    public final int toY;
    public final int steps;
    public final int amount;
    public final String type;

    public BattleEvent(BattleEventKind kind, int who, int x, int y, int toX, int toY, int steps, int amount, String type) {
        this.kind = kind;
        this.who = who;
        this.x = x;
        this.y = y;
        this.toX = toX;
        this.toY = toY;
        this.steps = steps;
        this.amount = amount;
        this.type = type;
    }
}
