package com.oliver.erydon.client.pom;

import net.fabricmc.fabric.api.renderer.v1.mesh.QuadEmitter;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.objectweb.asm.tree.LdcInsnNode;
import org.objectweb.asm.tree.FieldInsnNode;

import java.util.List;
import java.lang.reflect.Proxy;
import java.util.concurrent.CompletableFuture;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.*;

class InlaySubstrateTransportTest {
    @AfterEach void reset() {
        InlaySubstrateTransport.clearRecords();
        InlaySubstrateTransport.restoreRecord(-1);
        InlaySubstrateTransport.setSourceSupported(false);
    }

    @Test void recordOrderingExactlyMatchesTheExistingFamilyPhaseLayout() {
        var first = family("a");
        var second = family("b");
        InlaySubstrateTransport.installRecords(List.of(first, second));
        for (int phase = 0; phase < 36; phase++) {
            assertEquals(phase, InlaySubstrateTransport.recordForSprite(first.phases().get(phase)));
            assertEquals(36 + phase, InlaySubstrateTransport.recordForSprite(second.phases().get(phase)));
        }
        assertEquals(-1, InlaySubstrateTransport.recordForSprite(ResourceLocation.fromNamespaceAndPath("minecraft", "missingno")));
        InlaySubstrateTransport.clearRecords();
        assertEquals(-1, InlaySubstrateTransport.recordForSprite(first.phases().get(0)));
    }

    @Test void signedShortPayloadCannotOverlapNativeBlockOrFluidTypes() {
        for (int record = 0; record <= InlaySubstrateTransport.MAX_RECORD; record++) {
            short encoded = InlaySubstrateTransport.encodedRenderType(record);
            assertTrue(encoded <= -2);
            assertEquals(record, -encoded - 2);
        }
        assertThrows(IllegalArgumentException.class, () -> InlaySubstrateTransport.encodedRenderType(-1));
        assertThrows(IllegalArgumentException.class, () -> InlaySubstrateTransport.encodedRenderType(InlaySubstrateTransport.MAX_RECORD + 1));
    }

    @Test void scopedPayloadRestoresNestedValuesAndDoesNotEscapeItsWorkerThread() {
        assertEquals(-1, InlaySubstrateTransport.pushRecord(17));
        assertEquals(17, InlaySubstrateTransport.pushRecord(43));
        assertEquals(-1, CompletableFuture.supplyAsync(() -> InlaySubstrateTransport.pushRecord(-1)).join());
        InlaySubstrateTransport.restoreRecord(17);
        assertEquals(17, InlaySubstrateTransport.pushRecord(-1));
        assertEquals(-1, InlaySubstrateTransport.pushRecord(-1));
        assertEquals(-1, InlaySubstrateTransport.currentRecord(), "Shader path has not passed preflight");
    }

    @Test void tiledDrawKeepsAnIndependentRenderTypeAndRestoresItsCaller() {
        checkTiledScope(InlaySubstrateTransport.TILE_LOCAL_RENDER_TYPE);
        checkTiledScope((short) 531);
    }

    private static void checkTiledScope(short renderType) {
        QuadEmitter emitter = (QuadEmitter) Proxy.newProxyInstance(
                QuadEmitter.class.getClassLoader(), new Class<?>[]{QuadEmitter.class}, (proxy, method, arguments) -> {
                    assertEquals("emit", method.getName());
                    assertEquals(renderType, InlaySubstrateTransport.currentEncodedRenderType());
                    int previous = InlaySubstrateTransport.pushRecord(17);
                    InlaySubstrateTransport.restoreRecord(previous);
                    assertEquals(renderType, InlaySubstrateTransport.currentEncodedRenderType());
                    return null;
                });
        InlaySubstrateTransport.pushRecord(31);
        InlaySubstrateTransport.emitTileLocal(emitter, renderType);
        assertEquals(31, InlaySubstrateTransport.pushRecord(-1));
        assertEquals(0, InlaySubstrateTransport.currentEncodedRenderType());
    }

    @Test void tiledPairFitsThePositiveRenderTypesAndFallsBackOnMissingInputs() {
        var families = IntStream.range(0, 57).mapToObj(i -> family("bank_" + i)).toList();
        InlaySubstrateTransport.installRecords(families);
        var first = families.get(0).phases().get(0);
        var last = families.get(56).phases().get(31);
        var outside = families.get(56).phases().get(32);
        assertEquals(512, InlaySubstrateTransport.tiledRenderType(first, 0, 0));
        assertEquals(25087, InlaySubstrateTransport.tiledRenderType(last, 3, 2));
        assertEquals(Short.MAX_VALUE, InlaySubstrateTransport.tiledRenderType(outside, 0, 0));
        assertEquals(Short.MAX_VALUE, InlaySubstrateTransport.tiledRenderType(first, 0, -1));
        assertEquals(Short.MAX_VALUE, InlaySubstrateTransport.tiledRenderType(first, 4, 0));
        assertEquals(Short.MAX_VALUE,
                InlaySubstrateTransport.tiledRenderType(ResourceLocation.fromNamespaceAndPath("minecraft", "missingno"), 0, 0));
    }

