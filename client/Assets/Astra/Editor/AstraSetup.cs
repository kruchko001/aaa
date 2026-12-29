using System.IO;
using UnityEditor;
using UnityEditor.Build;
using UnityEditor.SceneManagement;
using UnityEngine;
using UnityEngine.SceneManagement;

namespace Astra.EditorTools
{
    /// <summary>
    /// Brings a fresh checkout into shape on first load: settings, the (empty) start scene and the build list.
    /// Everything it sets is written here in one place, and running it again changes nothing.
    /// </summary>
    [InitializeOnLoad]
    public static class AstraSetup
    {
        public const string ScenePath = "Assets/Astra/Main.unity";

        private const string MaterialPath = "Assets/Astra/Resources/AstraSolidMaterial.mat";

        static AstraSetup() => EditorApplication.delayCall += () =>
        {
            if (!Application.isBatchMode && !File.Exists(ScenePath)) Run();
        };

        [MenuItem("Astra/Set up project")]
        public static void Run()
        {
            PlayerSettings.productName = "Astra";
            PlayerSettings.companyName = "Astra";
            PlayerSettings.colorSpace = ColorSpace.Linear;
            PlayerSettings.defaultInterfaceOrientation = UIOrientation.AutoRotation;
            PlayerSettings.allowedAutorotateToPortrait = false;
            PlayerSettings.allowedAutorotateToPortraitUpsideDown = false;
            PlayerSettings.allowedAutorotateToLandscapeLeft = true;
            PlayerSettings.allowedAutorotateToLandscapeRight = true;
            // plain http is for the server on the developer's desk; a release build must use https
            PlayerSettings.insecureHttpOption = InsecureHttpOption.DevelopmentOnly;
            PlayerSettings.Android.splitApplicationBinary = true; // the program in the app, pictures and sounds in the OBB file beside it: see Obb
            if (!File.Exists(ScenePath))
            {
                Scene scene = EditorSceneManager.NewScene(NewSceneSetup.EmptyScene, NewSceneMode.Single);
                EditorSceneManager.SaveScene(scene, ScenePath); // the game builds everything itself, see App
            }
            if (!File.Exists(MaterialPath))
                AssetDatabase.CreateAsset(new Material(Resources.Load<Shader>("AstraSolid")) { enableInstancing = true }, MaterialPath);
            EditorBuildSettings.scenes = new[] { new EditorBuildSettingsScene(ScenePath, true) };
            UseClassicInput();
            UseIcon();
            AssetDatabase.SaveAssets();
            Debug.Log("Astra: project is set up. Press Play.");
        }

        /// <summary>The pictures drawn by tools/art/icon.py. Since Android 8 a phone cuts the icon into its own shape and wants two layers for that.</summary>
        private static void UseIcon()
        {
            static Texture2D Icon(string name) => AssetDatabase.LoadAssetAtPath<Texture2D>($"Assets/Astra/Icon/{name}.png");
            PlayerSettings.SetIcons(NamedBuildTarget.Unknown, new[] { Icon("icon") }, IconKind.Any);
#if UNITY_ANDROID
            PlatformIcon[] shapes = PlayerSettings.GetPlatformIcons(NamedBuildTarget.Android, UnityEditor.Android.AndroidPlatformIconKind.Adaptive);
            foreach (PlatformIcon shape in shapes) shape.SetTextures(Icon("icon-back"), Icon("icon-front"));
            PlayerSettings.SetPlatformIcons(NamedBuildTarget.Android, UnityEditor.Android.AndroidPlatformIconKind.Adaptive, shapes);
#endif
        }

        /// <summary>Pointer reads UnityEngine.Input. There is no public setting for this, so the file is edited.</summary>
        private static void UseClassicInput()
        {
            SerializedObject settings = new(AssetDatabase.LoadAllAssetsAtPath("ProjectSettings/ProjectSettings.asset")[0]);
            SerializedProperty handler = settings.FindProperty("activeInputHandler");
            if (handler == null || handler.intValue == 0) return;
            handler.intValue = 0;
            settings.ApplyModifiedPropertiesWithoutUndo();
            Debug.LogWarning("Astra: input was switched to the classic Input Manager. Please restart the editor once.");
        }
    }
}
