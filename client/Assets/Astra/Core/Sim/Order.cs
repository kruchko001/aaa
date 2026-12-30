// Written by tools/twin.py from server/core/src/main/java/com/astra/sim/Order.java. Change that file, not this one.
using System;
using System.Collections.Generic;

namespace Astra.Sim
{
    /// <summary>One player command. It takes effect in the step numbered tick.</summary>
    public sealed class Order {
        public const string DEPLOY = "deploy";
        public const string INVOKE = "invoke";
        public const string RETREAT = "retreat";
        /// <summary>Everybody on the ground goes to that building or place; since version 11 only a detachment, if the slot has its number.</summary>
        public const string RALLY = "rally";
        /// <summary>A detachment, by its number, comes onto the field there.</summary>
        public const string DETACH = "detach";
        /// <summary>The drone flies there.</summary>
        public const string FLY = "fly";

        public int tick;
        public string kind = "";
        public int slot;
        public int x;
        public int y;

        public Order() {}

        public Order(int tick, string kind, int slot, int x, int y) {
            this.tick = tick;
            this.kind = kind;
            this.slot = slot;
            this.x = x;
            this.y = y;
        }
    }
}
