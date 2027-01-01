package dev.nextclass.app

import android.graphics.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.node.RootForTest
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.ViewCompat
import androidx.core.graphics.Insets as SafeInsets
import android.os.Looper
import android.view.*
import android.view.inspector.WindowInspector
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.material3.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.runtime.snapshots.Snapshot
import org.junit.Test
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.*
import org.robolectric.annotation.*
import java.io.File
import java.time.*
import java.util.concurrent.TimeUnit
import dev.nextclass.app.data.*
import dev.nextclass.app.ui.*
import dev.nextclass.app.domain.*
import java.util.TimeZone
import dev.nextclass.app.ai.*
import kotlinx.coroutines.*

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[35],qualifiers="zh-rCN-w360dp-h800dp-port-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class RenderTest {
 private fun idle(){
   repeat(12){
     Thread.sleep(35);Snapshot.sendApplyNotifications()
     Shadows.shadowOf(Looper.getMainLooper()).idleFor(150,TimeUnit.MILLISECONDS)
   }
 }
 private fun capture(v:View,name:String){
    idle();assertTrue(v.width>0)
    val b=Bitmap.createBitmap(v.width,v.height,Bitmap.Config.ARGB_8888)
    val c=Canvas(b);v.draw(c);idle();v.draw(c)
    val f=File("build/render/$name.png")
    requireNotNull(f.parentFile).mkdirs()
    f.outputStream().use{b.compress(Bitmap.CompressFormat.PNG,100,it)}
    assertTrue(f.length()>7000);b.recycle()
 }
 private fun tap(v:View,x:Int,y:Int){
    val t=android.os.SystemClock.uptimeMillis()
    for(action in 0..1){
       val event=MotionEvent.obtain(t,t+action*32,action,x*2f,y*2f,0)
       v.dispatchTouchEvent(event);event.recycle()
    }
    idle()
 }
 private fun findRoot(v:View):RootForTest?{
    if(v is RootForTest)return v
    if(v is ViewGroup)for(i in 0 until v.childCount)findRoot(v.getChildAt(i))?.let{return it}
    return null
 }
 private fun descendants(n:SemanticsNode):List<SemanticsNode> = listOf(n)+n.children.flatMap(::descendants)
 private fun proposalPreviewAndTransaction(){
    val host=Robolectric.buildActivity(ComponentActivity::class.java).setup()
    val app=RuntimeEnvironment.getApplication()
    val date=ZonedDateTime.parse("2026-12-29T07:15:00+08:00[Asia/Shanghai]")
    TimeZone.setDefault(TimeZone.getTimeZone("Asia/Shanghai"))
    val repo=AgendaStore(app)
    val b=repo.load()
    val model=NextClassViewModel(app)
    idle();assertTrue(model.state.value.storageReady)
    val scope=CoroutineScope(Dispatchers.Main.immediate+SupervisorJob())
    val script=java.util.ArrayDeque<Transport>()
    val collision=planReply(createItem("09:45","10:45","线性代数","今天"))
    val alternative=planReply(createItem("07:40","08:30","线性代数","今天"),createItem("12:10","12:40","复习词汇","今天"))
    script.add(MockDeepSeek(queryReply,collision))
    script.add(MockDeepSeek(queryReply,alternative))
    script.add(MockDeepSeek(queryReply,alternative))
    val fake=object:LocalAI{
        var stored=listOf<Conversation>()
        override fun load()=OptionsAI(true,hasKey=true)
        override fun save(o:OptionsAI,newKey:String?){}
        override fun key()="only-local-test-fixture"
        override fun history()=stored
        override fun history(items:List<Conversation>){stored=items}
    }
    val ai=Assistant(scope,fake,{model.state.value.book},{op->model.change(transform=op)},{script.removeFirst()},{date})
    val act=host.get()
    act.setContent{
        val st by model.state.collectAsState()
        MaterialTheme(colorScheme=scheme(false)){
            Surface(Modifier.fillMaxSize(),color=cs.background){
                Column{
                    Box(Modifier.weight(1f)){
                        AssistantPage(ai,st.book,date,{},{},{_,_->},{})
                    }
                    Nav(3){}
                }
            }
        }
    }
    idle()
    fun settle(){
        idle()
        repeat(12){if(!ai.busy)return;idle()}
        assertFalse(ai.busy)
    }
    settle()
    ai.send("今天 09:45 复习线性代数 1 小时")
    settle()
    assertTrue(ai.error,ai.pending?.issues?.size==1)
    capture(act.window.decorView,"MockConflict")
    assertEquals(b,repo.load())
    ai.send("调整到 07:40 学五十分钟，中午再安排半小时词汇")
    settle()
    assertTrue(ai.error,ai.pending?.issues?.isEmpty()==true)
    capture(act.window.decorView,"MockPlan")
    assertEquals(b,repo.load())
    ai.discard();settle();assertEquals(b,repo.load())
    ai.send("规划今天的线代和词汇")
    settle()
    val token=ai.pending!!.token
    ai.commit(token);ai.commit(token);settle()
    assertTrue(ai.error,ai.receipt?.count==2)
    assertEquals(b.events.size+2,repo.load().events.size)
    ai.undo();settle()
    assertEquals(b,AgendaStore(app).load())
    val delayed=object:Transport {
        val done=java.util.concurrent.CountDownLatch(1)
        @Volatile var started=false
        @Volatile var stopped=false
        override fun complete(request:org.json.JSONObject,onText:(String)->Unit):Reply{
            started=true
            check(done.await(30,TimeUnit.SECONDS))
            if(stopped)throw CancellationException()
            return alternative
        }
        override fun stop(){stopped=true;done.countDown()}
    }
    script.add(delayed)
    ai.send("今天再规划一次")
    repeat(100){if(!delayed.started){Thread.sleep(10);Shadows.shadowOf(Looper.getMainLooper()).idleFor(16,TimeUnit.MILLISECONDS)}}
    assertTrue(delayed.started)
    ai.stop();settle()
    assertTrue(delayed.stopped)
    assertNull(ai.pending);assertEquals(b,repo.load())
    script.add(object:Transport {
        override fun complete(request:org.json.JSONObject,onText:(String)->Unit):Reply{
            throw java.net.UnknownHostException("private network detail")
        }
    })
    ai.send("测试断网");settle()
    assertTrue(ai.error.contains("网络")&&!ai.error.contains("private"))
    assertEquals(b,repo.load())
    ai.clearHistory();settle()
    assertTrue(ai.history.isEmpty()&&fake.stored.isEmpty())
    scope.cancel();host.pause().stop().destroy()
 }
 private fun welcome(){
    RuntimeEnvironment.getApplication().getSharedPreferences("welcome",0).edit().clear().commit()
    val host=Robolectric.buildActivity(MainActivity::class.java).setup()
    val view=host.get().window.decorView
    idle()
    capture(view,"Welcome")
    fun nodes()=descendants(findRoot(view)!!.semanticsOwner.unmergedRootSemanticsNode)
    assertTrue(nodes().any{it.config.getOrNull(SemanticsProperties.Text)?.any{txt->txt.text=="欢迎使用 NextClass"}==true})
    for(label in listOf("开始设置","下一步","下一步","下一步","下一步","下一步","完成设置")){
        val action=nodes().first{it.config.getOrNull(SemanticsProperties.Text)?.any{t->t.text==label}==true}
        val center=action.boundsInRoot.center
        tap(view,(center.x/2).toInt(),(center.y/2).toInt())
    }
    assertTrue(host.get().getSharedPreferences("welcome",0).getBoolean("done",false))
    assertTrue(nodes().none{it.config.getOrNull(SemanticsProperties.Text)?.any{txt->txt.text=="完成设置"}==true})
    host.pause().stop().destroy()
 }
 @Test fun renderApp(){
    TimeZone.setDefault(TimeZone.getTimeZone("Asia/Shanghai"))
    val app=RuntimeEnvironment.getApplication()
    val store=AgendaStore(app)
    val empty=store.load()
    assertEquals(Book(),empty)
    val base=AgendaJson.decode(File("src/main/assets/example.json").readText()).book
    store.save(base,empty)
    val src=AgendaJson.decode(File("src/test/resources/NextClass-Example.json").readText())
    val merged=preview(base,src,Mode.MERGE).book
    store.save(merged,base)
    assertEquals(merged,AgendaStore(app).load())
    assertEquals(base,store.prior())
    assertTrue(runCatching{store.save(merged.copy(events=merged.events+merged.events.first()),merged)}.isFailure)
    assertEquals(merged,store.load())
    val host=Robolectric.buildActivity(ComponentActivity::class.java).setup()
    val act=host.get()
    val model=NextClassViewModel(app)
    idle();assertTrue(model.state.value.storageReady)
    var theme by mutableStateOf(false)
    var time by mutableStateOf("14:05")
    var font by mutableStateOf(1f)
    var dataset by mutableStateOf(merged)
    val v=act.window.decorView
    act.setContent{
       val state by model.state.collectAsState()
       val screen=state.copy(book=dataset)
       check(screen.storageReady)
       CompositionLocalProvider(LocalP provides dataset.p,LocalDensity provides Density(2f,font)){
          MaterialTheme(colorScheme=scheme(theme)){
             Surface(Modifier.fillMaxSize(),color=cs.background){
                key(time,font){NextClassApp(model,screen,false,0L,null,{},ZonedDateTime.parse("2026-12-29T$time:00+08:00[Asia/Shanghai]"))}
             }
          }
       }
    }
    idle()
    assertTrue("加载测试课表失败 "+model.state.value.error,model.state.value.storageReady)
    capture(v,"Today")
    val sampleDay=LocalDate.of(2026,12,29)
    dataset=Book(events=listOf(Event("天文摄影",sampleDay,LocalTime.of(20,0),LocalTime.of(21,0))),p=Pref(scale=235))
    time="19:50";theme=true;capture(v,"Scale235")
    dataset=merged;theme=false
    time="21:42";capture(v,"Short")
    theme=true;capture(v,"Dark")
    theme=false;time="13:27";font=1.3f;capture(v,"Large")
    font=1f
    val day=LocalDate.of(2026,12,29)
    val a=LocalTime.of(21,30)
    dataset=Book(events=(0..5).map{i->
       Event(listOf("整理课本","听写","查词","口语练习","听力","订正")[i],day,a.plusMinutes(5L*i),a.plusMinutes(5L*i+5))
    }+Event("学习小组交流",day,LocalTime.of(21,37),LocalTime.of(21,54),category="学习"))
    time="21:46";capture(v,"Overlap")
    dataset=Book(events=listOf(Event("夜间阅读",day.minusDays(1),LocalTime.of(23,30),LocalTime.of(1,0))),p=Pref(h12=true))
    time="00:12";capture(v,"Midnight")
    dataset=Book()
    time="10:00";capture(v,"Empty")
    dataset=merged
    time="14:05";idle()
    tap(v,134,766);capture(v,"Schedule")
    tap(v,224,766);capture(v,"Assistant")
    tap(v,314,766);capture(v,"Settings")

    tap(v,60,766)
    tap(v,82,80);capture(v,"Week")
    tap(v,122,80);capture(v,"Month")
    tap(v,330,30)
    val editor=WindowInspector.getGlobalWindowViews().lastOrNull{it.rootView!=v&&it.width>0}
    capture(editor?:v,"Editor")
    val root=findRoot(v)!!
    fun nodes()=descendants(root.semanticsOwner.unmergedRootSemanticsNode)
    fun setInsets(nav:Int,ime:Int){
        val insets=WindowInsetsCompat.Builder()
            .setInsets(WindowInsetsCompat.Type.navigationBars(),SafeInsets.of(0,0,0,nav))
            .setInsets(WindowInsetsCompat.Type.ime(),SafeInsets.of(0,0,0,ime))
            .setVisible(WindowInsetsCompat.Type.ime(),ime>0)
            .setVisible(WindowInsetsCompat.Type.navigationBars(),true).build()
        ViewCompat.dispatchApplyWindowInsets(root as View,insets);idle()
    }
    fun bottom(name:String,nav:Int,ime:Int){
        setInsets(nav,ime)
        capture(v,name+"BeforeScroll")
        // Scroll the full-height editor; the numeric text field also exposes a (horizontal) scroll action.
        val scrollable=nodes().filter{it.config.contains(SemanticsActions.ScrollBy)&&
            it.config.contains(SemanticsProperties.VerticalScrollAxisRange)}
            .maxBy{it.boundsInRoot.height*it.boundsInRoot.width}
        val range=scrollable.config[SemanticsProperties.VerticalScrollAxisRange]
        println("editor ${scrollable.boundsInRoot} max=${range.maxValue()}")
        scrollable.config[SemanticsActions.ScrollBy].action!!.invoke(0f,3000f)
        idle()
        if(range.value()<range.maxValue()-5){
            val t=android.os.SystemClock.uptimeMillis()
            val bottom=v.height-maxOf(nav,ime)-60f
            for(k in 0..12){
                val a=when(k){0->MotionEvent.ACTION_DOWN;12->MotionEvent.ACTION_UP;else->MotionEvent.ACTION_MOVE}
                val e=MotionEvent.obtain(t,t+24L*k,a,34f,bottom-(bottom-144f)*k/12,0)
                v.dispatchTouchEvent(e);e.recycle()
            }
            idle()
        }
        capture(v,name)
        val label=nodes().last{it.config.getOrNull(SemanticsProperties.Text)?.any{txt->txt.text=="添加"}==true}
        val rect=label.boundsInRoot
        println("$name add=$rect height=${v.height} nav=$nav ime=$ime")
        assertTrue(rect.height>10&&rect.bottom<=v.height-maxOf(nav,ime)-8)
    }
    bottom("ThreeButtons",96,0)
    bottom("Gestures",48,0)
    bottom("Keyboard",48,612)
    host.pause().stop().destroy()
    store.save(base,merged)
    proposalPreviewAndTransaction()
    val current=store.load()
    store.save(Book(),current)
    welcome()
    landscapeEditor()
 }
 private fun landscapeEditor(){
    RuntimeEnvironment.setQualifiers("zh-rCN-w740dp-h360dp-land-xhdpi")
    val host=Robolectric.buildActivity(ComponentActivity::class.java).setup()
    val act=host.get()
    val v=act.window.decorView
    val t=LocalTime.of(13,27)
    val e=Event("横屏输入",LocalDate.of(2026,12,29),t,t.plusMinutes(5))
    act.setContent{
        MaterialTheme(colorScheme=scheme(true)){
            EventEditor(Editing(e),Book(),false,{},{}){false}
        }
    }
    idle()
    val root=findRoot(v)!!
    val insets=WindowInsetsCompat.Builder()
        .setInsets(WindowInsetsCompat.Type.navigationBars(),SafeInsets.of(0,0,96,0))
        .setVisible(WindowInsetsCompat.Type.navigationBars(),true)
        .setInsets(WindowInsetsCompat.Type.ime(),SafeInsets.of(0,0,0,240))
        .setVisible(WindowInsetsCompat.Type.ime(),true).build()
    ViewCompat.dispatchApplyWindowInsets(root as View,insets)
    capture(v,"LandscapeBeforeScroll")
    idle()
    fun nodes()=descendants(root.semanticsOwner.unmergedRootSemanticsNode)
    val scrollable=nodes().first{it.config.contains(SemanticsProperties.VerticalScrollAxisRange)&&
        it.config.contains(SemanticsActions.ScrollBy)}
    scrollable.config[SemanticsActions.ScrollBy].action!!.invoke(0f,3000f)
    idle()
    capture(v,"Landscape")
    val label=nodes().last{it.config.getOrNull(SemanticsProperties.Text)?.any{txt->txt.text=="添加"}==true}
    val rect=label.boundsInRoot
    println("Landscape add=$rect screen=${v.width}x${v.height}")
    assertTrue(v.width>v.height)
    assertTrue(rect.height>10&&rect.bottom<=v.height-240&&rect.right<=v.width-96)
    host.pause().stop().destroy()
 }
}
