package com.forgeprom.studio.ui.navigation

import org.junit.Assert.assertEquals
import org.junit.Test

class DestinationsTest {

    @Test
    fun detailScreensHighlightTheirParentTab() {
        assertEquals(Destinations.CREATE, Destinations.parentTab(Destinations.ANALYSIS))
        assertEquals(Destinations.CREATE, Destinations.parentTab(Destinations.RESULT))
        assertEquals(Destinations.PROJECTS, Destinations.parentTab(Destinations.PROJECT_DETAIL))
        assertEquals(Destinations.PROJECTS, Destinations.parentTab(Destinations.PROJECT_CHAT))
        assertEquals(Destinations.PROJECTS, Destinations.parentTab(Destinations.EDITOR))
        assertEquals(Destinations.PROJECTS, Destinations.parentTab(Destinations.CINEMATIC_PROMPT))
        assertEquals(Destinations.PROJECTS, Destinations.parentTab(Destinations.EPISODE_BOARD))
        assertEquals(Destinations.MODELS, Destinations.parentTab(Destinations.PROVIDERS))
        assertEquals(Destinations.SETTINGS, Destinations.parentTab(Destinations.BACKUP))
        assertEquals(Destinations.SETTINGS, Destinations.parentTab(Destinations.ABOUT))
    }

    @Test
    fun tabsAndUnknownRoutesStaySane() {
        Destinations.bottomTabs.forEach { tab ->
            assertEquals(tab, Destinations.parentTab(tab))
        }
        assertEquals(Destinations.DASHBOARD, Destinations.parentTab(null))
        assertEquals(Destinations.DASHBOARD, Destinations.parentTab("unknown"))
    }
}
