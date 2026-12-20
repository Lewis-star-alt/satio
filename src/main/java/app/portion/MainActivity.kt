package app.portion

import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.*
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.*
import androidx.compose.ui.unit.dp
import com.journeyapps.barcodescanner.ScanContract
import com.journeyapps.barcodescanner.ScanOptions
import kotlinx.coroutines.*
import java.io.ByteArrayOutputStream
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Base64
import java.util.Locale

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.semantics.*
import java.time.YearMonth
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import androidx.core.content.ContextCompat
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.TextStyle
import kotlin.math.roundToInt

private val coal=Color(0xff211f1e)
private val cream=Color(0xfffbf1c7)
private val olive=Color(0xffd2d66b)
private val orange=Color(0xfff29d61)
private val panel=Color(0xff35312f)
private val muted=Color(0xffd5c4a1)
private val wide=Modifier.fillMaxWidth()
private val round=RoundedCornerShape(20.dp)
private val ru=Locale("ru")
private val figures=TextStyle(fontFeatureSettings="tnum")
private val palette=darkColorScheme(
    primary=orange,onPrimary=coal,secondary=olive,onSecondary=coal,
    background=coal,onBackground=cream,surface=coal,onSurface=cream,
    surfaceVariant=panel,onSurfaceVariant=muted,outline=Color(0xffa89984),
    secondaryContainer=Color(0xff554333),onSecondaryContainer=cream,
    error=Color(0xffff9786))
private fun LocalDate.label()=format(DateTimeFormatter.ofPattern("d MMMM yyyy",ru))

class MainActivity:ComponentActivity() {
    private var today by mutableStateOf(LocalDate.now())
    private val dates=object:BroadcastReceiver() {
        override fun onReceive(context:Context,intent:Intent) { today=LocalDate.now() }
    }

    override fun onStart() {
        super.onStart()
        today=LocalDate.now()
        ContextCompat.registerReceiver(this,dates,IntentFilter().apply {
            addAction(Intent.ACTION_DATE_CHANGED)
            addAction(Intent.ACTION_TIME_CHANGED)
            addAction(Intent.ACTION_TIMEZONE_CHANGED)
        },ContextCompat.RECEIVER_NOT_EXPORTED)
    }

    override fun onStop() {
        unregisterReceiver(dates)
        super.onStop()
    }

    override fun onCreate(state:Bundle?) {
        super.onCreate(state)
        Goals(getSharedPreferences("diary",0)).migrate(LocalDate.now())
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        setContent {
            MaterialTheme(colorScheme=palette) {
                Surface(Modifier.fillMaxSize()) { Diary(today) }
            }
        }
    }
}

