package dev.nextclass.app.ai

import org.json.*
import java.io.StringReader

/** Test source set only. Generate actual SSE fragments, including split function arguments. */
internal class MockDeepSeek(vararg val script:Reply):Transport {
    val requests=mutableListOf<JSONObject>()
    var stopped=false
    override fun stop(){stopped=true}
    override fun complete(request:JSONObject,onText:(String)->Unit):Reply {
        check(!stopped)
        check(request.getBoolean("stream"))
        check(request.getString("model")==FLASH)
        check(request.getJSONObject("thinking").getString("type")=="disabled")
        val reply=script[requests.size]
        requests+=JSONObject(request.toString())
        val frames=StringBuilder()
        fun frame(delta:JSONObject,end:String?=null){
            val choice=JSONObject().put("index",0).put("delta",delta).put("finish_reason",end?:JSONObject.NULL)
            frames.append("data: ").append(JSONObject().put("choices",JSONArray().put(choice))).append("\n\n")
        }
        frame(JSONObject().put("role","assistant"))
        reply.text.chunked(3).forEach{frame(JSONObject().put("content",it))}
        reply.calls.forEachIndexed{i,c->
            c.args.chunked(5).forEachIndexed{part,s->
                val f=JSONObject().put("arguments",s)
                val call=JSONObject().put("index",i).put("function",f)
                if(part==0){f.put("name",c.name);call.put("id",c.id).put("type","function")}
                frame(JSONObject().put("tool_calls",JSONArray().put(call)))
            }
        }
        frame(JSONObject(),if(reply.calls.isEmpty())"stop" else "tool_calls")
        frames.append("data: [DONE]\n\n")
        return decodeStream(StringReader(frames.toString()).buffered(),onText)
    }
}
internal fun tool(name:String,args:String,id:String="id-$name")=Reply("",listOf(Call(id,name,args)))
internal fun planReply(vararg items:String)=tool("propose_changes","""{"reason":"保留休息间隔","changes":[${items.joinToString()}]}""")
internal val queryReply=tool("inspect_calendar","""{"view":"agenda"}""")
internal fun createItem(a:String,b:String,name:String="高数",day:String="明天",more:String="")=
    """{"op":"create","title":"$name","date":"$day","start":"$a","end":"$b","category":"学习"$more}"""
