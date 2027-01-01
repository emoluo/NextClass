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
import androidx.compose.foundation.relocation.BringIntoViewRequester
import dev.nextclass.app.ai.*
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import android.view.WindowManager.LayoutParams.FLAG_SECURE

@Composable internal fun AssistantSettings(ai:Assistant,preferences:Boolean,navigate:(Int)->Unit) {
    val c=ai.options
    var address by remember(c){mutableStateOf(c.base)}
    val base=address.trim().trimEnd('/')
    var model by remember(c){mutableStateOf(c.model)}
    var choice by remember(c){mutableIntStateOf(when(c.model){FLASH->0;PRO->1;else->2})}
    var typed by remember{mutableStateOf("")}
    var revealed by remember{mutableStateOf(false)}
    var enable by remember(c){mutableStateOf(c.enabled)}
    var titles by remember(c){mutableStateOf(c.titles)}
    var prompt by remember{mutableIntStateOf(0)}
    var warning by remember{mutableStateOf("")}
    val values=remember(c.habits){c.habits.values.toMutableStateList()}
    val view=LocalView.current
    val focus=LocalFocusManager.current
    val chosen=if(choice==0)FLASH else if(choice==1)PRO else model.trim()
    val key=typed.trim()
    val dirty=base!=c.base||key.isNotEmpty()||enable!=c.enabled||titles!=c.titles||chosen!=c.model
    DisposableEffect(view,preferences){
        val w=(view.context as? android.app.Activity)?.window
        val add=!preferences&&w!=null&&w.attributes.flags and FLAG_SECURE==0
        if(add)w?.addFlags(FLAG_SECURE)
        onDispose { if(add)w?.clearFlags(FLAG_SECURE) }
    }
    fun close(){focus.clearFocus();navigate(0)}
    fun save(){
        focus.clearFocus();warning=""
        if(preferences) {
            val h=runCatching{Habits(values.map{it.trim()}).validate()}.getOrNull()
            if(h==null){warning="请检查时刻、时间段和分钟数，起止不能相同。";return}
            ai.save(c.copy(habits=h),null){close()}
        }else{
            if(runCatching{endpoint(base)}.isFailure){warning="请输入 HTTPS 基础地址，不含参数或 /chat/completions。";return}
            if(c.hasKey&&base!=c.base&&key.isEmpty()){warning="更换地址需要重新输入密钥，或先清除旧密钥。";return}
            if(!modelName(chosen)){warning="请检查模型名称。";return}
            if(key.isNotEmpty()&&!validKey(key)){warning="密钥格式无效，请检查后重试。";return}
            if(enable&&key.isEmpty()&&!c.hasKey){warning="请先输入 API Key。";return}
            if(enable&&(!c.enabled||c.base!=base)&&prompt!=1){prompt=1;return}
            prompt=0
            ai.save(c.copy(enabled=enable,base=base,model=chosen,titles=titles),key.ifBlank{null}){
                typed="";revealed=false
                focus.clearFocus()
            }
        }
    }
    BackHandler{close()}
    Surface(Modifier.fillMaxSize(),color=cs.background){
        Column(Modifier.fillMaxSize().appSafe()){
            Row(Modifier.fillMaxWidth().padding(horizontal=6.dp),verticalAlignment=Alignment.CenterVertically){
                Tool(R.drawable.ic_back,"返回",::close)
                Line(if(preferences)"规划偏好" else "AI 助手",Modifier.weight(1f),18,bold=true)
                TextButton({save()},enabled=!ai.busy){Text("保存")}
            }
            HorizontalDivider(thickness=.5.dp)
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())
                .padding(start=18.dp,end=18.dp,top=10.dp,bottom=44.dp),verticalArrangement=Arrangement.spacedBy(10.dp)){
                if(warning.isNotBlank()) Text(warning,color=cs.error)
                if(ai.error.isNotBlank())Text(ai.error,color=cs.error)
                if(ai.info.isNotBlank())Text(ai.info,color=cs.primary)
                if(ai.busy)Row(verticalAlignment=Alignment.CenterVertically){
                    Text(ai.status,Modifier.weight(1f),fontSize=14.sp)
                    if(ai.canStop)TextButton(ai::stop){Text("停止")}
                }
                if(preferences){
                    Text("留空即关闭。时刻用 07:30，时段用 12:00-13:00，多个时段以逗号分隔。支持跨午夜。",color=muted,fontSize=13.sp)
                    for(hard in listOf(true,false)){
                        Line(if(hard)"硬性限制 · 冲突时不能提交" else "普通偏好 · 尽量满足",n=14,c=cs.primary,bold=true)
                        for((i,t) in Habits.labels.withIndex())if((i in Habits.hard)==hard){
                            Field(t,values[i],num=i in 4..6){values[i]=it.take(144)}
                        }
                    }
                    TextButton({values.indices.forEach{values[it]=""}}){Text("清空限制与偏好")}
                }else{
                    SettingsToggle("启用 AI 服务",enable){enable=it}
                    Text("默认关闭。使用支持流式响应和工具调用的接口，按账户用量计费。日历可独立离线使用。",fontSize=13.sp,color=muted)
                    Field("Base URL",address){address=it.take(300)}
                    Text("例 https://api.openai.com/v1 · 仅使用可信地址。密钥和请求将发给此服务。",fontSize=13.sp,color=muted)
                    OutlinedTextField(typed,{typed=it.take(300)},Modifier.fillMaxWidth().keepVisible(),
                        singleLine=true,label={Text("API Key")},placeholder={Text(if(c.hasKey)"已加密保存 · 留空保留" else "输入你的密钥")},
                        visualTransformation=if(revealed)VisualTransformation.None else PasswordVisualTransformation(),
                        keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Password,autoCorrectEnabled=false),
                        trailingIcon={TextButton({revealed=!revealed}){Text(if(revealed)"隐藏" else "显示")}},
                        shape=RoundedCornerShape(10.dp))
                    Line("模型",bold=true)
                    Options(listOf("Flash","V4 Pro","自定义"),choice){choice=it}
                    if(choice==2)Field("模型名称",model){model=it.take(80)}else Line(chosen,n=13,c=muted)
                    Row(Modifier.horizontalScroll(rememberScrollState()),verticalAlignment=Alignment.CenterVertically){
                        OutlinedButton({ai.test()},enabled=!ai.busy&&ai.ready&&!dirty,shape=RoundedCornerShape(10.dp)){Text("测试连接")}
                        TextButton({prompt=2},enabled=c.hasKey&&!ai.busy){Text("清除密钥",color=cs.error)}
                    }
                    Text(if(dirty||!ai.ready)"保存并启用后可测试。测试只发送一句短消息，可能计费。" else "测试不附带日历数据，可能产生少量费用。",fontSize=13.sp,color=muted)
                    HorizontalDivider()
                    SettingsToggle("允许查询日程标题",titles){titles=it}
                    Text("发送范围",fontWeight=FontWeight.SemiBold,fontSize=15.sp)
                    Text(scopeNote,color=muted,fontSize=13.sp)
                    Text("对话保存在本机，最多 12 组，每组 32 条。应用备份不含 AI 设置、密钥或对话。",color=muted,fontSize=13.sp)
                    TextButton({prompt=3},enabled=!ai.busy){Text("清除全部对话",color=cs.error)}
                }
                Button({save()},enabled=!ai.busy,modifier=Modifier.fillMaxWidth(),shape=RoundedCornerShape(10.dp)){Text("保存设置")}
            }
        }
    }
    when(prompt){
        1->Confirm("启用 AI 助手？",scopeNote+"\n\n请确认接收密钥、历史上下文及日程数据的地址为 $base，费用由你的 API 账户承担。","同意并开启",{prompt=0}){save()}
        2->Confirm("清除密钥？","会关闭助手并移除本机密钥。日历和对话保留。","清除",{prompt=0}){
            prompt=0;typed="";revealed=false;enable=false;ai.save(c.copy(enabled=false),"")
        }
        3->Confirm("清除全部对话？","本机历史和待确认草案将被移除。已保存的日历不变。","清除",{prompt=0}){prompt=0;ai.clearHistory()}
    }
}
private const val scopeNote="发送当前消息、近期上下文、未提交方案、设备时间和选定日期。按需附带规划偏好、范围内的起止时间、重复与任务状态、统计和可选标题。询问下一节课可跨日期查一节。查询不附带已有备注或地点。请勿在对话中输入密钥或隐私信息。"
@Composable private fun SettingsToggle(label:String,on:Boolean,set:(Boolean)->Unit){
    Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){
        Text(label,Modifier.weight(1f),fontWeight=FontWeight.Medium);Switch(on,set)
    }
}