@Composable
private fun Editor(mode:String, initial:Meal?, save:(Meal?)->Unit) {
    var name by rememberSaveable { mutableStateOf(initial?.name.orEmpty()) }
    var grams by rememberSaveable { mutableStateOf(initial?.grams?.display() ?: "100") }
    var density by rememberSaveable { mutableStateOf(initial?.density?.display().orEmpty()) }
    var protein by rememberSaveable { mutableStateOf(initial?.protein?.display().orEmpty()) }
    var fat by rememberSaveable { mutableStateOf(initial?.fat?.display().orEmpty()) }
    var carbs by rememberSaveable { mutableStateOf(initial?.carbs?.display().orEmpty()) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }
    val scope = rememberCoroutineScope()
    fun runTask(action: suspend ()->Unit) {
        busy=true
        error=""
        scope.launch {
            try { action() }
            catch(e:CancellationException) { throw e }
            catch(e:Exception) {
                error = ((e as? Problem)?.reason ?: "Проверьте соединение и данные") + ". Можно заполнить вручную."
            } finally { busy=false }
        }
    }
    fun lookup(block:()->Meal) = runTask {
        val result = withContext(Dispatchers.IO) { block() }
        protein=result.protein?.display().orEmpty()
        fat=result.fat?.display().orEmpty()
        carbs=result.carbs?.display().orEmpty()
        name=result.name
        grams=result.grams.display()
        density=result.density.display()
    }
    Text(when(mode) {
        "photo" -> "Фото еды"
        "code" -> "По штрихкоду"
        "edit" -> "Изменить блюдо"
        else -> "Новое блюдо"
    },style=MaterialTheme.typography.headlineMedium)
    if(mode=="code") {
        var code by rememberSaveable { mutableStateOf("") }
        val scan = rememberLauncherForActivityResult(ScanContract()) {
            if(it.contents!=null) code=it.contents.take(14)
            else error="Сканирование отменено. Введите цифры вручную."
        }
        OutlinedButton(onClick={
            scan.launch(ScanOptions().setDesiredBarcodeFormats(ScanOptions.PRODUCT_CODE_TYPES)
                .setBeepEnabled(false).setPrompt("Наведите камеру на штрихкод"))
        },enabled=!busy) { Text("Сканировать камерой") }
        Field("Штрихкод",code,!busy,KeyboardType.Number) { code=it.take(14) }
        Button(onClick={lookup { FoodApi().product(code) }},enabled=!busy) { Text("Найти в Open Food Facts") }
        Text("Данные Open Food Facts (ODbL). Сверьте с упаковкой и укажите массу порции.")
    }
    if(mode=="photo") {
        val resolver=LocalContext.current.contentResolver
        var key by remember { mutableStateOf("") }
        var photo by remember { mutableStateOf<Bitmap?>(null) }
        val pick = rememberLauncherForActivityResult(PickVisualMedia()) { uri ->
            if(uri!=null) runTask {
                photo = withContext(Dispatchers.IO) {
                    ImageDecoder.decodeBitmap(ImageDecoder.createSource(resolver,uri)) { decoder,info,_ ->
                        decoder.allocator=ImageDecoder.ALLOCATOR_SOFTWARE
                        val size=info.size
                        val factor=minOf(1.0,1280.0/maxOf(size.width,size.height))
                        decoder.setTargetSize(maxOf(1,(size.width*factor).toInt()),maxOf(1,(size.height*factor).toInt()))
                    }
                }
            }
        }
        val camera = rememberLauncherForActivityResult(TakePicturePreview()) { if(it!=null) photo=it }
        val permission = rememberLauncherForActivityResult(RequestPermission()) {
            if(it) try { camera.launch(null) } catch(e:Exception) { error="Камера недоступна" }
            else error="Нет доступа к камере. Выберите фото."
        }
        Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick={pick.launch(PickVisualMediaRequest(PickVisualMedia.ImageOnly))},enabled=!busy) { Text("Галерея") }
            OutlinedButton(onClick={permission.launch(android.Manifest.permission.CAMERA)},enabled=!busy) { Text("Камера") }
        }
        photo?.let { Image(it.asImageBitmap(),"Фото для отправки",wide.height(160.dp)) }
        Text("DeepSeek получит только выбранное фото и запрос после нажатия кнопки. Возможна плата за API. Оценка приблизительная, не медицинский совет.")
        OutlinedTextField(key,{key=it},wide,enabled=!busy,label={Text("Ключ DeepSeek · только в памяти")},
            singleLine=true,visualTransformation=PasswordVisualTransformation(),
            keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Password))
        Button(onClick={
            val selected=photo!!
            val token=key.trim()
            lookup {
                val data=ByteArrayOutputStream()
                require(selected.width<=1280 && selected.height<=1280)
                require(selected.compress(Bitmap.CompressFormat.JPEG,82,data) && data.size()<=2_000_000)
                FoodApi().estimate(Base64.getEncoder().encodeToString(data.toByteArray()),token)
            }
        },enabled=photo!=null && key.isNotBlank() && !busy) { Text("Отправить фото в DeepSeek") }
    }
    if(busy) LinearProgressIndicator(wide)
    if(error.isNotBlank()) Text(error,color=MaterialTheme.colorScheme.error)
    HorizontalDivider()
    Text("Проверьте порцию",style=MaterialTheme.typography.titleLarge)
    Field("Название",name,!busy,KeyboardType.Text) { name=it.take(120) }
    Field("Масса, г",grams,!busy) { grams=it }
    Field("Ккал на 100 г",density,!busy) { density=it }
    Text("БЖУ на 100 г · необязательно",style=MaterialTheme.typography.titleMedium)
    Text("Если значение неизвестно, оставьте поле пустым.",color=muted)
    Field("Белки, г",protein,!busy) { protein=it }
    Field("Жиры, г",fat,!busy) { fat=it }
    Field("Углеводы, г",carbs,!busy) { carbs=it }
    val meal=mealFromInput(name,grams,density,listOf(protein,fat,carbs))
    if(meal!=null) {
        Text("В порции · ${meal.calories} ккал",color=olive,style=MaterialTheme.typography.titleLarge)
        Text(macroLine(meal.portion))
    } else Text("Нужны название, масса больше нуля и 0–1000 ккал на 100 г. БЖУ — от 0 до 100 г или пусто.",color=muted)
    Button(onClick={save(meal!!)},modifier=wide,enabled=meal!=null && !busy) { Text("Сохранить") }
    if(initial!=null) {
        var confirm by remember { mutableStateOf(false) }
        TextButton(onClick={confirm=true}) { Text("Удалить запись",color=MaterialTheme.colorScheme.error) }
        if(confirm) AlertDialog(onDismissRequest={confirm=false},title={Text("Удалить запись?")},
            confirmButton={TextButton(onClick={save(null)}) { Text("Удалить") }},
            dismissButton={TextButton(onClick={confirm=false}) { Text("Отмена") }})
    }
}

