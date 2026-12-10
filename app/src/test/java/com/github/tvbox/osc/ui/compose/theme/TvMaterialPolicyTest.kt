package com.github.tvbox.osc.ui.compose.theme

import com.github.tvbox.osc.util.HawkConfig
import org.junit.Assert.assertEquals
import org.junit.Test

class TvMaterialPolicyTest {

    private class InMemoryMaterialStore(var stored: String? = null) : TvMaterialPreferenceStore {
        override fun readRaw(): String? = stored
        override fun writeRaw(value: String) {
            stored = value
        }
    }

    @Test
    fun missingBlankAndUnknownStorageValuesFallbackToAuto() {
        assertEquals("material_mode", HawkConfig.MATERIAL_MODE)
        assertEquals(TvMaterialMode.Auto, TvMaterialMode.fromStorage(null))
        assertEquals(TvMaterialMode.Auto, TvMaterialMode.fromStorage(""))
        assertEquals(TvMaterialMode.Auto, TvMaterialMode.fromStorage("   "))
        assertEquals(TvMaterialMode.Auto, TvMaterialMode.fromStorage("glass"))
        assertEquals(TvMaterialMode.Auto, TvMaterialMode.fromStorage("unknown"))
        assertEquals(TvMaterialMode.Auto, TvMaterialMode.fromStorage("auto"))
        assertEquals(TvMaterialMode.Fallback, TvMaterialMode.fromStorage("fallback"))
    }

    @Test
    fun autoModeUsesLiquidGlassOnlyWhenHardwareAcceleratedAndNotLowRam() {
        val capable = TvDeviceMaterialCapabilities(hardwareAccelerated = true, isLowRamDevice = false)
        assertEquals(
            TvResolvedMaterial.LiquidGlass,
            TvMaterialPolicy.resolve(TvMaterialMode.Auto, capable, TvSurfaceKind.Regular),
        )

        val lowRam = TvDeviceMaterialCapabilities(hardwareAccelerated = true, isLowRamDevice = true)
        assertEquals(
            TvResolvedMaterial.SolidFallback,
            TvMaterialPolicy.resolve(TvMaterialMode.Auto, lowRam, TvSurfaceKind.Regular),
        )

        val noHwAccel = TvDeviceMaterialCapabilities(hardwareAccelerated = false, isLowRamDevice = false)
        assertEquals(
            TvResolvedMaterial.SolidFallback,
            TvMaterialPolicy.resolve(TvMaterialMode.Auto, noHwAccel, TvSurfaceKind.Regular),
        )
    }

    @Test
    fun fallbackModeAlwaysDisablesHazeAndPersistsAcrossRestart() {
        val store = InMemoryMaterialStore(null)
        val capable = TvDeviceMaterialCapabilities(hardwareAccelerated = true, isLowRamDevice = false)

        val firstSession = TvMaterialController(store, capable)
        assertEquals(TvMaterialMode.Auto, firstSession.currentState().preference)
        assertEquals(TvResolvedMaterial.LiquidGlass, firstSession.currentState().effectiveRegularMaterial)

        val afterSelect = firstSession.select(TvMaterialMode.Fallback)
        assertEquals(TvMaterialMode.Fallback, afterSelect.preference)
        assertEquals(TvResolvedMaterial.SolidFallback, afterSelect.effectiveRegularMaterial)
        assertEquals("fallback", store.stored)

        val coldRestartSession = TvMaterialController(store, capable)
        assertEquals(TvMaterialMode.Fallback, coldRestartSession.currentState().preference)
        assertEquals(TvResolvedMaterial.SolidFallback, coldRestartSession.currentState().effectiveRegularMaterial)
    }

    @Test
    fun deviceAutoFallbackDoesNotOverwriteUserPreference() {
        val store = InMemoryMaterialStore("auto")
        val lowRam = TvDeviceMaterialCapabilities(hardwareAccelerated = true, isLowRamDevice = true)

        val controller = TvMaterialController(store, lowRam)
        val state = controller.currentState()

        assertEquals(TvMaterialMode.Auto, state.preference)
        assertEquals(TvResolvedMaterial.SolidFallback, state.effectiveRegularMaterial)
        assertEquals("auto", store.stored)
    }

    @Test
    fun videoOverlaysAlwaysUseVideoScrimRegardlessOfPreferenceOrCapabilities() {
        val capabilitiesMatrix = listOf(
            TvDeviceMaterialCapabilities(hardwareAccelerated = true, isLowRamDevice = false),
            TvDeviceMaterialCapabilities(hardwareAccelerated = true, isLowRamDevice = true),
            TvDeviceMaterialCapabilities(hardwareAccelerated = false, isLowRamDevice = false),
            TvDeviceMaterialCapabilities(hardwareAccelerated = false, isLowRamDevice = true),
        )
        for (mode in TvMaterialMode.entries) {
            for (caps in capabilitiesMatrix) {
                assertEquals(
                    TvResolvedMaterial.VideoScrim,
                    TvMaterialPolicy.resolve(mode, caps, TvSurfaceKind.VideoOverlay),
                )
            }
        }
    }
}
