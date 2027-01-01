package dev.nextclass.app.ai

import dev.nextclass.app.domain.*
import dev.nextclass.app.data.*
import org.json.*
import java.time.*

internal data class Change(val old:Slot?,val value:Event?,val span:Span=Span.ONE) {
    val kind get()=when { old==null->"新增";value==null->"删除";else->"修改" }
    val scope get()=when(span){Span.ONE->"仅本次";Span.ALL->"整个系列";Span.FUTURE->"此次及之后"}
    val day get()=value?.date?:requireNotNull(old).day
    val original get()=old?.let{when(span){Span.ONE->it.single();Span.FUTURE->it.e.copy(date=it.day,id=uuid());Span.ALL->it.e}}
}
internal fun Event.cycle():String {
    if(!recurring)return "单次"
    val suffix=when(rule.freq){
        Freq.WEEKLY->"周 · 周"+rule.weekdays.ifEmpty{setOf(date.dayOfWeek.value)}.sorted().joinToString("、"){"一二三四五六日"[it-1].toString()}
        Freq.MONTHLY->"月";else->"天"
    }
    return "每${rule.interval}$suffix"+(rule.until?.let{" 至 $it"}?:" · 无截止")
}
internal data class Proposal(
    val base:Book,val changes:List<Change>,val why:String,val habits:Habits,val created:ZonedDateTime,
    val issues:Map<Int,String> = emptyMap(),val token:String=uuid()
){
    val broadDelete get()=changes.count{it.value==null}>1||changes.any{it.value==null&&it.span!=Span.ONE}
    val recurring get()=changes.any{it.value?.recurring==true}
    // No cached write set is trusted. Rebuild it against the current snapshot under the store mutex.
    fun commit(current:Book,prefs:Habits,now:ZonedDateTime):Book {
        ensure(base==current&&prefs==habits&&created.zone==now.zone&&now.toLocalDate()==created.toLocalDate()
                &&now>=created.minusMinutes(1)&&now<=created.plusMinutes(60),"日历、时间或偏好已变化，请重新生成。")
        val result=inspect(current,changes,prefs,now)
        ensure(issues.isEmpty()&&result.second.isEmpty(),"存在冲突，请先调整方案。")
        return result.first
    }
    fun revised(rows:List<Change>)=copy(changes=rows,issues=inspect(base,rows,habits,created).second,token=uuid())
}
internal data class Receipt(val before:Book,val after:Book,val count:Int,val day:LocalDate) {
    fun undo(current:Book):Book {
        ensure(current==after,"日历又有改动，不能覆盖后续编辑。")
        return before
    }
}

// Check the whole proposed result, allowing swaps, and coalescing exceptions in a series.
internal fun inspect(book:Book,changes:List<Change>,prefs:Habits,now:ZonedDateTime):Pair<Book,Map<Int,String>> {
    ensure(changes.size in 1..24,"一次请提交 1 到 24 个操作。")
    val issues=linkedMapOf<Int,String>()
    val targets=changes.mapNotNull{it.old?.key}
    ensure(targets.distinct().size==targets.size,"同一次日程被多次修改，请合并操作。")
    var result=book
    changes.forEach{c->
        val s=c.old
        val e=c.value
        require(s!=null||e!=null)
        if(s!=null){
            ensure(s.c==null&&!s.e.course&&s.e.parent==null&&s.e.actual==null,"课程与已完成记录受保护。")
            ensure(s.e in book.events&&s.day in s.e.dates(s.day,s.day)&&s.e.at(s.day,now.zone)==s,"日程不存在或已变化。")
            ensure((s.e.recurring||c.span==Span.ONE)&&
                (c.span==Span.ONE||changes.count{it.old?.e?.id==s.e.id}==1),"同一系列的范围重叠。")
            if(s.e.recurring&&c.span==Span.ONE)require(e?.recurring!=true)
            if(c.span==Span.FUTURE&&e!=null)ensure(e.date>=s.day,"从此次起的系列不能移到分界日之前。")
            if(c.span==Span.ALL&&e!=null)ensure(e.date==s.e.date,"整个系列需保留起始日期，可修改时刻和重复规则。")
            if(s.e.recurring&&c.span!=Span.ONE&&e!=null)
                ensure(e.recurring&&e.skip==s.e.skip,"整组修改需保留重复规则和例外。")
        } else require(c.span==Span.ONE)
        if(e!=null) {
            validate(e)
            require(!e.course&&e.parent==null&&e.actual==null)
            ensure(e.dates(e.date).firstOrNull()!=null,"重复规则不产生任何日程。")
            if(s!=null)ensure(c.original!!.copy(id=e.id)!=e,"这项修改没有变化。")
        }
        val updated=s?.let{old->old.copy(e=result.events.first{it.id==old.e.id})}
        result=result.edit(updated,e,c.span)
    }
    AgendaJson.check(result)
    val today=now.toLocalDate()
    val days=object:LinkedHashMap<LocalDate,List<Slot>>(16,0.75f,true){
        override fun removeEldestEntry(eldest:MutableMap.MutableEntry<LocalDate,List<Slot>>?)=size>40
    }
    var budget=0L
    fun on(d:LocalDate)=days.getOrPut(d){
        budget+=result.events.size+result.table.courses.size
        ensure(budget<=4_000_000,"日历较大，请减少重复项或分批规划。")
        result.slots(d,zone=now.zone)
    }
    for((i,c) in changes.withIndex()){
        val raw=c.value?:continue
        val e=result.events.single{it.id==if(c.span==Span.ALL||c.old?.e?.recurring==false)c.old!!.e.id else raw.id}
        val first=if(c.span==Span.ALL)maxOf(today,e.date)else e.date
        val dates=e.dates(first,first.plusDays(366)).toList()
        if(dates.isEmpty())issues[i]="未来一年没有可执行的日期"
        for(d in dates) {
            val s=e.at(d,now.zone)
            if(s==null||s.a.toLocalTime()!=e.start||s.b.toLocalTime()!=e.end||
                now.zone.rules.getValidOffsets(s.a.toLocalDateTime()).size!=1||
                now.zone.rules.getValidOffsets(s.b.toLocalDateTime()).size!=1){
                issues[i]="$d 夏令时切换，请换个时刻";break
            }
            if(!e.allDay&&s.a<now.truncatedTo(java.time.temporal.ChronoUnit.MINUTES)){
                if(c.span==Span.ALL&&s.b<=now)continue
                issues[i]="$d 开始时间已过";break
            }
            if(d<today){issues[i]="$d 日期已过";break}
            val check=if(e.overnight)listOf(d,d.plusDays(1))else listOf(d)
            for(x in check){
                val list=on(x)
                val other=list.firstOrNull{it.key!=s.key&&it.overlaps(s)}
                if(other!=null){issues[i]="$x 与「${other.e.title}」${other.e.start}–${other.e.end} 重叠";break}
                if(prefs.denied(x,now.zone).any{it.meets(s)}){issues[i]="$x 与作息或禁止安排时段重叠";break}
                if(study(s)&&planned(list,dayBlock(x,now.zone))>(prefs.cap?:Int.MAX_VALUE)){
                    issues[i]="$x 超出每日学习上限";break
                }
            }
            if(i in issues)break
        }
    }
    return result to issues
}

