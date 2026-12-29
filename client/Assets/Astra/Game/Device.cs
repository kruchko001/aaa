using Astra.Trial;
using UnityEngine;

namespace Astra.Game
{
    /// <summary>What this phone can do. It changes how much is drawn, never what happens.</summary>
    internal static class Device
    {
        public static readonly bool Weak = Measures.IsWeak(SystemInfo.systemMemorySize, SystemInfo.processorCount) || Pretended;

        /// <summary>Started with -astra-weak a computer shows what a weak phone shows. Only in builds for development.</summary>
        private static bool Pretended =>
#if UNITY_EDITOR || DEVELOPMENT_BUILD
            System.Array.IndexOf(System.Environment.GetCommandLineArgs(), "-astra-weak") >= 0;
#else
            false;
#endif

        public static int PicturesPerSecond => Weak ? 30 : 60;
    }
}
