package com.shinjikai.dictionary.baselineprofile

import androidx.benchmark.macro.MacrobenchmarkScope
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.Until

internal const val TargetPackage = "com.shinjikai.dictionary"

internal fun MacrobenchmarkScope.dismissIntroductionIfVisible() {
    val skipLabel = targetString("intro_action_skip")
    // Skipping jumps to the last introduction page. The start button closes it.
    device.wait(Until.findObject(By.text(skipLabel)), 2_000)?.let { skip ->
        skip.click()
        val start = By.text(targetString("intro_action_start"))
        checkNotNull(device.wait(Until.findObject(start), 3_000)).click()
    }
    device.waitForIdle()
}

internal fun MacrobenchmarkScope.openPrimaryTabs() {
    listOf(
        "nav_browse",
        "history_title",
        "nav_bookmarks",
        "nav_settings",
        "nav_search"
    ).forEach { resourceName ->
        val label = targetString(resourceName)
        val tab = device.wait(Until.findObject(By.desc(label)), 3_000)
            ?: error("Bottom tab not found: $label")
        tab.click()
        device.waitForIdle()
    }
}

private fun targetString(resourceName: String): String {
    val instrumentationContext = InstrumentationRegistry.getInstrumentation().context
    val targetContext = instrumentationContext.createPackageContext(TargetPackage, 0)
    val resourceId = targetContext.resources.getIdentifier(resourceName, "string", TargetPackage)
    check(resourceId != 0) { "String resource not found: $resourceName" }
    return targetContext.getString(resourceId)
}

internal fun MacrobenchmarkScope.searchAndReadWord() {
    val field = checkNotNull(device.wait(Until.findObject(By.res("dictionary_search")), 10_000))
    field.click()
    field.text = "猫"
    device.pressEnter()
    // Include the first Room database open on fresh installs.
    checkNotNull(device.wait(Until.findObject(By.res("search_result_0")), 30_000)).click()
    checkNotNull(device.wait(Until.findObject(By.res("word_details")), 10_000))
    // The first meaning can start below the fold on compact displays.
    val meaning = By.res("word_meaning_0")
    var scrolls = 0
    while (!device.hasObject(meaning) && scrolls++ < 5) {
        device.swipe(device.displayWidth / 2, device.displayHeight * 3 / 4,
            device.displayWidth / 2, device.displayHeight / 2, 25)
        device.waitForIdle()
    }
    check(device.hasObject(meaning))
    device.swipe(device.displayWidth / 2, device.displayHeight * 3 / 4,
        device.displayWidth / 2, device.displayHeight / 4, 20)
    device.waitForIdle()
    device.pressBack()
    checkNotNull(device.wait(Until.findObject(By.res("dictionary_search")), 5_000))
}
