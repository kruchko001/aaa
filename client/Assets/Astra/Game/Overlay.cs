using System;
using System.Collections.Generic;
using UnityEngine;
using UnityEngine.UI;

namespace Astra.Game
{
    /// <summary>Words that float over things in the world, and the one queue for messages to the player.</summary>
    internal sealed class Overlay : MonoBehaviour
    {
        private sealed class Rising
        {
            public Text text;
            public Vector3 at;
            public float age;
        }

        private const float NoticeSeconds = 2.4f, RiseSeconds = 1.3f, LongestStep = 0.1f;
        private static readonly Color Refusal = new(0.55f, 0.16f, 0.18f, 0.95f), News = new(0.1f, 0.38f, 0.36f, 0.95f); // to be read over anything
        private readonly List<Text> labels = new();
        private readonly List<Rising> rising = new();
        private readonly List<(string text, bool bad)> notices = new();
        private RectTransform world;
        private Image noticePanel;
        private Text noticeText;
        private CameraRig rig;
        private int used;
        private (string text, bool bad) said;
        private float noticeLeft;

        /// <summary>News waits, also what is on the screen already: something greater is to be seen at the moment. A refusal does not wait.</summary>
        public bool Holds { get; set; }
        /// <summary>Over a window a message lies on its title: below it are things to press and to read.</summary>
        public bool OverWindow { get; set; }
        /// <summary>The woman who shows a new player the way stands where a message would lie: it comes below her card.</summary>
        public bool UnderCard { get; set; }
        /// <summary>Somebody who wants to hear every message, also those that are not shown.</summary>
        public Action<string, bool> Said { get; set; }

        public static Overlay Make(CameraRig rig)
        {
            RectTransform canvas = Kit.Canvas("Overlay", 5, false);
            Overlay o = canvas.gameObject.AddComponent<Overlay>();
            o.rig = rig;
            o.world = Kit.Box(canvas, "World labels");
            RectTransform top = Kit.Canvas("Notices", 60, false);
            o.noticePanel = Kit.Pin(Kit.Panel(Kit.SafeArea(top), News, false), 0.5f, 1, 0, -92, 640, 56);
            o.noticeText = Kit.Label(o.noticePanel.transform, "", 21, TextAnchor.MiddleCenter);
            Kit.Fill(o.noticeText.rectTransform, 16, 4, 16, 4);
            o.noticePanel.gameObject.SetActive(false);
            return o;
        }

        /// <summary>One message after the other. The same one twice in a row is shown once.</summary>
        public void Notice(string text, bool bad = false)
        {
            Said?.Invoke(text, bad);
            if (noticeLeft > 0 && said.text == text)
            {
                noticeLeft = NoticeSeconds;
                return;
            }
            foreach ((string waiting, bool _) in notices)
                if (waiting == text) return;
            if (notices.Count < 5) notices.Add((text, bad));
        }

        /// <summary>Shows a word over a spot for this frame.</summary>
        public void Label(Vector3 at, string text, Color c, int size = 18)
        {
            if (used == labels.Count) labels.Add(NewText());
            Text t = labels[used++];
            if (!t.gameObject.activeSelf) t.gameObject.SetActive(true);
            if (t.text != text) t.text = text;
            t.fontSize = size;
            t.color = c;
            t.rectTransform.position = Flat(rig.ToScreen(at));
        }

        /// <summary>A word that rises and fades by itself, after so many seconds.</summary>
        public void Rise(Vector3 at, string text, Color c, int size = 22, float later = 0)
        {
            Text t = NewText();
            t.text = text;
            t.color = new Color(c.r, c.g, c.b, 0); // it is seen from the next picture on
            t.fontSize = size;
            t.rectTransform.position = Flat(rig.ToScreen(at));
            rising.Add(new Rising { text = t, at = at, age = -later });
        }

        public void ClearWorld()
        {
            foreach (Rising r in rising) Destroy(r.text.gameObject);
            rising.Clear();
        }

        private static Vector3 Flat(Vector3 v) => new(v.x, v.y, 0);

        private Text NewText()
        {
            Text t = Kit.Label(world, "", 18, TextAnchor.MiddleCenter);
            Kit.Pin(t, 0.5f, 0.5f, 0, 0, 300, 40);
            Outline line = t.gameObject.AddComponent<Outline>();
            line.effectColor = new Color(0.08f, 0.09f, 0.18f, 0.9f);
            line.effectDistance = new Vector2(1.5f, -1.5f);
            return t;
        }

        private void LateUpdate()
        {
            for (int i = used; i < labels.Count; i++)
                if (labels[i].gameObject.activeSelf) labels[i].gameObject.SetActive(false);
            used = 0;
            float step = Mathf.Min(Time.unscaledDeltaTime, LongestStep); // a phone that stutters must not swallow a message
            for (int i = rising.Count - 1; i >= 0; i--)
            {
                Rising r = rising[i];
                r.age += step;
                if (r.age < 0) continue;
                r.text.rectTransform.position = Flat(rig.ToScreen(r.at + Vector3.up * r.age * 1.2f));
                Color c = r.text.color;
                c.a = Mathf.Clamp01((RiseSeconds - r.age) * 2.5f);
                r.text.color = c;
                if (r.age < RiseSeconds) continue;
                Destroy(r.text.gameObject);
                rising.RemoveAt(i);
            }
            if (noticeLeft > 0 && Holds && !said.bad)
            {
                notices.Insert(0, said);
                noticeLeft = 0;
            }
            noticePanel.rectTransform.anchoredPosition = new Vector2(0, OverWindow ? -14 : UnderCard ? -166 : -92);
            noticeLeft -= step * (notices.Count > 0 ? 2 : 1); // hurry when others wait
            if (noticeLeft > 0) return;
            int next = notices.FindIndex(n => n.bad || !Holds);
            if (noticePanel.gameObject.activeSelf != next >= 0) noticePanel.gameObject.SetActive(next >= 0);
            if (next < 0) return;
            said = notices[next];
            notices.RemoveAt(next);
            noticeText.text = said.text;
            noticePanel.rectTransform.sizeDelta = new Vector2(640, Mathf.Max(56, noticeText.preferredHeight + 24));
            noticePanel.color = said.bad ? Refusal : News;
            noticeLeft = NoticeSeconds;
        }
    }
}
