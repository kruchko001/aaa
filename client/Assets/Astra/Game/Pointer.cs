using System.Collections.Generic;
using UnityEngine;
using UnityEngine.EventSystems;

namespace Astra.Game
{
    /// <summary>What the scene on screen does with a finger that is not on a button.</summary>
    internal interface IPointerUser
    {
        /// <summary>True takes the finger: its moves come to Drag instead of moving the camera.</summary>
        bool Press(Vector2 screen);
        void Drag(Vector2 screen);
        void Drop();
        void Tap(Vector2 screen);
        /// <summary>Every frame while a finger rests on one spot. False if that means nothing here: then it is still a tap or a drag.</summary>
        bool Hold(Vector2 screen, float seconds);
    }

    /// <summary>
    /// The only place that reads touches and the mouse for the world. It alone decides whether a touch
    /// is a tap, a hold, a drag or a pinch, so no two systems can react to the same finger.
    /// </summary>
    internal sealed class Pointer : MonoBehaviour
    {
        /// <summary>Spent: the finger that stays after a pinch does nothing until it is lifted.</summary>
        private enum Mode { Idle, Pressed, Holding, Taken, Camera, Pinch, Spent }

        private const float HoldAfter = 0.5f;
        /// <summary>A finger is never quite still: so many pixels are still a tap on a screen of this many dots an inch, and fewer on a finer one.</summary>
        private const float Slack = 25, Dots = 264;
        private const int Mouse = -1;
        private readonly List<RaycastResult> under = new();
        /// <summary>
        /// The fingers on the world, in the order they came. Each is known by its number: on a slow phone one is lifted and the next comes down within
        /// the same picture. A finger that came down on a button belongs to the button, so one thumb can choose troops while the other deploys them.
        /// </summary>
        private readonly List<int> fingers = new();
        private CameraRig rig;
        private IPointerUser user;
        private Mode mode;
        private Vector2 start, last;
        private float since, spread;

        /// <summary>The scene that gets the fingers. One that is down while the scene changes means nothing to the next.</summary>
        public IPointerUser User
        {
            get => user;
            set
            {
                user = value;
                fingers.Clear();
                mode = Mode.Idle;
            }
        }

        /// <summary>Windows wait with rebuilding while a finger is down: a button must not vanish under it.</summary>
        public static bool Down => Input.GetMouseButton(0) || Input.touchCount > 0;

        public static Pointer Make(CameraRig rig)
        {
            Pointer p = rig.gameObject.AddComponent<Pointer>();
            p.rig = rig;
            return p;
        }

        private void Update()
        {
            if (user == null) return;
            float wheel = Input.mouseScrollDelta.y;
            if (wheel != 0 && !OverUi(Input.mousePosition)) rig.Zoom(1 + wheel * 0.1f, Input.mousePosition);

            for (int i = fingers.Count - 1; i >= 0; i--)
                if (Look(fingers[i], out Vector2 at) is TouchPhase.Began or TouchPhase.Ended or TouchPhase.Canceled) Lift(i);
                else if (i == 0 && fingers.Count == 1) Rest(at);
            if (fingers.Count >= 2) Pinch();

            for (int i = 0; i < Input.touchCount; i++)
                if (Input.GetTouch(i) is { phase: TouchPhase.Began } t) Land(t.fingerId, t.position);
            if (Input.touchCount == 0 && Input.GetMouseButtonDown(0)) Land(Mouse, Input.mousePosition);
        }

        /// <summary>What a finger does and where it is. One that has just begun is another finger under the same number: the earlier one is gone.</summary>
        private TouchPhase Look(int finger, out Vector2 at)
        {
            at = finger == Mouse ? Input.mousePosition : last;
            if (finger == Mouse) return Input.GetMouseButton(0) ? TouchPhase.Moved : TouchPhase.Ended;
            for (int i = 0; i < Input.touchCount; i++)
            {
                Touch t = Input.GetTouch(i);
                if (t.fingerId != finger) continue;
                if (t.phase != TouchPhase.Began) at = t.position;
                return t.phase;
            }
            return TouchPhase.Ended;
        }

        private void Land(int finger, Vector2 at)
        {
            if (OverUi(at)) return;
            fingers.Add(finger);
            if (fingers.Count == 1) Begin(at);
        }

        private void Begin(Vector2 at)
        {
            start = last = at;
            since = 0;
            rig.StopGliding();
            mode = user.Press(at) ? Mode.Taken : Mode.Pressed;
        }

        private void Rest(Vector2 at)
        {
            if (mode == Mode.Spent) return;
            Move(at);
            since += Time.unscaledDeltaTime;
            if (mode is not (Mode.Pressed or Mode.Holding) || since <= HoldAfter) return;
            bool rests = user.Hold(at, Time.unscaledDeltaTime);
            if (mode != Mode.Idle) mode = rests ? Mode.Holding : Mode.Pressed; // or another scene has come with it
        }

        private void Move(Vector2 at)
        {
            float slack = Screen.dpi > 0 ? Mathf.Round(Slack * Dots / Screen.dpi) : Slack;
            if (mode == Mode.Pressed && (at - start).magnitude > slack) mode = Mode.Camera;
            if (mode == Mode.Taken) user.Drag(at);
            else if (mode == Mode.Camera) rig.Pan(last, at);
            last = at;
        }

        private void Lift(int i)
        {
            bool taps = Look(fingers[i], out Vector2 at) != TouchPhase.Canceled; // or the phone itself has taken the finger away, for a swipe of its own
            fingers.RemoveAt(i);
            if (mode == Mode.Pinch) mode = Mode.Spent;
            else if (i == 0 && mode != Mode.Spent)
            {
                Move(at);
                if (mode is Mode.Pressed or Mode.Holding && taps) user.Tap(at); // also after a rest, however long
                else if (mode == Mode.Taken) user.Drop();
                if (fingers.Count > 0) // the next one was a little too early
                {
                    Look(fingers[0], out at);
                    Begin(at);
                }
            }
            if (fingers.Count == 0) mode = Mode.Idle;
        }

        private void Pinch()
        {
            Look(fingers[0], out Vector2 a);
            Look(fingers[1], out Vector2 b);
            Vector2 middle = (a + b) / 2;
            float wide = Mathf.Max(1, (a - b).magnitude);
            if (mode != Mode.Pinch)
            {
                if (mode == Mode.Taken) user.Drop();
                mode = Mode.Pinch;
            }
            else
            {
                rig.Pan(last, middle);
                rig.Zoom(wide / spread, middle);
                rig.StopGliding();
            }
            spread = wide;
            last = middle;
        }

        private void OnApplicationFocus(bool focused)
        {
            if (focused || user == null) return;
            if (mode == Mode.Taken) user.Drop();
            fingers.Clear();
            mode = Mode.Idle;
        }

        private bool OverUi(Vector2 at)
        {
            under.Clear();
            EventSystem.current.RaycastAll(new PointerEventData(EventSystem.current) { position = at }, under);
            return under.Count > 0;
        }
    }
}
