package dev.nextclass.app.ai

import dev.nextclass.app.domain.*
import org.json.*
import java.time.*
import java.time.temporal.ChronoUnit

internal class Notice(val tip:String):Exception(tip)
internal fun ensure(ok:Boolean, tip:String) { if(!ok) throw Notice(tip) }

internal fun clock(s:String):LocalTime {
    ensure(s.matches(Regex("""\d{2}:\d{2}""")),"请使用两位小时与分钟，例如 09:45。")
    return LocalTime.parse(s)
}

internal fun relative(raw:String,today:LocalDate,anchor:LocalDate):LocalDate {
    val s=raw.replace("星期","周")
    val d=when(s) {
        "选中日" -> anchor
        "今天","今晚","今日" -> today
        "明天","明晚","明早","明日" -> today.plusDays(1)
        "后天" -> today.plusDays(2)
        "大后天" -> today.plusDays(3)
        "昨天","昨日" -> today.minusDays(1)
        "前天" -> today.minusDays(2)
        else -> {
            val m=Regex("""(本|这|上|下|下下)?周([一二三四五六日天])""").matchEntire(s)
            if(m!=null){
                val dow="一二三四五六日".indexOf(m.groupValues[2].replace("天","日"))+1
                val week=when(m.groupValues[1]){
                    "下"->1; "下下"->2; "上"->-1; ""->if(dow<today.dayOfWeek.value)1 else 0;else->0
                }
                today.plusDays(week*7L+dow-today.dayOfWeek.value)
            } else {
                ensure(s.matches(Regex("""\d{4}-\d\d-\d\d""")),"请明确日期后再试。")
                LocalDate.parse(s)
            }
        }
    }
    ensure(d.year in 1..9998,"日期超出日历范围。")
    return d
}

internal data class Window(val from:LocalDate,val to:LocalDate){
    fun has(day:LocalDate)=day in from..to
    override fun toString()=if(from==to)"$from" else "$from 至 $to"
}

// Resolve only explicitly mentioned dates. The selected day is the fallback.
internal fun permitted(text:String,today:LocalDate,anchor:LocalDate,weekSunday:Boolean,days:Int=1):Window{
    val found=mutableListOf<LocalDate>()
    val tokens=Regex("""\d{4}-\d\d-\d\d|大后天|前天|昨[天日]|今[天日晚]|明[天日早晚]|后天|选中日|(?:下下|[本这上下])?周[一二三四五六日天]""")
    val norm=text.replace("星期","周").replace("礼拜","周")
    tokens.findAll(norm).forEach{found+=relative(it.value,today,anchor)}
    Regex("""(?:(\d{4})年)?(\d{1,2})月(\d{1,2})[日号]""").findAll(text).forEach{
        val (y,m,d)=it.destructured
        found+=LocalDate.of(y.toIntOrNull()?:today.year,m.toInt(),d.toInt())
    }
    Regex("""(下下|[本这上下])周(?![一二三四五六日天])""").findAll(norm).forEach{
        val offset=when(it.groupValues[1]){"上"->-1;"下"->1;"下下"->2;else->0}
        val a=today.plusWeeks(offset.toLong()).minusDays((today.dayOfWeek.value-(if(weekSunday)0 else 1)).mod(7).toLong())
        found+=a;found+=a.plusDays(6)
    }
    if(found.isEmpty()&&Regex("近期|最近|未来一周|接下来一周").containsMatchIn(text)){
        found+=today;found+=today.plusDays(6)
    }
    if(found.isEmpty()||days>1){found+=anchor;found+=anchor.plusDays(days-1L)}
    val w=Window(found.minOrNull()!!,found.maxOrNull()!!)
    ensure(ChronoUnit.DAYS.between(w.from,w.to) in 0..30,"每次最多查询连续 31 天，请分段提问。")
    return w
}

internal data class Block(val a:ZonedDateTime,val b:ZonedDateTime){
    val min get()=Duration.between(a,b).toMinutes()
    fun meets(s:Slot)=a<s.b&&b>s.a
    fun clip(day:Block)=Block(maxOf(a,day.a),minOf(b,day.b)).takeIf{it.a<it.b}
    fun label()="${a.toLocalTime()}–"+if(a.toLocalDate()!=b.toLocalDate())"24:00" else b.toLocalTime().toString()
}
internal fun intervals(text:String):List<Pair<LocalTime,LocalTime>> {
    if(text.isBlank())return emptyList()
    return text.replace('，',',').split(",").also{require(it.size<=12)}.map{
        val pair=it.trim().split("-");require(pair.size==2)
        (clock(pair[0].trim()) to clock(pair[1].trim())).also{p->require(p.first!=p.second)}
    }
}

