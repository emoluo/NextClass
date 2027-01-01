package dev.nextclass.app

import android.app.*
import android.appwidget.*
import android.content.*
import android.os.*
import android.view.View
import android.widget.RemoteViews
import dev.nextclass.app.domain.*
import dev.nextclass.app.data.AgendaStore
import dev.nextclass.app.ui.show
import dev.nextclass.app.ui.range
import java.time.*
import java.util.concurrent.Executors

class ClockReceiver:BroadcastReceiver(){
 override fun onReceive(context:Context,intent:Intent){
    val token=goAsync()
    Reminders.request(context,intent){token.finish()}
 }
}
open class SmallWidget:AppWidgetProvider(){
 override fun onUpdate(ctx:Context,m:AppWidgetManager,ids:IntArray){refresh(ctx)}
 override fun onDisabled(context:Context){refresh(context)}
 private fun refresh(ctx:Context){val token=goAsync();Reminders.request(ctx){token?.finish()}}
}
class WideWidget:SmallWidget()

object Reminders{
 const val OPEN="dev.nextclass.OPEN"
 const val TODAY="dev.nextclass.TODAY"
 private const val FIRE="dev.nextclass.FIRE"
 private const val LATER="dev.nextclass.LATER"
 private const val CHANNEL="nextclass_agenda"
 private const val FLAGS=PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
 private val worker=Executors.newSingleThreadExecutor()
 fun request(ctx:Context,intent:Intent?=null,done:()->Unit={}){
   val app=ctx.applicationContext
   worker.execute{
      try{schedule(app,intent)}catch(e:Exception){android.util.Log.e("NextClass","无法更新提醒",e)}finally{done()}
   }
 }
 fun exact(ctx:Context)=Build.VERSION.SDK_INT<31||ctx.getSystemService(AlarmManager::class.java).canScheduleExactAlarms()
 fun enabled(ctx:Context):Boolean{
    val n=ctx.getSystemService(NotificationManager::class.java)
    return n.areNotificationsEnabled()&&n.getNotificationChannel(CHANNEL)?.importance!=NotificationManager.IMPORTANCE_NONE
 }
 private fun open(ctx:Context,s:Slot?):PendingIntent{
    val intent=Intent(ctx,MainActivity::class.java).setAction(if(s==null)TODAY else OPEN)
      .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
      .putExtra("slot",s?.key).putExtra("day",s?.day?.toString())
    return PendingIntent.getActivity(ctx,s?.key?.hashCode()?:0,intent,FLAGS)
 }
 private fun alert(ctx:Context,n:NotificationManager,s:Slot,p:Pref,t:ZonedDateTime){
    val at=s.a.toInstant().toEpochMilli()
    val snooze=Intent(ctx,ClockReceiver::class.java).setAction(LATER).putExtra("slot",s.key).putExtra("at",at)
    val later=PendingIntent.getBroadcast(ctx,s.key.hashCode(),snooze,FLAGS)
    val info=listOf(s.range(p),s.e.location,if(s.a>t)duration(minutes(t,s.a))+"后开始" else if(minutes(s.a,t)<=1)"现在开始" else "进行中")
       .filter{it.isNotBlank()}.joinToString("  ·  ")
    val notif=Notification.Builder(ctx,CHANNEL).setSmallIcon(R.drawable.ic_bell).setContentTitle(s.e.title)
     .setContentText(info).setStyle(Notification.BigTextStyle().bigText(info)).setContentIntent(open(ctx,s))
     .setAutoCancel(true).setVisibility(Notification.VISIBILITY_PRIVATE).setCategory(Notification.CATEGORY_REMINDER)
     .setTimeoutAfter((s.b.toInstant().toEpochMilli()-System.currentTimeMillis()).coerceAtLeast(60000))
     .addAction(Notification.Action.Builder(null as android.graphics.drawable.Icon?,"5 分钟后提醒",later).build()).build()
    n.notify(s.key,1,notif)
 }
 private fun schedule(ctx:Context,intent:Intent?){
    val b=AgendaStore(ctx).load()
    val t=ZonedDateTime.now()
    val now=t.toInstant().toEpochMilli()
    val n=ctx.getSystemService(NotificationManager::class.java)
    val am=ctx.getSystemService(AlarmManager::class.java)
    val prefs=ctx.getSharedPreferences("reminder_log",Context.MODE_PRIVATE)
    val vars=prefs.edit()
    n.createNotificationChannel(NotificationChannel(CHANNEL,"课程与日程",NotificationManager.IMPORTANCE_HIGH))
    val canPost=enabled(ctx)
    val alarm=PendingIntent.getBroadcast(ctx,0,Intent(ctx,ClockReceiver::class.java).setAction(FIRE),FLAGS)
    val old=prefs.getLong("armed",0)
    var next=Long.MAX_VALUE
    fun arm(at:Long){if(at>now&&at<next)next=at}
    val later=if(intent?.action==LATER)intent.getStringExtra("slot")else null
    if(later!=null)n.cancel(later,1)
    val pending=hashSetOf<String>()
    val active=hashSetOf<String>()
    if(canPost){
       val list=b.slots(t.minusDays(1).toLocalDate(),lastDay,false,13,t.zone){b.alerts(it).isNotEmpty()}
       for(s in list){
          if(s.b<=t)continue
          val start=s.a.toInstant().toEpochMilli()
          val uid="${s.key}/$start"
          val snooze="later/$uid"
          val saved=prefs.getLong(snooze,0)
          var due=false
          if(s.key==later&&intent?.getLongExtra("at",0)==start){
             vars.putLong(snooze,now+300000);arm(now+300000);pending+=snooze
          }else if(saved>now){arm(saved);pending+=snooze}
          else if(saved>0){due=true;vars.remove(snooze)}
          for(lead in b.alerts(s.e)){
             val at=start-lead*60000L
             val sent="sent/$uid/$lead"
             if(prefs.contains(sent))continue
             if(at>now){arm(at);continue}
             if((old>0&&old<=at&&now-at<21600000)||(now-at<60000)){
                due=true
                vars.putLong(sent,start)
             }
          }
          if(start-now<=604800000L)active+=s.key
          if(due&&later!=s.key)try{alert(ctx,n,s,b.p,t)}catch(_:SecurityException){}
       }
    }
    n.activeNotifications.forEach{if(it.id==1&&it.tag !in active)n.cancel(it.tag,it.id)}
    for((k,v) in prefs.all)if(k.startsWith("sent/")&&(v as Long)<now-86400000L||k.startsWith("later/")&&k !in pending)vars.remove(k)
    val widgets=AppWidgetManager.getInstance(ctx)
    val small=widgets.getAppWidgetIds(ComponentName(ctx,SmallWidget::class.java))
    val wide=widgets.getAppWidgetIds(ComponentName(ctx,WideWidget::class.java))
    if(small.isNotEmpty()||wide.isNotEmpty()){
       val slots=b.upcoming(t)
       val current=slots.lastOrNull{it.live(t)}
       val upcoming=slots.filter{it.a>t}
       current?.let{arm(it.b.toInstant().toEpochMilli())}
       upcoming.firstOrNull()?.let{arm(it.a.toInstant().toEpochMilli())}
       arm(t.toLocalDate().plusDays(1).atStartOfDay(t.zone).toInstant().toEpochMilli())
       for((ids,large) in listOf(small to false,wide to true)){
          if(ids.isEmpty())continue
          val views=RemoteViews(ctx.packageName,if(large)R.layout.expanded else R.layout.compact)
          val dark=b.p.theme==2||b.p.theme==0&&ctx.resources.configuration.uiMode.and(48)==32
          with(views){
             setInt(R.id.panel,"setBackgroundResource",if(dark)R.drawable.widget_dark else R.drawable.widget_light)
             setOnClickPendingIntent(R.id.panel,open(ctx,null))
             setTextViewText(R.id.current,current?.e?.title?:"自由时间")
             setTextColor(R.id.current,if(dark)0xfff4f6f6.toInt()else 0xff1b2828.toInt())
             setTextColor(R.id.left,if(dark)0xff8bd3c4.toInt()else 0xff006657.toInt())
             val end=current?.b?:upcoming.firstOrNull()?.a
             if(end!=null){
                setViewVisibility(R.id.left,View.VISIBLE)
                setChronometerCountDown(R.id.left,true)
                setChronometer(R.id.left,SystemClock.elapsedRealtime()+end.toInstant().toEpochMilli()-now,if(current!=null)"剩余 %s" else "%s 后",true)
             }else setViewVisibility(R.id.left,View.GONE)
             (if(large)listOf(R.id.nextline,R.id.line2,R.id.line3,R.id.line4)else listOf(R.id.nextline)).forEachIndexed{i,id->
                val s=upcoming.getOrNull(i)?.takeIf{i==0||it.day==t.toLocalDate()}
                setTextColor(id,if(dark)0xffbccdca.toInt()else 0xff435957.toInt())
                setViewVisibility(id,if(i==0||s!=null)View.VISIBLE else View.GONE)
                setTextViewText(id,if(s==null)"暂无后续安排" else (if(i==0)"下一项  " else "")+(if(s.day==t.toLocalDate())"" else "${s.day.monthValue}/${s.day.dayOfMonth} ")+s.a.toLocalTime().show(b.p)+"  "+s.e.title)
                setOnClickPendingIntent(id,open(ctx,s))
             }
          }
          widgets.updateAppWidget(ids,views)
       }
    }
    if(next==Long.MAX_VALUE)am.cancel(alarm)
    else try{
       if(exact(ctx))am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP,next,alarm)
       else am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP,next,alarm)
    }catch(_:SecurityException){am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP,next,alarm)}
    vars.putLong("armed",if(next==Long.MAX_VALUE)0 else next).commit()
 }
}
