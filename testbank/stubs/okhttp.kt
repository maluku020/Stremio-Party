package okhttp3
import java.io.IOException
import java.net.URI
import java.util.concurrent.*
class MediaType { companion object { fun String.toMediaType() = MediaType() } }
class RequestBody(val s: String) { companion object { fun String.toRequestBody(m: MediaType? = null) = RequestBody(this) } }
class Request(val url: String, val body: RequestBody?) { class Builder { var u=""; var b: RequestBody?=null
  fun url(s: String)=apply{u=s}; fun header(a: String,c: String)=this; fun post(x: RequestBody)=apply{b=x}; fun build()=Request(u,b) } }
class ResponseBody(val b: ByteArray) { fun string()=String(b); fun bytes()=b }
class Response(val code: Int, val body: ResponseBody?) : java.io.Closeable { val isSuccessful get()=code in 200..299; override fun close() {} }
interface Call { fun execute(): Response; fun enqueue(c: Callback); fun cancel() }
interface Callback { fun onFailure(call: Call, e: IOException); fun onResponse(call: Call, response: Response) }
interface WebSocket { fun send(t: String): Boolean; fun close(c: Int, r: String?): Boolean }
abstract class WebSocketListener { open fun onOpen(webSocket: WebSocket, response: Response){}; open fun onMessage(webSocket: WebSocket, text: String){}
  open fun onClosed(webSocket: WebSocket, code: Int, reason: String){}; open fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?){} }
/** Nagemaakte antwoorden voor http; websockets gaan echt over het net (localhost). */
object Fake { @Volatile var http: (Request)->Response = { throw IOException("geen internet") } }
class OkHttpClient { class Builder { fun connectTimeout(a: Long,b: TimeUnit)=this; fun readTimeout(a: Long,b: TimeUnit)=this; fun pingInterval(a: Long,b: TimeUnit)=this
  fun callTimeout(a: Long,b: TimeUnit)=this; fun followRedirects(b: Boolean)=this; fun build()=OkHttpClient() }
  fun newBuilder()=Builder()
  fun newCall(r: Request)=object: Call { override fun execute()=Fake.http(r); override fun cancel(){}
    override fun enqueue(c: Callback){ val me=this; Thread{ try{ c.onResponse(me, Fake.http(r)) }catch(e: IOException){ c.onFailure(me,e) } }.start() } }
  fun newWebSocket(r: Request, l: WebSocketListener): WebSocket { val ex=Executors.newSingleThreadExecutor{Thread(it).apply{isDaemon=true}}
    val w=object: WebSocket { @Volatile var j: java.net.http.WebSocket?=null
      override fun send(t: String): Boolean { ex.execute{ runCatching{ j?.sendText(t,true)?.get(3,TimeUnit.SECONDS)} }; return true }
      override fun close(c: Int, r: String?): Boolean { ex.execute{ runCatching{ j?.sendClose(1000,"") } }; return true } }
    val cl=java.net.http.HttpClient.newBuilder().proxy(java.net.http.HttpClient.Builder.NO_PROXY).build()
    cl.newWebSocketBuilder().buildAsync(URI(r.url), object: java.net.http.WebSocket.Listener { val sb=StringBuilder()
      override fun onOpen(s: java.net.http.WebSocket){ w.j=s; l.onOpen(w,Response(101,null)); s.request(1) }
      override fun onText(s: java.net.http.WebSocket, d: CharSequence, last: Boolean): CompletionStage<*>? { sb.append(d); if(last){ l.onMessage(w,sb.toString()); sb.setLength(0) }; s.request(1); return null }
      override fun onClose(s: java.net.http.WebSocket, c: Int, r: String): CompletionStage<*>? { l.onClosed(w,c,r); return null }
      override fun onError(s: java.net.http.WebSocket, e: Throwable){ l.onFailure(w,e,null) } }).whenComplete{ _,e -> if(e!=null) l.onFailure(w,e,null) }
    return w } }
