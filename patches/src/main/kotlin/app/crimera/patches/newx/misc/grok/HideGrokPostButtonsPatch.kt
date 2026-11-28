/*
 * Copyright (C) 2026 piko <https://github.com/crimera/piko>
 *
 * See the included NOTICE file for GPLv3 §7(b) terms that apply to this code.
 */

package app.crimera.patches.newx.misc.grok

import app.crimera.patches.newx.misc.featureflags.featureFlagPatch
import app.crimera.patches.newx.settings.Categories
import app.crimera.patches.newx.settings.newXToggle
import app.crimera.patches.newx.utils.Constants.COMPATIBILITY_NEW_X
import app.crimera.patches.newx.utils.setNewXFeatureFlagWhenSettingEnabled
import app.crimera.patches.newx.utils.unsupportedOnMount
import app.crimera.patches.settings.settingStrings
import app.morphe.patcher.patch.patch

/**
 * Server switches that are the only client gates of the inline Grok entry points on posts.
 *
 * - `grok_android_analyze_timelines_enabled`: first condition of the post item's
 *   `showAskGrokButton`, which draws the Grok button beside the post menu caret (and its
 *   accessibility action), and of the post-detail toolbar Grok button.
 * - `grok_bot_send_to_bot_enabled`: adds the Grok Bot row to the top of the post menu.
 *
 * Gating the switches instead of the renderers keeps the hook on stable string keys; the app's
 * own `showAskGrokButton` and menu-group code then drops the buttons by itself.
 */
private val GROK_POST_BUTTON_FEATURE_SWITCHES =
    listOf(
        "grok_android_analyze_timelines_enabled",
        "grok_bot_send_to_bot_enabled",
    )

@Suppress("unused")
val newXHideGrokPostButtonsPatch =
    patch(
        name = "NewX: Hide Grok post buttons",
        description = "Adds an option to hide the Grok buttons on posts and the Grok entry in the post menu.",
    ) {
        unsupportedOnMount()
        compatibleWith(COMPATIBILITY_NEW_X)
        category("NewX patches")
        dependsOn(featureFlagPatch)

        val hideGrokPostButtons =
            newXToggle(
                id = "newx.post_actions_media.hide_grok_post_buttons",
                category = Categories.POST_ACTIONS_MEDIA,
                strings = settingStrings("piko_newx_hide_grok_post_buttons"),
                order = 120,
                defaultValue = false,
            )

        execute {
            GROK_POST_BUTTON_FEATURE_SWITCHES.forEach { flagName ->
                setNewXFeatureFlagWhenSettingEnabled(flagName, enabled = false, setting = hideGrokPostButtons)
            }
        }
    }
