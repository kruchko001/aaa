using System;
using System.Collections.Generic;
using System.Linq;
using System.Threading.Tasks;
using Astra.Net;
using Astra.Rules;
using Astra.Sim;
using UnityEngine;
using UnityEngine.UI;

namespace Astra.Game
{
    /// <summary>One battle on screen from the first look to the result, or a replay of one.</summary>
    internal sealed partial class BattleScene : MonoBehaviour, IPointerUser
    {
        private enum Phase { Scouting, Starting, Fighting, Settling, Replay }

        private const float SendFirst = 2f, SendEvery = 10f, TellEvery = 3f, PourEvery = 0.12f;
        private static readonly (int right, int up)[] Around = { (1, 0), (-1, 0), (0, 1), (0, -1), (1, 1), (1, -1), (-1, 1), (-1, -1) };
        /// <summary>A battle that comes to its end by itself stays in sight for so long.</summary>
        private const float LastLook = 4f;
        /// <summary>For so long nobody is sent out after the battle has begun by itself: a finger may still be on its way to the button for the next opponent, which is gone then.</summary>
        private const float Startled = 0.7f;
        private App app;
        private Offer offer;
        private Replay replay;
        private BattleRunner runner;
        private BattleView view;
        private Flight flight;
        private Phase phase;
        private int sent, given, shownTick = -1, shownSeconds = -1, speed = 1;
        private bool sending;
        /// <summary>Found by a search, so there may be a next one.</summary>
        private bool searched;
        /// <summary>The server was asked to begin, and nobody knows whether it has heard of it.</summary>
        private bool asked;
        /// <summary>The player has ended the battle.</summary>
        private bool byHand;
        private float nextSend, pour, movedAt, resultAt, deaf;
        /// <summary>Somebody has come since this finger was put down.</summary>
        private bool poured;
        /// <summary>The server has closed this battle: there is nothing left to do but to see how it ended.</summary>
        private bool over;
        /// <summary>The app was aside, and the server has not said yet whether the battle still runs.</summary>
        private bool back;
        /// <summary>The end has not reached the server yet: it is told again and again, also without the player. And: this has been so at some time.</summary>
        private bool unsettled, late;
        private bool telling;
        /// <summary>The replay has been held against what was told of the battle.</summary>
        private bool compared;

        /// <summary>Kinds of battle, as the server calls them: against another player's town, and in the campaign.</summary>
        private const string Mission = "mission";

        /// <summary>The army is out: nothing but this battle may talk to the server about the town.</summary>
        public bool Live => phase == Phase.Starting || phase == Phase.Fighting || phase == Phase.Settling;

        /// <summary>The first troops are on the field.</summary>
        public bool Begun => phase is not (Phase.Scouting or Phase.Starting);

        /// <summary>The battle still comes to its end by itself. One whose steps no longer follow each other does not.</summary>
        public bool GoesOn => phase == Phase.Settling || phase == Phase.Fighting && Time.unscaledTime - movedAt < 3;

        public static BattleScene Scout(App app, BattleRunner runner, Offer offer, bool searched) => Make(app, runner, offer, null, searched);

        public static BattleScene Watch(App app, BattleRunner runner, Replay replay) => Make(app, runner, null, replay);

        private static BattleScene Make(App app, BattleRunner runner, Offer offer, Replay replay, bool searched = false)
        {
            BattleScene s = new GameObject("Battle scene").AddComponent<BattleScene>();
            s.app = app;
            s.runner = runner;
            s.offer = offer;
            s.replay = replay;
            s.searched = searched;
            s.phase = replay != null ? Phase.Replay : Phase.Scouting;
            s.view = BattleView.Make(app, runner, replay is { ours: true });
            s.view.transform.SetParent(s.transform, false);
            BattleRecord r = runner.battle.record;
            s.flight = new Flight(new Hometown(app.Client.Content, r.defenderNation, r.structures.Select(b => (b.type, b.begun ? 0 : b.level, b.x, b.y, b.turn))), s.transform);
            s.Lay();
            if (offer is { kind: Mission }) app.Rig.Arrive(Stage.Middle, 16);
            else app.Rig.LookAt(Stage.Middle, 16);
            return s;
        }

