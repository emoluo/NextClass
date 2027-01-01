package dev.nextclass.app

import dev.nextclass.app.data.*
import dev.nextclass.app.domain.*
import org.junit.Assert.*
import org.junit.Test
import java.time.*
import java.io.File

class AgendaTest {
 @Test fun scaleBoundaries(){
    for(h in 64..300){
        val s=e.copy(start=LocalTime.of(20,0),end=LocalTime.of(21,0)).at(day)!!
        val card=layout(day,listOf(s),h.toFloat(),35f).single()
        assertEquals(16f+20*h,card.y-2,.01f)
        assertEquals(16f+21*h,card.y+card.h+2,.01f)
        val night=e.copy(start=LocalTime.of(23,0),end=LocalTime.of(1,0)).at(day)!!
        assertEquals(16f+24*h,layout(day,listOf(night),h.toFloat(),35f).single().bottom,.01f)
        assertEquals(16f,layout(day.plusDays(1),listOf(night),h.toFloat(),35f).single().top,.01f)
    }
 }
 private val day=LocalDate.parse("2026-12-29")
 private val t=LocalTime.of(13,45)
 private val e=Event("自学",day,t,LocalTime.of(14,30))
 private fun at(s:String)=day.atTime(LocalTime.parse(s)).atZone(ZoneId.systemDefault())
 private fun sample(x:String="json")=AgendaJson.decode(File("src/test/resources/NextClass-Example.$x").readText())
 private val base get()=AgendaJson.decode(File("src/main/assets/example.json").readText()).book
 @Test fun mergeOriginal(){
    for(ext in listOf("json","ics")){
       val r=preview(base,sample(ext),Mode.MERGE)
       assertEquals(16,r.added);assertEquals(3,r.duplicates)
       assertEquals(19,r.book.slots(day).size);assertEquals(0,r.conflicts)
       val again=preview(r.book,sample(ext),Mode.MERGE)
       assertEquals(0,again.added);assertEquals(19,again.duplicates)
       assertEquals(r.book,again.book)
    }
 }
 @Test fun status(){
    val a=sample().book.slots(day)
    assertEquals(19,a.size)
    for(i in 1 until a.size){
       assertEquals(a[i-1].b,a[i].a)
       assertFalse(a[i-1].live(a[i].a));assertTrue(a[i].live(a[i].a))
    }
    val now=at("14:05")
    val s=a.single{it.live(now)}
    assertEquals("自学",s.e.title);assertEquals(25,minutes(now,s.b))
    assertTrue(Book().upcoming(now).isEmpty())
    val f=at("14:37")
    val v=Book(events=listOf(e,e.copy(start=LocalTime.of(15,10),end=LocalTime.of(16,40),id=uuid())))
    assertEquals(33,minutes(f,v.upcoming(f).first().a))
 }
 @Test fun overnight(){
    val night=e.copy(start=LocalTime.of(23,30),end=LocalTime.of(1,0))
    val b=Book(events=listOf(night))
    assertTrue(b.slots(day.plusDays(1)).single().live(at("00:59").plusDays(1)))
    assertFalse(b.slots(day).single().live(at("01:00").plusDays(1)))
    assertEquals(night,Ics.read(Ics.write(b)).single())
    assertTrue(b.slots(day.plusDays(2)).isEmpty())
 }
 @Test fun packing(){
    val v=(0..13).map{i->e.copy(title="超长标题".repeat(30),location="教学楼".repeat(90),id="$i",start=t.plusMinutes(i*5L),end=t.plusMinutes(i*5L+5))}
    val b=Book(events=v+listOf(e,e.copy(id="overlap")))
    assertNotNull(b.conflict(e))
    val tiles=layout(day,b.slots(day),120f,36f)
    assertEquals(16,tiles.size)
    assertTrue(tiles.maxOf{it.lane}>=2)
    assertTrue(tiles.zipWithNext().all{(a,b)->a.y+a.h<=b.y})
    assertEquals(10f,tiles.last().let{it.bottom-it.top},.01f)
    assertEquals(1666f,tiles.first().top,.01f)
 }
 @Test fun academics(){
    val b=base
    assertEquals(17,b.week(day));assertNull(b.week(day.plusWeeks(3)))
    assertTrue(b.slots(day.plusWeeks(3)).isEmpty())
    assertEquals(17,b.week(day.plusDays(5)));assertEquals(18,b.week(day.plusDays(6)))
    val c=b.table.courses.first{it.weekPattern==WeekPattern.EVEN}
    assertTrue(b.dates(c).all{b.week(it)!!%2==0})
    assertTrue(b.dates(c.copy(weekPattern=WeekPattern.ODD)).all{b.week(it)!!%2==1})
    val one=b.copy(weeks=mapOf(c.id to setOf(8,12)))
    assertEquals(2,one.dates(c).count())
    val s=b.slots(day).first()
    val moved=s.single().copy(date=day.plusDays(1),location="另一间教室")
    val r=b.edit(s,moved)
    assertFalse(r.slots(day).any{it.key==s.key});assertTrue(r.slots(day.plusDays(1)).any{it.e==moved})
    assertEquals(b.table,r.table)
    assertEquals(r,AgendaJson.decode(AgendaJson.encode(r)).book)
 }
 @Test fun repeat(){
    val r=e.copy(rule=Rule(Freq.WEEKLY,2,setOf(2,4)))
    assertEquals(listOf(day,day.plusDays(2),day.plusDays(14)),r.dates(day).take(3).toList())
    val d=e.copy(rule=Rule(Freq.DAILY))
    val b=Book(events=listOf(d))
    val third=b.slots(day.plusDays(2)).single()
    assertTrue(b.edit(third,null).slots(third.day).isEmpty())
    assertTrue(b.edit(third,null,Span.FUTURE).slots(third.day.plusYears(1)).isEmpty())
    assertEquals(2,b.edit(third,null,Span.FUTURE).slots(day,day.plusDays(10)).size)
    assertTrue(b.edit(third,null,Span.ALL).events.isEmpty())
    assertEquals(1,b.slots(day.plusYears(500)).size)
    assertEquals(3,d.copy(date=LocalDate.of(2027,1,31),rule=Rule(Freq.MONTHLY)).dates(day).take(2).last().monthValue)
 }
 @Test fun exchange(){
    val x=e.copy(notes="换行\n逗号,分号;斜线\\",rule=Rule(Freq.WEEKLY,2,setOf(2,6),day.plusWeeks(10)),skip=setOf(day.plusWeeks(2)),alerts=listOf(60,5,0))
    val b=Book(events=listOf(x,e.copy(id="all",allDay=true,start=LocalTime.MIN,end=LocalTime.MIN)))
    assertEquals(b,AgendaJson.decode(AgendaJson.encode(b)).book)
    assertEquals(b.events,Ics.read(Ics.write(b)))
    val dst=preview(b,sample(),Mode.DATES,setOf(day)).book
    assertEquals(19,dst.slots(day).size)
    assertEquals(1,dst.slots(day.plusWeeks(4)).size)
    val restored=preview(b,Incoming(base,Kind.LEGACY),Mode.RESTORE).book
    assertEquals(b.events,restored.events);assertEquals(base.table,restored.table)
 }
 @Test fun badData(){
    val json=File("src/test/resources/NextClass-Example.json").readText()
    for(x in listOf("","{","{}","{a:1}",json.dropLast(4),json.replace("08:30","25:34"),json.replace("08:30","09:45"),json.replace("\"date\"","\"unknown\""),json.replace("\"version\": 2","\"version\": 2, \"version\": 2"),"BEGIN:VCALENDAR\nEND:VCALENDAR")){
       assertTrue(x.take(60),runCatching{AgendaJson.decode(x)}.isFailure)
    }
 }
 @Test fun labelPositions(){
    val slots=sample().book.slots(day)
    for(h in listOf(64f,108f,180f,300f))for(font in listOf(1f,1.3f,1.6f)){
       val minH=if(font<1.5f)23*font+12 else 42*font+10
       val labels=layout(day,slots,h,minH)
       assertTrue(labels.zipWithNext().all{(a,b)->a.y+a.h+3.9f<=b.y})
       assertTrue(labels.all{it.h>=minH-.01f})
       if(h>=108f&&font<1.5f){
          val wake=labels.first{it.s.e.title=="午睡"}
          if(wake.bottom-wake.top<=136f){
             assertTrue(kotlin.math.abs((wake.y+wake.h/2)-(wake.top+wake.bottom)/2)<22f)
          }else{
             val needle=16+807*h/60f
             assertTrue(needle in wake.y..wake.y+wake.h)
             assertTrue(wake.y>=wake.top && wake.y+wake.h<=wake.bottom)
          }
       }
    }
    val long=e.copy(start=LocalTime.of(7,0),end=LocalTime.of(19,0)).at(day)!!
    val x=layout(day,listOf(long),108f,35f).single()
    assertEquals(x.top+2f,x.y,.1f)
    assertEquals(x.bottom-2f,x.y+x.h,.1f)
 }
}
