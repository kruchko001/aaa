// Written by tools/twin.py from server/core/src/main/java/com/astra/sim/BattleResult.java. Change that file, not this one.
using System;
using System.Collections.Generic;

namespace Astra.Sim
{
    /// <summary>What a finished battle came to. Fixed at the step the battle stops.</summary>
    public sealed class BattleResult {
        public int ticks;
        public int percent;
        public int stars;
        public bool coreFelled;
        /// <summary>The star for a quick victory is among them.</summary>
        public bool quick;
        public bool defencesDown;
        /// <summary>food, gold, oil.</summary>
        public long[] loot = new long[3];
        /// <summary>So many trade goods, the first ones of the record.</summary>
        public int wares;
        /// <summary>Per army slot: never deployed, plus the living if every defence fell.</summary>
        public int[] returning = new int[0];
        public int[] tacticsLeft = new int[0];
        /// <summary>Per army slot: the share of hitpoints a general has left, in percent. 100 for all others, and for a general who never came onto the field.</summary>
        public int[] leaders = new int[0];
        /// <summary>The attacker's drone has been sent somewhere.</summary>
        public bool flown;
        /// <summary>The same for the only general there was in battles of older versions.</summary>
        public int general = 100;
        /// <summary>State hash of the last step, as 16 hex digits.</summary>
        public string hash = "";
    }
}
