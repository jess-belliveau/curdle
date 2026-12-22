package app.curdle.shots

import android.app.Application
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.core.app.ApplicationProvider
import app.curdle.AppViewModel
import app.curdle.CurdleApp
import app.curdle.data.Brew
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Renders the real UI on the JVM (Robolectric native graphics) and writes PNGs to app/build/screenshots (macOS/Linux x86-64 only). SYNTHETIC data. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@org.robolectric.annotation.ConscryptMode(org.robolectric.annotation.ConscryptMode.Mode.OFF)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
class ScreenshotTest {
    @get:Rule val rule = createComposeRule()

    private fun vm(): AppViewModel {
        val vm = AppViewModel(ApplicationProvider.getApplicationContext<Application>())
        val now = System.currentTimeMillis()
        fun b(i: Int, mode: String, dose: Float, y: Float, s: Int, fav: Boolean = false, arch: Boolean = false, r: Int = 0) = Brew(
            id = "t$i", source = "scale", key = "k$i", createdAt = now - i * 3_600_000L, sortKey = now - i * 3_600_000L, seq = 100 - i,
            mode = mode, doseG = dose, yieldG = y, seconds = s, favorite = fav, archived = arch, rating = r,
        )
        listOf(
            b(1, "espresso", 18.0f, 36.4f, 28, fav = true, r = 4), b(2, "pour-over", 20.0f, 300.0f, 190, r = 5),
            b(3, "espresso", 17.5f, 40.1f, 24), b(4, "pour-over", 15.0f, 250.0f, 175, fav = true),
            b(5, "espresso", 18.0f, 35.0f, 30, arch = true),
        ).forEach { vm.saveBrew(it) }
        return vm
    }

    @Test fun brewsList() {
        rule.setContent { CurdleApp(vm()) }
        rule.waitForIdle()
        rule.onRoot().captureRoboImage("build/screenshots/1-brews.png")
    }

    @Test fun swipeArchive() {
        rule.setContent { CurdleApp(vm()) }
        rule.onAllNodes(hasText("Espresso")).onFirst().performTouchInput { down(center); moveBy(Offset(-420f, 0f)) }
        rule.mainClock.advanceTimeBy(300)
        rule.onRoot().captureRoboImage("build/screenshots/2-swipe-left-archive.png")
    }

    @Test fun swipeHoldDelete() {
        rule.setContent { CurdleApp(vm()) }
        rule.onAllNodes(hasText("Espresso")).onFirst().performTouchInput { down(center); moveBy(Offset(-420f, 0f)) }
        rule.mainClock.advanceTimeBy(1200)
        rule.onRoot().captureRoboImage("build/screenshots/3-swipe-left-hold-delete.png")
    }

    @Test fun swipeFavourite() {
        rule.setContent { CurdleApp(vm()) }
        rule.onAllNodes(hasText("Pour-over")).onFirst().performTouchInput { down(center); moveBy(Offset(420f, 0f)) }
        rule.mainClock.advanceTimeBy(300)
        rule.onRoot().captureRoboImage("build/screenshots/4-swipe-right-favourite.png")
    }

    @Test fun favouritesFilter() {
        rule.setContent { CurdleApp(vm()) }
        rule.onNodeWithText("Favourites", substring = true).performClick()
        rule.waitForIdle()
        rule.onRoot().captureRoboImage("build/screenshots/5-filter-favourites.png")
    }

    @Test fun archivedFilter() {
        rule.setContent { CurdleApp(vm()) }
        rule.onNodeWithText("Archived", substring = true).performClick()
        rule.waitForIdle()
        rule.onRoot().captureRoboImage("build/screenshots/6-filter-archived.png")
    }

    @Test fun beansFullness() {
        val vm = vm()
        listOf(250 to 250, 250 to 140, 1000 to 90, 0 to 0).forEachIndexed { i, (start, left) ->
            vm.saveBag(app.curdle.data.Bag("bag$i", "Bag $i", roaster = "Synthetic", weightG = left, startWeightG = start, createdAt = i.toLong()))
        }
        rule.setContent { CurdleApp(vm) }
        rule.onNodeWithText("Beans").performClick()
        rule.waitForIdle()
        rule.onRoot().captureRoboImage("build/screenshots/7-beans-fullness.png")
    }
}
