package dev.nextclass.app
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
import dev.nextclass.app.ui.*
import android.content.*
import android.net.Uri
import android.os.*
import androidx.activity.ComponentActivity
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.lifecycle.ViewModelProvider
import androidx.core.view.WindowCompat

class MainActivity:ComponentActivity(){
    private var foreground by mutableStateOf(false)
    private var clockSignal by mutableStateOf(0L)
    private var receiverRegistered=false
    private var inbound by mutableStateOf<Intent?>(null)
    private val clockReceiver=object:BroadcastReceiver(){
        override fun onReceive(context:Context?,intent:Intent?){clockSignal=System.currentTimeMillis()}
    }
    override fun onNewIntent(intent:Intent){super.onNewIntent(intent);inbound=intent}
    override fun onCreate(savedInstanceState:Bundle?){
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if(savedInstanceState==null)inbound=intent
        val model=ViewModelProvider(this)[NextClassViewModel::class.java]
        setContent {
            val state by model.state.collectAsState()
            val p=state.book.p
            val night=if(p.theme==0)isSystemInDarkTheme()else p.theme==2
            SideEffect{
               WindowCompat.getInsetsController(window,window.decorView).apply {
                   isAppearanceLightStatusBars=!night
                   isAppearanceLightNavigationBars=!night
               }
            }
            CompositionLocalProvider(LocalP provides p){
              MaterialTheme(colorScheme=scheme(night)){
                Surface(Modifier.fillMaxSize(),color=cs.background){
                   if(!state.loading)NextClassApp(model,state,foreground,clockSignal,inbound,{inbound=null})
                }
              }
            }
        }
    }
    override fun onStart() {
        super.onStart()
        foreground = true
        clockSignal = System.currentTimeMillis()
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_TIME_CHANGED)
            addAction(Intent.ACTION_TIMEZONE_CHANGED)
            addAction(Intent.ACTION_DATE_CHANGED)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(clockReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            @Suppress("DEPRECATION")
            registerReceiver(clockReceiver, filter)
        }
        receiverRegistered = true
    }

    override fun onResume() {
        super.onResume()
        Reminders.request(this)
        clockSignal = System.currentTimeMillis()
    }

    override fun onStop() {
        foreground = false
        if (receiverRegistered) {
            unregisterReceiver(clockReceiver)
            receiverRegistered = false
        }
        super.onStop()
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Suppress("DEPRECATION")
@Composable internal fun NextClassApp(model:NextClassViewModel,state:NextClassState,foreground:Boolean,signal:Long,inbound:Intent?,consume:()->Unit,
 initial:ZonedDateTime=ZonedDateTime.now()){
 val b=state.book
 val scope=rememberCoroutineScope()
 val ctx=LocalContext.current
 var page by rememberSaveable{mutableIntStateOf(b.p.home)}
 var now by remember{mutableStateOf(initial)}
 var day by rememberSaveable{mutableStateOf(initial.toLocalDate())}
 var manager by rememberSaveable{mutableStateOf(false)}
 var config by rememberSaveable{mutableIntStateOf(0)}
 val ai=model.assistant
 var draftEdit by remember{mutableStateOf<Pair<dev.nextclass.app.ai.Proposal,Int>?>(null)}
 var picked by remember{mutableStateOf<Slot?>(null)}
 var editing by remember{mutableStateOf<Editing?>(null)}
 var course by remember{mutableStateOf<Course?>(null)}
 var stop by remember{mutableStateOf<Slot?>(null)}
 var pending by remember{mutableStateOf<Incoming?>(null)}
 var fmt by rememberSaveable{mutableStateOf("json")}
 var reset by rememberSaveable{mutableIntStateOf(0)}
 fun notify(t:String)=android.widget.Toast.makeText(ctx,t,android.widget.Toast.LENGTH_SHORT).show()
 fun open(s:Slot){if(s.c!=null||s.e.recurring)picked=s else editing=Editing(s.e,s)}
 fun update(p:Pref){scope.launch{model.change{it.copy(p=p)}}}
 fun move(s:Slot,n:Long,resize:Boolean){
    val a=if(resize)s.a else s.a.plusMinutes(n)
    val z=s.b.plusMinutes(n)
    if(Duration.between(a,z).toMinutes() !in 1..1439){notify("时长需在 1 分钟至 24 小时之间");return}
    val e=if(s.c!=null||s.e.recurring)s.single()else s.e
    editing=Editing(e.copy(date=a.toLocalDate(),start=a.toLocalTime(),end=z.toLocalTime()),s)
 }
 val picker=rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()){uri->
   if(uri!=null)scope.launch{pending=model.read(uri)}
 }
 val writer=rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")){uri->
   if(uri!=null)scope.launch{if(model.export(uri,fmt))notify("已导出")}
 }
 val calendar=rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/calendar")){uri->
   if(uri!=null)scope.launch{if(model.export(uri,"ics"))notify("已导出日历")}
 }
 fun read(){picker.launch(arrayOf("*/*"))}
 val guidePrefs=remember{ctx.getSharedPreferences("welcome",0)}
 var guide by rememberSaveable{mutableStateOf(!guidePrefs.getBoolean("done",false)&&b==Book()&&state.storageReady)}
 if(guide){
    Welcome(model,state){mode->
        guidePrefs.edit().putBoolean("done",true).apply()
        guide=false;page=0
        when(mode){1->manager=true;2->read();3->scope.launch{pending=model.preset()}}
    }
    return
 }
 LaunchedEffect(state.storageReady){if(state.storageReady)guidePrefs.edit().putBoolean("done",true).apply()}
 fun export(f:String){
    fmt=f
    if(f=="ics")calendar.launch("NextClass-${now.toLocalDate()}.ics")
    else writer.launch("NextClass-$f-${now.toLocalDate()}.json")
 }
 LaunchedEffect(foreground,signal,page){
    if(foreground)while(isActive){
       val t=ZonedDateTime.now()
       if(day==now.toLocalDate()&&t.toLocalDate()!=day){day=t.toLocalDate();reset++}
       now=t
       val interval=if(page==1)1000L else 60000L
       delay(interval-System.currentTimeMillis().mod(interval)+5)
    }
 }
 LaunchedEffect(inbound){
    val i=inbound?:return@LaunchedEffect
    when(i.action){
       Intent.ACTION_SEND,Intent.ACTION_VIEW->{
          val uri=if(i.action==Intent.ACTION_VIEW)i.data else i.getParcelableExtra<Uri>(Intent.EXTRA_STREAM)?:i.clipData?.takeIf{it.itemCount>0}?.getItemAt(0)?.uri
          pending=model.read(uri,i.getStringExtra(Intent.EXTRA_TEXT))
       }
       Reminders.OPEN,Reminders.TODAY->{
          page=0;manager=false;config=0;draftEdit=null;reset++
          day=runCatching{LocalDate.parse(i.getStringExtra("day"))}.getOrNull()?.takeIf{it.year in 1..9999}?:now.toLocalDate()
          val id=i.getStringExtra("slot")
          if(id!=null)withContext(Dispatchers.Default){b.slots(day).find{it.key==id}}?.let{open(it)}
       }
    }
    consume()
 }
 BackHandler(manager||page!=0){if(manager)manager=false else page=0}
 if(manager){
    SettingsScreen(b,state.busy,state.error,{manager=false},model::semester,model::course,{id->model.change{it.without(id)}},
       {scope.launch{pending=model.preset()}},::read,{export("v1")},model::dismissError)
 }else Column(Modifier.fillMaxSize().appSafe()){
    Box(Modifier.weight(1f).fillMaxWidth()){
       if(!state.storageReady)Column(Modifier.align(Alignment.Center).padding(18.dp)){
          Text("本地数据未能读取",fontSize=18.sp)
          Item("重试",action=model::reload)
          Item("恢复上一版本"){scope.launch{pending=model.previous()}}
          Item("从备份恢复",action=::read)
       }else when(page){
         0->key(reset){Today(b,now,day,{day=it},::open,{a->editing=Editing(Event("",day,a,a.plusHours(1)))},::move,::update){d->ai.select(d);page=3}}
         1->{
            val time=now.toEpochSecond()/60
            val snapshot by produceState<ScheduleSnapshot?>(null,b,time,now.zone){
               value=withContext(Dispatchers.Default){ScheduleEngine.evaluate(b,now)}
            }
            snapshot?.let{HomeScreen(b.table,now,it,false,null,{manager=true},model::reload)}
         }
         3->AssistantPage(ai,b,now,{config=it},{d->day=d;page=0;reset++},{p,i->draftEdit=p to i},::open)
         else->Preferences(b,signal,::update,{manager=true},::read,::export,{config=it},{guide=true}){scope.launch{pending=model.previous()}}
       }
       if(state.busy)LinearProgressIndicator(Modifier.fillMaxWidth())
    }
    if(!WindowInsets.isImeVisible) Nav(page){if(it==0&&page==0){day=now.toLocalDate();reset++};page=it}
 }
 if(config!=0)key(config){AssistantSettings(ai,config==2,{config=it})}
 draftEdit?.let{(p,i)->
    val row=p.changes[i]
    val e=row.value
    if(e!=null)key(p.token,i){
       EventEditor(Editing(e,row.old,row.span),b,ai.busy,{draftEdit=null},{},true){next->
          ai.revise(p,i,next);true
       }
    }
 }
 picked?.let{s->SelectScope(s,{picked=null},{picked=null;editing=it},{picked=null;course=it},{picked=null;stop=s})}
 stop?.let{s->Confirm("本次停课？","${s.day}  ${s.e.title}","停课",{stop=null}){scope.launch{if(model.change{it.edit(s,null)})stop=null}}}
 course?.let{CourseEditorDialog(it,b.table.semester,state.busy,state.error,{course=null},b,model::course)}
 editing?.let{x->key(x){
   EventEditor(x,b,state.busy,{editing=null},{editing=it}){e->
      val ok=model.change{it.edit(x.old,e,x.span)}
      if(ok&&e!=null&&x.span!=Span.ALL)day=e.date
      ok
   }
 }}
 pending?.let{input->key(input){
    ImportDialog(b,input,state.busy,state.storageReady,{pending=null}){next->
      scope.launch{if(model.change(true){require(it==b){"课表已变化，请重新预览"};next}){
        pending=null;notify("已保存")
        if(input.kind==Kind.EVENTS){day=input.book.events.minOf{it.date};page=0;manager=false;config=0;draftEdit=null;reset++}
      }}
    }
 }}
 state.error?.let{AlertDialog(model::dismissError,text={Text(it)},confirmButton={TextButton(model::dismissError){Text("知道了")}})}
}
