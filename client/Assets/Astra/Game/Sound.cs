using System.Collections.Generic;
using UnityEngine;

namespace Astra.Game
{
    /// <summary>
    /// Sounds by role, like the pictures. A role may have several recordings (bow-1, bow-2): one of them is played, never quite at the same pitch.
    /// There are only so many voices: what finds none is left out, for in a large battle nobody would hear it. Music and sounds have a switch each.
    /// </summary>
    internal sealed class Sound : MonoBehaviour
    {
        private const string MusicKey = "astra.music", SoundKey = "astra.sound", OldKey = "astra.muted";
        /// <summary>How loud a sound is at its loudest. The music is measured by the same.</summary>
        private const float Full = 0.6f;
        /// <summary>For each piece of music how loud it is, and the seconds in which it comes and goes.</summary>
        private static readonly Dictionary<string, (float loud, float comes, float goes)> Pieces = new()
        {
            ["music-home"] = (0.75f * Full, 5.5f, 1.5f), ["music-guide"] = (0.75f * Full, 5.5f, 1.5f), ["music-before"] = (0.7f * Full, 1.5f, 1.5f), ["music-battle"] = (0.7f * Full, 0, 0.5f),
            ["music-win"] = (0.7f * Full, 0, 0.5f), ["music-lose"] = (0.7f * Full, 0.1f, 1.5f), ["music-commander"] = (0.7f * Full, 1.5f, 1.5f), ["jingle"] = (0.7f * Full, 0, 0.5f),
        };
        /// <summary>At most so many of one role at a time, and never two within this many seconds: forty bows are not forty times as loud.</summary>
        private const int Alike = 3;
        private const float Apart = 0.05f;

        /// <summary>One loudspeaker, and what it says just now.</summary>
        private sealed class Voice
        {
            public AudioSource source;
            public string role = "";
        }

        /// <summary>The recordings of one role, which of them was heard last, when that was, and when somebody asked for the role last.</summary>
        private sealed class Part
        {
            public readonly List<(string bundle, string name)> recordings = new();
            /// <summary>Those that have been needed; the others are not even open.</summary>
            public readonly Dictionary<int, AudioClip> open = new();
            public int last = -1;
            public float heard = -1, asked = -1;

            /// <summary>Nothing is read before it is heard for the first time. Null if it is lost.</summary>
            public AudioClip Clip(int i)
            {
                if (open.TryGetValue(i, out AudioClip c) && c != null) return c;
                c = Store.Load<AudioClip>(recordings[i].bundle, "Sound/" + recordings[i].name + ".ogg");
                if (c != null && c.loadState == AudioDataLoadState.Unloaded) c.LoadAudioData();
                return open[i] = c;
            }
        }

        private readonly Dictionary<string, Part> parts = new();
        private readonly Dictionary<string, AudioSource> loops = new();
        private Voice[] voices;
        private AudioSource music, noise;
        private bool musicOn, soundOn;
        private string playing = "", wanted = "";
        private float hushed;

        /// <summary>A piece that is switched off waits where it is and goes on from there.</summary>
        public bool MusicOn
        {
            get => musicOn;
            set
            {
                PlayerPrefs.SetInt(MusicKey, value ? 1 : 0);
                musicOn = value;
                if (!value) music.Pause();
                else if (playing == wanted) music.UnPause(); // another piece begins by itself
            }
        }

        public bool SoundOn
        {
            get => soundOn;
            set
            {
                PlayerPrefs.SetInt(SoundKey, value ? 1 : 0);
                soundOn = value;
                noise.mute = !value;
                foreach (Voice v in voices) v.source.mute = !value;
                foreach (AudioSource s in loops.Values) s.mute = !value;
            }
        }

        public static Sound Make()
        {
            Sound s = new GameObject("Sound").AddComponent<Sound>();
            s.voices = new Voice[Device.Weak ? 10 : 30];
            for (int i = 0; i < s.voices.Length; i++) s.voices[i] = new Voice { source = s.gameObject.AddComponent<AudioSource>() };
            s.music = s.gameObject.AddComponent<AudioSource>();
            s.noise = s.gameObject.AddComponent<AudioSource>();
            int before = 1 - PlayerPrefs.GetInt(OldKey, 0); // there was one switch for both once
            s.musicOn = PlayerPrefs.GetInt(MusicKey, before) == 1; // asked once: a battle makes hundreds of sounds
            s.SoundOn = PlayerPrefs.GetInt(SoundKey, before) == 1;
            foreach (string bundle in new[] { "music", "sounds" })
            foreach (string name in Store.Names(bundle, "Sound"))
            {
                if (name.StartsWith("music-") != (bundle == "music")) continue; // the editor lists both together
                int cut = name.LastIndexOf('-');
                string role = cut > 0 && int.TryParse(name.Substring(cut + 1), out _) ? name.Substring(0, cut) : name;
                if (!s.parts.TryGetValue(role, out Part part)) s.parts[role] = part = new Part();
                part.recordings.Add((bundle, name));
            }
            return s;
        }

