package app.portion

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import org.junit.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[34])
class DiaryTest {
    @get:Rule val ui=createAndroidComposeRule<MainActivity>()

    @Test fun offlineDiary() {
        fun tap(s:String) = ui.onNodeWithText(s,substring=true).performScrollTo().performClick()
        tap("Добавить вручную")
        ui.onNodeWithText("Название").performTextInput("Рис")
        ui.onNodeWithText("Ккал на 100 г").performTextInput("130")
        tap("Сохранить")
        ui.onAllNodesWithText("130 ккал").assertCountEquals(2)
        tap("Вчера")
        ui.onNodeWithText("0 ккал").assertExists()
        tap("Далее")
        tap("Рис")
        ui.onNodeWithText("Масса, г").performTextReplacement("150")
        tap("Сохранить")
        ui.onAllNodesWithText("195 ккал").assertCountEquals(2)
        tap("Рис")
        tap("Удалить запись")
        ui.onNodeWithText("Удалить").performClick()
        ui.onNodeWithText("0 ккал").assertExists()
    }
}