internal fun JSONObject.only(names:String) {
    val allowed=names.split(" ").toSet()
    require(keys().asSequence().all{it in allowed})
}
internal fun JSONObject.txt(key:String,default:String?=null):String =
    if(!has(key)&&default!=null)default else (get(key) as String)
internal fun JSONObject.nums(key:String):List<Int> = getJSONArray(key).let{a->List(a.length()){a.get(it) as Int}}
internal fun JSONObject.flag(key:String,default:Boolean)=if(has(key))get(key) as Boolean else default
internal fun parseArgs(raw:String):JSONObject{
    require(raw.length<=32000)
    Strict(raw).run()
    return JSONObject(raw)
}
internal fun decodeChange(o:JSONObject,refs:Map<String,Slot>,date:(String)->LocalDate):Change=with(o) {
    only("op ref scope title date start end category location notes reminders task repeat overnight")
    val op=txt("op")
    require(op in setOf("create","update","delete"))
    val old=if(op=="create"){require(!has("ref")&&!has("scope"));null}
        else refs[txt("ref")]?:throw Notice("未查到要修改的日程，请指定日期和标题。")
    if(old!=null)ensure(!old.e.course&&old.c==null&&old.e.actual==null,"课程与已完成记录受保护。")
    val span=Span.valueOf(txt("scope",if(old?.e?.recurring==true)null else "ONE"))
    val row=Change(old,null,span)
    if(op=="delete"){only("op ref scope");return@with row}
    val prior=row.original?.let{if(!old!!.e.recurring)old.e else it}
    val d=if(has("date"))date(txt("date"))else requireNotNull(prior).date
    val start=if(has("start"))clock(txt("start"))else requireNotNull(prior).start
    val end=if(has("end"))clock(txt("end"))else requireNotNull(prior).end
    ensure(start!=end&&flag("overnight",prior?.overnight?:false)==(end<start),"请确认起止时间，跨午夜需明确次日结束。")
    val e=prior?:Event(txt("title"),d,start,end)
    ensure(!e.allDay,"全天事项请在日历中手动调整。")
    val r=if(!has("repeat"))e.rule else with(getJSONObject("repeat")){
        only("freq interval weekdays until")
        val wd=if(has("weekdays"))nums("weekdays")else emptyList()
        require(wd.size==wd.distinct().size)
        Rule(Freq.valueOf(txt("freq")),if(has("interval"))get("interval") as Int else 1,wd.toSet(),
            if(has("until"))date(txt("until"))else null)
    }
    row.copy(value=e.copy(title=txt("title",e.title).trim(),date=d,start=start,end=end,rule=r,
        notes=txt("notes",e.notes),location=txt("location",e.location),task=flag("task",e.task),
        category=txt("category",e.category),alerts=if(has("reminders"))nums("reminders")else e.alerts))
}
