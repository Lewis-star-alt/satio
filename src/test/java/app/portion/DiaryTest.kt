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

    @Test fun goalAndWeight() {
        fun tap(s:String) = ui.onNodeWithText(s).performScrollTo().performClick()
        tap("Задать цель")
        ui.onNodeWithText("Ккал в день").performTextInput("1900")
        tap("Сохранить")
        ui.onNodeWithText("0 % от цели · 1900 ккал").assertExists()
        ui.onNodeWithText("Вес").performClick()
        ui.onNodeWithText("Вес, кг").performTextInput("72,5")
        tap("Записать вес")
        tap("Вчера")
        ui.onNodeWithText("Вес, кг").performTextInput("73")
        tap("Записать вес")
        tap("72,5 кг")
        ui.onNodeWithText("Вес, кг").performTextReplacement("72,3")
        tap("Обновить вес")
        ui.onNodeWithText("72,3 кг").assertExists()
        ui.onNodeWithText("73 кг").assertExists()
        ui.onNodeWithText("72,5 кг").assertDoesNotExist()
    }

    @Test fun previousYearAndMacros() {
        val year=java.time.LocalDate.now().year-1
        fun tap(s:String) = ui.onNodeWithText(s).performScrollTo().performClick()
        ui.onNodeWithContentDescription("Календарь").performScrollTo().performClick()
        tap("Год")
        ui.onNodeWithContentDescription("Предыдущий год").performScrollTo().performClick()
        tap("январь")
        ui.onNodeWithContentDescription("15 января $year").performScrollTo().performClick()
        ui.onNodeWithText("Добавить вручную",substring=true).performScrollTo().performClick()
        ui.onNodeWithText("Название").performTextInput("Суп")
        ui.onNodeWithText("Ккал на 100 г").performTextInput("80")
        ui.onNodeWithText("Масса, г").performTextReplacement("150")
        ui.onNodeWithText("Белки, г").performTextInput("2,5")
        ui.onNodeWithText("Жиры, г").performTextInput("0")
        tap("Сохранить")
        ui.onNodeWithText("Статистика").performClick()
        ui.onNodeWithText("3,75 г").assertExists()
        ui.onNodeWithText("0 г").assertExists()
        ui.onNodeWithText("Нет данных").assertExists()
        tap("Месяц")
        ui.onNodeWithText("Среднее 120 ккал · дней: 1 из 1").assertExists()
        tap("Сегодня")
        ui.onNodeWithText("Нет записей о еде").assertExists()
    }
    @Test fun legacyRecordSurvivesRestartAndEdit() {
        val date=java.time.LocalDate.now().toString()
        val prefs=ui.activity.getSharedPreferences("diary",0)
        prefs.edit().putString(date,"""[["Каша",150,120]]""").commit()
        ui.activityRule.scenario.recreate()
        ui.onAllNodesWithText("180 ккал").assertCountEquals(2)
        ui.onNodeWithText("Каша").performScrollTo().performClick()
        ui.onNodeWithText("Белки, г").performTextInput("4")
        ui.onNodeWithText("Сохранить").performScrollTo().performClick()
        ui.activityRule.scenario.recreate()
        ui.onAllNodesWithText("180 ккал").assertCountEquals(2)
        Assert.assertEquals(listOf(6.0,null,null),decode(prefs.getString(date,null)!!).single().portion)
        ui.onNodeWithText("Статистика").performClick()
        ui.onNodeWithText("6 г").assertExists()
        ui.onAllNodesWithText("Нет данных").assertCountEquals(2)
    }
}
