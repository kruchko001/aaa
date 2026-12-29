// Flat-shaded solids: colour from the mesh, one fixed sun, glow in the colour's alpha.
// The light formula is also in tools/dotnet/Astra.ArtPreview; change both.
Shader "Astra/Solid"
{
    Properties
    {
        // rgb multiplies, a mixes towards white (a hit flash)
        _Tint ("Tint", Color) = (1, 1, 1, 0)
    }
    SubShader
    {
        Tags { "RenderType" = "Opaque" "Queue" = "Geometry" }
        Cull Off

        Pass
        {
            CGPROGRAM
            #pragma vertex vert
            #pragma fragment frag
            #pragma multi_compile_instancing
            // many weak phones hold 256 values for a drawing in all, and one body needs five of them: forty at a time fit on every phone
            #pragma instancing_options assumeuniformscaling nolodfade nolightprobe nolightmap forcemaxcount:40
            #include "UnityCG.cginc"

            UNITY_INSTANCING_BUFFER_START(Props)
                UNITY_DEFINE_INSTANCED_PROP(fixed4, _Tint)
            UNITY_INSTANCING_BUFFER_END(Props)

            struct appdata
            {
                float4 vertex : POSITION;
                float3 normal : NORMAL;
                fixed4 color : COLOR;
                UNITY_VERTEX_INPUT_INSTANCE_ID
            };

            struct v2f
            {
                float4 pos : SV_POSITION;
                fixed4 color : COLOR;
            };

            v2f vert (appdata v)
            {
                v2f o;
                UNITY_SETUP_INSTANCE_ID(v);
                o.pos = UnityObjectToClipPos(v.vertex);
                float3 n = normalize(mul((float3x3)unity_ObjectToWorld, v.normal));
                float light = clamp(0.62 + 0.43 * dot(n, float3(-0.62, 0.72, -0.31)), 0.35, 1.05);
                light = lerp(light, 1, v.color.a);
                fixed4 tint = UNITY_ACCESS_INSTANCED_PROP(Props, _Tint);
                float3 c = saturate(lerp(v.color.rgb * light * tint.rgb, 1, tint.a));
                #ifndef UNITY_COLORSPACE_GAMMA
                c = GammaToLinearSpace(c);
                #endif
                o.color = fixed4(c, 1);
                return o;
            }

            fixed4 frag (v2f i) : SV_Target
            {
                return i.color;
            }
            ENDCG
        }
    }
}
