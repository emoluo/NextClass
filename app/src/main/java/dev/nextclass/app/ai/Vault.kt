package dev.nextclass.app.ai

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties.*
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import org.json.*

internal data class OptionsAI(val enabled:Boolean=false,val model:String=FLASH,
    val titles:Boolean=true,val habits:Habits=Habits(),val hasKey:Boolean=false,val base:String=DEFAULT_BASE)

internal interface LocalAI {
    fun load():OptionsAI
    fun save(o:OptionsAI,newKey:String?)
    fun key():String
    fun history():List<Conversation>
    fun history(items:List<Conversation>)
}

internal class Vault(ctx:Context):LocalAI {
    private val prefs by lazy {ctx.applicationContext.getSharedPreferences("assistant-v3",Context.MODE_PRIVATE)}
    private fun secret(create:Boolean,slot:String):SecretKey {
        val alias="dev.nextclass.app.ai.$slot"
        val ks=KeyStore.getInstance("AndroidKeyStore").apply{load(null)}
        (ks.getKey(alias,null) as? SecretKey)?.let{return it}
        ensure(create,"加密密钥不可用，请清除对应数据后重新配置。")
        return KeyGenerator.getInstance(KEY_ALGORITHM_AES,"AndroidKeyStore").apply{
            init(KeyGenParameterSpec.Builder(alias,PURPOSE_ENCRYPT or PURPOSE_DECRYPT)
                .setBlockModes(BLOCK_MODE_GCM).setEncryptionPaddings(ENCRYPTION_PADDING_NONE)
                .setRandomizedEncryptionRequired(true).setKeySize(256).build())
        }.generateKey()
    }
    private fun seal(name:String,value:String):String {
        val c=Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.ENCRYPT_MODE,secret(true,name))
        c.updateAAD(name.toByteArray())
        require(c.iv.size==12)
        return Base64.encodeToString(c.iv+c.doFinal(value.toByteArray()),Base64.NO_WRAP)
    }
    private fun read(name:String):String? {
        val bytes=Base64.decode(prefs.getString(name,null)?:return null,Base64.NO_WRAP)
        val c=Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.DECRYPT_MODE,secret(false,name),GCMParameterSpec(128,bytes,0,12))
        c.updateAAD(name.toByteArray())
        return String(c.doFinal(bytes,12,bytes.size-12),Charsets.UTF_8)
    }
    override fun key()=read("access")?:throw Notice("请先保存 API Key。")
    override fun load():OptionsAI {
        val habits=JSONArray(prefs.getString("rules","[]")!!)
        return OptionsAI(prefs.getBoolean("enabled",false),prefs.getString("model",FLASH)!!,
            prefs.getBoolean("titles",true),Habits(List(10){habits.optString(it,"")}).validate(),prefs.contains("access"),prefs.getString("base",DEFAULT_BASE)!!)
    }
    override fun save(o:OptionsAI,newKey:String?){
        val ed=prefs.edit()
        endpoint(o.base)
        ensure(newKey!=null || !prefs.contains("access") || o.base==prefs.getString("base",DEFAULT_BASE),
            "更换地址需要重新输入密钥。")
        ed.putString("base",o.base)
        if(newKey!=null) {
            if(newKey.isEmpty())ed.remove("access") else {
                ensure(validKey(newKey),"请检查 API Key 格式。")
                ed.putString("access",seal("access",newKey))
            }
        }
        ensure(ed.putBoolean("enabled",o.enabled&&newKey!="").putString("model",o.model)
            .putBoolean("titles",o.titles).putString("rules",JSONArray(o.habits.validate().values).toString())
            .commit(),"未能保存设置，请检查本机存储。")
    }
    override fun history():List<Conversation>{
        val data=JSONArray(read("history")?:return emptyList())
        return List(data.length()){i->
            val o=data.getJSONObject(i)
            val lines=o.getJSONArray("lines")
            Conversation(o.getString("id"),List(lines.length()){k->
                val item=lines.getJSONObject(k)
                ChatLine(item.getString("role"),item.getString("content"))
            })
        }
    }
    override fun history(items:List<Conversation>){
        val ed=prefs.edit()
        if(items.isEmpty())ed.remove("history") else {
            val a=JSONArray()
            items.forEach{c->a.put(JSONObject().put("id",c.id).put("lines",JSONArray(c.lines.map{message(it.role,it.content)})))}
            ed.putString("history",seal("history",a.toString()))
        }
        ensure(ed.commit(),"对话记录未能保存。")
    }
}