        /// <summary>What it would mean to end the battle now. Where nobody has been sent and nothing is used up there is nothing to ask.</summary>
        private void AskToEnd()
        {
            bool nobody = runner.orders.Count == 0, once = offer.kind is App.War or App.Strike, rival = offer.medalsLost > 0;
            int won = runner.battle.Result().stars;
            if (nobody && !once)
            {
                End();
                return;
            }
            app.Windows.Ask(Texts.Get(won == 0 && rival ? "battle.surrender" : "battle.retreat"),
                Texts.Get(won > 0 ? "battle.retreat.stars" : rival ? "battle.surrender.sure" : once ? "battle.retreat.once" : "battle.retreat.sure", won), Texts.Get("battle.retreat"), End);
            app.Windows.Live(() => // the battle goes on behind the question
            {
                if (this != null && phase == Phase.Fighting && runner.battle.Result().stars != won) AskToEnd();
            });
        }

        /// <summary>The back button of a phone.</summary>
        public void Back()
        {
            if (phase == Phase.Fighting) AskToEnd();
        }

        private void End()
        {
            byHand = true;
            runner.Give(Order.RETREAT, 0, 0, 0);
        }

        // ---------------------------------------------------------------- the course of things

        /// <summary>With the first troops on the ground, or when the time to look around is over.</summary>
        private void Begin()
        {
            if (phase != Phase.Scouting || app.Busy) return; // the next opponent is on the way
            phase = Phase.Starting;
            bool late = offer.expiresAt <= app.Client.Now;
            app.Windows.Close();
            app.Run(async () =>
            {
                BattleRecord whole = await app.Client.BeginBattle(offer);
                if (this == null) return;
                Complete(whole);
                phase = Phase.Fighting;
                if (late && runner.orders.Count == 0) deaf = Time.unscaledTime + Startled;
                nextSend = Time.unscaledTime + SendFirst; // soon, so that there is a battle even if the phone gives up now
                App.Sound.Play("horn");
                LaySide();
                if (loot.activeSelf) ToggleLoot();
            }, code =>
            {
                app.Overlay.Notice(Texts.Reason(code), true);
                phase = Phase.Scouting;
                // it may have begun all the same, and only the answer got lost: a repeat brings the battle as it is. Whoever left now would give away an attack of a war, and the army would be gone for minutes
                asked = code is RequestFailed.NoAnswer or "BUSY" or "TOO_MANY";
                nextSend = Time.unscaledTime + TellEvery;
                if (asked) return;
                if (late || code is "OFFER_LAPSED" or "TARGET_GONE" or "ARMY_CHANGED" or "NOTHING_THERE" || offer.kind is App.War or App.Strike or App.Friendly) app.Return(offer.kind);
            });
        }

        /// <summary>Now there is also what scouts cannot see: hidden traps, who waits inside the buildings, and the seed. Whoever was sent before that goes first.</summary>
        private void Complete(BattleRecord whole)
        {
            BattleRunner before = runner;
            offer.record = whole;
            runner = new BattleRunner(whole);
            foreach (Order o in before.orders) runner.Give(o.kind, o.slot, o.x, o.y);
            foreach (Order o in before.sent) runner.Send(o.kind, o.slot, o.x, o.y);
            foreach (Slot s in slots) s.left = -1;
            Destroy(view.gameObject);
            view = BattleView.Make(app, runner, false);
            view.transform.SetParent(transform, false);
            movedAt = Time.unscaledTime;
        }

        private void Update()
        {
            if (phase == Phase.Scouting && Time.unscaledTime >= nextSend && (asked || offer.expiresAt <= app.Client.Now)) Begin();
            // a capped frame time: while the app is in the background the battle waits
            using (BattleView.Computing.Auto())
                if (phase is Phase.Fighting or Phase.Replay) runner.Advance(Time.deltaTime, phase == Phase.Replay ? speed : 1);
            flight.Advance(phase == Phase.Replay ? Time.deltaTime * speed : Time.deltaTime);
            ShowScore();
            if (phase == Phase.Replay && !compared && runner.battle.Ended()) Compare();
            if (unsettled && !telling && Time.unscaledTime >= nextSend) TellAgain();
            if (phase != Phase.Fighting) return;
            if (runner.battle.Ended() || over)
            {
                phase = Phase.Settling;
                app.Windows.Close();
                LaySide();
                if (!byHand && !over && runner.orders.Count > 0) Banner();
                Settle();
            }
            else if (!sending && Time.unscaledTime >= nextSend) SendOrders();
        }

        /// <summary>Whoever puts the app aside may close it as well. Whoever comes back hears at once whether the battle still runs: the server does not wait for ever.</summary>
        private void OnApplicationPause(bool paused)
        {
            if (phase != Phase.Fighting) return;
            back |= !paused;
            if (!sending) SendOrders();
        }

