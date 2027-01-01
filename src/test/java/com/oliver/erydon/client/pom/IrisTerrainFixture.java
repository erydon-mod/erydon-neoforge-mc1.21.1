package com.oliver.erydon.client.pom;

import net.irisshaders.iris.vertices.NormI8;
import net.irisshaders.iris.vertices.NormalHelper;
import org.joml.Vector2f;
import org.joml.Vector3f;
import org.joml.Vector4f;

/** Reference the actual Iris packing functions and decode the vectors as in Sodium's GLSL. */
public final class IrisTerrainFixture {
    private IrisTerrainFixture() {}

    public static int normal(float x, float y, float z) {
        var result = new Vector2f();
        NormalHelper.octahedronEncode(result, x, y, z);
        return NormI8.pack(result.x, result.y, 0, 0);
    }

    public static int tangent(int packed) {
        var result = new Vector2f();
        NormalHelper.tangentEncode(result, new Vector4f(NormI8.unpackX(packed), NormI8.unpackY(packed),
                NormI8.unpackZ(packed), NormI8.unpackW(packed)));
        return NormI8.pack(0, 0, result.x, result.y);
    }

    public static int decode(int encoded, boolean tangent) {
        float u = tangent ? NormI8.unpackZ(encoded) : NormI8.unpackX(encoded);
        float v = tangent ? NormI8.unpackW(encoded) : NormI8.unpackY(encoded);
        float sign = 0;
        if (tangent) {
            v = v * 2 - 1;
            sign = v >= 0 ? 1 : -1;
            v = Math.abs(v);
        }
        float x = u * 2 - 1, y = v * 2 - 1, z = 1 - Math.abs(x) - Math.abs(y);
        float shift = Math.clamp(-z, 0f, 1f);
        var decoded = new Vector3f(x + (x >= 0 ? -shift : shift), y + (y >= 0 ? -shift : shift), z).normalize();
        return NormI8.pack(decoded, sign);
    }
}