@Composable
private fun Field(label:String,value:String,enabled:Boolean,type:KeyboardType=KeyboardType.Decimal,change:(String)->Unit) {
    OutlinedTextField(value,change,wide,enabled=enabled,label={Text(label)},singleLine=true,
        shape=RoundedCornerShape(16.dp),keyboardOptions=KeyboardOptions(keyboardType=type))
}

private fun macroLine(values:List<Double?>) = listOf("Б","Ж","У").zip(values)
    .joinToString("     ") { (k,v) -> "$k  "+(v?.let { "${it.short()} г" } ?: "—") }

@Composable
private fun Tile(content:@Composable ColumnScope.()->Unit) {
    Surface(wide,shape=round,color=panel) {
        Column(Modifier.padding(16.dp),verticalArrangement=Arrangement.spacedBy(8.dp),content=content)
    }
}

@Composable
private fun Diary(today:LocalDate) {
    val context=LocalContext.current
    val prefs=remember { context.getSharedPreferences("diary",0) }
    val goals=remember { Goals(prefs) }
    var date by rememberSaveable { mutableStateOf(today.toString()) }
    val day=LocalDate.parse(date)
    var revision by remember { mutableIntStateOf(0) }
    val entries=remember(revision) {
        prefs.all.mapNotNull { (key,value) ->
            val d=runCatching { LocalDate.parse(key) }.getOrNull()
            d?.let { it to decode(value as String) }
        }.toMap()
    }
    val weights=remember(revision) {
        prefs.all.filterKeys { it.startsWith("kg:") }.mapKeys { LocalDate.parse(it.key.drop(3)) }
            .mapValues { it.value.toString().number()!! }.toSortedMap(reverseOrder())
    }
    val meals=entries[day].orEmpty()
    val history=remember(revision) { goals.history() }
    val goal=goalAt(history,day)
    val currentGoal=goalAt(history,today)
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var mode by rememberSaveable { mutableStateOf("") }
    var index by rememberSaveable { mutableIntStateOf(-1) }
    var monthly by rememberSaveable { mutableStateOf(false) }
    val tabs=listOf("Дневник","Статистика","Вес")
    val icons=listOf(Icons.Default.Home,Icons.AutoMirrored.Filled.List,Icons.Default.Person)
    fun select(d:LocalDate) { date=d.toString(); mode="" }
    fun start(source:String) { index=-1; mode=source }
    BackHandler(mode!="" || tab!=0) { if(mode!="") mode="" else tab=0 }
    Column(Modifier.safeDrawingPadding().imePadding()) {
        key(mode,tab,date) {
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState())
                .padding(horizontal=16.dp,vertical=12.dp),verticalArrangement=Arrangement.spacedBy(12.dp)) {
                if(mode!="") {
                    TextButton(onClick={mode=""}) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack,null)
                        Text("  ${tabs[tab]} · ${day.label()}")
                    }
                }
                when(mode) {
                    "calendar" -> CalendarView(day,today,entries.filterValues { it.isNotEmpty() }.keys + weights.keys,::select)
                    "goal" -> {
                        Text("Дневная цель",style=MaterialTheme.typography.headlineMedium)
                        Text("С сегодняшнего дня · ${today.label()}",color=olive)
                        Text("Цель действует каждый день до следующего изменения. Прошлые дни сохранят свои значения.")
                        Text("Чтобы отменить цель с сегодняшнего дня, очистите поле и сохраните.",color=muted)
                        var text by rememberSaveable { mutableStateOf(currentGoal?.display().orEmpty()) }
                        Field("Ккал в день",text,true) { text=it }
                        val value=text.number()
                        Button(onClick={
                            goals.save(value)
                            revision++
                            select(LocalDate.now())
                        },enabled=text.isBlank() || (value!=null && value>0 && value<=100000),modifier=wide) { Text("Сохранить") }
                    }
                    "" -> {
                        Row(wide,Arrangement.SpaceBetween,Alignment.CenterVertically) {
                            Text(if(tab==0) "Порция" else tabs[tab],style=MaterialTheme.typography.headlineMedium,fontWeight=FontWeight.Bold)
                            if(day!=today) TextButton(onClick={select(today)}) { Text("Сегодня") }
                        }
                        Row(wide,Arrangement.SpaceBetween,Alignment.CenterVertically) {
                            TextButton(onClick={select(day.minusDays(1))},contentPadding=PaddingValues(4.dp)) {
                                Text(if(day==today) "Вчера" else "Назад")
                            }
                            OutlinedButton(onClick={mode="calendar"},modifier=Modifier.weight(1f).heightIn(min=48.dp),
                                contentPadding=PaddingValues(4.dp)) {
                                Icon(Icons.Default.DateRange,"Календарь")
                                Text("  ${day.label()}")
                            }
                            TextButton(onClick={select(day.plusDays(1))},enabled=day<today,contentPadding=PaddingValues(4.dp)) { Text("Далее") }
                        }
                        when(tab) {
                            0 -> {
                                val totals=summary(entries,day,false)
                                val kcal=totals.first().total ?: 0.0
                                DayTotal(day==today,kcal,goal,currentGoal,totals,meals.isEmpty()) {
                                    mode="goal"
                                }
                                Button(onClick={start("manual")},modifier=wide.heightIn(min=52.dp)) {
                                    Icon(Icons.Default.Add,null)
                                    Text("  Добавить вручную")
                                }
                                Row(wide,horizontalArrangement=Arrangement.spacedBy(12.dp)) {
                                    OutlinedButton(onClick={start("code")},modifier=Modifier.weight(1f).heightIn(min=48.dp),contentPadding=PaddingValues(6.dp)) {
                                        FoodIcon(false); Text("  Штрихкод")
                                    }
                                    OutlinedButton(onClick={start("photo")},modifier=Modifier.weight(1f).heightIn(min=48.dp),contentPadding=PaddingValues(6.dp)) {
                                        FoodIcon(true); Text("  Фото еды")
                                    }
                                }
                                if(meals.isNotEmpty()) Text("Блюда",style=MaterialTheme.typography.titleMedium,color=muted)
                                Column {
                                    meals.forEachIndexed { i,m ->
                                        if(i>0) HorizontalDivider(color=muted.copy(alpha=0.20f))
                                        Surface(onClick={index=i; mode="edit"},modifier=wide,shape=RoundedCornerShape(12.dp),color=coal) {
                                            Column(Modifier.padding(vertical=12.dp),verticalArrangement=Arrangement.spacedBy(4.dp)) {
                                                Row(verticalAlignment=Alignment.CenterVertically) {
                                                    Text(m.name,Modifier.weight(1f),style=MaterialTheme.typography.titleMedium)
                                                    Text("${m.calories} ккал",color=olive,style=MaterialTheme.typography.titleMedium.merge(figures))
                                                    Icon(Icons.Default.Edit,"Изменить",Modifier.padding(start=10.dp).size(18.dp),tint=muted)
                                                }
                                                Text("${m.grams.display()} г   ·   ${macroLine(m.portion)}",color=muted,style=MaterialTheme.typography.bodySmall)
                                            }
                                        }
                                    }
                                }
                            }
                            1 -> Stats(entries,day,monthly) { monthly=it }
                            2 -> Weight(day,weights,::select) { kg ->
                                prefs.edit().putString("kg:$date",kg.toString()).apply()
                                revision++
                            }
                        }
                    }
                    else -> Editor(mode,meals.getOrNull(index)) { entry ->
                        val updated=meals.toMutableList()
                        if(entry==null) updated.removeAt(index)
                        else if(index<0) updated.add(entry) else updated[index]=entry
                        prefs.edit().putString(date,encode(updated)).apply()
                        revision++
                        mode=""
                    }
                }
                Spacer(Modifier.height(12.dp))
            }
        }
        if(mode=="") NavigationBar(containerColor=panel,windowInsets=WindowInsets(0,0,0,0)) {
            tabs.forEachIndexed { i,label ->
                NavigationBarItem(selected=tab==i,onClick={tab=i},icon={Icon(icons[i],null)},label={Text(label)})
            }
        }
    }
}