        /// <summary>Orders go out while the battle runs, so that a dead battery costs seconds and not the battle.</summary>
        private async void SendOrders()
        {
            bool asks = back;
            if (!asks && runner.orders.Count <= sent) return;
            sending = true;
            nextSend = Time.unscaledTime + SendEvery;
            try
            {
                sent = await app.Client.SendOrders(offer.battleId, sent, runner.orders);
                if (asks) back = false;
            }
            catch (RequestFailed e)
            {
                over = e.code == "BATTLE_OVER"; // its time was up, for example while the app was in the background
                // after anything else the next message, or the last one, brings them all
            }
            finally
            {
                sending = false;
            }
        }

        /// <summary>A replay is the battle computed once more, from the same record with the same orders. Should one ever end differently, nobody is left in doubt about what counts.</summary>
        private void Compare()
        {
            compared = true;
            BattleResult was = replay.outcome?.result, now = runner.battle.Result();
            if (was == null || was.hash == now.hash) return;
            ShowStars(was);
            app.Windows.Tell(Texts.Get("replay"), column => TownWindows.Note(column, Texts.Get("replay.differs", was.stars, was.percent), null, 160, TextAnchor.MiddleCenter));
            _ = app.Client.Tell("replay", replay.battleId, "counted: " + Facts(was) + "; replay: " + Facts(now) + "; rules " + replay.record.simVersion);
        }

        private static string Facts(BattleResult r) => r.stars + " stars, " + r.percent + "%, step " + r.ticks + ", " + r.hash;

        private void Settle() => app.Run(async () =>
        {
            unsettled = false;
            Outcome o = await Finish();
            int rest = Mathf.CeilToInt((resultAt - Time.unscaledTime) * 1000);
            if (rest > 0) await Task.Delay(rest);
            if (this != null) Counted(o);
        }, Unsettled, "wait", Mathf.Max(0, resultAt - Time.unscaledTime) + 0.4f);

        /// <summary>What a battle has come to that was closed before its end this device cannot tell.</summary>
        private Task<Outcome> Finish() => app.Client.FinishBattle(offer.battleId, sent, runner.orders, over ? null : runner.battle.Result().hash);

        private void Counted(Outcome o)
        {
            if (o != null)
            {
                hud.gameObject.SetActive(false); // the result lies over the field alone
                bool differs = runner.battle.Result().hash != o.result.hash;
                app.Aftermath.Open(o, offer.opponent, offer.record, offer.battleId, offer.kind, over || back && differs, differs, late);
                return;
            }
            app.Return(offer.kind);
            app.Overlay.Notice(Texts.Get("battle.nobody"));
        }

        /// <summary>While the window says that the battle is not counted yet. The sooner the last orders arrive, the surer they count.</summary>
        private async void TellAgain()
        {
            telling = true;
            string code = null;
            Outcome o = null;
            try
            {
                o = await Finish();
            }
            catch (RequestFailed e)
            {
                code = e.code;
            }
            telling = false;
            nextSend = Time.unscaledTime + TellEvery;
            if (this == null || !unsettled || code != null && code != "BATTLE_OVER") return; // the player was faster, or it is still so
            unsettled = false;
            app.Windows.Forget();
            if (code == null) Counted(o);
            else Unsettled(code);
        }

        private void Unsettled(string code)
        {
            bool calledOff = code == "BATTLE_OVER";
            unsettled = !calledOff;
            late |= unsettled;
            app.Windows.Open(Texts.Get(calledOff ? "battle.calledOff.head" : "battle.unsettled"), column =>
            {
                Kit.Size(Kit.Label(column, calledOff ? Texts.Get("battle.calledOff") : Texts.Reason(code) + "\n\n" + Texts.Get("battle.unsettled.why"), 20, TextAnchor.MiddleCenter), -1, 200);
                RectTransform row = Kit.Size(Kit.Row(column, 24, TextAnchor.MiddleCenter), -1, 72);
                if (!calledOff) Kit.Size(Kit.Button(row, Texts.Get("again"), () => { app.Windows.Forget(); Settle(); }, Kit.Go), 220, 60);
                Kit.Size(Kit.Button(row, Texts.Get("home"), app.Windows.Close), 220, 60);
            }, app.GoHome);
        }

        // ---------------------------------------------------------------- fingers

        public bool Press(Vector2 screen)
        {
            poured = false;
            pour = PourEvery; // the first one goes as soon as the finger counts as resting
            return false;
        }

        public void Drag(Vector2 screen) { }
        public void Drop() { }

        public void Tap(Vector2 screen)
        {
            if (Time.unscaledTime < deaf) return;
            if (phase is Phase.Scouting or Phase.Fighting && !Emptied) Send(screen, true);
            Follow();
        }