internal data class Habits(val values:List<String> = List(10){""}){
    companion object {
        val labels=listOf("起床","入睡","午休","用餐","单次专注分钟","学习间隔分钟","每日学习上限分钟","偏好学习时段","娱乐时段","禁止安排")
        val hard=setOf(0,1,6,9)
    }
    val cap get()=values[6].toIntOrNull()
    fun validate():Habits {
        require(values.size==10)
        values.forEachIndexed{i,t->
            if(t.isNotBlank())when(i){
                0,1->clock(t)
                4,5,6->require(t.toInt() in 1..1440)
                else->intervals(t)
            }
        }
        require(values[0].isBlank()||values[0]!=values[1])
        return this
    }
    fun describe()=values.mapIndexedNotNull{i,t->if(t.isBlank())null else
        (if(i in hard)"硬性 " else "偏好 ")+labels[i]+" "+t}.joinToString("，")
    fun denied(d:LocalDate,z:ZoneId):List<Block>{
        val pairs=intervals(values[9]).toMutableList()
        val wake=values[0].takeIf{it.isNotBlank()}?.let(::clock)?:LocalTime.MIN
        val sleep=values[1].takeIf{it.isNotBlank()}?.let(::clock)?:LocalTime.MIN
        if(sleep!=wake)pairs+=sleep to wake
        val day=dayBlock(d,z)
        return pairs.flatMap{(a,b)->listOf(d.minusDays(1),d).mapNotNull{
            Block(it.atTime(a).atZone(z),it.plusDays(if(b<a)1 else 0).atTime(b).atZone(z)).clip(day)
        }}
    }
}
internal fun dayBlock(d:LocalDate,z:ZoneId)=Block(d.atStartOfDay(z),d.plusDays(1).atStartOfDay(z))
internal fun gaps(window:Block,occupied:List<Block>):List<Block> = buildList {
    var cur=window.a
    for(x in occupied.mapNotNull{it.clip(window)}.sortedBy{it.a}){
        if(x.a>cur)add(Block(cur,x.a))
        cur=maxOf(cur,x.b)
    }
    if(cur<window.b)add(Block(cur,window.b))
}
internal fun study(s:Slot)=!s.e.course&&s.e.category=="学习"&&!s.e.allDay
internal fun planned(list:List<Slot>,day:Block)=list.filter(::study).sumOf{Block(it.a,it.b).clip(day)?.min?:0L}

internal data class Facts(val day:LocalDate,val free:List<Block>,val remaining:List<Block>,val study:Long,
    val actual:Long,val tasks:Int,val done:Int,val courses:Int,val total:Int){
    val freeMin get()=free.sumOf{it.min}
    val leftMin get()=remaining.sumOf{it.min}
    fun json()=JSONObject().put("day",day.toString()).put("items",total).put("courses",courses)
        .put("plannedStudyMin",study).put("recordedStudyMin",actual).put("tasks",tasks).put("completed",done)
        .put("freeMin",freeMin).put("remainingMin",leftMin).put("free",JSONArray(free.map{it.label()}))
}
internal fun facts(d:LocalDate,slots:List<Slot>,now:ZonedDateTime,h:Habits):Facts {
    val day=dayBlock(d,now.zone)
    val starts=slots.filter{it.day==d}
    val busy=slots.map{Block(it.a,it.b)}+h.denied(d,now.zone)
    val free=gaps(day,busy)
    val cur=now.truncatedTo(ChronoUnit.MINUTES).let{if(now>it)it.plusMinutes(1)else it}
    return Facts(d,free,free.mapNotNull{it.clip(Block(cur,day.b))},planned(slots,day),
        starts.filter{it.e.category=="学习"}.sumOf{it.e.actual?.toLong()?:0},
        starts.count{it.e.task},starts.count{it.e.actual!=null},starts.count{it.e.course},starts.size)
}
internal fun stats(rows:List<Facts>):String {
    val span=Window(rows.first().day,rows.last().day)
    return "$span · 课程 ${rows.sumOf{it.courses}} 节 · 待办完成 ${rows.sumOf{it.done}}/${rows.sumOf{it.tasks}}\n"+
      "计划自习 ${rows.sumOf{it.study}} 分 · 实记 ${rows.sumOf{it.actual}} 分\n"+
      "可用 ${rows.sumOf{it.freeMin}} 分 · 从现在起 ${rows.sumOf{it.leftMin}} 分"
}
