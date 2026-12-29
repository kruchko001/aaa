using System.Collections.Generic;
using Astra.Art;
using UnityEngine;
using UnityEngine.Rendering;

namespace Astra.Game
{
    /// <summary>Turns catalogue models into meshes, once each, and into objects on the ground.</summary>
    internal static class Solids
    {
        private static readonly int TintId = Shader.PropertyToID("_Tint");
        private static readonly Dictionary<(string, int, int), Mesh> meshes = new();
        private static readonly MaterialPropertyBlock block = new();
        private static Material material, sorted, mark;

        private static Material Material
        {
            get
            {
                // the asset (made by AstraSetup) keeps the instancing variant of the shader in builds
                if (material == null) material = Resources.Load<Material>("AstraSolidMaterial");
                if (material == null) material = new Material(Resources.Load<Shader>("AstraSolid")) { enableInstancing = true };
                return material;
            }
        }

        /// <summary>The same look, drawn in the row of the pictures instead of before them.</summary>
        private static Material Sorted
        {
            get
            {
                if (sorted == null) sorted = new Material(Material) { renderQueue = (int)RenderQueue.Transparent };
                return sorted;
            }
        }

        private static Material Mark
        {
            get
            {
                if (mark == null) mark = new Material(Resources.Load<Shader>("AstraMark"));
                return mark;
            }
        }

        public static Mesh MeshOf(string role, int level = 1, int size = 1)
        {
            if (!meshes.TryGetValue((role, level, size), out Mesh mesh) || mesh == null)
                meshes[(role, level, size)] = mesh = ToMesh(Catalogue.Make(role, level, size), role);
            return mesh;
        }

        public static Mesh ToMesh(Mold m, string name)
        {
            int n = m.Corners;
            Vector3[] places = new Vector3[n], normals = new Vector3[n];
            Color[] paints = new Color[n];
            int[] order = new int[n];
            for (int i = 0; i < n; i++)
            {
                places[i] = new Vector3(m.places[i * 3], m.places[i * 3 + 1], m.places[i * 3 + 2]);
                normals[i] = new Vector3(m.normals[i * 3], m.normals[i * 3 + 1], m.normals[i * 3 + 2]);
                paints[i] = new Color(m.paints[i * 4], m.paints[i * 4 + 1], m.paints[i * 4 + 2], m.paints[i * 4 + 3]);
                order[i] = i;
            }
            Mesh mesh = new() { name = name, indexFormat = n > 65000 ? IndexFormat.UInt32 : IndexFormat.UInt16 };
            mesh.vertices = places;
            mesh.normals = normals;
            mesh.colors = paints;
            mesh.triangles = order;
            mesh.RecalculateBounds();
            return mesh;
        }

        public static GameObject Put(Mesh mesh, Transform parent, Vector3 at, Material look = null)
        {
            GameObject o = new(mesh.name);
            o.transform.SetParent(parent, false);
            o.transform.localPosition = at;
            o.AddComponent<MeshFilter>().sharedMesh = mesh;
            MeshRenderer r = o.AddComponent<MeshRenderer>();
            r.sharedMaterial = look != null ? look : Material;
            r.shadowCastingMode = ShadowCastingMode.Off;
            r.receiveShadows = false;
            r.lightProbeUsage = LightProbeUsage.Off;
            r.reflectionProbeUsage = ReflectionProbeUsage.Off;
            return o;
        }

        /// <summary>A model alone for the icon studio, or one that takes its place among the pictures.</summary>
        public static GameObject Put(string role, int level, int size, Transform parent, Vector3 at, bool amongPictures) =>
            Put(MeshOf(role, level, size), parent, at, amongPictures ? Sorted : Material);

        /// <summary>A see-through shape in one plain colour.</summary>
        public static GameObject PutMark(Mesh mesh, Transform parent, Vector3 at, Color c, int order)
        {
            GameObject o = Put(mesh, parent, at, Mark);
            o.GetComponent<MeshRenderer>().sortingOrder = order;
            Colour(o, c);
            return o;
        }

        public static void Colour(GameObject mark, Color c)
        {
            block.SetColor(TintId, c);
            mark.GetComponent<MeshRenderer>().SetPropertyBlock(block);
        }

        /// <summary>rgb multiplies the colours, flash mixes in white.</summary>
        public static void Tint(GameObject o, Color c, float flash = 0)
        {
            c.a = flash;
            block.SetColor(TintId, c);
            o.GetComponent<MeshRenderer>().SetPropertyBlock(block);
        }
    }
}
