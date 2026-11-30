package com.spacegoose.carlauncher.notifications

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * What the notification listener has picked up, for the dashboard to show. The listener runs as its own
 * service, so this is a process-wide holder rather than something the view model owns.
 */
object NotificationHub {
    private val _navigation = MutableStateFlow<NavInstruction?>(null)
    /** The current turn-by-turn instruction, or null when nothing is navigating. */
    val navigation: StateFlow<NavInstruction?> = _navigation.asStateFlow()

    /** The notification key [navigation] came from, so its removal clears it. */
    @Volatile internal var navigationKey: String? = null

    internal fun setNavigation(key: String, value: NavInstruction) {
        navigationKey = key
        _navigation.value = value
    }

    internal fun clearNavigation(key: String?) {
        if (key == null || key == navigationKey) {
            navigationKey = null
            _navigation.value = null
        }
    }
}
