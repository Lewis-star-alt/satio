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
    @Test fun migrateGlobalGoalOnce() {
        val day=java.time.LocalDate.now()
        val prefs=ui.activity.getSharedPreferences("diary",0)
        prefs.edit().putString("goal","2050.5").putString("kg:$day","71.2")
            .putString(day.toString(),encode(listOf(Meal("Рис",100.0,130.0,2.0,1.0,24.0)))).commit()
        ui.activityRule.scenario.recreate()
        ui.onNodeWithText("6 % от цели · 2050,5 ккал").assertExists()
        val goals=Goals(prefs)
        goals.migrate(day.plusDays(1))
        Assert.assertEquals(mapOf(day to "2050.5"),goals.history())
        Assert.assertNull(goalAt(goals.history(),day.minusDays(1)))
        Assert.assertEquals("71.2",prefs.getString("kg:$day",null))
        Assert.assertEquals(24.0,decode(prefs.getString(day.toString(),null)!!).single().carbs!!,0.0)
    }

    @Test fun changeFromPastAndRestart() {
        val now=java.time.LocalDate.now()
        val goals=Goals(ui.activity.getSharedPreferences("diary",0))
        goals.save(1650.0,now.minusDays(4))
        goals.save(1950.0,now)
        ui.activityRule.scenario.recreate()
        fun tap(label:String) = ui.onNodeWithText(label).performScrollTo().performClick()
        tap("Вчера")
        ui.onNodeWithText("0 % от цели · 1650 ккал").assertExists()
        tap("Изменить цель")
        ui.onNodeWithText("1950").assertExists()
        ui.onNodeWithText("Ккал в день").performTextReplacement("2250,5")
        tap("Сохранить")
        ui.activityRule.scenario.recreate()
        ui.onNodeWithText("0 % от цели · 2250,5 ккал").assertExists()
        Assert.assertEquals(2,goals.history().size)
        Assert.assertEquals(2250.5,goalAt(goals.history(),now.plusYears(1))!!,0.0)
        tap("Вчера")
        ui.onNodeWithText("0 % от цели · 1650 ккал").assertExists()
        tap("Изменить цель")
        ui.onNodeWithText("Ккал в день").performTextClearance()
        tap("Сохранить")
        ui.activityRule.scenario.recreate()
        ui.onNodeWithText("Задать цель").assertExists()
        Assert.assertNull(goalAt(goals.history(),now.plusDays(1)))
        Assert.assertEquals(1650.0,goalAt(goals.history(),now.minusDays(1))!!,0.0)
    }
}
