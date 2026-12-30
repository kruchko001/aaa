using UnityEngine;
using UnityEngine.EventSystems;
using UnityEngine.UI;

namespace Astra.Game
{
    /// <summary>
    /// How a button or a plate looks. A button is a part of the window sheet and has another one for being pressed; what is written on it
    /// lies on its face, which ends well over its lower edge. A skin without such a part is flat: a row in a well, in a colour of its own, or a strip of paper.
    /// </summary>
    internal sealed class Skin
    {
        /// <summary>The parts it shows: as it lies there, while it is pressed, and when nothing can be done with it.</summary>
        public readonly string up, down, off;
        /// <summary>What a plate of this skin is made of, and what it is coloured with.</summary>
        public readonly string plate = "row";
        public readonly Color shade;
        /// <summary>The colour of the words, and of the thin rim around them; and what the picture of a card is dyed with.</summary>
        public readonly Color ink, rim, dye = Color.white;
        /// <summary>The height of the picture by itself, in units of the screen. On a lower button its corners are smaller.</summary>
        public readonly float high;
        /// <summary>The face: where it begins and ends, as shares of the height from below.</summary>
        public readonly float floor, roof;

        /// <summary>A button of clay.</summary>
        public Skin(string part, Color shade, Color ink, Color rim, string off = "dead")
        {
            (up, down, this.off) = (part, part + "-down", off);
            (this.shade, this.ink, this.rim) = (shade, ink, rim);
            (high, floor, roof) = (74, 0.27f, 0.97f);
        }

        /// <summary>A flat plate.</summary>
        public Skin(Color shade)
        {
            this.shade = shade;
            ink = Kit.Ink;
            roof = 1;
        }

        /// <summary>A strip of paper. Its lower edge is a part of its picture.</summary>
        public Skin(string plate, Color shade, Color ink)
        {
            (this.plate, this.shade, this.ink) = (plate, shade, ink);
            (floor, roof) = (0.17f, 0.96f);
        }

        /// <summary>A picture that says by itself what it does, or a round button with a picture on it.</summary>
        public Skin(string part, string down, string off, float floor, Color? words = null)
        {
            (up, this.down, this.off) = (part, down, off);
            (ink, rim) = (words ?? Kit.Ink, words == null ? new Color(0.12f, 0.08f, 0.05f, 0.9f) : Color.clear);
            (this.floor, roof) = (floor, 0.97f);
        }

        /// <summary>A card: grey when there is nothing left of what it stands for.</summary>
        public Skin(string part, string off, Color dye)
        {
            (up, down, this.off, this.dye) = (part, part, off, dye);
            (ink, rim) = (Kit.Ink, new Color(0.12f, 0.08f, 0.05f, 0.9f));
            (high, floor, roof) = (143, 0.08f, 0.96f);
        }

        public bool Flat => up == null;
    }

    /// <summary>A button in its skin: pressed, it shows another picture, and what lies on its face sinks in with it.</summary>
    internal sealed class Key : Button
    {
        /// <summary>How far the face sinks in, as a share of the height.</summary>
        private const float Sunk = 0.065f;

        /// <summary>
        /// Held down, it begins to do its work again and again after this time, and ever faster: with every second a sum grows by 1 and by three times
        /// the square of the time it has been held, and each time the sum is this much it does its work once more, but never twice within one picture.
        /// </summary>
        private const float After = 0.45f, Ripe = 0.5f;
        /// <summary>Each time it does so its face swells by this much, for so many seconds.</summary>
        private const float Swells = 0.1f, SwellsFor = 0.1f;

        private Skin skin;
        private CanvasGroup faint;
        private float held, sum, swell;
        private bool repeated;
        private Text words;
        private Outline rim;

        /// <summary>A small sign that takes touches from beside it as well: see Kit.Suit.</summary>
        internal bool reaches;

        /// <summary>What lies on it belongs in here.</summary>
        public RectTransform Face { get; private set; }

        /// <summary>Held down, it goes on as long as this says so. Without it a button does its work once for every tap.</summary>
        public System.Func<bool> Repeats { get; set; }

        public Skin Skin
        {
            get => skin;
            set
            {
                if (skin == value) return;
                skin = value;
                if (words != null) words.color = skin.ink;
                if (rim != null) rim.effectColor = skin.rim;
                DoStateTransition(currentSelectionState, true);
                OnRectTransformDimensionsChange();
            }
        }

        /// <summary>To be called once, before it is used.</summary>
        public Key Make(Skin first)
        {
            transition = Transition.None; // it is done below
            Face = Kit.Box(transform, "Face");
            Skin = first;
            return this;
        }

        public Text Say(string text, int size, TextAnchor align)
        {
            words = Kit.Label(Face, text, size, align, skin.ink);
            if (!skin.Flat && skin.rim.a > 0) rim = Kit.Rim(words, skin.rim);
            return words;
        }

        private void Update()
        {
            float dt = Time.unscaledDeltaTime;
            if (swell > 0)
            {
                swell = Mathf.Max(0, swell - dt);
                Face.localScale = Vector3.one * (1 + Swells * Mathf.Sin(Mathf.PI * swell / SwellsFor));
            }
            if (Repeats == null || !IsPressed() || !IsInteractable())
            {
                held = sum = 0;
                return;
            }
            if (held == 0) repeated = false;
            held += dt;
            if (held < After) return;
            sum += (1 + 3 * held * held) * dt;
            if (sum < Ripe) return;
            sum = 0;
            if (!Repeats()) return;
            (repeated, swell) = (true, SwellsFor);
            onClick.Invoke();
        }

        public override void OnPointerClick(PointerEventData e)
        {
            if (repeated) repeated = false; // it has done its work already
            else base.OnPointerClick(e);
        }

        protected override void DoStateTransition(SelectionState state, bool instant)
        {
            if (skin == null || image == null) return;
            bool down = state == SelectionState.Pressed, off = state == SelectionState.Disabled;
            if (skin.Flat)
            {
                Kit.Dress(image, skin.plate);
                Color c = skin.shade;
                image.color = down ? new Color(c.r * 0.6f + 0.12f, c.g * 0.6f + 0.1f, c.b * 0.6f + 0.06f, c.a) : c;
            }
            else
            {
                Kit.Dress(image, off ? skin.off : down ? skin.down : skin.up);
                image.color = off ? skin.off == skin.up ? new Color(0.6f, 0.6f, 0.6f, 0.8f) : Color.white : down && skin.down == skin.up ? skin.dye * 0.8f : skin.dye;
            }
            float sunk = down && !skin.Flat ? Sunk : 0;
            Face.anchorMin = new Vector2(0, skin.floor - sunk);
            Face.anchorMax = new Vector2(1, skin.roof - sunk);
            Face.offsetMin = Face.offsetMax = Vector2.zero;
            if (off && faint == null) faint = Face.gameObject.AddComponent<CanvasGroup>();
            if (faint != null) faint.alpha = off ? 0.6f : 1;
        }

        protected override void OnRectTransformDimensionsChange()
        {
            base.OnRectTransformDimensionsChange();
            float high = ((RectTransform)transform).rect.height;
            if (skin != null && image != null && high > 0) image.pixelsPerUnitMultiplier = Mathf.Max(1, skin.high / high);
        }
    }
}
