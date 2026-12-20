package app.portion

import java.time.*
import org.junit.Assert.*
import org.junit.Test

class SummaryTest {
    @Test fun migrateAndEdit() {
        val old=decode("""[["Каша",150,120]]""")
        assertEquals(180,old.single().calories)
        assertTrue(old.single().portion.all { it==null })
        val changed=old.single().copy(protein=4.0,fat=0.0)
        assertEquals(listOf(6.0,0.0,null),decode(encode(listOf(changed))).single().portion)
        assertEquals(old,decode(encode(old)))
    }

    @Test fun portionInput() {
        val m=mealFromInput("Тест","125","80",listOf("2,4","0",""))!!
        assertEquals(100,m.calories)
        assertEquals(listOf(3.0,0.0,null),m.portion)
        assertNull(mealFromInput("Тест","125","80",listOf("-1","","")))
        assertNull(mealFromInput("Тест","125","80",listOf("ошибка","","")))
        assertEquals(72.5,"72,5".number()!!,0.0)
    }

    @Test fun monthlyTotals() {
        val d=LocalDate.of(2024,2,29)
        val meal=Meal("Суп",150.0,80.0,2.0,0.0,null)
        val entries=mapOf(d to listOf(meal),d.minusDays(1) to listOf(meal,meal.copy(protein=null)),
            d.plusDays(1) to listOf(meal), d.minusDays(2) to emptyList())
        val m=summary(entries,d,true)
        assertEquals(180.0,m[0].average!!,0.0)
        assertEquals(Metric(360.0,2),m[0])
        assertEquals(Metric(3.0,1),m[1])
        assertEquals(Metric(0.0,2),m[2])
        assertEquals(Metric(null,0),m[3])
        assertEquals(Metric(120.0,1),summary(entries,d,false)[0])
        assertEquals(Metric(null,0),summary(entries,d.minusDays(2),false)[0])
    }

    @Test fun calendar() {
        for(year in listOf(2024,LocalDate.now().year-1)) for(month in 1..12) {
            val m=YearMonth.of(year,month)
            val cells=calendarCells(m)
            assertEquals(0,cells.size%7)
            assertEquals(m.atDay(1).dayOfWeek.value-1,cells.indexOf(m.atDay(1)))
            assertEquals((1..m.lengthOfMonth()).map { m.atDay(it) },cells.filterNotNull())
        }
    }

    @Test fun apiUnits() {
        val food=FoodApi { 200 to """{"product":{"nutriments":{"energy-kcal_100g":80,"proteins_100g":2,"fat_100g":0}}}""" }
        val photo=FoodApi { 200 to """{"choices":[{"message":{"content":"{\"name\":\"Суп\",\"grams\":150,\"kcal\":120,\"protein\":3,\"fat\":0,\"carbs\":null}"}}]}""" }
        val meal=photo.estimate("QQ==","mock")
        assertEquals(listOf(3.0,0.0,null),meal.portion)
        assertEquals(food.product("12345678").nutrients,meal.nutrients)
    }
    @Test fun effectiveDatesAndCancellation() {
        val d=LocalDate.of(2025,12,31)
        val history=mapOf(d.plusDays(5) to "",d to "1850",d.plusDays(2) to "2110.5")
        assertNull(goalAt(history,d.minusDays(1)))
        assertEquals(1850.0,goalAt(history,d.plusDays(1))!!,0.0)
        assertEquals(2110.5,goalAt(history,d.plusDays(2))!!,0.0)
        assertEquals(2110.5,goalAt(history,d.plusDays(4))!!,0.0)
        assertNull(goalAt(history,d.plusYears(1)))
    }
}