@Composable
private fun CalendarView(selected:LocalDate,today:LocalDate,marked:Set<LocalDate>,choose:(LocalDate)->Unit) {
    var cursor by rememberSaveable { mutableStateOf(YearMonth.from(selected).toString()) }
    var annual by rememberSaveable { mutableStateOf(false) }
    val month=YearMonth.parse(cursor)
    val current=YearMonth.from(today)
    val monthName=DateTimeFormatter.ofPattern("LLLL",ru)
    fun move(delta:Long) {
        cursor=(if(annual) month.plusYears(delta) else month.plusMonths(delta)).toString()
    }
    Row(wide,Arrangement.SpaceBetween,Alignment.CenterVertically) {
        Text("Календарь",style=MaterialTheme.typography.headlineMedium)
        TextButton(onClick={choose(today)}) { Text("Сегодня") }
    }
    Row(wide,Arrangement.spacedBy(8.dp)) {
        FilterChip(!annual,{annual=false},{Text("Месяц")},modifier=Modifier.heightIn(min=48.dp))
        FilterChip(annual,{annual=true},{Text("Год")},modifier=Modifier.heightIn(min=48.dp))
    }
    Row(wide,Arrangement.SpaceBetween,Alignment.CenterVertically) {
        IconButton(onClick={move(-1)}) {
            Icon(Icons.AutoMirrored.Filled.ArrowBack,if(annual) "Предыдущий год" else "Предыдущий месяц")
        }
        Text(if(annual) month.year.toString() else month.format(DateTimeFormatter.ofPattern("LLLL yyyy",ru)),
            style=MaterialTheme.typography.titleLarge,color=olive)
        IconButton(onClick={move(1)},enabled=if(annual) month.year<current.year else month<current) {
            Icon(Icons.AutoMirrored.Filled.ArrowForward,if(annual) "Следующий год" else "Следующий месяц")
        }
    }
    if(annual) {
        (1..12).chunked(2).forEach { row ->
            Row(wide,Arrangement.spacedBy(12.dp)) {
                row.forEach { n ->
                    val target=month.withMonth(n)
                    FilledTonalButton(onClick={cursor=target.toString(); annual=false},
                        enabled=target<=current,modifier=Modifier.weight(1f).heightIn(min=48.dp)) {
                        Text(target.format(monthName))
                    }
                }
            }
        }
    } else {
        Column {
            Row(wide) {
                listOf("Пн","Вт","Ср","Чт","Пт","Сб","Вс").forEach {
                    Box(Modifier.weight(1f).height(36.dp),Alignment.Center) { Text(it,color=muted) }
                }
            }
            calendarCells(month).chunked(7).forEach { row ->
                Row(wide) {
                    row.forEach { d ->
                        if(d==null) Spacer(Modifier.weight(1f)) else {
                            val active=d==selected
                            val bg=if(active) orange else Color.Transparent
                            val fg=when {
                                active -> coal
                                d>today -> muted.copy(alpha=0.4f)
                                d==today -> orange
                                else -> cream
                            }
                            Box(Modifier.weight(1f).height(52.dp).clip(round).background(bg)
                                .clickable(enabled=d<=today) { choose(d) }
                                .semantics { contentDescription=d.label(); this.selected=active },Alignment.Center) {
                                Text(d.dayOfMonth.toString(),color=fg)
                                if(d in marked) Box(Modifier.align(Alignment.BottomCenter).padding(bottom=5.dp)
                                    .size(5.dp).background(if(active) coal else olive,round))
                            }
                        }
                    }
                }
            }
        }
        Text("●  Есть блюда или запись веса",color=olive)
    }
}

