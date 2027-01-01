package dev.nextclass.app.ai

import dev.nextclass.app.domain.*
import java.time.*
import org.json.*

internal val toolSchema = """
[
 {"type":"function","function":{"name":"inspect_calendar","description":"读取授权日期的课程和日程、查找可用时段、精确统计或查询待办。日期省略时用授权窗口。free 和 stats 不返回标题。","parameters":{
 "type":"object","additionalProperties":false,"properties":{"view":{"type":"string","enum":["agenda","courses","tasks","free","stats"]},"from":{"type":"string"},"to":{"type":"string"}},"required":["view"]}}},
 {"type":"function","function":{"name":"next_course","description":"仅当用户明确问下一节课时，取得下一节课。","parameters":{"type":"object","properties":{},"additionalProperties":false}}},
 {"type":"function","function":{"name":"propose_changes","description":"提交完整草案代替上一稿，不能执行。一次 1 到 24 项。创建必填 title date start end，修改只传变化的字段，删除只传 op ref scope。重复项变更必传 scope。跨夜 overnight=true。","parameters":{
  "type":"object","additionalProperties":false,"required":["reason","changes"],"properties":{
   "reason":{"type":"string","description":"简述依据，不足时说明缺口，不声称已保存"},
   "changes":{"type":"array","minItems":1,"maxItems":24,"items":{"type":"object","additionalProperties":false,"required":["op"],"properties":{
    "op":{"type":"string","enum":["create","update","delete"]},
    "ref":{"type":"string","description":"查询返回的可编辑引用，仅修改或删除时使用"},
    "scope":{"type":"string","enum":["ONE","FUTURE","ALL"]},
    "title":{"type":"string"},"date":{"type":"string","description":"YYYY-MM-DD 或 今天、明天、下周三 等"},
    "start":{"type":"string","description":"HH:mm"},"end":{"type":"string","description":"HH:mm"},"overnight":{"type":"boolean"},
    "category":{"type":"string","description":"自习与复习用 学习，其他可用 生活、运动、休息"},
    "task":{"type":"boolean","description":"待办结束即截止"},"location":{"type":"string"},"notes":{"type":"string"},
    "reminders":{"type":"array","items":{"type":"integer","minimum":0,"maximum":10080},"description":"提前分钟数，0准时，[]关闭，不传继承"},
    "repeat":{"type":"object","additionalProperties":false,"required":["freq"],"properties":{
      "freq":{"type":"string","enum":["ONCE","DAILY","WEEKLY","MONTHLY"]},"interval":{"type":"integer","minimum":1,"maximum":999},
      "weekdays":{"type":"array","items":{"type":"integer","minimum":1,"maximum":7},"description":"周一为1，仅WEEKLY"},
      "until":{"type":"string","description":"含截止日期，省略为无截止"}}}
   }}}}}}}
]
""".trimIndent()

internal class CalendarTools(val book:Book, val now:ZonedDateTime, val anchor:LocalDate, val window:Window,
                             val habits:Habits, val titles:Boolean, val question:String) {
    private val refs=linkedMapOf<String,Slot>()
    private val today=now.toLocalDate()
    val evidence=linkedSetOf<String>()
    private fun day(s:String)=relative(s,today,anchor)
    private fun ref(s:Slot)=refs.entries.find{it.value.key==s.key}?.key?:"R${refs.size+1}".also{refs[it]=s}

    private fun describe(s:Slot):JSONObject=with(s.e){
        val o=JSONObject().put("day",s.day.toString()).put("start",start.toString()).put("end",s.b.toLocalDateTime().toString())
           .put("course",course).put("task",task).put("done",actual!=null).put("study",study(s))
           .put("cycle",cycle()).put("allDay",allDay)
        if(titles)o.put("title",title.take(100))
        if(!course&&parent==null&&actual==null)o.put("ref",ref(s))
        if(recurring)o.put("seriesStart",date.toString())
        o
    }

    fun pending(prev:Proposal):String {
        val a=JSONArray()
        for(c in prev.changes){
            val o=JSONObject().put("op",c.kind).put("scope",c.span.name)
            c.old?.let{o.put("before",describe(it))}
            c.value?.let{e->
                val v=JSONObject().put("date",e.date.toString()).put("start",e.start.toString())
                    .put("end",e.end.toString()).put("cycle",e.cycle()).put("task",e.task)
                if(titles||c.old?.e?.title!=e.title)v.put("title",e.title)
                if(e.alerts!=null)v.put("reminders",JSONArray(e.alerts))
                v.put("category",e.category)
                o.put("after",v)
            }
            o.put("conflict",prev.issues.containsKey(a.length()))
            a.put(o)
        }
        return a.toString()
    }

    fun read(name:String,args:JSONObject):String {
        if(name=="next_course"){
            require(args.length()==0)
            ensure(Regex("下[一节堂门次个]*课|下[一节堂次]|接下来.*课|还有.*课|课.*下节").containsMatchIn(question),"请明确要查询下一节课程。")
            val s=book.upcoming(now,true).firstOrNull{it.a>now}
            if(s==null){evidence+="未查到后续课程";return """{"next":null}"""}
            evidence+="下一节 · ${s.day} ${s.e.start}–${s.e.end} ${s.e.title} ${s.e.location}"
            return describe(s).toString()
        }
        require(name=="inspect_calendar")
        args.only("view from to")
        val view=args.txt("view")
        require(view in listOf("agenda","courses","tasks","free","stats"))
        val a=if(args.has("from"))day(args.txt("from"))else window.from
        val b=when{args.has("to")->day(args.txt("to"));args.has("from")->a;else->window.to}
        ensure(window.has(a)&&window.has(b)&&a<=b,"查询超出本次范围 $window，请在消息中注明起止日期。")
        val rows=mutableListOf<Facts>()
        val events=JSONArray()
        var d=a
        while(d<=b){
            val list=book.slots(d,zone=now.zone)
            rows+=facts(d,list,now,habits)
            if(view!="free"&&view!="stats")for(s in list){
                if(s.day<d&&d!=a)continue
                if(view=="courses"&&!s.e.course||view=="tasks"&&(!s.e.task||s.e.actual!=null))continue
                ensure(events.length()<100,"日程较多，请缩短查询范围或只询问空闲时段。")
                events.put(describe(s))
            }
            d=d.plusDays(1)
        }
        val summary=stats(rows)
        evidence+=summary
        if(view=="free"&&rows.size<=3)evidence+=rows.joinToString("\n"){
            "${it.day} · "+it.free.joinToString("、"){x->x.label()}.ifEmpty{"没有可用时间"}
        }
        return JSONObject().put("totals",summary).put("days",JSONArray(rows.map{it.json()}))
            .put("events",events).toString().also{ensure(it.length<=21000,"查询内容过长，请分几天查询。")}
    }

    fun propose(args:JSONObject):Proposal {
        args.only("reason changes")
        val a=args.getJSONArray("changes")
        val reason=args.txt("reason")
        require(a.length() in 1..24&&reason.length in 1..600)
        val list=List(a.length()){decodeChange(a.getJSONObject(it),refs,::day)}
        for(row in list){
            val e=row.value?:continue
            if(row.span!=Span.ALL&&e.date!=row.old?.day)
                ensure(window.has(e.date),"草案日期 ${e.date} 超出本次范围 $window，请明确目标日期。")
        }
        return Proposal(book,list,reason,habits,now).revised(list)
    }
}
