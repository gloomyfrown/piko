package app.crimera.patches.newx.utils

import app.crimera.bytecode.RegisterLimit
import app.crimera.bytecode.insertHook
import app.crimera.bytecode.methodReference
import app.crimera.patches.common.ApkScoped
import app.crimera.patches.newx.misc.extension.newXInitHook
import app.crimera.patches.newx.utils.Constants.FEATURE_SWITCH_STORE_DESCRIPTOR
import app.crimera.patches.settings.ToggleSettingDefinition
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod

private const val REGISTER_PATCH_OVERRIDE_DESCRIPTOR =
    "$FEATURE_SWITCH_STORE_DESCRIPTOR->registerPatchOverride(Ljava/lang/String;Z)V"
private const val REGISTER_SETTING_GATED_OVERRIDE_DESCRIPTOR =
    "$FEATURE_SWITCH_STORE_DESCRIPTOR->registerSettingGatedOverride(Ljava/lang/String;ZLjava/lang/String;)V"

private object NewXSettingGatedFeatureFlagPatchState {
    private val overrides = ApkScoped { mutableMapOf<String, Pair<Boolean, String>>() }

    @Synchronized
    fun register(
        flagName: String,
        enabled: Boolean,
        settingId: String,
    ): Boolean {
        val apkOverrides = overrides.get()
        val requested = enabled to settingId
        val existing = apkOverrides[flagName]
        if (existing != null) {
            if (existing != requested) {
                throw PatchException(
                    "Conflicting setting-gated NewX feature flag values for '$flagName': " +
                        "${existing.first} (${existing.second}) and $enabled ($settingId)",
                )
            }
            return false
        }

        apkOverrides[flagName] = requested
        return true
    }
}

private object NewXFeatureFlagPatchState {
    private val overrides = ApkScoped { mutableMapOf<String, Boolean>() }

    @Synchronized
    fun register(
        flagName: String,
        enabled: Boolean,
    ): Boolean {
        val apkOverrides = overrides.get()
        if (flagName in apkOverrides) {
            val existing = apkOverrides.getValue(flagName)
            if (existing != enabled) {
                throw PatchException(
                    "Conflicting NewX feature flag values for '$flagName': $existing and $enabled",
                )
            }
            return false
        }

        apkOverrides[flagName] = enabled
        return true
    }
}

/**
 * Forces a Boolean NewX feature switch to the requested value.
 *
 * The calling patch must depend on `featureFlagPatch`, which installs the feature-switch accessors:
 *
 * ```kotlin
 * dependsOn(featureFlagPatch)
 * execute { setNewXFeatureFlag("x_home_nav_enabled", enabled = false) }
 * ```
 *
 * A user's persisted override still takes precedence over this patch-provided default.
 */
fun setNewXFeatureFlag(
    flagName: String,
    enabled: Boolean,
) {
    if (flagName.isBlank()) throw PatchException("NewX feature flag name must not be blank")
    if (!NewXFeatureFlagPatchState.register(flagName, enabled)) return

    newXInitHook.fingerprint.method.registerNewXFeatureFlag(flagName, enabled)
}

/**
 * Forces a Boolean NewX feature switch to the requested value only while the Boolean Piko setting
 * [setting] is enabled; with the setting off the app's own value (or a plain [setNewXFeatureFlag]
 * default) is used unchanged.
 *
 * The calling patch must depend on `featureFlagPatch`, which installs the feature-switch accessors.
 * While the setting is on, this takes precedence over [setNewXFeatureFlag] defaults for the same
 * switch. A user's persisted override still takes precedence over both.
 */
fun setNewXFeatureFlagWhenSettingEnabled(
    flagName: String,
    enabled: Boolean,
    setting: ToggleSettingDefinition,
) {
    if (flagName.isBlank()) throw PatchException("NewX feature flag name must not be blank")
    if (!NewXSettingGatedFeatureFlagPatchState.register(flagName, enabled, setting.id)) return

    newXInitHook.fingerprint.method.insertHook(
        index = 0,
        // Register once on Application.onCreate entry; internal edges must retain their original targets.
        relocateBranchTargets = false,
    ) {
        val flagNameRegister = scratchRegister(RegisterLimit.FOUR_BIT)
        val enabledRegister = scratchRegister(RegisterLimit.FOUR_BIT)
        val settingIdRegister = scratchRegister(RegisterLimit.FOUR_BIT)
        constString(flagNameRegister, flagName)
        constInt(enabledRegister, if (enabled) 1 else 0)
        constString(settingIdRegister, setting.id)
        invokeStatic(
            methodReference(REGISTER_SETTING_GATED_OVERRIDE_DESCRIPTOR),
            flagNameRegister,
            enabledRegister,
            settingIdRegister,
        )
    }
}

internal fun MutableMethod.registerNewXFeatureFlag(
    flagName: String,
    enabled: Boolean,
) {
    insertHook(
        index = 0,
        // Register once on Application.onCreate entry; internal edges must retain their original targets.
        relocateBranchTargets = false,
    ) {
        val flagNameRegister = scratchRegister(RegisterLimit.FOUR_BIT)
        val enabledRegister = scratchRegister(RegisterLimit.FOUR_BIT)
        constString(flagNameRegister, flagName)
        constInt(enabledRegister, if (enabled) 1 else 0)
        invokeStatic(
            methodReference(REGISTER_PATCH_OVERRIDE_DESCRIPTOR),
            flagNameRegister,
            enabledRegister,
        )
    }
}
