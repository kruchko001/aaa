// Painted pictures. Who covers whom is decided by the sorting order alone (see Body), not by depth.
Shader "Astra/Sprite"
{
    Properties
    {
        [PerRendererData] _MainTex ("Sheet", 2D) = "white" {}
        _Color ("Colour", Color) = (1, 1, 1, 1)
        [HideInInspector] _RendererColor ("Renderer colour", Color) = (1, 1, 1, 1)
        [HideInInspector] _Flip ("Flip", Vector) = (1, 1, 1, 1)
        // mixes towards white: a hit
        _Flash ("Flash", Float) = 0
        // the cloth of our side and of the other one
        _Own ("Own cloth", Color) = (1, 1, 1, 1)
        _Foe ("Foe's cloth", Color) = (1, 1, 1, 1)
        // The opacity through which nothing shines. If it is less than 1, what lies above it is cloth (see tools/art/import_art.py)
        _Full ("Full opacity", Float) = 1
    }
    SubShader
    {
        Tags { "RenderType" = "Transparent" "Queue" = "Transparent" "IgnoreProjector" = "True" }
        Cull Off
        ZWrite Off
        ZTest Always
        Blend SrcAlpha OneMinusSrcAlpha, One OneMinusSrcAlpha

        Pass
        {
            CGPROGRAM
            #pragma vertex SpriteVert
            #pragma fragment frag
            #include "UnitySprites.cginc"

            half _Flash;
            fixed4 _Own, _Foe;
            float _Full;

            // The picture's own opacity also says whose it is, so that both sides are drawn in one go: ours lies above one half, theirs below (Pictures.Worn)
            fixed4 frag (v2f i) : SV_Target
            {
                fixed4 c = tex2D(_MainTex, i.texcoord);
                half ours = step(0.5, i.color.a);
                half cloth = saturate((c.a - _Full - 0.03) / max(0.97 - _Full, 0.01)) * step(_Full, 0.97);
                c.rgb *= lerp(fixed3(1, 1, 1), lerp(_Foe.rgb, _Own.rgb, ours), cloth) * i.color.rgb;
                c.a = saturate(c.a / _Full) * saturate((i.color.a - 0.51 * ours) / 0.49);
                c.rgb = lerp(c.rgb, 1, _Flash);
                return c;
            }
            ENDCG
        }
    }
}
