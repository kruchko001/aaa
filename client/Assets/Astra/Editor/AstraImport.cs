using UnityEditor;
using UnityEngine;

namespace Astra.EditorTools
{
    /// <summary>How the files written by tools/art/import_art.py and icon.py come into the project.</summary>
    public sealed class AstraImport : AssetPostprocessor
    {
        /// <summary>One more whenever something changes here: only then Unity imports what it has already imported.</summary>
        public override uint GetVersion() => 6;

        /// <summary>Sheets with the large pictures of windows: portraits, artifacts, lessons, and buildings that can be built.</summary>
        private static readonly string[] Large = { "people-", "museum-", "books-", "masters-", "menu" };

        private void OnPreprocessTexture()
        {
            TextureImporter t = (TextureImporter)assetImporter;
            if (assetPath.StartsWith("Assets/Astra/Icon/"))
            {
                t.npotScale = TextureImporterNPOTScale.None;
                t.mipmapEnabled = false;
                t.textureCompression = TextureImporterCompression.Uncompressed; // the editor makes the small sizes of it
                return;
            }
            if (!assetPath.StartsWith("Assets/Astra/Bundled/Art/")) return;
            bool ground = assetPath.EndsWith("/ground.png"), back = assetPath.Contains("/back-"), world = assetPath.StartsWith("Assets/Astra/Bundled/Art/World/");
            t.textureType = TextureImporterType.Default;
            t.npotScale = TextureImporterNPOTScale.None;
            t.alphaIsTransparency = !ground && !back;
            t.mipmapEnabled = !back; // zoomed out, a sheet is shown at less than half its size. The background of a window never is
            bool large = System.Array.Exists(Large, l => System.IO.Path.GetFileName(assetPath).StartsWith(l));
            t.ignoreMipmapLimit = !world && !large; // a weak phone leaves out the largest size of what stands in the world and of large pictures, and holds a quarter of it: see App. Letters and signs stay sharp
            t.filterMode = ground ? FilterMode.Trilinear : FilterMode.Bilinear;
            t.wrapMode = ground ? TextureWrapMode.Repeat : TextureWrapMode.Clamp;
            t.maxTextureSize = 4096;
            t.textureCompression = TextureImporterCompression.CompressedHQ;
            TextureImporterPlatformSettings phone = t.GetPlatformTextureSettings("Android");
            phone.overridden = true;
            phone.maxTextureSize = 4096;
            // Figures and buildings are five sixths of all pixels. In the game they are shown smaller than they are painted, and there nobody can tell the coarser
            // blocks from the finer ones, which would make the app 50 MB larger. 8x8 is too coarse: it eats into the cloth. What windows show stays finer.
            phone.format = world && !ground ? TextureImporterFormat.ASTC_6x6 : TextureImporterFormat.ASTC_5x5;
            t.SetPlatformTextureSettings(phone);
        }

        private void OnPreprocessAudio()
        {
            if (!assetPath.StartsWith("Assets/Astra/Bundled/Sound/")) return;
            AudioImporter a = (AudioImporter)assetImporter;
            AudioImporterSampleSettings s = a.defaultSampleSettings;
            bool music = assetPath.Contains("/music-");
            bool lengthy = new System.IO.FileInfo(assetPath).Length > 40_000; // unpacked it would take many times as much memory
            s.loadType = music ? AudioClipLoadType.Streaming : lengthy ? AudioClipLoadType.CompressedInMemory : AudioClipLoadType.DecompressOnLoad;
            s.preloadAudioData = false; // there are three hundred of them, and an evening needs a few dozen: see Sound.Play
            s.compressionFormat = AudioCompressionFormat.Vorbis;
            s.quality = music ? 0.4f : 0.6f;
            a.defaultSampleSettings = s;
        }
    }
}
