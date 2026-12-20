package com.swarplay.practice

import org.junit.Assert.*
import org.junit.Test

class RopeWindowPolicyTest {
    private val activity = "com.unity3d.player.UnityPlayerActivity"
    @Test fun redactedWindowIdsDoNotPreventMatchingGameActivityMetadata() {
        assertTrue(RopeWindowPolicy.isGame("com.zeptolab.ctr.ads", activity, 0, activity))
        assertTrue(RopeWindowPolicy.sameWindow(-1, -1))
        assertTrue(RopeWindowPolicy.sameWindow(-1, 7))
        assertFalse(RopeWindowPolicy.sameWindow(7, 8))
    }
    @Test fun otherAppsDialogsAndDisplaysAreRejected() {
        assertFalse(RopeWindowPolicy.isGame("com.android.settings", activity, 0, activity))
        assertFalse(RopeWindowPolicy.isGame("com.zeptolab.ctr.ads", "android.app.Dialog", 0, activity))
        assertFalse(RopeWindowPolicy.isGame("com.zeptolab.ctr.ads", activity, 1, activity))
        assertFalse(RopeWindowPolicy.isGame("com.zeptolab.ctr.ads", null, 0, activity))
        assertFalse(RopeWindowPolicy.isGame("com.zeptolab.ctr.ads", "", 0, ""))
    }
}
