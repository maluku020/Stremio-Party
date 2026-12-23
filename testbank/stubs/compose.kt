package androidx.compose.runtime
import kotlin.reflect.KProperty
class MutableState<T>(@Volatile var value: T)
fun <T> mutableStateOf(v: T) = MutableState(v)
operator fun <T> MutableState<T>.getValue(t: Any?, p: KProperty<*>): T = value
operator fun <T> MutableState<T>.setValue(t: Any?, p: KProperty<*>, v: T) { value = v }
fun <T> mutableStateListOf(vararg e: T): MutableList<T> = java.util.concurrent.CopyOnWriteArrayList(e.toList())
