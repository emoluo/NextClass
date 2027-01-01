package dev.nextclass.app.ai

import androidx.compose.runtime.*
import dev.nextclass.app.domain.*
import kotlinx.coroutines.*
import java.time.*

internal class Assistant(
    private val scope:CoroutineScope,private val vault:LocalAI,
    private val book:()->Book,private val write:suspend ((Book)->Book)->Boolean,
    private val factory:((String)->Transport)?=null,
    private val clock:()->ZonedDateTime={ZonedDateTime.now()}
) {
    private fun connect(key:String)=factory?.invoke(key) ?: DeepSeek(key,options.base)
    var options by mutableStateOf(OptionsAI());private set
    var current by mutableStateOf(Conversation());private set
    var history by mutableStateOf(emptyList<Conversation>());private set
    var pending by mutableStateOf<Proposal?>(null);private set
    var receipt by mutableStateOf<Receipt?>(null);private set
    var proof by mutableStateOf("");private set
    var status by mutableStateOf("");private set
    var error by mutableStateOf("");private set
    var info by mutableStateOf("");private set
    var partial by mutableStateOf("");private set
    var anchor by mutableStateOf<LocalDate?>(null);private set
    var days by mutableIntStateOf(1)
    var input by mutableStateOf("")
    var confirm by mutableStateOf<String?>(null)
    var canStop by mutableStateOf(false);private set
    val busy get()=status.isNotBlank()
    val ready get()=options.enabled&&options.hasKey
    private var job:Job?=null
    @Volatile private var transport:Transport?=null
    private var sequence=0
    init{
        work("正在读取本机配置"){
            options=withContext(Dispatchers.IO){vault.load()}
            history=withContext(Dispatchers.IO){vault.history()}
        }
    }
    private fun work(s:String,network:Boolean=false,run:suspend (Int)->Unit){
        if(busy)return
        val id=++sequence
        status=s;error="";info="";canStop=network
        job=scope.launch {
            try{
                if(network)coroutineScope {
                    val timer=launch { delay(100000); if(canStop&&id==sequence)transport?.stop() }
                    try { withTimeout(100000){run(id)} } finally { timer.cancel() }
                } else run(id)
            }catch(t:Exception){
                if(id==sequence)error=if(network||t is Notice)friendly(t)else "本机操作失败，请检查加密存储或输入。"
            }finally{
                if(id==sequence){canStop=false;status="";partial="";transport=null}
            }
        }
    }
    fun stop(){
        if(!canStop)return
        sequence++
        job?.cancel();transport?.stop();transport=null
        partial="";status="";canStop=false;error="已停止，日历未改变。"
    }
    fun save(o:OptionsAI,key:String?,then:()->Unit={}){
        work("正在保存配置"){
            ensure(modelName(o.model),"请填写有效的模型名称。")
            options=withContext(Dispatchers.IO){vault.save(o,key);vault.load()}
            if(!ready){pending=null;confirm=null;partial=""}
            info=if(key=="")"已清除密钥并关闭助手" else "已保存"
            then()
        }
    }
    fun test(){
        work("正在连接 AI 服务",true){
            ensure(ready,"请启用助手并保存密钥。")
            withContext(Dispatchers.IO){
                val net=connect(vault.key())
                coroutineContext.ensureActive()
                transport=net
                val response=net.complete(payload(options.model,org.json.JSONArray().put(message("user","只回复 OK")),false)){}
                require(response.text.isNotBlank()&&response.calls.isEmpty())
            }
            info="连接成功 · ${options.model} 已返回文本"
        }
    }
    private suspend fun record(){
        history=(listOf(current)+history.filterNot{it.id==current.id}).take(12)
        try{withContext(Dispatchers.IO){vault.history(history)}}catch(t:Exception){
            if(t is CancellationException)throw t
            error="对话仅保留在当前会话，加密保存失败。"
        }
    }
    fun select(day:LocalDate?){anchor=day;days=1}
    fun switch(c:Conversation=Conversation()){
        if(busy)return
        current=c;input="";pending=null;proof="";confirm=null;info="";error="";select(null)
    }
    fun clearHistory(){
        work("正在清除对话"){
            withContext(Dispatchers.IO){vault.history(emptyList())}
            current=Conversation();history=emptyList();input="";pending=null;proof="";confirm=null
            info="对话和未提交草案已清除"
        }
    }
    fun discard(){
        if(busy)return
        pending=null;confirm=null;proof="";error=""
        current=current.add("local","草案已取消，日历未改变。")
        work("正在更新记录"){record()}
    }
    fun window(text:String,today:LocalDate):Window {
        val selected=anchor?:today
        val dateWords=Regex("""今天|明天|明晚|明早|明日|今晚|后天|昨天|周|星期|\d{4}-\d\d-\d\d|\d+月\d+""")
        val prev=pending
        val base=permitted(text,today,selected,book().p.sunday,days)
        if(prev!=null&&days==1&&!dateWords.containsMatchIn(text)){
            val list=prev.changes.map{it.day}
            val from=list.minOrNull()!!
            val to=list.maxOrNull()!!
            if(to.toEpochDay()-from.toEpochDay() in 0..30)return Window(from,to)
        }
        if(Regex("剩下|推迟|挪到|移动|移至|调整到").containsMatchIn(text)&&today<base.from&&base.to.toEpochDay()-today.toEpochDay()<31)return Window(today,base.to)
        return base
    }
    fun send(raw:String=input){
        if(busy)return
        val q=raw.trim()
        if(q.isEmpty())return
        if(q in listOf("撤销","撤销刚才的操作")&&receipt!=null){
            input="";info="请点击下方撤销按钮";error=info;return
        }
        if(!ready){error="请先启用助手并填写密钥。";return}
        if(q in listOf("确认","确认执行","执行","确定")&&pending!=null){
            confirm=pending?.token;input="";return
        }
        if(q in listOf("取消方案","取消","放弃方案")&&pending!=null){input="";discard();return}
        if(Regex("""(?i)\bsk-[a-z0-9_-]{8,}""").containsMatchIn(q)){
            error="请勿在对话中输入密钥。";return
        }
        val now=clock()
        val snapshot=book()
        val draft=pending
        val selected=anchor?:now.toLocalDate()
        work("正在准备本地上下文",true){id->
            ensure(draft==null||draft.base==snapshot&&draft.habits==options.habits&&draft.created.zone==now.zone,
                "日历或偏好已变化，请取消旧草案后重试。")
            val span=try{window(q,now.toLocalDate())}catch(e:DateTimeException){throw Notice("日期无效，请检查年月日。")}
            val key=withContext(Dispatchers.IO){vault.key()}
            ensure(!q.contains(key)&&q.length<=1800,"消息过长或包含密钥，请修改。")
            val past=if(options.titles)current.lines else current.lines.filter{it.role=="user"}
            val args=Input(q,snapshot,now,selected,span,options,past,draft)
            current=current.add("user",q);input="";proof=""
            val net=connect(key)
            transport=net
            val result=withContext(Dispatchers.IO){
                val ctx=coroutineContext
                var tick=0L
                Agent(net).run(args,{s->scope.launch{if(id==sequence&&canStop)status=s}},{s->
                    val n=System.nanoTime()
                    if(s.isEmpty()||n-tick>=70_000_000){
                        tick=n;scope.launch{if(id==sequence&&canStop)partial=s}
                    }
                }){ctx.ensureActive()}
            }
            if(sequence!=id)return@work
            canStop=false
            partial=""
            current=current.add("assistant",result.text)
            proof=result.proof
            if(result.draft!=null)pending=result.draft
            record()
        }
    }
    fun revise(p:Proposal,index:Int,value:Event?){
        if(busy||pending!=p)return
        work("正在重新检查草案"){
            val rows=p.changes.toMutableList()
            if(value==null)rows.removeAt(index)else rows[index]=rows[index].copy(value=value)
            pending=if(rows.isEmpty())null else withContext(Dispatchers.Default){p.revised(rows)}
            info=if(pending==null)"已移除草案" else "仅更新了草案"
        }
    }
    fun commit(token:String) {
        val p=pending?:return
        if(busy||token!=p.token)return
        confirm=null
        work("正在复核并保存"){
            var after:Book?=null
            val ok=write {b->p.commit(b,options.habits,clock()).also{after=it}}
            if(ok){
                receipt=Receipt(p.base,requireNotNull(after),p.changes.size,p.changes.first().day)
                pending=null;proof=""
                current=current.add("local","已写入 ${p.changes.size} 项变更")
                record()
            }else error="未能提交。请检查冲突、日历或时间变化。"
        }
    }
    fun undo(){
        val r=receipt?:return
        work("正在恢复日历"){
            if(write{r.undo(it)}){
                receipt=null;pending=null;proof=""
                current=current.add("local","已撤销 ${r.count} 项变更")
                record()
            }else error="无法安全撤销，已保留现有日历。"
        }
    }
}
