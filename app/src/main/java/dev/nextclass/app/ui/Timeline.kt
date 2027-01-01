package dev.nextclass.app.ui
import androidx.activity.compose.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.platform.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import androidx.compose.ui.window.*
import dev.nextclass.app.*
import dev.nextclass.app.R
import dev.nextclass.app.domain.*
import dev.nextclass.app.data.*
import java.time.*
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.*
import androidx.compose.foundation.gestures.*
import androidx.compose.ui.geometry.*
import androidx.compose.ui.input.pointer.*
import kotlin.math.*
import androidx.compose.ui.hapticfeedback.HapticFeedbackType

@Composable fun Timeline(day:LocalDate,items:List<Slot>,now:ZonedDateTime,locate:Int,target:LocalTime?,
 open:(Slot)->Unit,create:(LocalTime)->Unit,move:(Slot,Long,Boolean)->Unit,zoom:(Int)->Unit){
 val p=LocalP.current
 val density=LocalDensity.current
 val dp=density.density
 val fs=density.fontScale
 val bg=cs.background;val dim=muted;val div=cs.outlineVariant;val night=dark
 val red=if(night)Color(0xffff8273)else Color(0xffcc3e31)
 val today=now.toLocalDate()==day
 val minute=now.hour*60+now.minute
 val haptic=LocalHapticFeedback.current
 var scale by remember(p.scale){mutableFloatStateOf(p.scale.toFloat())}
 val onZoom by rememberUpdatedState(zoom)
 val onNew by rememberUpdatedState(create)
 val onMove by rememberUpdatedState(move)
 BoxWithConstraints(Modifier.fillMaxSize().clipToBounds()){
   val width=maxWidth.value;val height=maxHeight.value
   val text=11*fs.coerceAtMost(1.6f)
   val gutter=text*(if(p.h12)5.15f else 3.65f)+16
   val left=gutter+22
   val stacked=width-left<fs*(if(p.h12)258 else 192)||items.any{it.e.overnight&&!it.e.allDay}
   val minH=if(stacked)42*fs+10 else 23*fs+12
   val tiles=remember(day,items,scale,minH){layout(day,items,scale,minH)}
   val lanes=remember(tiles){1+(tiles.maxOfOrNull{it.lane}?:0)}
   val limit=max(32+24*scale,(tiles.lastOrNull()?.let{it.y+it.h+8}?:0f))-height
   val focus=when{
     target!=null->target.toSecondOfDay()/60f
     today->minute.toFloat()
     else->items.firstOrNull{!it.e.allDay}?.let{if(it.day<day)0f else it.a.toLocalTime().toSecondOfDay()/60f}?:480f
   }
   var offset by remember(day,locate){mutableFloatStateOf((16+focus*scale/60-height*.28f).coerceIn(0f,max(0f,limit)))}
   val bound by rememberUpdatedState(max(0f,limit))
   val scroll=rememberScrollableState {dy->
      val old=offset
      offset=(offset-dy/dp).coerceIn(0f,bound)
      (old-offset)*dp
   }
   val y0=offset.coerceIn(0f,bound)
   val visible=remember(tiles,y0,height){tiles.filter{it.y+it.h>=y0&&it.y<=height+y0}}
   var drag by remember(day){mutableStateOf<Slot?>(null)}
   var dy by remember{mutableFloatStateOf(0f)}
   var resize by remember{mutableStateOf(false)}
   val ruler=remember(text,dp){android.graphics.Paint(1).apply{textSize=text*dp;textAlign=android.graphics.Paint.Align.CENTER}}
   Box(Modifier.fillMaxSize().pointerInput(day,dp,height,p.scale,locate){
      awaitEachGesture{
        awaitFirstDown(requireUnconsumed=false)
        var changed=false
        var pivot=height/2
        do{
          val ev=awaitPointerEvent(PointerEventPass.Initial)
          if(ev.changes.count{it.pressed}>=2){
             val factor=ev.calculateZoom();val center=ev.calculateCentroid(false)
             if(factor.isFinite()&&factor>0&&center.isSpecified&&factor!=1f){
                val v=(scale*factor).coerceIn(64f,300f)
                val y=center.y/dp; pivot=y
                offset=((offset+y-16)*v/scale+16-y).coerceIn(0f,max(0f,32+24*v-height))
                scale=v;changed=true
             }
             ev.changes.forEach{it.consume()}
          }
        }while(ev.changes.any{it.pressed})
        if(changed){
           val snapped=scale.roundToInt().toFloat()
           offset=((offset+pivot-16)*snapped/scale+16-pivot).coerceIn(0f,max(0f,32+24*snapped-height))
           scale=snapped
           onZoom(snapped.toInt())
        }
      }
   }.scrollable(scroll,Orientation.Vertical).pointerInput(day,tiles,width,dp,locate){
      var empty:Float?=null
      detectDragGesturesAfterLongPress(onDragStart={pos->
         val y=pos.y/dp+offset
         val tile=tiles.firstOrNull{if(pos.x/dp>=left)y in it.y..(it.y+it.h)else y>=it.top && y<it.bottom && (lanes==1 || ((pos.x/dp-gutter)*lanes/16).toInt().coerceIn(0,lanes-1)==it.lane)}
         haptic.performHapticFeedback(HapticFeedbackType.LongPress)
         drag=tile?.s;dy=0f;resize=pos.x/dp>width-48;empty=if(tile==null)y else null
      },onDragCancel={drag=null;empty=null},onDragEnd={
         val delta=(dy*60/scale).roundToLong()
         drag?.let{if(delta!=0L)onMove(it,delta,resize)else open(it)}
         empty?.let{val m=((it-16)*60/scale).roundToInt().coerceIn(0,1439);onNew(LocalTime.of(m/60,m%60))}
         drag=null;empty=null
      }){change,d->change.consume();dy+=d.y/dp}
   }){
     Canvas(Modifier.matchParentSize()){
        val line=(16+minute*scale/60-y0)*dp
        val center=(gutter-3)*dp/2
        for(h in 0..24){
           val y=(16+h*scale-y0)*dp
           if(y< -scale*dp||y>size.height+16*dp)continue
           drawLine(div,Offset(gutter*dp,y),Offset(size.width,y),.6f*dp)
           if(scale>100)drawLine(div.copy(alpha=.45f),Offset(gutter*dp,y+scale*dp/2),Offset(size.width,y+scale*dp/2),.5f*dp)
           if(y<text*dp*.6f||y>size.height-text*dp*.6f||today&&abs(line-y)<text*dp*2.1f)continue
           ruler.color=dim.toArgb();ruler.isFakeBoldText=false
           drawContext.canvas.nativeCanvas.drawText(if(h==24&&!p.h12)"24:00" else LocalTime.of(h%24,0).show(p),center,y-(ruler.ascent()+ruler.descent())/2,ruler)
        }
        for(t in tiles){
           val c=t.s.e.hue(p,night).copy(alpha=if(t.s.b<=now).48f else 1f)
           val x=(gutter+(t.lane+.5f)*16/lanes)*dp
           val w=min(5f,13f/lanes)*dp
           val y=(t.top-y0)*dp
           val bottom=(t.bottom-y0)*dp
           val middle=(t.y+t.h/2-y0)*dp
           if(min(y,middle)>size.height||max(bottom,middle)<0)continue
           drawRoundRect(c,Offset(x-w/2,y),Size(w,bottom-y),CornerRadius(w/2))
           val anchor=middle.coerceIn(y,bottom)
           if(abs(anchor-middle)>dp||lanes>1){
              val path=Path().apply{moveTo(x,anchor);cubicTo(x+7*dp,anchor,(left-7)*dp,middle,left*dp,middle)}
              drawPath(path,c.copy(alpha=.6f),style=androidx.compose.ui.graphics.drawscope.Stroke(dp))
           }
        }
        if(today){
           drawLine(red,Offset((gutter-6)*dp,line),Offset(size.width,line),1.7f*dp)
           drawCircle(red,3.6f*dp,Offset((gutter+8)*dp,line))
           val tag=text*dp*1.87f
           drawRoundRect(red,Offset(2*dp,line-tag/2),Size((gutter-6)*dp,tag),CornerRadius(5*dp))
           ruler.isFakeBoldText=true;ruler.color=if(night)android.graphics.Color.BLACK else android.graphics.Color.WHITE
           drawContext.canvas.nativeCanvas.drawText(now.toLocalTime().show(p),center,line-(ruler.ascent()+ruler.descent())/2,ruler)
        }
     }
     visible.forEach{t->key(t.s.key){
       val s=t.s;val live=s.live(now);val past=s.b<=now;val color=s.e.hue(p,night)
       val fill=lerp(bg,color,when{live->if(night).29f else .18f;past->.052f;else->if(night).125f else .088f})
       val fg=if(past)lerp(cs.onSurface,bg,.4f)else cs.onSurface
       val sub=if(live)color else dim
       val tall=t.h>=60*fs;val shape=RoundedCornerShape(8.dp)
       val time=min(12f,((width-left-32)/(fs*(if(p.h12)11.7f else 8.5f))).coerceAtLeast(7f)).toInt()
       // Keep long cards at their real height. Position the text in the visible portion.
       val inset=(- (t.y-y0)).coerceIn(0f,max(0f,t.h-minH))
       val below=(t.y+t.h-y0-height).coerceIn(0f,max(0f,t.h-inset-minH))
       Box(Modifier.offset(y=(t.y-y0).dp).fillMaxWidth()
         .wrapContentHeight(Alignment.Top,unbounded=true).height(t.h.dp).padding(start=left.dp,end=12.dp)
         .clip(shape).background(fill).then(if(live)Modifier.border(1.dp,color,shape)else Modifier)
         .clickable{open(s)}.padding(start=10.dp,end=10.dp,top=inset.dp,bottom=below.dp),contentAlignment=Alignment.CenterStart){
          if(tall||stacked)Column(verticalArrangement=Arrangement.spacedBy(2.dp)){
             Line(s.e.displayTitle,n=if(tall)16 else 14,c=fg,bold=live)
             Row(verticalAlignment=Alignment.CenterVertically){
                Line(s.range(p),n=time,c=sub)
                if(!stacked&&s.e.location.isNotBlank())Line("  ·  "+s.e.location,Modifier.weight(1f),12,sub)
             }
             if(stacked&&t.h>78*fs&&s.e.location.isNotBlank())Line(s.e.location,n=12,c=sub)
          }else Row(verticalAlignment=Alignment.CenterVertically){
             Line(s.range(p),n=time,c=sub);Spacer(Modifier.width(10.dp));Line(s.e.displayTitle,Modifier.weight(1f),14,fg,live)
          }
          if(tall)Box(Modifier.align(Alignment.BottomEnd).padding(bottom=7.dp).size(16.dp,2.dp).background(color.copy(alpha=.48f),CircleShape))
       }
     }}
   }
   drag?.let{s->
      val delta=(dy*60/scale).roundToLong()
      val a=if(resize)s.a else s.a.plusMinutes(delta)
      Line((if(resize)"结束  " else "移动  ")+a.toLocalTime().show(p)+"–"+s.b.plusMinutes(delta).toLocalTime().show(p),
        Modifier.align(Alignment.TopCenter).background(cs.inverseSurface,RoundedCornerShape(9.dp)).padding(12.dp),14,cs.inverseOnSurface)
   }
 }
}
