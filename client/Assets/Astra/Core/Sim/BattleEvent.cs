// Written by tools/twin.py from server/core/src/main/java/com/astra/sim/BattleEvent.java. Change that file, not this one.
using System;
using System.Collections.Generic;

namespace Astra.Sim
{
    /// <summary>Something worth showing. Positions in thousandths of a tile, durations in steps. Only for pictures and sound: no rule reads it.</summary>
    public sealed class BattleEvent {
        public readonly BattleEventKind kind;
        /// <summary>Index of the structure or unit it belongs to, -1 for none.</summary>
        public readonly int who;
        public readonly int x;
        public readonly int y;
        public readonly int toX;
        public readonly int toY;
        public readonly int steps;
        public readonly int amount;
        public readonly string type;

        public BattleEvent(BattleEventKind kind, int who, int x, int y, int toX, int toY, int steps, int amount, string type) {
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
}