@Composable
private fun Stats(entries:Map<LocalDate,List<Meal>>,day:LocalDate,monthly:Boolean,change:(Boolean)->Unit) {
    Row(wide,Arrangement.spacedBy(12.dp)) {
        FilterChip(!monthly,{change(false)},{Text("День")},modifier=Modifier.heightIn(min=48.dp))
        FilterChip(monthly,{change(true)},{Text("Месяц")},modifier=Modifier.heightIn(min=48.dp))
    }
    val stats=summary(entries,day,monthly)
    Text(if(monthly) day.format(DateTimeFormatter.ofPattern("LLLL yyyy",ru)) else day.label(),
        style=MaterialTheme.typography.titleLarge,color=olive)
    if(stats[0].days==0) {
        Tile { Text("Нет записей о еде") }
        return
    }
    if(monthly) Text("Итог и среднее за дни с полными данными по каждому показателю. Делитель указан в каждой строке.",color=muted)
    Tile {
        listOf("Калории","Белки","Жиры","Углеводы").forEachIndexed { i,label ->
            val metric=stats[i]
            val unit=if(i==0) "ккал" else "г"
            if(i>0) HorizontalDivider(color=muted.copy(alpha=0.25f))
            Row(wide,Arrangement.SpaceBetween) {
                Text(label,style=MaterialTheme.typography.titleMedium)
                Text(metric.total?.let { "${it.short()} $unit" } ?: "Нет данных",color=olive,style=MaterialTheme.typography.titleMedium.merge(figures))
            }
            if(monthly && metric.total!=null) {
                Text("Среднее ${metric.average!!.short()} $unit · дней: ${metric.days} из ${stats[0].days}",color=muted)
            }
        }
    }
    if(!monthly && stats.any { it.total==null }) Text("Для части блюд не указаны БЖУ.",color=muted)
}

