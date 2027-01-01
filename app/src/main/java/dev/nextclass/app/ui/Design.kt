package dev.nextclass.app.ui
import androidx.activity.compose.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.platform.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import androidx.compose.ui.window.*
import dev.nextclass.app.*
import dev.nextclass.app.R
import dev.nextclass.app.domain.*
import dev.nextclass.app.data.*
import java.time.*
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.*
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.ui.focus.onFocusChanged

// Use the activity's insets. Compose consumes their union only once, also for side bars.
@Composable fun Modifier.appSafe() =
    windowInsetsPadding(WindowInsets.safeDrawing.union(WindowInsets.mandatorySystemGestures)).imePadding()

@OptIn(ExperimentalFoundationApi::class)
@Composable fun Modifier.keepVisible():Modifier {
    val target = remember { BringIntoViewRequester() }
    var focused by remember { mutableStateOf(false) }
    val keyboard = WindowInsets.ime.getBottom(LocalDensity.current)
    LaunchedEffect(focused,keyboard) {
        if(focused){delay(120);target.bringIntoView()}
    }
    return bringIntoViewRequester(target).onFocusChanged{focused=it.isFocused}
}

val LocalP=staticCompositionLocalOf{Pref()}
val cs @Composable get()=MaterialTheme.colorScheme
val muted @Composable get()=cs.onSurfaceVariant
val dark @Composable get()=cs.background.luminance()<.4f
fun scheme(d:Boolean)=if(d)darkColorScheme(primary=Color(0xff83d8c9),onPrimary=Color(0xff00382f),primaryContainer=Color(0xff1c423e),secondaryContainer=Color(0xff253d3b),onSecondaryContainer=Color(0xffb2eadc),background=Color(0xff0d1012),surface=Color(0xff13171a),surfaceVariant=Color(0xff20262a),onSurface=Color(0xfff4f5f5),onSurfaceVariant=Color(0xffabb5b7),surfaceContainerHigh=Color(0xff22282c),outlineVariant=Color(0xff2a3235))
else lightColorScheme(primary=Color(0xff006c60),onPrimary=Color.White,primaryContainer=Color(0xffd9f1eb),secondaryContainer=Color(0xffdcefe9),onSecondaryContainer=Color(0xff145d52),background=Color(0xfffcfdfc),surface=Color(0xfffcfdfc),surfaceVariant=Color(0xffeef2f1),onSurface=Color(0xff182224),onSurfaceVariant=Color(0xff59676c),surfaceContainerHigh=Color(0xfff6f8f8),outline=Color(0xff9ea9a9),outlineVariant=Color(0xffdee5e3))
private val palette=listOf(0xff3964a0,0xff34796d,0xff63539c,0xff667284,0xff977036,0xff965873,0xff497a9a,0xff767b48).map{Color(it)}
fun ink(i:Int,d:Boolean)=if(d)lerp(palette[i],Color.White,.42f)else palette[i]
fun Event.hue(p:Pref,d:Boolean)=ink(color?:p.cats[category]?:if(course)0 else 1,d)
private val am=DateTimeFormatter.ofPattern("h:mma",java.util.Locale.US)
fun LocalTime.show(p:Pref)=if(p.h12)format(am)else withSecond(0).withNano(0).toString()
fun Slot.range(p:Pref)=if(e.allDay)"全天" else a.toLocalTime().show(p)+"–"+(if(day!=b.toLocalDate())"次日" else "")+b.toLocalTime().show(p)
fun LocalDate.md()="${monthValue}月${dayOfMonth}日"
fun LocalDate.relative(d:LocalDate)=when(this){d->"";d.plusDays(1)->"明天 ";else->md()+" "}
@Composable fun Line(t:String,m:Modifier=Modifier,n:Int=14,c:Color=cs.onSurface,bold:Boolean=false){
 Text(t,m,style=LocalTextStyle.current.copy(fontFeatureSettings="tnum",letterSpacing=0.sp),fontSize=n.sp,lineHeight=(n+5).sp,color=c,maxLines=1,overflow=TextOverflow.Ellipsis,fontWeight=if(bold)FontWeight.SemiBold else FontWeight.Normal)
}
@Composable fun Glyph(id:Int,label:String?=null,c:Color=cs.onSurface,n:Int=21){
 Icon(androidx.compose.ui.res.painterResource(id),label,Modifier.size(n.dp),tint=c)
}
@Composable fun Tool(id:Int,label:String,action:()->Unit){
 IconButton(action,Modifier.size(44.dp)){
    if(id==R.drawable.ic_add)Box(Modifier.size(34.dp).background(cs.primary,RoundedCornerShape(10.dp)),contentAlignment=Alignment.Center){Glyph(id,label,cs.onPrimary,23)}
    else Glyph(id,label)
 }
}
@Composable fun Nav(page:Int,set:(Int)->Unit){
 HorizontalDivider(thickness=.5.dp)
 Row(Modifier.fillMaxWidth().heightIn(min=60.dp).padding(vertical=4.dp)){
    listOf(R.drawable.ic_today to "今日",R.drawable.ic_course to "课表",R.drawable.ic_ai to "助手",R.drawable.ic_prefs to "设置").forEachIndexed{index,(icon,t)->
      val i=listOf(0,1,3,2)[index]
      val c=if(i==page)cs.primary else muted
      Column(Modifier.weight(1f).clickable{set(i)}.padding(vertical=4.dp),horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.spacedBy(2.dp)){
        Glyph(icon,null,c,22);Line(t,n=12,c=c,bold=i==page)
      }
    }
 }
}
@Composable fun Options(names:List<String>,selected:Int,set:(Int)->Unit){
 Row(Modifier.horizontalScroll(rememberScrollState()).background(cs.surfaceVariant,RoundedCornerShape(9.dp)).padding(3.dp)){
   names.forEachIndexed{i,t->
     Line(t,Modifier.clip(RoundedCornerShape(7.dp)).background(if(i==selected)cs.background else Color.Transparent).clickable{set(i)}.padding(horizontal=13.dp,vertical=6.dp),13,if(i==selected)cs.primary else muted,i==selected)
   }
 }
}
@Composable fun Item(title:String,value:String="",action:()->Unit){
 Row(Modifier.fillMaxWidth().clickable(onClick=action).heightIn(min=52.dp).padding(horizontal=17.dp,vertical=8.dp),verticalAlignment=Alignment.CenterVertically){
    Text(title,Modifier.weight(1f),fontSize=15.sp)
    if(value.isNotEmpty())Line(value,Modifier.widthIn(max=146.dp),14,muted)
    Spacer(Modifier.width(7.dp));Glyph(R.drawable.ic_next,null,muted,16)
 }
}
@Composable fun Field(label:String,text:String,m:Modifier=Modifier.fillMaxWidth(),num:Boolean=false,onChange:(String)->Unit){
 OutlinedTextField(text,onChange,m.keepVisible(),label={Text(label,maxLines=1)},singleLine=true,shape=RoundedCornerShape(10.dp),keyboardOptions=KeyboardOptions(keyboardType=if(num)KeyboardType.Number else KeyboardType.Text))
}
@Composable fun Confirm(title:String,message:String,ok:String,cancel:()->Unit,go:()->Unit){
 AlertDialog(onDismissRequest=cancel,title={Text(title,fontSize=18.sp)},text={Text(message,Modifier.verticalScroll(rememberScrollState()))},confirmButton={TextButton(go){Text(ok)}},dismissButton={TextButton(cancel){Text("取消")}})
}
@Composable fun Swatches(index:Int,set:(Int)->Unit){
 Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(6.dp)){
   for(i in 0..7)Box(Modifier.size(34.dp).clip(CircleShape).clickable{set(i)}.padding(3.dp).background(ink(i,dark),CircleShape),contentAlignment=Alignment.Center){
      if(i==index)Glyph(R.drawable.ic_check,"已选",if(dark)Color.Black else Color.White,17)
   }
 }
}
fun alertText(a:List<Int>?)=when{a==null->"跟随默认";a.isEmpty()->"不提醒";else->a.joinToString("、"){if(it==0)"准时" else "提前 $it 分"}}
@Composable fun Alerts(a:List<Int>?,inherit:Boolean,set:(List<Int>?)->Unit){
 var custom by remember{mutableStateOf("")}
 fun toggle(i:Int){val list=a.orEmpty();if(i in list)set(list-i)else if(list.size<12)set((list+i).sortedDescending())}
 Column{
   Text(alertText(a),color=muted,fontSize=13.sp)
   Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(5.dp)){
      if(inherit)FilterChip(a==null,{set(null)},{Text("默认")})
      FilterChip(a?.isEmpty()==true,{set(emptyList())},{Text("关闭")})
      (listOf(0,5,10,15,30,60)+a.orEmpty()).distinct().forEach{i->FilterChip(i in a.orEmpty(),{toggle(i)},{Text(if(i==0)"准时" else "$i 分")})}
   }
   Row(verticalAlignment=Alignment.CenterVertically){
      Field("提前分钟",custom,Modifier.weight(1f),true){custom=it.filter(Char::isDigit).take(5)}
      val n=custom.toIntOrNull()
      TextButton({toggle(n!!);custom=""},enabled=n!=null&&n in 0..10080&&n !in a.orEmpty()&&a.orEmpty().size<12){Text("添加")}
   }
 }
}
fun choose(ctx:android.content.Context,d:LocalDate,set:(LocalDate)->Unit)=android.app.DatePickerDialog(ctx,{_,y,m,n->set(LocalDate.of(y,m+1,n))},d.year,d.monthValue-1,d.dayOfMonth).show()
fun parseTime(v:String):LocalTime?{
 val s=v.trim().replace('：',':')
 val x=if(s.length in 3..4&&s.all(Char::isDigit))s.dropLast(2)+":"+s.takeLast(2)else s
 return runCatching{LocalTime.parse(x.padStart(5,'0').also{require(it.length==5)})}.getOrNull()
}
