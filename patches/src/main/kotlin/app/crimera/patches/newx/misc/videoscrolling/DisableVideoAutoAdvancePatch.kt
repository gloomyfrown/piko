/*
 * Copyright (C) 2026 piko <https://github.com/crimera/piko>
 *
 * See the included NOTICE file for GPLv3 §7(b) terms that apply to this code.
 */

package app.crimera.patches.newx.misc.videoscrolling

import app.crimera.bytecode.Target
import app.crimera.bytecode.insertHook
import app.crimera.patches.common.requireExactlyOne
import app.crimera.patches.common.scopedMatchAllOrNull
import app.crimera.patches.newx.settings.Categories
import app.crimera.patches.newx.settings.newXToggle
import app.crimera.patches.newx.utils.Constants.COMPATIBILITY_NEW_X
import app.crimera.patches.newx.utils.unsupportedOnMount
import app.crimera.patches.settings.injectRead
import app.crimera.patches.settings.settingStrings
import app.morphe.patcher.Fingerprint
import app.morphe.patcher.InstructionLocation.MatchAfterImmediately
import app.morphe.patcher.methodCall
import app.morphe.patcher.opcode
import app.morphe.patcher.patch.patch
import app.morphe.patcher.string
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction

private const val AUTO_ADVANCE_PREFERENCE_KEY = "persistent_video_settings_auto_advance_enabled"

// The persistent video settings holder seeds PersistentVideoSettings.isAutoAdvanceEnabled from
// this preference key (default true). The video tab player maps the flag to its repeat
// mode: enabled stops at the end and advances the pager, disabled loops the current video.
// Anchored on the preference key, since the holder and its package-private classes are
// obfuscated (12.46.1: Lcom/x/media/playback/settings/persistent/c;-><init>).
private object PersistentVideoSettingsAutoAdvanceReadFingerprint : Fingerprint(
    definingClass = "Lcom/x/media/playback/settings/",
    name = "<init>",
    returnType = "V",
    filters =
        listOf(
            string(AUTO_ADVANCE_PREFERENCE_KEY),
            // The reader interface changes between versions (12.46.1: SharedPreferences,
            // 12.48.1: Lcom/x/common/api/q;), so only its getBoolean(String, Z)Z shape is
            // matched, directly after the key so it cannot be another preference's read.
            methodCall(
                opcode = Opcode.INVOKE_INTERFACE,
                name = "getBoolean",
                parameters = listOf("Ljava/lang/String;", "Z"),
                returnType = "Z",
                location = MatchAfterImmediately(),
            ),
            opcode(Opcode.MOVE_RESULT, MatchAfterImmediately()),
        ),
)

@Suppress("unused")
val newXDisableVideoAutoAdvancePatch =
    patch(
        name = "NewX: Disable video auto-advance",
        description =
            "Stops the NewX video player from moving to the next video when the current one finishes. " +
                "The finished video loops instead.",
    ) {
        unsupportedOnMount()
        compatibleWith(COMPATIBILITY_NEW_X)
        category("NewX patches")

        val disableVideoAutoAdvance =
            newXToggle(
                id = "newx.post_actions_media.disable_video_auto_advance",
                category = Categories.TIMELINE,
                strings = settingStrings("piko_newx_disable_video_auto_advance"),
                order = 102,
                defaultValue = false,
            )

        execute {
            val match =
                requireExactlyOne(
                    "NewX persistent video settings auto-advance read",
                    PersistentVideoSettingsAutoAdvanceReadFingerprint.scopedMatchAllOrNull().orEmpty(),
                )
            val moveResult = match.instructionMatches.last()
            val autoAdvanceRegister = (moveResult.instruction as OneRegisterInstruction).registerA

            match.method.apply {
                val read =
                    disableVideoAutoAdvance.injectRead(
                        method = this,
                        index = moveResult.index + 1,
                        excludedRegisters = listOf(autoAdvanceRegister),
                    )
                // With the toggle on, the stored preference is replaced by false before the
                // settings snapshot is built, so every video tab player starts without auto-advance.
                insertHook(index = read.nextIndex, relocateBranchTargets = false) {
                    ifEqz(read.register, Target.Original)
                    constInt(autoAdvanceRegister, 0)
                }
            }
        }
    }
