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

private val pine = Color(0xff145743)
private val wide = Modifier.fillMaxWidth()
private fun Double.display() = toBigDecimal().stripTrailingZeros().toPlainString()

class MainActivity:ComponentActivity() {
    override fun onCreate(state:Bundle?) {
        super.onCreate(state)
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        setContent {
            MaterialTheme(colorScheme=lightColorScheme(primary=pine, background=Color(0xfff7f8f3))) {
                Surface(Modifier.fillMaxSize()) { Diary() }
            }
        }
    }
}

@Composable
private fun Diary() {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("diary",0) }
    var date by rememberSaveable { mutableStateOf(LocalDate.now().toString()) }
    val day = LocalDate.parse(date)
    var meals by remember(date) { mutableStateOf(decode(prefs.getString(date,"[]")!!)) }
    var mode by rememberSaveable { mutableStateOf("") }
    var index by rememberSaveable { mutableIntStateOf(-1) }
    val title = day.format(DateTimeFormatter.ofPattern("d MMMM yyyy",Locale("ru")))
    Column(Modifier.safeDrawingPadding().imePadding().verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement=Arrangement.spacedBy(12.dp)) {
        if(mode.isNotEmpty()) {
            BackHandler { mode="" }
            TextButton(onClick={ mode="" }) { Text("‹  Дневник   ·   $title") }
            Editor(mode,meals.getOrNull(index)) { entry ->
                val updated = meals.toMutableList()
                if(entry == null) updated.removeAt(index)
                else if(index < 0) updated.add(entry) else updated[index] = entry
                prefs.edit().putString(date,encode(updated)).apply()
                meals = updated
                mode = ""
            }
        } else {
            Text("Порция",style=MaterialTheme.typography.headlineLarge,color=pine)
            Row(wide,Arrangement.SpaceBetween,Alignment.CenterVertically) {
                TextButton(onClick={date=day.minusDays(1).toString()}) { Text("Вчера".takeIf { day==LocalDate.now() } ?: "Назад") }
                Text(title)
                TextButton(onClick={date=day.plusDays(1).toString()}, enabled=day<LocalDate.now()) { Text("Далее") }
            }
            Card(wide,colors=CardDefaults.cardColors(containerColor=pine,contentColor=Color.White)) {
                Column(Modifier.padding(22.dp)) {
                    Text(if(day==LocalDate.now()) "Сегодня" else "За день")
                    Text("${meals.sumOf { it.calories.toLong() }} ккал",style=MaterialTheme.typography.displaySmall)
                    Text("Всего блюд · ${meals.size}")
                }
            }
            fun start(source:String) { index=-1; mode=source }
            Button(onClick={start("manual")},modifier=wide) { Text("+   Добавить вручную") }
            Row(wide,horizontalArrangement=Arrangement.spacedBy(10.dp)) {
                OutlinedButton(onClick={start("code")},modifier=Modifier.weight(1f)) { Text("Штрихкод") }
                OutlinedButton(onClick={start("photo")},modifier=Modifier.weight(1f)) { Text("Фото еды") }
            }
            if(meals.isEmpty()) Text("Здесь появятся блюда за выбранный день.")
            else Text("Нажмите на блюдо, чтобы изменить запись",style=MaterialTheme.typography.bodySmall)
            meals.forEachIndexed { i,m ->
                Row(wide.clickable { index=i; mode="edit" }.padding(vertical=10.dp),
                    verticalAlignment=Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(m.name,style=MaterialTheme.typography.titleMedium)
                        Text("${m.grams.display()} г")
                    }
                    Text("${m.calories} ккал",color=pine)
                }
                HorizontalDivider()
            }
        }
    }
}

@Composable
private fun Editor(mode:String, initial:Meal?, save:(Meal?)->Unit) {
    var name by rememberSaveable { mutableStateOf(initial?.name.orEmpty()) }
    var grams by rememberSaveable { mutableStateOf(initial?.grams?.display() ?: "100") }
    var density by rememberSaveable { mutableStateOf(initial?.density?.display().orEmpty()) }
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
    val meal=runCatching { Meal(name.trim(),grams.replace(',','.').toDouble(),density.replace(',','.').toDouble()) }.getOrNull()
    Text(meal?.let { "В порции · ${it.calories} ккал" } ?: "Укажите название, массу больше нуля и 0–1000 ккал на 100 г.")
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
        keyboardOptions=KeyboardOptions(keyboardType=type))
}
