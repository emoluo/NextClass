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
import androidx.activity.result.contract.ActivityResultContracts
import android.os.Build

@Composable internal fun Welcome(model:NextClassViewModel, state:NextClassState, exit:(Int)->Unit) {
    val ctx=LocalContext.current
    val prefs=remember{ctx.getSharedPreferences("welcome",0)}
    val scope=rememberCoroutineScope()
    val b=state.book
    var step by rememberSaveable{mutableIntStateOf(0)}
    var date by rememberSaveable{mutableStateOf(b.table.semester.startDate?.toString().orEmpty())}
    var weeks by rememberSaveable{mutableStateOf(b.table.semester.totalWeeks.toString())}
    var from by rememberSaveable{mutableStateOf(prefs.getString("from","08:00")!!)}
    var until by rememberSaveable{mutableStateOf(prefs.getString("until","09:30")!!)}
    var mode by rememberSaveable{mutableIntStateOf(0)}
    var alert by rememberSaveable{mutableStateOf(b.p.ca.contains(10))}
    var configure by rememberSaveable{mutableStateOf(false)}
    var granted by remember{mutableStateOf(Reminders.enabled(ctx))}
    val permission=rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()){granted=it}
    val semester=Semester(runCatching{LocalDate.parse(date)}.getOrNull(),weeks.toIntOrNull()?:0)
    val validDate=date.isEmpty() || semester.startDate?.year in 1..9998
    val timeOk=runCatching{LocalTime.parse(from)<LocalTime.parse(until)&&from.length==5&&until.length==5}.getOrDefault(false)
    val titles=listOf("欢迎使用 NextClass","学期从哪天开始？","常用上课时间","添加第一份课表","需要 AI 帮忙吗？","上课前提醒","准备好了")
    val info=listOf("课程与日程保存在本机。只用日历可以全程离线，稍后也能在设置里重看引导。",
        "填写第 1 周的周一，例如 ${LocalDate.now().with(DayOfWeek.MONDAY)}。暂时只记日程可以留空。",
        "新建课程时默认填入这段时间，每节课都能单独修改。请用 24 小时制。",
        "完成引导后打开对应入口。导入和示例都会先预览，确认后才会写入。",
        "选填。可用自己的密钥连接支持工具调用的 AI 服务，查询日程或草拟计划。修改须经你确认。",
        "可选。提醒需要系统通知权限。更多提前时间、个人日程提醒和后台设置可在设置中调整。",
        "双指缩放时间轴，长按空白处新建日程。长按卡片拖动可调整时间，拖动右端可改时长。")
    BackHandler(step>0 && !configure){step--}
    Column(Modifier.fillMaxSize().appSafe().imePadding().padding(horizontal=24.dp)){
        Row(verticalAlignment=Alignment.CenterVertically){
            Text("NextClass    ${step+1} / 7",Modifier.weight(1f),color=cs.primary)
            TextButton({exit(0)},enabled=!state.busy){Text("跳过")}
        }
        LinearProgressIndicator(progress={(step+1)/7f},modifier=Modifier.fillMaxWidth())
        key(step){
          Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(vertical=36.dp),verticalArrangement=Arrangement.spacedBy(16.dp)){
            Text(titles[step],fontSize=26.sp,fontWeight=FontWeight.Bold)
            Text(info[step],color=muted,lineHeight=24.sp)
            when(step){
                0->Text("01   设置学期与课程\n02   选择课表来源\n03   按需开启助手和提醒",lineHeight=36.sp,color=cs.primary)
                1->{
                    Field("第 1 周周一 · YYYY-MM-DD",date){date=it.take(10)}
                    Field("教学周数",weeks,num=true){weeks=it.take(2)}
                    if(!validDate)Text("请检查年月日",color=cs.error)
                    else semesterValidationError(semester)?.let{Text(it,color=cs.error)}
                }
                2->{
                    Field("开始 · HH:mm",from){from=it.take(5)}
                    Field("结束 · HH:mm",until){until=it.take(5)}
                    if(!timeOk)Text("请检查格式，结束时间须晚于开始。",color=cs.error)
                }
                3->listOf("暂不添加","手动添加课程","导入 JSON 或 ICS","预览虚构示例（从本周开始）").forEachIndexed{i,label->
                    Row(Modifier.fillMaxWidth().clickable{mode=i},verticalAlignment=Alignment.CenterVertically){
                        RadioButton(mode==i,{mode=i});Text(label)
                    }
                }
                4->OutlinedButton({configure=true}){Text("配置 AI 服务")}
                5->{
                    Row(verticalAlignment=Alignment.CenterVertically){
                        Text("课程提前 10 分钟",Modifier.weight(1f));Switch(alert,{alert=it})
                    }
                    if(alert&&!granted&&Build.VERSION.SDK_INT>=33)
                        OutlinedButton({permission.launch(android.Manifest.permission.POST_NOTIFICATIONS)}){Text("申请通知权限")}
                    if(alert&&!granted)Text("通知尚未开启，可在系统设置中允许。",color=cs.error)
                }
                6->state.error?.let{Text(it,color=cs.error)}
            }
          }
        }
        Row(Modifier.padding(vertical=16.dp),verticalAlignment=Alignment.CenterVertically){
            if(step>0)TextButton({step--},enabled=!state.busy){Text("上一步")}
            Spacer(Modifier.weight(1f))
            Button({
                if(step<6)step++ else scope.launch{
                    val ca=if(alert)(b.p.ca+10).distinct().sortedDescending() else b.p.ca-10
                    val next=b.copy(table=b.table.copy(semester=semester),p=b.p.copy(ca=ca))
                    if(next==b || model.change{require(it==b){"数据有变化，请重试"};next}){
                        prefs.edit().putString("from",from).putString("until",until).apply()
                        exit(mode)
                    }
                }
            },enabled=!state.busy&&(step!=1||validDate&&semesterValidationError(semester)==null)&&(step!=2||timeOk)){
                Text(if(step==6)"完成设置" else if(step==0)"开始设置" else "下一步")
            }
        }
    }
    if(configure) AssistantSettings(model.assistant,false){configure=false}
}
