package org.libtorrent4j
import java.io.*
enum class Priority { IGNORE, LOW, DEFAULT, TOP_PRIORITY }
class SettingsPack { fun connectionsLimit(i:Int){}; fun setBoolean(a:Int,b:Boolean){}; fun setString(a:Int,b:String){}; fun setInteger(a:Int,b:Int){} }
class SessionParams(s: SettingsPack)
class AnnounceEntry(u: String)
data class Sha1Hash(val h: String) { fun toHex()=h; companion object { fun parseHex(s:String)=Sha1Hash(s.lowercase()) } }
object TorrentFlags { val SEQUENTIAL_DOWNLOAD = org.libtorrent4j.swig.torrent_flags_t() }
class FileStorage(val t: World.T) { fun numFiles()=t.files.size; fun fileSize(i:Int)=t.files[i].second; fun fileOffset(i:Int)=t.files.take(i).sumOf{it.second}; fun filePath(i:Int)="pack/"+t.files[i].first; fun fileName(i:Int)=t.files[i].first }
class TorrentInfo(val t: World.T) { fun files()=FileStorage(t); fun pieceLength()=t.pl; fun numPieces()=t.n; fun infoHash()=Sha1Hash(t.hash); companion object { fun bdecode(b:ByteArray): TorrentInfo = throw IOException() } }
class TorrentStatus(val h: TorrentHandle) { fun hasMetadata()=System.currentTimeMillis()-h.born>h.t.metaMs; fun numPeers()=5; fun downloadPayloadRate()=1000; fun totalDone()=h.have.cardinality().toLong()*h.t.pl; fun totalRedundantBytes()=0L; fun totalFailedBytes()=0L }
/** Nagemaakte torrentwereld: [msPerPiece] = snelheid. Inhoud van byte p = (p*31+7) mod 251. */
object World { class T(val hash:String,val pl:Int,val files:List<Pair<String,Long>>,@Volatile var ms:Long,val metaMs:Long=50){ val total=files.sumOf{it.second}; val n=((total+pl-1)/pl).toInt(); /** Stukken die niemand heeft: komen nooit binnen. */ val nooit=java.util.concurrent.ConcurrentHashMap.newKeySet<Int>() }
  val all=HashMap<String,T>(); fun byteAt(p:Long)=((p*31+7)%251).toByte(); val live=java.util.concurrent.CopyOnWriteArrayList<TorrentHandle>() ; @Volatile var removeMs=300L; val violations=java.util.concurrent.CopyOnWriteArrayList<String>() }
class TorrentHandle(val t: World.T, val dir: File) { val born=System.currentTimeMillis(); val have=java.util.BitSet(); val prio=Array(t.n){Priority.LOW}; val dl=HashMap<Int,Long>(); @Volatile var valid=true; val order=ArrayList<Int>()
  private fun chk(w:String){ if(!valid){ World.violations+=w; throw RuntimeException("invalid torrent handle: $w") } }
  val isValid get()=valid
  fun infoHash()=Sha1Hash(t.hash); fun status()=TorrentStatus(this).also{chk("status")}; fun torrentFile()=TorrentInfo(t); fun addTracker(a:AnnounceEntry){}; fun prioritizeFiles(p:Array<Priority>){}
  @Synchronized fun prioritizePieces(p:Array<Priority>){ p.copyInto(prio) }; fun unsetFlags(f:Any){}; fun resume(){ if(!run){run=true; Thread{work()}.apply{isDaemon=true;start()}} }
  private var run=false
  @Synchronized fun havePiece(i:Int):Boolean{ chk("havePiece"); return have.get(i) }
  @Synchronized fun piecePriority(i:Int,p:Priority){ chk("piecePriority"); prio[i]=p }
  @Synchronized fun setPieceDeadline(i:Int,ms:Int){ chk("deadline"); dl[i]=System.currentTimeMillis()+ms; prio[i]=Priority.TOP_PRIORITY }
  @Synchronized fun clearPieceDeadlines(){ chk("clear"); dl.clear() }
  private fun work(){ while(valid){ val p=synchronized(this){ dl.filter{!have.get(it.key)&&it.key !in t.nooit}.minByOrNull{it.value}?.key ?: (0 until t.n).filter{!have.get(it)&&it !in t.nooit&&prio[it]!=Priority.IGNORE}.maxWithOrNull(compareBy<Int>({prio[it].ordinal},{-it})) }
      if(p==null){Thread.sleep(20);continue}; Thread.sleep(t.ms); if(!valid)return; write(p); synchronized(this){have.set(p);order+=p} } }
  private fun write(p:Int){ val a=p.toLong()*t.pl; val b=minOf(a+t.pl,t.total); var o=0L; for((n,s) in t.files){ val x=maxOf(a,o); val y=minOf(b,o+s); if(x<y){ val f=File(dir,"pack/$n"); f.parentFile.mkdirs(); RandomAccessFile(f,"rw").use{ r-> r.seek(x-o); r.write(ByteArray((y-x).toInt()){World.byteAt(x+it)}) } }; o+=s } } }
class SessionManager(b:Boolean){ private val m=java.util.concurrent.ConcurrentHashMap<String,TorrentHandle>(); fun start(p:SessionParams){}; fun dhtNodes()=42L
  fun find(h:Sha1Hash)=m[h.h]; fun download(ti:TorrentInfo,d:File)=add(ti.t.hash,d); fun download(mag:String,d:File,f:org.libtorrent4j.swig.torrent_flags_t)=add(mag.substringAfter("btih:").substringBefore("&").lowercase(),d)
  private fun add(h:String,d:File){ if(m[h]==null) World.all[h]?.let{ val x=TorrentHandle(it,d); m[h]=x; World.live+=x } }
  fun remove(h:TorrentHandle){ Thread{ Thread.sleep(World.removeMs); h.valid=false; m.remove(h.t.hash,h); World.live.remove(h) }.start() } }