        /// <summary>This finger has sent all of a kind: the next one wants a finger of its own.</summary>
        private bool Emptied => poured && (chosen == null || Left(chosen) == 0);

        /// <summary>The first order begins the battle.</summary>
        private void Follow()
        {
            if (phase == Phase.Scouting && runner.orders.Count + runner.sent.Count > 0) Begin();
        }

        /// <summary>A resting finger pours people out, one after the other, and one more when it is lifted: that is a tap as well.</summary>
        public bool Hold(Vector2 screen, float seconds)
        {
            if (phase is not (Phase.Scouting or Phase.Fighting) || Time.unscaledTime < deaf) return false;
            if (Emptied) return true;
            if (chosen == null || Left(chosen) == 0) NextKind();
            if (chosen == null || chosen.kind is not (Order.DEPLOY or Order.DETACH or BattleRunner.GUESTS)) return false; // tactics and the drone want a tap of their own
            pour += seconds;
            if (pour < PourEvery) return true;
            pour = 0;
            poured = true;
            Send(screen, false);
            Follow();
            return true;
        }

        /// <summary>The first kind of troops of which there is somebody left, or nobody.</summary>
        private void NextKind() => Choose(slots.Find(s => s.kind == Order.DEPLOY && Left(s) > 0));

        private void Send(Vector2 screen, bool aloud)
        {
            if (chosen == null || Left(chosen) == 0)
            {
                NextKind();
                if (chosen == null) return;
            }
            BattleRecord record = runner.battle.record;
            Vector3 p = app.Rig.Ground(screen);
            int x = Mathf.RoundToInt(p.x * 1000), y = Mathf.RoundToInt(p.z * 1000);
            bool plane = chosen.kind == Order.DEPLOY && record.unitStats[record.army[chosen.index].stat] is { plane: true } or { brings: > 0 };
            bool lands = chosen.kind switch { Order.DEPLOY => !plane, Order.INVOKE => OnFoot(record, record.tactics[chosen.index]), _ => chosen.kind is Order.DETACH or BattleRunner.GUESTS };
            // a helicopter lets them down right here, and who comes in from the edge can be sent everywhere but to wild land
            if (lands ? chosen.kind != Order.DEPLOY || runner.battle.Carrier(chosen.index, x, y) < 0 : plane && runner.battle.Wild(x, y)) Open(ref x, ref y);
            if (chosen.kind == Order.DEPLOY)
            {
                double turn = given++ * 2.4; // side by side, not inside each other
                int dx = (int)(Math.Cos(turn) * 350), dy = (int)(Math.Sin(turn) * 350);
                if (!plane && runner.Give(Order.DEPLOY, chosen.index, x + dx, y + dy)) return;
                if (runner.Give(Order.DEPLOY, chosen.index, x, y)) return; // a plane comes in from the edge and goes for what is nearest to this point
            }
            else if (chosen.kind == Order.INVOKE && BattleView.Flies(runner.battle.record.tactics[chosen.index]))
            {
                int edge = runner.battle.record.gridSize * 1000;
                if (x >= 0 && y >= 0 && x < edge && y < edge)
                {
                    runner.Send(chosen.kind, chosen.index, x, y);
                    return;
                }
            }
            else if (runner.Give(chosen.kind, chosen.index, x, y))
            {
                if (chosen.kind == Order.DETACH) chosen.called = true;
                if (chosen.kind == Order.RALLY) AsBefore();
                return;
            }
            if (lands) view.ShowClosedGround();
            if (!aloud) return;
            if (lands || plane && runner.battle.Wild(x, y)) app.Overlay.Notice(Texts.Get(runner.battle.Wild(x, y) ? "battle.wild" : "battle.closed"), true);
            else if (chosen.kind == Order.RALLY) app.Overlay.Notice(Texts.Get("battle.rally.nobody"), true);
            App.Sound.Play("no");
        }

        /// <summary>Does this tactic call somebody who has to stand somewhere?</summary>
        private static bool OnFoot(BattleRecord record, BattleRecord.TacticSlot tactic) =>
            tactic.kind == "troops" && (!record.unitStats[tactic.stat].plane || tactic.crew.Exists(c => !record.unitStats[c.stat].plane));

        /// <summary>Whoever is sent to closed ground lands beside it, if there is a place one step away at most. Fingers are not that exact.</summary>
        private void Open(ref int x, ref int y)
        {
            for (int step = 0; step <= 1000; step += 500)
                foreach ((int right, int up) in Around)
                {
                    if (!runner.battle.CanDeployAt(x + right * step, y + up * step)) continue;
                    x += right * step;
                    y += up * step;
                    return;
                }
        }
    }
}
