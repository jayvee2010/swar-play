package com.swarplay.practice

/** Window IDs are redacted when window-content access is disabled. Match activity metadata instead. */
object RopeWindowPolicy {
    fun isGame(packageName: String?, className: String?, displayId: Int, expectedClass: String): Boolean =
        packageName == "com.zeptolab.ctr.ads" && displayId == 0 &&
            expectedClass.isNotBlank() && className == expectedClass

    fun sameWindow(previous: Int, next: Int): Boolean =
        previous < 0 || next < 0 || previous == next
}
