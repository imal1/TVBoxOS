package com.github.tvbox.osc.ui.compose.theme

import com.github.tvbox.osc.util.HawkConfig
import com.github.tvbox.osc.data.RoomAccess
import com.orhanobut.hawk.Hawk

enum class TvMaterialMode(
    val storageValue: String,
    val label: String,
    val description: String,
) {
    Auto(
        storageValue = "auto",
        label = "自动（液态玻璃）",
        description = "受支持设备在普通界面局部启用液态玻璃，低性能或硬件加速不足时自动降级且保留偏好",
    ),
    Fallback(
        storageValue = "fallback",
        label = "纯色降级",
        description = "普通界面始终使用纯色半透明底色，跳过实时模糊采样以保障流畅度",
    );

    companion object {
        fun fromStorage(raw: String?): TvMaterialMode {
            return when (raw?.trim()?.lowercase()) {
                Fallback.storageValue -> Fallback
                else -> Auto
            }
        }
    }
}

data class TvDeviceMaterialCapabilities(
    val hardwareAccelerated: Boolean,
    val isLowRamDevice: Boolean,
) {
    val supportsLiquidGlass: Boolean
        get() = hardwareAccelerated && !isLowRamDevice
}

enum class TvSurfaceKind {
    Regular,
    VideoOverlay,
}

enum class TvResolvedMaterial {
    LiquidGlass,
    SolidFallback,
    VideoScrim,
}

object TvMaterialPolicy {
    fun resolve(
        preference: TvMaterialMode,
        capabilities: TvDeviceMaterialCapabilities,
        surfaceKind: TvSurfaceKind,
    ): TvResolvedMaterial {
        if (surfaceKind == TvSurfaceKind.VideoOverlay) {
            return TvResolvedMaterial.VideoScrim
        }
        return when (preference) {
            TvMaterialMode.Fallback -> TvResolvedMaterial.SolidFallback
            TvMaterialMode.Auto -> {
                if (capabilities.supportsLiquidGlass) {
                    TvResolvedMaterial.LiquidGlass
                } else {
                    TvResolvedMaterial.SolidFallback
                }
            }
        }
    }
}

interface TvMaterialPreferenceStore {
    fun readRaw(): String?
    fun writeRaw(value: String)
}

object HawkTvMaterialPreferenceStore : TvMaterialPreferenceStore {
    override fun readRaw(): String? = runCatching {
        Hawk.get<String>(HawkConfig.MATERIAL_MODE)
    }.getOrNull()

    override fun writeRaw(value: String) {
        RoomAccess.savePreference(HawkConfig.MATERIAL_MODE, value)
    }
}

data class TvMaterialState(
    val preference: TvMaterialMode,
    val capabilities: TvDeviceMaterialCapabilities,
    val effectiveRegularMaterial: TvResolvedMaterial,
) {
    val isGlassEnabledOnRegularSurface: Boolean
        get() = effectiveRegularMaterial == TvResolvedMaterial.LiquidGlass

    val isDeviceAutoFallback: Boolean
        get() = preference == TvMaterialMode.Auto && effectiveRegularMaterial == TvResolvedMaterial.SolidFallback

    fun resolveFor(surfaceKind: TvSurfaceKind): TvResolvedMaterial {
        return TvMaterialPolicy.resolve(preference, capabilities, surfaceKind)
    }
}

class TvMaterialController(
    private val store: TvMaterialPreferenceStore,
    initialCapabilities: TvDeviceMaterialCapabilities,
) {
    private var capabilities: TvDeviceMaterialCapabilities = initialCapabilities
    private var state: TvMaterialState = buildState(TvMaterialMode.fromStorage(store.readRaw()), initialCapabilities)

    fun currentState(): TvMaterialState = state

    fun reload(updatedCapabilities: TvDeviceMaterialCapabilities = capabilities): TvMaterialState {
        capabilities = updatedCapabilities
        val preference = TvMaterialMode.fromStorage(store.readRaw())
        state = buildState(preference, updatedCapabilities)
        return state
    }

    fun select(mode: TvMaterialMode): TvMaterialState {
        store.writeRaw(mode.storageValue)
        state = buildState(mode, capabilities)
        return state
    }

    private fun buildState(
        preference: TvMaterialMode,
        caps: TvDeviceMaterialCapabilities,
    ): TvMaterialState {
        val effective = TvMaterialPolicy.resolve(preference, caps, TvSurfaceKind.Regular)
        return TvMaterialState(
            preference = preference,
            capabilities = caps,
            effectiveRegularMaterial = effective,
        )
    }
}
