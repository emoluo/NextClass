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
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.result.contract.ActivityResultContracts

@Composable fun Preferences(b:Book,stamp:Long,update:(Pref)->Unit,manager:()->Unit,read:()->Unit,export:(String)->Unit,ai:(Int)->Unit,guide:()->Unit,prior:()->Unit){
 val ctx=LocalContext.current
 val p=b.p
 var edit by remember{mutableIntStateOf(-1)}
 var notifications by remember(stamp){mutableStateOf(Reminders.enabled(ctx))}
 val ask=rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()){notifications=Reminders.enabled(ctx);Reminders.request(ctx)}
 val exact=remember(stamp){Reminders.exact(ctx)}
 fun launch(intent:Intent){
    runCatching{ctx.startActivity(intent)}.onFailure{ctx.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,Uri.parse("package:${ctx.packageName}")))}
 }
 val names=listOf("启动页面","外观","时间格式","每周起始日","时间轴密度","分类与配色","个人日程提醒","课程提醒")
 val lists=listOf(listOf("今日","课表","设置","助手"),listOf("跟随系统","浅色","深色"),listOf("24 小时","12 小时"),listOf("周一","周日"))
 val selected=listOf(p.home,p.theme,if(p.h12)1 else 0,if(p.sunday)1 else 0)
 val values=lists.mapIndexed{i,l->l[selected[i]]}+listOf("${p.scale} dp / 小时","${p.cats.size} 类",alertText(p.pa),alertText(p.ca))
 @Composable fun section(name:String){
   HorizontalDivider(Modifier.padding(vertical=5.dp),thickness=.5.dp)
   Line(name,Modifier.padding(start=17.dp,top=10.dp,bottom=4.dp),12,cs.primary,true)
 }
 Column(Modifier.verticalScroll(rememberScrollState()).padding(bottom=28.dp)){
    Line("设置",Modifier.padding(17.dp,16.dp),21,bold=true)
    Item("AI 助手","自定义接口"){ai(1)}
    Item("规划偏好","作息与限制"){ai(2)}
    for(i in names.indices){
       if(i==6)section("本地提醒")
       Item(names[i],values[i]){edit=i}
    }
    Item("系统通知",if(notifications)"已开启" else "未开启"){
       if(Build.VERSION.SDK_INT>=33&&ctx.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS)!=0)ask.launch(android.Manifest.permission.POST_NOTIFICATIONS)
       else launch(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE,ctx.packageName))
    }
    if(Build.VERSION.SDK_INT>=31)Item("闹钟和提醒",if(exact)"允许精确提醒" else "非精确，可能延迟"){
       launch(Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,Uri.parse("package:${ctx.packageName}")))
    }
    Item("后台与省电设置说明"){edit=8}
    section("课程")
    Item("学期与完整课表",b.table.semester.startDate?.toString()?:"未设置",manager)
    section("数据与备份")
    Item("导入或恢复","JSON / ICS",read)
    Item("完整备份","JSON"){export("json")}
    Item("导出日历","ICS"){export("ics")}
    Item("导出旧版基础课表","v1 JSON"){export("v1")}
    Item("恢复上一次保存前的数据",action=prior)
    section("关于")
    Item("使用引导","学期、默认时间和提醒",guide)
    Line("NextClass     3.1.0    ·    本地日历",Modifier.padding(17.dp,14.dp),13,muted)
 }
 if(edit>=0)key(edit){
    var a by remember{mutableStateOf(if(edit==7)p.ca else p.pa)}
    var scale by remember{mutableFloatStateOf(p.scale.toFloat())}
    var name by remember{mutableStateOf(p.cats.keys.first())}
    var col by remember{mutableIntStateOf(p.cats.getValue(name))}
    AlertDialog({edit=-1},title={Text(names.getOrNull(edit)?:"后台提醒",fontSize=18.sp)},text={
       Column(Modifier.imePadding().verticalScroll(rememberScrollState()).padding(bottom=18.dp),verticalArrangement=Arrangement.spacedBy(8.dp)){
          when(edit){
             in 0..3->lists[edit].forEachIndexed{i,t->
                Row(Modifier.fillMaxWidth().clickable{
                   update(when(edit){0->p.copy(home=i);1->p.copy(theme=i);2->p.copy(h12=i==1);else->p.copy(sunday=i==1)})
                   edit=-1
                },verticalAlignment=Alignment.CenterVertically){RadioButton(selected[edit]==i,null,Modifier.padding(12.dp));Text(t)}
             }
             4->{Text("每小时 ${scale.toInt()} dp");Slider(scale,{scale=it},valueRange=64f..300f);TextButton({scale=108f}){Text("恢复默认")}}
             5->{
                Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(5.dp)){
                   p.cats.forEach{(k,v)->FilterChip(k==name,{name=k;col=v},{Text(k)})}
                   SuggestionChip({name=""},{Text("新建")})
                }
                Field("分类名称",name){name=it.take(24)}
                Swatches(col){col=it}
                if(name in p.cats&&p.cats.size>1&&b.events.none{it.category==name}&&name !in listOf("课程","生活"))
                   TextButton({update(p.copy(cats=p.cats-name));edit=-1}){Text("移除未使用的分类")}
             }
             6,7->Alerts(a,false){a=it.orEmpty()}
             else->Text("请开启系统通知和提醒权限。OriginOS 可在应用管理中允许自启动及后台耗电。强行停止后需重新打开应用，省电策略也可能推迟提醒。")
          }
       }
    },confirmButton={
       if(edit in 4..7)TextButton({
          update(when(edit){4->p.copy(scale=scale.toInt());5->p.copy(cats=p.cats+(name.trim() to col));6->p.copy(pa=a);else->p.copy(ca=a)})
          edit=-1
       },enabled=edit!=5||name.isNotBlank()){Text("保存")}
    },dismissButton={TextButton({edit=-1}){Text("关闭")}})
 }
}
@Composable fun ImportDialog(b:Book,input:Incoming,busy:Boolean,ready:Boolean,close:()->Unit,apply:(Book)->Unit){
 val src=input.book
 val modes=remember(input){buildList{
    if(ready)add(Mode.MERGE)
    if(input.kind!=Kind.EVENTS)add(Mode.RESTORE)
    else if(ready&&src.events.none{it.recurring})add(Mode.DATES)
 }}
 var choice by remember{mutableIntStateOf(0)}
 val mode=modes.getOrNull(choice)
 val dates=remember(input){src.events.map{it.date}.toSortedSet()}
 var selected by remember{mutableStateOf<Set<LocalDate>>(if(dates.size==1)dates else emptySet())}
 val result by key(mode,selected,b){produceState<Result<Preview>?>(null){
    value=withContext(Dispatchers.Default){runCatching{preview(b,input,requireNotNull(mode){"请先使用完整备份恢复"},selected)}}
 }}
 val plan=result?.getOrNull()
 var confirm by remember{mutableStateOf(false)}
 AlertDialog({if(!busy)close()},title={Text("导入预览",fontSize=19.sp)},text={
   LazyColumn(verticalArrangement=Arrangement.spacedBy(6.dp)){
     item{Line("${src.events.size} 项日程    ${src.table.courses.size} 条排课",c=muted)}
     if(modes.isNotEmpty())item{Options(modes.map{when(it){Mode.MERGE->"合并";Mode.DATES->"指定日期";Mode.RESTORE->"恢复替换"}},choice){choice=it}}
     if(mode==Mode.DATES){
        item{Text("仅覆盖选中日期开始的个人日程，保留课程。",fontSize=13.sp)}
        items(dates.toList()){d->Row(Modifier.fillMaxWidth().clickable{selected=if(d in selected)selected-d else selected+d},verticalAlignment=Alignment.CenterVertically){Checkbox(d in selected,null,Modifier.padding(8.dp));Text(d.toString())}}
     }
     if(plan!=null)item{
       Text("写入 ${plan.added}  ·  跳过重复 ${plan.duplicates}  ·  移除 ${plan.removed}",fontSize=14.sp)
       if(plan.conflicts>0)Text("有 ${plan.conflicts} 项时间重叠，继续将保留重叠项。",color=cs.error,fontSize=14.sp)
       if(mode==Mode.RESTORE)Text(if(input.kind==Kind.LEGACY)"替换课表和调课记录，保留个人日程。" else "替换全部日程、课表和设置。",color=cs.error)
     }else item{Text(result?.exceptionOrNull()?.message?:"正在检查…",color=muted)}
     items(src.events){e->Column{Line(e.title,bold=true);Line("${e.date}   "+if(e.allDay)"全天" else "${e.start}–${e.end}"+if(e.recurring)"  重复" else "",n=12,c=muted)}}
     items(src.table.courses){c->Line(c.name+"  "+weekdayLabel(c.dayOfWeek)+" ${c.startTime}",n=13)}
   }
 },dismissButton={TextButton(close,enabled=!busy){Text("取消")}},confirmButton={
    TextButton({if(mode==Mode.MERGE)apply(plan!!.book)else confirm=true},enabled=!busy&&plan!=null){Text(if(mode==Mode.MERGE)"合并导入" else "继续")}
 })
 if(confirm&&plan!=null)Confirm("确认替换？","将更改现有数据。请先确保已有独立备份。","替换",{confirm=false}){confirm=false;apply(plan.book)}
}