        /// <summary>Lets go of everything that is not heard just now: see Store.Tidy.</summary>
        public void Forget()
        {
            foreach (Part p in parts.Values) p.open.Clear();
            foreach (Voice v in voices) if (!v.source.isPlaying) v.source.clip = null;
            if (!noise.isPlaying) noise.clip = null;
            foreach (string role in new List<string>(loops.Keys))
            {
                if (loops[role].isPlaying) continue;
                Destroy(loops[role]);
                loops.Remove(role);
            }
        }

        public bool Has(string role) => parts.ContainsKey(role);

        public void Play(string role, float volume = Full)
        {
            if (!soundOn || !parts.TryGetValue(role, out Part part)) return;
            float now = Time.unscaledTime;
            if (now == part.asked || now - part.heard < Apart) return; // a crowd asks hundreds of times for one picture: the first answer is for all
            part.asked = now;
            Voice free = null;
            int alike = 0;
            foreach (Voice v in voices)
                if (!v.source.isPlaying) free = v;
                else if (v.role == role && ++alike == Alike) return;
            if (free == null) return;
            int many = part.recordings.Count;
            part.last = many == 1 ? 0 : part.last < 0 ? Random.Range(0, many) : (part.last + Random.Range(1, many)) % many; // not the same one twice
            part.heard = now;
            AudioClip clip = part.Clip(part.last);
            if (clip == null) return;
            free.role = role;
            free.source.clip = clip;
            free.source.volume = volume;
            free.source.pitch = Random.Range(0.96f, 1.04f);
            free.source.Play();
        }

        /// <summary>Something that goes on, such as a fire. It ends with a volume of 0.</summary>
        public void Loop(string role, float volume)
        {
            if (!loops.TryGetValue(role, out AudioSource s))
            {
                if (volume <= 0 || !parts.TryGetValue(role, out Part part)) return;
                loops[role] = s = gameObject.AddComponent<AudioSource>();
                (s.clip, s.loop, s.mute) = (part.Clip(0), true, !soundOn);
            }
            s.volume = volume;
            if (volume > 0 != s.isPlaying)
                if (volume > 0) s.Play();
                else s.Stop();
        }

        /// <summary>The noise of a whole field. It is asked for again and again while the fight goes on; what has begun is always played to its end.</summary>
        public void Noise(string role, float volume)
        {
            if (!soundOn || noise.isPlaying || !parts.TryGetValue(role, out Part part)) return;
            (noise.clip, noise.volume) = (part.Clip(0), volume);
            noise.Play();
        }

        /// <summary>
        /// The piece that belongs to what is on the screen; it may be asked for in every picture. The old one goes before the new one comes.
        /// A piece that is asked for while music is off is there as soon as it is switched on.
        /// </summary>
        public void Music(string role)
        {
            if (parts.ContainsKey(role)) wanted = role;
        }

        /// <summary>The music makes room for something else for so many seconds.</summary>
        public void Hush(float seconds) => hushed = Time.unscaledTime + seconds;

        private void Update()
        {
            if (!musicOn || wanted.Length == 0) return;
            float dt = Time.unscaledDeltaTime;
            bool hush = Time.unscaledTime < hushed;
            (float loud, float comes, float goes) = playing.Length == 0 ? default : Pieces[playing];
            if (playing == wanted)
            {
                float to = hush ? 0 : loud;
                if (music.volume != to) music.volume = Mathf.MoveTowards(music.volume, to, hush ? dt * loud / goes : comes == 0 ? loud : dt * loud / comes);
                return;
            }
            if (music.isPlaying && music.volume > 0)
            {
                music.volume -= dt * loud / goes;
                return;
            }
            if (hush) return;
            playing = wanted;
            music.clip = parts[playing].Clip(0);
            music.loop = playing is not ("music-win" or "music-lose" or "jingle");
            music.volume = Pieces[playing].comes == 0 ? Pieces[playing].loud : 0; // some begin at once
            music.Play();
        }
    }
}
