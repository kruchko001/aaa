using System;
using System.Collections.Generic;

namespace Astra.Rules
{
    /// <summary>One thing a player does in the town. Unused fields stay at their defaults.</summary>
    public sealed class PlayerAction {
        /// <summary>Chosen by the client. A repeat of an answered id changes nothing.</summary>
        public string id = "";
        public long seq;
        public string type = "";
        public string target = "";
        public int building;
        public int x;
        public int y;
        public int count = 1;
        /// <summary>How often a building is turned.</summary>
        public int turn;
        /// <summary>Something that is used up with it: a speed-up, or whom a manual is for.</summary>
        public string item = "";
        /// <summary>Whatever is missing for the price is bought with Crowns.</summary>
        public bool crowns;
        /// <summary>So many milliseconds before the newest step on this device it was done.</summary>
        public int ago;

        /// <summary>The same step, told so much later.</summary>
        public PlayerAction Older(int ms, int most) {
            PlayerAction a = (PlayerAction)MemberwiseClone();
            a.ago = System.Math.Min(most, ago + ms);
            return a;
        }
    }
}