@Composable
private fun Weight(day:LocalDate,weights:Map<LocalDate,Double>,select:(LocalDate)->Unit,save:(Double)->Unit) {
    var input by rememberSaveable(day) { mutableStateOf(weights[day]?.display().orEmpty()) }
    val value=input.number()
    Tile {
        Text(day.label(),color=olive,style=MaterialTheme.typography.titleLarge)
        Field("Вес, кг",input,true) { input=it }
        Button(onClick={save(value!!)},enabled=value!=null && value>0 && value<=2000,modifier=wide.heightIn(min=48.dp)) {
            Text(if(day in weights) "Обновить вес" else "Записать вес")
        }
        Text("Одна запись на дату. Вес хранится только на устройстве.",color=muted)
    }
    Text("История веса",style=MaterialTheme.typography.titleLarge)
    if(weights.isEmpty()) Text("Нет записей",color=muted)
    weights.forEach { (date,kg) ->
        Surface(onClick={select(date); input=kg.display()},modifier=wide,shape=round,color=panel) {
            Row(Modifier.padding(16.dp),verticalAlignment=Alignment.CenterVertically) {
                Text(date.label(),Modifier.weight(1f))
                Text("${kg.display()} кг",color=olive)
                Icon(Icons.Default.Edit,"Исправить вес",Modifier.padding(start=10.dp).size(18.dp))
            }
        }
    }
}