    @Test void ribbonFlagRetainsEveryEncodablePhaseWithoutOverlappingOrdinaryQuads() {
        for (int record = 0; record < InlaySubstrateTransport.MAX_RECORD; record++) {
            short encoded = InlaySubstrateTransport.encodedRenderType(record, true);
            int payload = -encoded - 2;
            assertTrue(encoded < InlaySubstrateTransport.encodedRenderType(InlaySubstrateTransport.MAX_RECORD));
            assertEquals(InlaySubstrateTransport.RIBBON_FLAG, payload & InlaySubstrateTransport.RIBBON_FLAG);
            assertEquals(record, payload & (InlaySubstrateTransport.RIBBON_FLAG - 1));
            assertEquals(InlaySubstrateTransport.encodedRenderType(record),
                    InlaySubstrateTransport.encodedRenderType(record, false));
        }
        assertThrows(IllegalArgumentException.class, () -> InlaySubstrateTransport.encodedRenderType(-1, true));
        assertThrows(IllegalArgumentException.class, () -> InlaySubstrateTransport.encodedRenderType(InlaySubstrateTransport.MAX_RECORD, true));
    }

    @Test void packedEntityRoundTripsAllSignedPayloadsWithoutAffectingFluidsOrOrdinaryBlocks() {
        for (int id : new int[]{-1, 0, 12040, 32120, 32766}) {
            int original = (id + 1) << 1;
            for (int value = Short.MIN_VALUE; value <= Short.MAX_VALUE; value++) {
                int encoded = InlaySubstrateTransport.packEntity(original, (short) value);
                if (value == 0) assertEquals(original, encoded);
                else {
                    assertTrue(encoded < 0);
                    assertEquals(id, (encoded & 32767) - 1);
                    assertEquals(value, (encoded << 1) >> 16);
                }
                assertEquals(original | 1, InlaySubstrateTransport.packEntity(original | 1, (short) value));
            }
        }
        assertEquals(65536, InlaySubstrateTransport.packEntity(65536, (short) -2));
    }

    @Test void onlyVerifiedRendererVersionsAreEligible() {
        assertTrue(InlaySubstrateTransport.supportedVersions("1.8.8+mc1.21.1", "0.6.13+mc1.21.1", ""));
        assertFalse(InlaySubstrateTransport.supportedVersions("1.8.0+mc1.20.1", "0.6.13+mc1.21.1", ""));
        assertFalse(InlaySubstrateTransport.supportedVersions("1.8.8+mc1.21.1", "0.6.0+mc1.20.1", ""));
        assertFalse(InlaySubstrateTransport.supportedVersions("1.8.8+mc1.21.1", "0.6.13+mc1.21.1", "1.0.36+mc1.20.1"));
    }

    @Test void realRendererBytecodeMustMatchBeforeAnyNativeMemoryCanBeChanged() throws Exception {
        assertTrue(InlaySubstrateVertexFormat.supported());
        var encoder = InlaySubstrateVertexFormat.read(InlaySubstrateVertexFormat.ENCODER);
        var write = encoder.methods.stream().filter(m -> m.name.equals("write")).findFirst().orElseThrow();
        for (var instruction : write.instructions) {
            if (instruction instanceof FieldInsnNode field && field.name.equals("blockIdOffset")) field.name = "other";
        }
        assertFalse(InlaySubstrateVertexFormat.matchesEncoder(encoder), "Changed field offset must disable transport");
        var format = InlaySubstrateVertexFormat.read(InlaySubstrateVertexFormat.ATTRIBUTES);
        for (var method : format.methods) for (var instruction : method.instructions) {
            if (instruction instanceof FieldInsnNode field && field.name.equals("UNSIGNED_INT")) field.name = "UNSIGNED_SHORT";
        }
        assertFalse(InlaySubstrateVertexFormat.packedEntity(format), "A narrower attribute would truncate the payload");
    }

    private static ErydonCuPomFamilyDiscovery.Family family(String name) {
        return new ErydonCuPomFamilyDiscovery.Family(name, IntStream.range(0, 36)
                .mapToObj(i -> ResourceLocation.fromNamespaceAndPath("minecraft", "optifine/ctm/" + name + "/" + i)).toList());
    }
}
