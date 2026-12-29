using System;
using Astra.Sim;
using UnityEngine;
using UnityEngine.UI;

namespace Astra.Game
{
    /// <summary>The settings, on a slab that comes from the right and leaves the town in sight, and the languages.</summary>
    internal sealed class SettingsWindow
    {
        private const float Wide = 258, High = 62;
        private readonly App app;

        public SettingsWindow(App app) => this.app = app;

        public void Open() => app.Windows.Open(Texts.Get("settings"), column =>
        {
            app.Windows.Tray();
            RectTransform row = Row(column);
            Switch(row, Texts.Get("settings.audio"), "settings.music", App.Sound.MusicOn, () => App.Sound.MusicOn = !App.Sound.MusicOn);
            Switch(row, "", "settings.sound", App.Sound.SoundOn, () => App.Sound.SoundOn = !App.Sound.SoundOn);
            row = Row(column);
            Cell(row, Texts.Get("settings.language"), Texts.Get("language.name"), Languages).name = "Button settings.language";
            Switch(row, "", "settings.reminders", App.Reminds, () => app.LetRemind(!App.Reminds));
            row = Row(column);
            Cell(row, "", Texts.Get("encyclopedia"), () => app.Encyclopedia.Open()).name = "Button encyclopedia";
            Cell(row, "", Texts.Get("link"), app.Link.Open).name = "Button link";
#if UNITY_EDITOR || DEVELOPMENT_BUILD
            Cell(Row(column), "", Texts.Get("trial"), () => PhoneTrial.Ask(app)).Skin = Kit.Plain;
#endif
            void Said(string text, int size) => Kit.Label(column, text, size, TextAnchor.UpperCenter, Kit.Brown);
            Said(Texts.Get("settings.guest"), 16);
            Said(Texts.Get("settings.version", Application.version, app.Client.Content.version, BattleRecord.SIM_VERSION), 14);
        });

        private static RectTransform Row(RectTransform column) => Kit.Size(Kit.Row(column, 14, TextAnchor.UpperCenter), -1, High + 24);

        /// <summary>A button with a few small words over it.</summary>
        private static Key Cell(RectTransform row, string over, string words, Action go)
        {
            RectTransform cell = Kit.Size(Kit.Column(row, 0, TextAnchor.LowerCenter), Wide, High + 24);
            Kit.Size(Kit.OneLine(Kit.Label(cell, over, 16, TextAnchor.LowerCenter, Kit.Faded)), Wide, 24).fontStyle = FontStyle.Italic;
            return Kit.Size(Kit.Button(cell, words, go, Kit.Go, null, 21), Wide, High);
        }

        /// <summary>The same with a box that is ticked while the thing is on.</summary>
        private void Switch(RectTransform row, string over, string key, bool on, Action turn)
        {
            Key b = Cell(row, over, Texts.Get(key), () =>
            {
                turn();
                app.Windows.Rebuild();
            });
            b.name = "Button " + key;
            Kit.Tick(b.Face, on, 0, 0.5f, 14, 0, 34);
            Kit.Fill(b.GetComponentInChildren<Text>().rectTransform, 46, 0, 8, 0);
            Kit.Suit(b, Wide - 46, High);
        }

        /// <summary>Each language in its own words: whoever took a wrong one finds the way back.</summary>
        private void Languages() => app.Windows.Open(Texts.Get("settings.language"), column =>
        {
            app.Windows.Tray();
            foreach ((string id, string name, string ask, string yes) in Texts.Languages())
            {
                Key b = Kit.Size(Kit.Button(column, name, () => app.Windows.Ask(name, ask, yes, () =>
                {
                    Texts.Choose(id);
                    app.StartAnew();
                }, Languages), Kit.Go, null, 22), -1, High);
                b.name = "Button language " + id;
                b.interactable = id != Texts.Language; // it is the one that is spoken
            }
        }, Open);
    }
}
