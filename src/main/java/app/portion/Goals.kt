package app.portion

import android.content.SharedPreferences
import java.time.LocalDate

class Goals(private val prefs:SharedPreferences) {
    fun migrate(today:LocalDate) {
        val old=prefs.getString("goal",null) ?: return
        val edit=prefs.edit().remove("goal")
        if(history().isEmpty() && old.number()?.let { it>0 }==true) {
            edit.putString("goal:$today",old)
        }
        edit.apply()
    }

    fun history():Map<LocalDate,String> = prefs.all.mapNotNull { (key,value) ->
        if(!key.startsWith("goal:") || value !is String) return@mapNotNull null
        val date=runCatching { LocalDate.parse(key.substringAfter(':')) }.getOrNull()
        date?.let { it to value }
    }.toMap()

    fun save(value:Double?,today:LocalDate=LocalDate.now()) {
        require(value==null || value>0 && value<=100000)
        prefs.edit().putString("goal:$today",value?.toString().orEmpty()).apply()
    }
}