@Composable
private fun DayTotal(isToday:Boolean,kcal:Double,goal:Double?,current:Double?,
                     totals:List<Metric>,empty:Boolean,edit:()->Unit) {
    Surface(wide,shape=round,color=panel) {
        Column(Modifier.padding(start=16.dp,end=16.dp,top=4.dp,bottom=16.dp)) {
            Row(wide,Arrangement.SpaceBetween,Alignment.CenterVertically) {
                Text(if(isToday) "Сегодня" else "За день",color=muted)
                TextButton(onClick=edit,contentPadding=PaddingValues(horizontal=4.dp),
                    modifier=Modifier.heightIn(min=48.dp)) {
                    Icon(Icons.Default.Edit,null,Modifier.size(16.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(if(current==null) "Задать цель" else "Изменить цель")
                }
            }
            Text("${kcal.short()} ккал",color=olive,style=MaterialTheme.typography.displaySmall.merge(figures),
                fontWeight=FontWeight.Bold)
            Spacer(Modifier.height(12.dp))
            if(goal!=null) {
                val ratio=kcal/goal
                LinearProgressIndicator(progress={ratio.coerceIn(0.0,1.0).toFloat()},
                    modifier=wide.height(8.dp).clip(round),color=olive,trackColor=coal,
                    gapSize=0.dp,drawStopIndicator={})
                Spacer(Modifier.height(8.dp))
                Text("${(ratio*100).roundToInt()} % от цели · ${goal.display()} ккал",style=MaterialTheme.typography.bodyMedium.merge(figures))
            } else Text(if(isToday) "Цель не задана" else "Нет цели на эту дату",color=muted)
            Spacer(Modifier.height(16.dp))
            if(empty) Text("Нет записей",color=muted)
            else {
                Row(wide) {
                    listOf("Белки","Жиры","Углеводы").forEachIndexed { i,label ->
                        Column(Modifier.weight(1f)) {
                            Text(label,color=muted,style=MaterialTheme.typography.labelLarge)
                            Text(totals[i+1].total?.let { "${it.short()} г" } ?: "—",
                                style=MaterialTheme.typography.titleMedium.merge(figures))
                        }
                    }
                }
                if(totals.any { it.total==null }) Text("— нет полных данных",color=muted,style=MaterialTheme.typography.bodySmall)
            }
        }
    }
}

@Composable
private fun FoodIcon(camera:Boolean) {
    val tint=LocalContentColor.current
    Canvas(Modifier.size(20.dp)) {
        val u=size.width/20f
        if(camera) {
            drawRoundRect(tint,Offset(u,5*u),Size(18*u,12*u),CornerRadius(2*u),style=Stroke(1.6f*u))
            drawCircle(tint,3.4f*u,Offset(10*u,11*u),style=Stroke(1.6f*u))
            drawRect(tint,Offset(7*u,2*u),Size(6*u,3*u))
        } else {
            for(x in listOf(1,4,6,10,13,15,18)) {
                drawLine(tint,Offset(x*u,3*u),Offset(x*u,17*u),if(x==10) 2.5f*u else 1.4f*u)
            }
        }
    }
}
