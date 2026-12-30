using System;
using UnityEngine;
using UnityEngine.UI;

namespace Astra.Game
{
    /// <summary>
    /// After three hours of play without a break the game asks whether somebody is still there: a number of six digits is to be typed within half a minute.
    /// The right one brings another three hours, and without it the game stops as it does when nobody has touched the phone for long.
    /// The number is the app's own, and the server hears nothing of it.
    /// </summary>
    internal sealed class Presence
    {
        /// <summary>So many seconds there are for an answer.</summary>
        private const float Patience = 30;
        private readonly App app;
        private readonly float every;
        private readonly Action stop;
        /// <summary>What is to be typed, null while nobody is asked.</summary>
        private string number;
        private string typed = "";
        private float next, until;

        public Presence(App app, float every, Action stop) => (this.app, this.every, this.stop) = (app, every, stop);

        /// <summary>The player has signed in, has come back from a break, or has just shown to be there.</summary>
        public void Begin()
        {
            next = Time.unscaledTime + every;
            Withdraw();
        }

        private void Withdraw()
        {
            if (number == null) return;
            number = null;
            if (Open) app.Windows.Close();
        }

        /// <summary>Every picture. may: nothing is on the screen that must not be disturbed. Otherwise the question waits, and if it was open it is asked anew after that.</summary>
        public void Look(bool may)
        {
            if (number == null)
            {
                if (!may || Time.unscaledTime < next) return;
                (number, typed, until) = (UnityEngine.Random.Range(100_000, 999_999).ToString(), "", Time.unscaledTime + Patience);
            }
            if (!may) Withdraw();
            else if (Time.unscaledTime >= until)
            {
                Begin();
                stop();
            }
            else if (!Open) app.Windows.Over(Texts.Get("presence"), Show); // also if somebody has only closed it
        }

        private bool Open => app.Windows.IsOpen && app.Windows.Title == Texts.Get("presence");

        /// <summary>What has to be read and touched stands at the top: a phone's keyboard covers the lower half.</summary>
        private void Show(RectTransform column)
        {
            Kit.Size(Kit.Label(Kit.Plate(column, 84), number, 52, TextAnchor.MiddleCenter, Kit.Gold), -1, 66, 1);
            RectTransform enter = Kit.Plate(column, 72);
            Kit.Size(Kit.Input(enter, Texts.Get("presence.type"), typed, 6, s => typed = s), -1, 50, 1).contentType = InputField.ContentType.IntegerNumber;
            Kit.Size(Kit.Button(enter, Texts.Get("ok"), Answer, Kit.Go), 110, 56).name = "Button presence";
            Text left = Kit.Size(Kit.Label(column, "", 20, TextAnchor.MiddleCenter, Kit.Gold), -1, 34);
            app.Windows.Live(() => left.text = Texts.Get("presence.left", Texts.Time((long)((until - Time.unscaledTime) * 1000))));
            TownWindows.Note(column, Texts.Get("presence.why"), Kit.Ink, 90, TextAnchor.MiddleCenter);
        }

        private void Answer()
        {
            if (typed.Trim() != number)
            {
                app.Overlay.Notice(Texts.Get("presence.wrong"), true);
                return;
            }
            Begin();
        }
    }
}
