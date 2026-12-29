// Plain colour from the mesh times a tint, see-through: rings, plates and bars. Sorted by order, like the pictures.
Shader "Astra/Mark"
{
    Properties { _Tint ("Tint", Color) = (1, 1, 1, 1) }
    SubShader
    {
        Tags { "RenderType" = "Transparent" "Queue" = "Transparent" "IgnoreProjector" = "True" }
        Cull Off
        ZWrite Off
        ZTest Always
        Blend SrcAlpha OneMinusSrcAlpha

        Pass
        {
            CGPROGRAM
            #pragma vertex vert
            #pragma fragment frag
            #include "UnityCG.cginc"

            fixed4 _Tint;

            fixed4 vert (float4 vertex : POSITION, fixed4 color : COLOR, out float4 pos : SV_POSITION) : COLOR
            {
                pos = UnityObjectToClipPos(vertex);
                return color * _Tint;
            }

            fixed4 frag (fixed4 color : COLOR) : SV_Target { return color; }
            ENDCG
        }
    }
}
