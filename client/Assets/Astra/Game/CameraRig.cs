using UnityEngine;

namespace Astra.Game
{
    /// <summary>The one camera: turned 45 degrees, looking down 48.6, no perspective, because that is how the pictures are painted: a tile is 112 wide and 84 high. Moves over the ground and zooms.</summary>
    internal sealed class CameraRig : MonoBehaviour
    {
        /// <summary>asin(84 / 112).</summary>
        public const float Pitch = 48.5904f;
        public static readonly Quaternion Facing = Quaternion.Euler(Pitch, 45, 0);
        private const float Nearest = 4f, Farthest = 24f, Distance = 80f;
        /// <summary>A shock is over after so many seconds. Two fingers may pull by so much further than the limit; let go, the picture springs back.</summary>
        private const float Shock = 0.4f, Slack = 1.18f;
        /// <summary>How the picture comes nearer when the player gets somewhere: from how much further away, and for how long. The first picture after
        /// loading may take long; so that it does not swallow the whole way, no picture counts for more than the last of these.</summary>
        private const float From = 1.22f, Nears = 0.7f, Hitch = 0.05f;
        private Camera lens;
        private Vector3 focus = Stage.Middle;
        private Vector3 glide;
        /// <summary>How strong the shock was, and what is left of it, from 1 to 0.</summary>
        private float shake, shaking;
        /// <summary>The size it comes from and goes to, and how much of the way is left, from 1 to 0.</summary>
        private float nearing, goal;

        public Camera Lens => lens;
        public Vector3 Focus => focus;
        public float Size => lens.orthographicSize;

        public static CameraRig Make()
        {
            GameObject o = new("Camera");
            CameraRig rig = o.AddComponent<CameraRig>();
            rig.lens = o.AddComponent<Camera>();
            o.AddComponent<AudioListener>();
            rig.lens.orthographic = true;
            rig.lens.orthographicSize = 11;
            rig.lens.nearClipPlane = 1;
            rig.lens.farClipPlane = Distance * 2;
            rig.lens.clearFlags = CameraClearFlags.SolidColor;
            rig.lens.backgroundColor = new Color(0.15f, 0.19f, 0.31f);
            rig.lens.cullingMask = ~(1 << Icons.Layer);
            rig.lens.eventMask = 0; // Unity need not look in every picture what lies under the finger: Pointer does that
            o.transform.rotation = Facing;
            return rig;
        }

        public void LookAt(Vector3 ground, float size)
        {
            focus = ground;
            glide = Vector3.zero;
            nearing = 0;
            lens.orthographicSize = size;
        }

        /// <summary>The player gets somewhere: the picture comes nearer until it has this size.</summary>
        public void Arrive(Vector3 ground, float size)
        {
            LookAt(ground, size * From);
            (nearing, goal) = (1, size);
        }

        /// <summary>The spot at this height that lies under a point of the screen.</summary>
        public Vector3 Ground(Vector2 screen, float height = 0)
        {
            Ray ray = lens.ScreenPointToRay(screen);
            return ray.origin + ray.direction * ((height - ray.origin.y) / ray.direction.y);
        }

        public Vector3 ToScreen(Vector3 world) => lens.WorldToScreenPoint(world);

        public void Pan(Vector2 from, Vector2 to)
        {
            Vector3 by = Ground(from) - Ground(to);
            Shift(by);
            glide = Vector3.Lerp(glide, by / Mathf.Max(Time.unscaledDeltaTime, 0.001f), 0.5f);
        }

        /// <summary>Zooms so that the spot under the fingers stays there.</summary>
        public void Zoom(float factor, Vector2 around)
        {
            Vector3 before = Ground(around);
            nearing = 0;
            float size = lens.orthographicSize;
            if (size < Nearest && factor > 1 || size > Farthest && factor < 1) factor = Mathf.Lerp(1, factor, 0.35f); // it gives way, but unwillingly
            lens.orthographicSize = Mathf.Clamp(size / factor, Nearest / Slack, Farthest * Slack);
            Shift(before - Ground(around));
        }

        public void StopGliding() => glide = Vector3.zero;

        public void Shake(float strength)
        {
            if (strength < shake * shaking) return;
            (shake, shaking) = (strength, 1);
        }

        private void Shift(Vector3 by)
        {
            focus = new Vector3(Mathf.Clamp(focus.x + by.x, 2, Stage.Size - 2), 0, Mathf.Clamp(focus.z + by.z, 2, Stage.Size - 2));
            Place();
        }

        private void Place() => transform.position = focus - transform.forward * Distance;

        private void LateUpdate()
        {
            if (glide.sqrMagnitude > 0.01f && !Input.GetMouseButton(0))
            {
                Shift(glide * Time.unscaledDeltaTime);
                glide *= Mathf.Exp(-6 * Time.unscaledDeltaTime);
            }
            float size = lens.orthographicSize, within = Mathf.Clamp(size, Nearest, Farthest);
            if (nearing > 0)
            {
                nearing = Mathf.Max(0, nearing - Mathf.Min(Time.unscaledDeltaTime, Hitch) / Nears);
                lens.orthographicSize = goal * Mathf.Lerp(1, From, nearing * nearing);
            }
            else if (size != within && Input.touchCount < 2) lens.orthographicSize = Mathf.Abs(size - within) < 0.01f ? within : Mathf.Lerp(size, within, 1 - Mathf.Exp(-12 * Time.unscaledDeltaTime));
            Place();
            if (shaking <= 0) return;
            transform.position += (transform.right * Mathf.Sin(Time.unscaledTime * 71) + transform.up * Mathf.Sin(Time.unscaledTime * 83)) * (shake * shaking);
            shaking -= Time.unscaledDeltaTime / Shock;
        }
    }
}
