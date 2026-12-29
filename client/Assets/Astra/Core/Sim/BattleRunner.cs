using System;
using System.Collections.Generic;

namespace Astra.Sim
{
    /// <summary>
    /// Drives a battle from drawn frames. Frames only decide when a step is computed, never what it
    /// contains: orders belong to steps, and a stall delays steps instead of dropping them.
    /// </summary>
    public sealed class BattleRunner
    {
        /// <summary>After a stall the battle catches up over a few frames instead of freezing one.</summary>
        private const int StepsPerFrame = 12;
        /// <summary>A missile is on its way for so many steps.</summary>
        public const int Flight = 7;

        public readonly Battle battle;
        /// <summary>Accepted orders so far: what the server will compute the battle from.</summary>
        public readonly List<Order> orders = new();
        private readonly List<Order> recorded;
        /// <summary>What was sent and takes its time. The first ones may have arrived already.</summary>
        public readonly List<Order> sent = new();
        private readonly double stepSeconds;
        private double carry;
        private int nextRecorded, nextSent, nextAnnounced;

        /// <summary>Raised after every step, with battle.events filled.</summary>
        public event Action Stepped;
        /// <summary>Raised a flight ahead of the step in which an order is carried out: for everything in a replay, in a battle for what was sent.</summary>
        public event Action<Order> Announced;

        public BattleRunner(BattleRecord record) : this(record, null) { }

        /// <summary>With recorded orders this is a replay and takes no others.</summary>
        public BattleRunner(BattleRecord record, List<Order> recorded)
        {
            battle = new Battle(record) { watched = true };
            this.recorded = recorded;
            stepSeconds = record.tickMs / 1000.0;
        }

        public bool IsReplay => recorded != null;

        /// <summary>How far the picture is between the last step and the next one, 0 to 1.</summary>
        public float Between => battle.Ended() ? 1f : (float)Math.Min(1.0, carry / stepSeconds);

        public bool Give(string kind, int slot, int x, int y)
        {
            if (IsReplay) return false;
            Order o = new Order(battle.Tick(), kind, slot, x, y);
            if (!battle.Give(o)) return false;
            orders.Add(o);
            return true;
        }

        /// <summary>Sends something that arrives after its flight. Only then it is an order, so neither the rules nor the server know of the waiting. If the battle is over first, it was not used.</summary>
        public void Send(string kind, int slot, int x, int y)
        {
            if (!IsReplay) sent.Add(new Order(battle.Tick() + Flight, kind, slot, x, y));
        }

        /// <summary>How many from this slot have not arrived yet.</summary>
        public int OnTheWay(int slot)
        {
            int n = 0;
            for (int i = nextSent; i < sent.Count; i++)
                if (sent[i].slot == slot) n++;
            return n;
        }

        public void Advance(double seconds, double speed = 1)
        {
            if (battle.Ended() || seconds <= 0) return;
            carry += seconds * speed;
            for (int i = 0; i < StepsPerFrame && carry >= stepSeconds && !battle.Ended(); i++)
            {
                carry -= stepSeconds;
                StepOnce();
            }
        }

        /// <summary>Computes the rest at once.</summary>
        public void RunToEnd()
        {
            while (!battle.Ended()) StepOnce();
        }

        private void StepOnce()
        {
            List<Order> known = recorded ?? sent;
            while (nextAnnounced < known.Count && known[nextAnnounced].tick <= battle.Tick() + Flight)
            {
                Order o = known[nextAnnounced++]; // counted also if nobody listens
                Announced?.Invoke(o);
            }
            while (nextSent < sent.Count && sent[nextSent].tick <= battle.Tick())
            {
                Order o = sent[nextSent++];
                Give(o.kind, o.slot, o.x, o.y);
            }
            while (recorded != null && nextRecorded < recorded.Count && recorded[nextRecorded].tick <= battle.Tick())
                battle.Give(recorded[nextRecorded++]);
            battle.Step();
            Stepped?.Invoke();
        }
    }
}
