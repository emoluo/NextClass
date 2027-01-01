package dev.nextclass.app
import android.app.*
import dev.nextclass.app.domain.*
import dev.nextclass.app.data.*
import java.time.*
import java.util.concurrent.*
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.*
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowAlarmManager

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[35])
class AlarmTest {
 @Test fun planSendRearmCancel(){
    val ctx=RuntimeEnvironment.getApplication()
    val store=AgendaStore(ctx)
    val b=store.load()
    val alarms=Shadows.shadowOf(ctx.getSystemService(AlarmManager::class.java))
    val notes=Shadows.shadowOf(ctx.getSystemService(NotificationManager::class.java))
    notes.setNotificationsEnabled(true)
    ShadowAlarmManager.setCanScheduleExactAlarms(false)
    val a=ZonedDateTime.now().withSecond(0).withNano(0).plusMinutes(20)
    val s=Event("测试课",a.toLocalDate(),a.toLocalTime(),a.plusMinutes(30).toLocalTime(),location="A座",alerts=listOf(10,0))
    val next=b.copy(events=listOf(s))
    fun update(){
      val latch=CountDownLatch(1)
      Reminders.request(ctx){latch.countDown()}
      assertTrue(latch.await(12,TimeUnit.SECONDS))
    }
    store.save(next,b);update()
    assertEquals(a.minusMinutes(10).toInstant().toEpochMilli(),requireNotNull(alarms.nextScheduledAlarm).triggerAtTime)
    ShadowAlarmManager.setCanScheduleExactAlarms(true)
    val due=next.copy(events=listOf(s.copy(alerts=listOf(20,5,0))))
    store.save(due,next);update()
    assertEquals(1,notes.size())
    assertEquals("测试课",notes.allNotifications.first().extras.getString(Notification.EXTRA_TITLE))
    assertNotNull(notes.allNotifications.first().contentIntent)
    assertEquals(1,notes.allNotifications.first().actions.size)
    val armed=alarms.peekNextScheduledAlarm()
    assertEquals(a.minusMinutes(5).toInstant().toEpochMilli(),requireNotNull(armed).triggerAtTime)
    notes.allNotifications.first().let{ctx.getSystemService(NotificationManager::class.java).cancelAll()}
    update()
    assertEquals(0,notes.size())
    store.save(b,due);update()
    assertTrue(alarms.scheduledAlarms.isEmpty())
    assertEquals(due,store.prior())
 }
}
