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
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.ui.input.pointer.pointerInput

@Composable fun Today(book:Book,now:ZonedDateTime,day:LocalDate,select:(LocalDate)->Unit,
 open:(Slot)->Unit,create:(LocalTime)->Unit,move:(Slot,Long,Boolean)->Unit,update:(Pref)->Unit,plan:(LocalDate)->Unit){
 val p=book.p
 val ctx=LocalContext.current
 val today=now.toLocalDate()
 var mode by rememberSaveable{mutableIntStateOf(0)}
 var menu by remember{mutableStateOf(false)}
 var search by remember{mutableStateOf(false)}
 var locate by remember{mutableIntStateOf(0)}
 var target by remember{mutableStateOf<LocalTime?>(null)}
 fun visit(d:LocalDate,time:LocalTime?=null){select(d);mode=0;target=time;locate++}
 fun shift(n:Long){target=null;select(when(mode){0->day.plusDays(n);1->day.plusWeeks(n);else->day.plusMonths(n)})}
 val base=if(mode==2)day.withDayOfMonth(1)else day
 val first=if(mode==0)day else base.minusDays((base.dayOfWeek.value-(if(p.sunday)0 else 1)).mod(7).toLong())
 val last=first.plusDays(when(mode){0->0;1->6;else->41})
 val data by key(first,last,now.zone){
   produceState<Pair<List<Slot>,List<Slot>>?>(null,book,now.toEpochSecond()/60){
      value=withContext(Dispatchers.Default){book.slots(first,last,true,zone=now.zone) to book.upcoming(now)}
   }
 }
 val slots=data?.first.orEmpty()
 val jump by rememberUpdatedState<(Long)->Unit>({shift(it)})
 Column(Modifier.fillMaxSize().pointerInput(Unit){
    var dx=0f
    detectHorizontalDragGestures(onDragStart={dx=0f},onDragEnd={if(kotlin.math.abs(dx)>46.dp.toPx())jump(if(dx<0)1 else -1)}){_,delta->dx+=delta}
 }){
    Row(Modifier.fillMaxWidth().padding(start=16.dp,end=6.dp,top=6.dp),verticalAlignment=Alignment.CenterVertically){
       Column(Modifier.weight(1f).clickable{mode=if(mode==2)0 else 2}){
         Row(verticalAlignment=Alignment.CenterVertically){
           Line(if(mode==2)"${day.year}年${day.monthValue}月" else day.md(),Modifier.widthIn(max=175.dp),19,bold=true)
           Glyph(R.drawable.ic_down,"月历",muted,16)
         }
         Line(weekdayLabel(day.dayOfWeek)+"  ·  "+(book.week(day)?.let{"第 $it 周"}?:if(day.year!=today.year)"${day.year} 年" else "非教学周"),n=12,c=muted)
       }
       Tool(R.drawable.ic_now,"回到现在"){visit(today)}
       Tool(R.drawable.ic_search,"搜索"){search=true}
       Box{
         Tool(R.drawable.ic_more,"筛选或跳转"){menu=true}
         DropdownMenu(menu,{menu=false}){
           DropdownMenuItem({Text("用助手规划这一天")},{menu=false;plan(day)})
           DropdownMenuItem({Text("跳转日期")},{menu=false;choose(ctx,day){visit(it)}})
           for(i in 0..1){
             val on=if(i==0)p.courses else p.personal
             DropdownMenuItem({Text(if(i==0)"显示课程" else "显示个人日程")},{update(if(i==0)p.copy(courses=!on)else p.copy(personal=!on))},trailingIcon={Checkbox(on,null)})
           }
         }
       }
       Tool(R.drawable.ic_add,"新建日程"){create(if(day==today)now.toLocalTime().withNano(0).withSecond(0)else LocalTime.of(9,0))}
    }
    Row(Modifier.fillMaxWidth().padding(start=15.dp,end=6.dp,top=6.dp,bottom=4.dp),verticalAlignment=Alignment.CenterVertically){
       Options(listOf("日","周","月"),mode){mode=it}
       Spacer(Modifier.weight(1f))
       if(day!=today||mode!=0)TextButton({visit(today)}){Text("今天")}
       Tool(R.drawable.ic_back,"往前"){shift(-1)}
       Tool(R.drawable.ic_next,"往后"){shift(1)}
    }
    if(data!=null){
       if(mode==0){
          if(today==day)Status(now,data!!.second,open)
          val full=slots.filter{it.e.allDay}
          if(full.isNotEmpty())LazyRow(Modifier.fillMaxWidth().padding(horizontal=14.dp)){
             items(full){s->AssistChip({open(s)},{Line("全天  "+s.e.title,Modifier.widthIn(max=230.dp))},Modifier.padding(end=5.dp))}
          }
          HorizontalDivider(thickness=.5.dp)
          Box(Modifier.weight(1f)){Timeline(day,slots,now,locate,target,open,create,move){update(p.copy(scale=it))}}
       }else{
          val days=remember(slots){slots.flatMap{s->listOf(s.day to s)+if(s.b.toLocalDate()!=s.day&&s.b.toLocalTime()!=LocalTime.MIN)listOf(s.day.plusDays(1) to s)else emptyList()}.groupBy({it.first},{it.second})}
          LazyColumn(Modifier.fillMaxSize()){
             item {
                Row(Modifier.padding(horizontal=10.dp,vertical=8.dp)){
                  for(i in 0..6)Box(Modifier.weight(1f),contentAlignment=Alignment.Center){Line(weekdayLabel(first.plusDays(i.toLong()).dayOfWeek).takeLast(1),n=12,c=muted)}
                }
             }
             items(if(mode==1)1 else 6){w->
               Row(Modifier.padding(horizontal=10.dp)){
                 for(i in 0..6){
                    val d=first.plusDays(w*7L+i)
                    Column(Modifier.weight(1f).clickable{visit(d)}.padding(vertical=5.dp),horizontalAlignment=Alignment.CenterHorizontally){
                       Box(Modifier.size(34.dp).background(when(d){today->cs.primary;day->cs.primaryContainer;else->Color.Transparent},CircleShape),contentAlignment=Alignment.Center){
                          Line(d.dayOfMonth.toString(),n=15,c=when{d==today->cs.onPrimary;d.month!=day.month&&mode==2->muted.copy(alpha=.5f);else->cs.onSurface},bold=d==day)
                       }
                       Row(Modifier.height(6.dp),horizontalArrangement=Arrangement.spacedBy(3.dp)){
                         days[d].orEmpty().map{it.e.course}.distinct().forEach{c->Box(Modifier.size(4.dp).background(ink(if(c)0 else 1,dark),CircleShape))}
                       }
                    }
                 }
               }
             }
             item{HorizontalDivider(Modifier.padding(vertical=10.dp))}
             for(i in 0 until if(mode==1)7 else 1){
               val d=if(mode==1)first.plusDays(i.toLong())else day
               val list=days[d].orEmpty()
               item{Line(d.md()+"   "+weekdayLabel(d.dayOfWeek)+(if(list.isEmpty())"     暂无安排" else ""),Modifier.fillMaxWidth().clickable{visit(d)}.padding(16.dp,9.dp),13,muted,true)}
               items(list){s->Item(s.e.title,s.range(p)){open(s)}}
             }
          }
       }
    }
 }
 if(search)Search(book,day,{search=false}){search=false;visit(it.day,it.a.toLocalTime())}
}
@Composable private fun Status(now:ZonedDateTime,slots:List<Slot>,open:(Slot)->Unit){
 val p=LocalP.current
 val current=slots.lastOrNull{it.live(now)}
 val next=slots.firstOrNull{it.a>now}
 val today=now.toLocalDate()
 val ended=current==null&&next?.day!=today
 val until=current?.b?:next?.a
 Column(Modifier.padding(horizontal=17.dp,vertical=8.dp),verticalArrangement=Arrangement.spacedBy(6.dp)){
    Row(Modifier.fillMaxWidth().clickable(enabled=current!=null){current?.let(open)},verticalAlignment=Alignment.CenterVertically){
       Line(now.toLocalTime().show(p),n=if(p.h12)21 else 28,bold=true)
       Spacer(Modifier.width(15.dp))
       Column(Modifier.weight(1f)){
          Line(current?.e?.title?:if(ended)"今日暂无后续安排" else "自由时间",n=16,bold=true)
          if(current!=null)Line(current.range(p)+"  "+current.e.location,n=12,c=muted)
       }
       if(until!=null&&!ended)Line((if(current==null)"还有 " else "剩余 ")+duration(minutes(now,until)),n=12,c=cs.primary,bold=true)
    }
    if(current!=null){
       val f=Duration.between(current.a,now).seconds.toFloat()/Duration.between(current.a,current.b).seconds
       Box(Modifier.fillMaxWidth().height(2.dp).background(cs.outlineVariant)){Box(Modifier.fillMaxWidth(f.coerceIn(0f,1f)).fillMaxHeight().background(cs.primary))}
    }
    if(next!=null)Row(Modifier.fillMaxWidth().clickable{open(next)}.padding(vertical=2.dp),verticalAlignment=Alignment.CenterVertically){
       Line("下一项   "+next.day.relative(today)+next.a.toLocalTime().show(p)+"   ",n=12,c=muted)
       Line(next.e.title,Modifier.weight(1f),13,bold=true)
       if(current!=null||ended)Line(duration(minutes(now,next.a))+"后",n=12,c=muted)
    }
 }
}
@Composable private fun Search(b:Book,d:LocalDate,close:()->Unit,go:(Slot)->Unit){
 var q by rememberSaveable{mutableStateOf("")}
 val results by produceState(emptyList<Slot>(),q,b){
   if(q.isBlank()){value=emptyList();return@produceState}
   delay(150)
   value=withContext(Dispatchers.Default){
     val match:(Event)->Boolean={e->listOf(e.title,e.notes,e.location,e.category).any{it.contains(q.trim(),true)}}
     val future=b.slots(d,lastDay,true,12,accept=match).take(80)
     val past=buildList{
       // Search one series at a time and keep a bounded tail.
       val newest=java.util.PriorityQueue<Slot>(compareBy{it.a.toInstant()})
       fun rememberSlot(s:Slot){
          if(newest.size<80||newest.peek()!!.a<s.a){
             newest.add(s)
             if(newest.size>80)newest.remove()
          }
       }
       b.events.filter(match).filter{if(it.course)b.p.courses else b.p.personal}.forEach{e->
          e.dates(d.minusYears(1),d.minusDays(1)).forEach{e.at(it)?.let(::rememberSlot)}
       }
       addAll(newest.sortedByDescending{it.a})
     }
     (future+past+b.events.filter(match).filter{if(it.course)b.p.courses else b.p.personal}.mapNotNull{e->e.dates(e.date).firstOrNull()?.let{e.at(it)}}+b.table.courses.filter{b.p.courses}.flatMap{c->b.dates(c).mapNotNull{b.event(c,it).takeIf(match)?.at(it,c=c)}.toList()}).distinctBy{it.key}.take(240)
   }
 }
 BackHandler(onBack=close)
 Box(Modifier.fillMaxSize()){
   Surface(Modifier.fillMaxSize()){Column(Modifier.appSafe().padding(14.dp)){
     Row(verticalAlignment=Alignment.CenterVertically){Tool(R.drawable.ic_back,"关闭",close);Field("搜索日程、地点或备注",q){q=it}}
     LazyColumn{items(results){s->Item(s.e.title,"${s.day}  "+s.a.toLocalTime().show(b.p)){go(s)}}}
   }}
 }
}
