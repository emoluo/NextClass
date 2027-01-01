package dev.nextclass.app.ai

import java.io.*
import java.net.*
import javax.net.ssl.*
import org.json.*
import java.util.concurrent.atomic.*
import kotlinx.coroutines.*

internal const val FLASH="deepseek-flash"
internal const val PRO="deepseek-v4-pro"
internal const val DEFAULT_BASE="https://api.deepseek.com"
internal const val ENDPOINT="$DEFAULT_BASE/chat/completions"
internal fun endpoint(base:String):String {
    val url=URI(base)
    require(base.length<=300 && url.scheme=="https" && !url.host.isNullOrBlank() &&
        url.rawAuthority==base.removePrefix("https://").substringBefore('/') &&
        url.rawUserInfo==null && url.rawQuery==null && url.rawFragment==null &&
        url.port in -1..65535 && url.port!=0 && url.rawPath.matches(Regex("[A-Za-z0-9_./~-]*")) &&
        !url.rawPath.split("/").any{it=="."||it==".."} && url.normalize()==url && !base.endsWith("/chat/completions"))
    return base.trimEnd('/')+"/chat/completions"
}
internal fun modelName(s:String)=s.matches(Regex("[A-Za-z0-9_./:-]{1,80}"))
internal fun validKey(s:String)=s.length in 12..300&&s.all{it.code in 33..126}

internal data class Call(val id:String,val name:String,val args:String){
    fun json()=JSONObject().put("id",id).put("type","function")
        .put("function",JSONObject().put("name",name).put("arguments",args))
}
internal data class Reply(val text:String,val calls:List<Call>)
internal fun message(role:String,value:String)=JSONObject().put("role",role).put("content",value)
internal interface Transport {
    fun complete(request:JSONObject,onText:(String)->Unit):Reply
    fun stop() {}
}

internal fun apiError(code:Int)=Notice(when(code) {
    401,403->"密钥无效或没有访问权限，请检查 API Key。"
    402->"API 余额不足，请检查账户。"
    400,404,422->"模型或请求参数不受支持，请检查模型名称。"
    408,504->"请求超时，请稍后重试。"
    429->"请求过于频繁，请稍后再试。"
    in 500..599->"AI 服务暂时不可用。"
    else->"无法完成请求，请检查网络和配置。"
})
internal fun friendly(e:Throwable):String=when(e){
    is Notice->e.tip
    is SocketTimeoutException, is TimeoutCancellationException->"连接超时，日历未改变。"
    is SSLException->"无法验证安全连接，请检查设备时间和网络。"
    is IOException->"网络中断或无法连接 AI 服务，请检查网络。"
    is CancellationException->"已停止，日历未改变。"
    else->"返回的格式或工具参数无效，未执行。请补充日期和时间后重试。"
}

// SSE: a call can be fragmented between arbitrary argument characters and interleaved by index.
internal fun decodeStream(reader:BufferedReader,onText:(String)->Unit,checkStop:()->Unit={}):Reply {
    class Piece { var id=""; var name="";val json=StringBuilder() }
    val text=StringBuilder()
    val pieces=sortedMapOf<Int,Piece>()
    var finish=""
    var size=0
    while(true) {
        checkStop()
        val line=reader.readLine()?:throw IOException()
        size+=line.length
        require(size<=1_500_000)
        if(!line.startsWith("data:"))continue
        val raw=line.drop(5).trim()
        if(raw=="[DONE]")break
        val frame=JSONObject(raw)
        require(!frame.has("error"))
        val choices=frame.getJSONArray("choices")
        if(choices.length()==0)continue
        require(choices.length()==1&&finish.isEmpty())
        val choice=choices.getJSONObject(0)
        val delta=choice.getJSONObject("delta")
        if(!delta.isNull("content")){
            val part=delta.txt("content")
            text.append(part)
            require(text.length<=10000)
            if(part.isNotEmpty())onText(text.toString())
        }
        delta.optJSONArray("tool_calls")?.let{calls->
            for(i in 0 until calls.length()){
                val call=calls.getJSONObject(i)
                val index=call.get("index") as Int
                require(index in 0..5)
                val p=pieces.getOrPut(index){Piece()}
                if(!call.isNull("id"))p.id+=call.txt("id")
                if(!call.isNull("type"))require(call.txt("type")=="function")
                call.optJSONObject("function")?.let{f->
                    if(!f.isNull("name"))p.name+=f.txt("name")
                    if(!f.isNull("arguments"))p.json.append(f.txt("arguments"))
                }
                require(p.json.length<=32000&&p.id.length<=256&&p.name.length<=64)
            }
        }
        if(!choice.isNull("finish_reason"))finish=choice.txt("finish_reason")
    }
    ensure(finish=="tool_calls"&&pieces.isNotEmpty()||finish=="stop"&&pieces.isEmpty()&&text.isNotBlank(),
        "回复不完整，请缩短请求再试。")
    val calls=pieces.values.map{require(it.id.isNotBlank()&&it.name.isNotBlank());Call(it.id,it.name,it.json.toString())}
    require(calls.distinctBy{it.id}.size==calls.size)
    return Reply(text.toString().trim(),calls)
}

internal class DeepSeek(private val key:String,private val base:String=DEFAULT_BASE):Transport {
    private val active=AtomicReference<HttpsURLConnection?>()
    private val cancelled=AtomicBoolean()
    private fun checkStop(){if(cancelled.get()||Thread.currentThread().isInterrupted)throw CancellationException()}
    override fun stop(){
        cancelled.set(true)
        active.getAndSet(null)?.let{c->Thread{runCatching{c.disconnect()}}.start()}
    }
    override fun complete(request:JSONObject,onText:(String)->Unit):Reply {
        ensure(validKey(key),"请先在设置中填写 API Key。")
        checkStop()
        val target=endpoint(base)
        if(target!=ENDPOINT) request.remove("thinking")
        val body=request.toString()
        ensure(!body.contains(key)&&body.length<=58000,"请缩短上下文，消息中请勿包含密钥。")
        val c=URL(target).openConnection() as HttpsURLConnection
        active.set(c)
        try{
            checkStop()
            val bytes=body.toByteArray()
            c.instanceFollowRedirects=false
            c.useCaches=false
            c.connectTimeout=12000
            c.readTimeout=35000
            c.requestMethod="POST"
            c.doOutput=true
            c.setFixedLengthStreamingMode(bytes.size)
            c.setRequestProperty("Authorization","Bearer $key")
            c.setRequestProperty("Content-Type","application/json; charset=utf-8")
            c.setRequestProperty("Accept","text/event-stream")
            c.outputStream.use{it.write(bytes)}
            val code=c.responseCode
            if(code!=200)throw apiError(code)
            return c.inputStream.bufferedReader(Charsets.UTF_8).use{r->
                decodeStream(r,{s->onText(s.replace(key,"[已隐藏]"))},::checkStop).also{
                    require(!it.text.contains(key)&&it.calls.none{call->call.args.contains(key)})
                }
            }
        }finally{active.compareAndSet(c,null);c.disconnect()}
    }
}

internal fun payload(model:String,messages:JSONArray,tools:Boolean=true):JSONObject {
    ensure(modelName(model),"请填写有效的模型名称。")
    return JSONObject().put("model",model).put("stream",true)
        .put("thinking",JSONObject().put("type","disabled"))
        .put("max_tokens",if(tools)4096 else 32).put("messages",messages)
        .apply{if(tools)put("tools",JSONArray(toolSchema)).put("tool_choice","auto")}
}
