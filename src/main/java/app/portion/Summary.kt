package app.portion

import java.time.LocalDate
import java.time.YearMonth
import java.math.RoundingMode

fun String.number() = trim().replace(',','.').toDoubleOrNull()?.takeIf { it.isFinite() }
fun Double.display() = toBigDecimal().stripTrailingZeros().toPlainString().replace('.',',')
fun Double.short() = toBigDecimal().setScale(2,RoundingMode.HALF_UP)
    .stripTrailingZeros().toPlainString().replace('.',',')

fun mealFromInput(name:String,mass:String,kcal:String,macros:List<String>):Meal? = runCatching {
    val values = macros.map { if(it.isBlank()) null else requireNotNull(it.number()) }
    Meal(name.trim(),requireNotNull(mass.number()),requireNotNull(kcal.number()),
        values[0],values[1],values[2])
}.getOrNull()

data class Metric(val total:Double?,val days:Int) {
    val average get() = total?.div(days)
}

// В среднее попадают только дни, в которых показатель известен для каждого блюда.
fun summary(entries:Map<LocalDate,List<Meal>>, date:LocalDate, monthly:Boolean):List<Metric> {
    val days = entries.filterKeys {
        if(monthly) YearMonth.from(it)==YearMonth.from(date) else it==date
    }.values.filter { it.isNotEmpty() }
    return (0..3).map { i ->
        val values = days.mapNotNull { day ->
            if(i==0) day.sumOf { it.calories.toDouble() }
            else day.mapNotNull { it.portion[i-1] }.takeIf { it.size==day.size }?.sum()
        }
        Metric(values.takeIf { it.isNotEmpty() }?.sum(),values.size)
    }
}

fun calendarCells(month:YearMonth):List<LocalDate?> {
    val offset=month.atDay(1).dayOfWeek.value-1
    return List((offset+month.lengthOfMonth()+6)/7*7) {
        val d=it-offset+1
        if(d in 1..month.lengthOfMonth()) month.atDay(d) else null
    }
}

// Пустая строка — явная отмена. Отсутствующий ключ означает продолжение предыдущей цели.
fun goalAt(history:Map<LocalDate,String>,day:LocalDate):Double? =
    history.entries.filter { it.key<=day }.maxByOrNull { it.key }?.value?.number()?.takeIf { it>0 }
