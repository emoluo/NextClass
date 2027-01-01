package dev.nextclass.app

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import dev.nextclass.app.data.TimetableJson
import dev.nextclass.app.data.*
import dev.nextclass.app.domain.*
import dev.nextclass.app.data.SemesterPreset
import dev.nextclass.app.domain.Course
import dev.nextclass.app.domain.Semester
import dev.nextclass.app.domain.Timetable
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.nio.ByteBuffer
import java.nio.charset.CodingErrorAction

data class NextClassState(
    val book: Book = Book(),
    val loading: Boolean = true,
    val busy: Boolean = false,
    val storageReady: Boolean = false,
    val error: String? = null,
)

class NextClassViewModel(application: Application) : AndroidViewModel(application) {
    private val repository = AgendaStore(application)
    private val writeMutex = Mutex()
    private val mutableState = MutableStateFlow(NextClassState())
    val state: StateFlow<NextClassState> = mutableState.asStateFlow()

    internal val assistant = dev.nextclass.app.ai.Assistant(viewModelScope,
        dev.nextclass.app.ai.Vault(application),{state.value.book},{edit->change(transform=edit)})
    override fun onCleared(){ assistant.stop();super.onCleared() }

    init { reload() }

    fun reload() {
        viewModelScope.launch {
            writeMutex.withLock {
                mutableState.value = mutableState.value.copy(loading = true, error = null)
                try {
                    val loaded = withContext(Dispatchers.IO) { repository.load() }
                    mutableState.value = NextClassState(book = loaded, loading = false, storageReady = true)
                } catch (error: Exception) {
                    if (error is CancellationException) throw error
                    mutableState.value = mutableState.value.copy(
                        loading = false, storageReady = false, error = message(error, "课表读取失败。"),
                    )
                }
            }
        }
    }

    fun dismissError() { mutableState.value = mutableState.value.copy(error = null) }

    suspend fun semester(value:Semester)=change{it.copy(table=it.table.copy(semester=value))}
    suspend fun course(c:Course,w:Set<Int>,a:List<Int>?)=change{b->
        b.copy(table=b.table.copy(courses=b.table.courses.filterNot{it.id==c.id}+c),
            weeks=if(w.isEmpty())b.weeks-c.id else b.weeks+(c.id to w),
            alarms=if(a==null)b.alarms-c.id else b.alarms+(c.id to a))
    }
    suspend fun preset()=fileOperation{withContext(Dispatchers.IO){Incoming(Book(SemesterPreset.load(getApplication())),Kind.LEGACY)}}
    suspend fun previous()=fileOperation{withContext(Dispatchers.IO){Incoming(repository.prior(),Kind.BACKUP)}}

    suspend fun change(
        allowRecovery: Boolean = false,
        transform: (Book) -> Book,
    ): Boolean = writeMutex.withLock {
        if (!mutableState.value.storageReady && !allowRecovery) {
            mutableState.value = mutableState.value.copy(error = "请先重新读取课表，或导入备份恢复数据。")
            return@withLock false
        }
        // Rotation can cancel the editor's coroutine. Once a local write begins,
        // finish both the atomic file and the ViewModel update as one operation.
        withContext(NonCancellable) {
            mutableState.value = mutableState.value.copy(busy = true, error = null)
            try {
                val old=mutableState.value
                val next = withContext(Dispatchers.IO) {
                    transform(old.book).also{repository.save(it,old.book.takeIf{old.storageReady})}
                }
                mutableState.value = mutableState.value.copy(book = next, storageReady = true, error = null)
                Reminders.request(getApplication())
                true
            } catch (error: Exception) {
                if (error is CancellationException) throw error
                mutableState.value = mutableState.value.copy(error = message(error, "保存失败，请重试。"))
                false
            } finally {
                mutableState.value = mutableState.value.copy(busy = false)
            }
        }
    }

    suspend fun read(uri:Uri?,text:String?=null):Incoming?=fileOperation{
        withContext(Dispatchers.IO){
            val data=if(uri==null)text.orEmpty() else {
                require(uri.scheme=="content"){"请从系统文件选择器打开"}
                getApplication<Application>().contentResolver.openInputStream(uri)?.use{it.readTextChecked()}?:error("无法读取文件")
            }
            AgendaJson.decode(data)
        }
    }
    suspend fun export(uri:Uri,format:String):Boolean=fileOperation{
        check(mutableState.value.storageReady)
        val b=mutableState.value.book
        withContext(Dispatchers.IO){
            val text=when(format){"ics"->Ics.write(b);"v1"->TimetableJson.encode(b.table);else->AgendaJson.encode(b)}
            getApplication<Application>().contentResolver.openOutputStream(uri,"wt")?.use{it.write(text.toByteArray());it.flush()}?:error("不能写入该文件")
        };true
    }?:false

    private suspend fun <T> fileOperation(operation: suspend () -> T): T? = writeMutex.withLock {
        mutableState.value = mutableState.value.copy(busy = true, error = null)
        try {
            operation()
        } catch (error: Exception) {
            if (error is CancellationException) throw error
            mutableState.value = mutableState.value.copy(error = message(error, "文件操作失败。"))
            null
        } finally {
            mutableState.value = mutableState.value.copy(busy = false)
        }
    }

    private fun message(error: Exception, fallback: String): String =
        if(error is SecurityException)"未获文件权限，请从设置里的系统选择器重新选择。" else error.message?.takeIf { it.isNotBlank() }?.take(400) ?: fallback
}
