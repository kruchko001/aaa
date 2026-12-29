using UnityEngine;
using UnityEngine.UI;

namespace Astra.Game
{
    /// <summary>
    /// On Android the app itself holds only the program. All bundles of pictures and sounds (see Store), the game data and the texts lie in a second file that is
    /// installed together with it: Android/obb/(id of the app)/main.(version code).(id of the app).obb. Unity opens it by itself, and nothing of it
    /// ever comes from the server. If it was forgotten or a bundle in it is damaged, this says so; without it there is not even a text to show.
    /// </summary>
    internal static class Obb
    {
        /// <summary>The file is here, and it was made together with this app: one of another build would show the wrong pictures or crash the game.</summary>
        public static bool Here
        {
            get
            {
#if UNITY_ANDROID && !UNITY_EDITOR
                TextAsset mark = Resources.Load<TextAsset>("astra-build");
                return mark != null && mark.text == Phone.Written("com.astra.build");
#else
                return true;
#endif
            }
        }

        private static string Name
        {
            get
            {
#if UNITY_ANDROID && !UNITY_EDITOR
                return $"main.{Phone.VersionCode}.{Application.identifier}.obb";
#else
                return Store.Folder + "/" + Store.Lost;
#endif
            }
        }

        public static void Say()
        {
            Debug.LogError("Astra: " + Name + (Store.Lost == null ? " is missing or belongs to another build" : " is damaged: " + Store.Lost));
            string text = Application.systemLanguage switch
            {
                SystemLanguage.German => "Ein Teil des Spiels fehlt auf diesem Gerät:\n{0}\n\nInstalliere Astra noch einmal, zusammen mit dieser Datei.\nDeine Stadt ist auf dem Server sicher.",
                SystemLanguage.French => "Une partie du jeu manque sur cet appareil :\n{0}\n\nInstallez Astra à nouveau, avec ce fichier.\nVotre ville est en sécurité sur le serveur.",
                SystemLanguage.Spanish => "Falta una parte del juego en este dispositivo:\n{0}\n\nInstala Astra otra vez, junto con este archivo.\nTu ciudad está a salvo en el servidor.",
                _ => "A part of the game is missing on this device:\n{0}\n\nInstall Astra again, together with this file.\nYour town is safe on the server.",
            };
            GameObject o = new("Missing", typeof(Canvas), typeof(CanvasScaler));
            o.GetComponent<Canvas>().renderMode = RenderMode.ScreenSpaceOverlay;
            o.GetComponent<Canvas>().sortingOrder = 100; // over everything, should the game have begun already
            CanvasScaler scaler = o.GetComponent<CanvasScaler>();
            (scaler.uiScaleMode, scaler.referenceResolution, scaler.matchWidthOrHeight) = (CanvasScaler.ScaleMode.ScaleWithScreenSize, new Vector2(1280, 720), 1);
            Image back = new GameObject("Back").AddComponent<Image>();
            Text words = new GameObject("Text").AddComponent<Text>();
            foreach (Graphic g in new Graphic[] { back, words })
            {
                g.transform.SetParent(o.transform, false);
                (g.rectTransform.anchorMin, g.rectTransform.anchorMax, g.rectTransform.sizeDelta) = (Vector2.zero, Vector2.one, g == back ? Vector2.zero : new Vector2(-160, 0));
            }
            back.color = new Color(0.1f, 0.08f, 0.06f);
            words.font = Resources.GetBuiltinResource<Font>("LegacyRuntime.ttf");
            (words.fontSize, words.alignment, words.text) = (26, TextAnchor.MiddleCenter, string.Format(text, Name));
        }
    }
}
