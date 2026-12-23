import com.maluku.luku.data.*
import com.maluku.luku.party.*
import com.maluku.luku.player.StreamServer
import com.maluku.luku.torrent.*
import kotlinx.coroutines.*
import okhttp3.*
import org.json.*
import org.libtorrent4j.World
import java.io.*
var bad=0; fun ok(n:String,c:Boolean,x:Any?=""){ if(!c)bad++; println((if(c)"  ✅ " else "  ❌ ")+n+(if(c)"" else "   -> $x")) }
fun until(ms:Long,f:()->Boolean):Boolean{ val e=System.currentTimeMillis()+ms; while(System.currentTimeMillis()<e){ if(runCatching(f).getOrDefault(false))return true; Thread.sleep(20)}; return false }
fun <T> ui(f:()->T):T{ var r:Any?=null; javax.swing.SwingUtilities.invokeAndWait{r=f()}; @Suppress("UNCHECKED_CAST") return r as T }
val D=System.getProperty("repo")+"/party-server/server.js"
val PORT=java.net.ServerSocket(0).use{it.localPort} // elke keer een vrije poort: een achtergebleven server van een vorige test telt dan niet mee
val procs=java.util.concurrent.CopyOnWriteArrayList<Process>()
fun up()=runCatching{ java.net.Socket("127.0.0.1",PORT).close(); true }.getOrDefault(false)
fun server():Process{ check(!up()){"poort $PORT is nog bezet"}
  val p=ProcessBuilder("node",D).also{it.environment()["PORT"]="$PORT";it.redirectErrorStream(true);it.redirectOutput(File(System.getProperty("java.io.tmpdir"),"party-server.log"))}.start(); procs+=p
  check(until(8000){up()}&&p.isAlive){"party-server start niet"}; return p }
fun st(n:Int=1,h:String="aa")=StreamItem("Torrentio","Torrentio 1080p","Film $n\n👤 50 💾 1.5 GB",null,h,0,List(8){"udp://tracker$it.example.org:1337/announce"},"f.mkv")
fun info(v:String)=PlayInfo("series","tt1",v,"Serie",null,"Serie · $v",listOf("tt1:1:1" to "a","tt1:1:2" to "b","tt1:1:3" to "c"))
fun partyTests(){ println("\n== PARTY (echte app-code tegen echte server)")
  class C(val n:String){ val p=Party().apply{serverUrl="ws://127.0.0.1:$PORT"}; val places=ArrayList<PartyPlace>(); val pb=ArrayList<String>(); init{ p.onPlace={places+=it}; p.onPlayback={a,t,x,_->pb+="$x $a ${t.toInt()}"} } }
  // Bericht dat je meteen na de storing stuurt mag niet kwijtraken (komt 1x bij jezelf terug); daarna moet elk nieuw bericht bij iedereen aankomen
  fun terug(k:String,l:List<C>):Boolean{ l.forEach{c->ui{c.p.sendChat("$k-${c.n}")}}
    ok("bericht tijdens storing raakt niet kwijt ($k)",until(45000){l.all{c->c.p.chat.count{it=="Jij: $k-${c.n}"}==1}},l.map{it.p.chat.toList()})
    for(n in 1..8){ l.forEach{c->ui{c.p.sendChat("$k$n-${c.n}")}}; if(until(2500){l.all{c->l.all{d->c.p.chat.any{it.endsWith("$k$n-${d.n}")}}}}) return l.all{it.p.members.size==l.size} }
    return false }
  var s=server(); val h=C("Host"); val g=C("Gast"); val g2=C("Gast2")
  ui{ h.p.create("Host","PAPA"); h.p.create("Host","PAPA"); h.p.create("Host","PAPA") }
  ok("3x tikken op Party maken: één party, geen fout",until(4000){h.p.code=="PAPA"}&&h.p.error==null,"${h.p.code} ${h.p.error}")
  ui{ g.p.join("papa","Gast"); g2.p.join("PA-PA","Gast2") }
  ok("2 gasten doen mee",until(4000){g.p.active&&g2.p.active&&h.p.members.size==3},h.p.members)
  ui{ h.p.sendChat(" hoi ") }; until(1500){g.p.chat.size==1&&h.p.chat.size==1}; Thread.sleep(200)
  ok("chat 1x bij zender als Jij",h.p.chat.toList()==listOf("Jij: hoi"),h.p.chat.toList()); ok("chat 1x bij ander",g.p.chat.toList()==listOf("Host: hoi"),g.p.chat.toList())
  val big=PartyPlace.Player(st().copy(title="x".repeat(900)),info("tt1:1:1"),listOf(st(1),st(2,"bb"),st(3,"cc"))); ui{ h.p.sendPlace(big) }
  ok("film openen komt aan (ook lange titel)",until(2000){(g.places.lastOrNull() as? PartyPlace.Player)?.race?.size==3},g.places)
  ui{ h.p.sendPlayback(false,100.0,"sync") }; ok("tijd komt aan",until(2000){g.pb.isNotEmpty()},g.pb)
  ui{ g.p.sendPlayback(true,130.0,"pause") }; ok("gast pauzeert bij host",until(2000){h.pb.lastOrNull()=="pause true 130"},h.pb)
  ui{ h.p.changeHostOnly(true) }; until(1500){g.p.hostOnly}; ui{ g.p.sendPlayback(false,999.0,"seek") }; Thread.sleep(300)
  ok("Alleen ik: gast kan niet spoelen",h.pb.none{"999" in it},h.pb)
  // server herstart
  s.destroy(); s.waitFor(); ok("storing gezien",until(3000){!h.p.connected&&!g.p.connected}); s=server()
  ok("na herstart: iedereen terug in dezelfde party",terug("een",listOf(h,g,g2)),listOf(h,g,g2).map{"${it.p.code} ${it.p.connected} ${it.p.members.size} ${it.p.error}"})
  ok("host is nog host, stand 'Alleen ik' blijft",h.p.amHost&&g.p.hostOnly,"${h.p.amHost} ${g.p.hostOnly}")
  val late=C("Laat"); ui{ late.p.join("PAPA","Laat") }; ok("laatkomer krijgt de film na herstart",until(3000){late.places.lastOrNull() is PartyPlace.Player},late.places)
  // host weg tijdens herstart
  ui{ h.p.changeHostOnly(false) }; Thread.sleep(300); ui{h.p.leave()}; Thread.sleep(200); s.destroy(); s.waitFor(); until(3000){!g.p.connected}; s=server()
  ok("herstart zonder oude host: gasten vinden elkaar",terug("twee",listOf(g,g2,late)),listOf(g,g2,late).map{"${it.p.code} ${it.p.connected} ${it.p.members.size} ${it.p.error}"})
  ok("precies één host",g.p.members.count{it.host}==1,g.p.members)
  val host=listOf(g,g2,late).first{it.p.amHost}; val o=listOf(g,g2,late).first{it!==host}; val oid=o.p.myId!!
  ui{ host.p.kick(oid,false) }; ok("eruit gezet: weg + melding",until(2000){!o.p.active&&o.p.notice?.contains("gezet")==true},"${o.p.active} ${o.p.notice}")
  Thread.sleep(1500); ok("komt niet vanzelf terug",!o.p.active); ui{ o.p.join("PAPA","Terug") }; ok("mag met code weer terug",until(3000){o.p.active},o.p.error)
  val x=C("X"); ui{ x.p.join("NOPE1","X") }; ok("foute code geeft melding",until(3000){x.p.error!=null}); ui{ x.p.join("PAPA","X") }; ok("daarna goede code werkt",until(4000){x.p.active},x.p.error)
  s.destroy() }
fun torrentTests()=runBlocking{ println("\n== TORRENT (echte motor-code, nagemaakte torrents)"); val MB=1024*1024
  World.all["aa"]=World.T("aa",MB,listOf("film.mkv" to 120L*MB),4); World.all["bb"]=World.T("bb",MB,listOf("b.mkv" to 60L*MB),30); World.all["cc"]=World.T("cc",MB,listOf("c.mkv" to 60L*MB),400)
  World.all["pp"]=World.T("pp",MB,(1..4).map{"ep$it.mkv" to 30L*MB+12345},4); World.all["dood"]=World.T("dood",MB,listOf("d.mkv" to 9L*MB),1,600000)
  val e=TorrentEngine(); fun rd(t:TorrentStream,p:Long,n:Int):Boolean{ val b=ByteArray(n); var g=0; while(g<n){ val k=t.read(p+g,b,g,n-g); if(k<0)return false; g+=k }; return b.indices.all{b[it]==World.byteAt(t.fileOffset+p+it)} }
  var t=e.open("aa",0,emptyList()){}; ok("begin lezen klopt",rd(t,0,3*MB)); ok("eind lezen klopt",rd(t,t.size-MB,MB)); ok("voorbij eind = -1",t.read(t.size,ByteArray(9),0,9)==-1)
  ok("spoelen klopt",rd(t,80L*MB+5,2*MB)); ok("terugspoelen klopt",rd(t,40L*MB+99,2*MB))
  World.all["aa"]!!.nooit+=118; val old=Thread{ runCatching{ t.read(118L*MB,ByteArray(10),0,10) } }.apply{start()}; Thread.sleep(200); val nieuw=Thread{ runCatching{ rd(t,60L*MB,1000) } }.apply{isDaemon=true;start()}; nieuw.join(2000); ok("spoelen wacht niet op een oude plek die nooit komt",!nieuw.isAlive); World.all["aa"]!!.nooit.clear()
  World.violations.clear(); val w=async(Dispatchers.IO){ World.all["aa"]!!.ms=5000; runCatching{ rd(t,100L*MB,100) }.exceptionOrNull()?.message }; delay(200); val s0=System.nanoTime(); e.stop(); val m=w.await(); ok("stoppen breekt wachten meteen af",(System.nanoTime()-s0)/1_000_000<500&&m=="Gestopt",m); World.all["aa"]!!.ms=4
  // zelfde bron meteen opnieuw
  t=e.open("aa",0,emptyList()){}; ok("zelfde bron meteen opnieuw starten",rd(t,0,MB))
  // seizoenspakket
  t=e.open("pp",1,emptyList()){}; ok("aflevering 2 uit pakket klopt",rd(t,0,4*MB)&&rd(t,t.size-MB,MB)); for(q in 4L until 30) rd(t,q*MB,MB); delay(1200)
  val hd=t.handle; val first=(t.fileOffset/MB).toInt(); val last=((t.fileOffset+t.size-1)/MB).toInt(); val extra=hd.order.filter{it<first||it>last}; ok("geen stukken van andere afleveringen",extra.isEmpty(),extra)
  t=e.open("pp",2,emptyList()){}; ok("volgende aflevering uit zelfde pakket",rd(t,0,2*MB))
  // race
  var (i,r)=e.openRace(listOf(Triple("cc",0,emptyList()),Triple("aa",0,emptyList()),Triple("AA",0,emptyList()),Triple("bb",0,emptyList()))){}; ok("snelste wint, dubbele torrent ok",i==1&&rd(r,0,2*MB),i); delay(2200); ok("verliezers gestopt",World.live.map{it.t.hash}==listOf("aa"),World.live.map{it.t.hash}); ok("film van winnaar nog goed",rd(r,50L*MB,MB))
  // race afbreken, daarna een van de bronnen los
  e.stop(); World.all["cc"]!!.ms=5000; World.all["bb"]!!.ms=5000; val rc=async(Dispatchers.IO){ runCatching{ e.openRace(listOf(Triple("cc",0,emptyList()),Triple("bb",0,emptyList()))){} }.exceptionOrNull()?.message }; delay(700); e.stop(); World.all["bb"]!!.ms=4
  t=e.open("bb",0,emptyList()){}; ok("race afbreken en daarna losse bron",rd(t,0,MB)); ok("race meldt gestopt",rc.await()=="Gestopt"); delay(2500); ok("late opruiming wist nieuwe film niet",t.file.exists()&&rd(t,10L*MB,MB),t.file.exists()); ok("alleen nieuwe film draait",World.live.map{it.t.hash}==listOf("bb"),World.live.map{it.t.hash})
  // weg tijdens zoeken
  e.stop(); val z=async(Dispatchers.IO){ runCatching{ e.open("dood",0,emptyList()){} }.exceptionOrNull()?.message }; delay(500); e.stop(); ok("weg tijdens Torrent zoeken stopt",withTimeoutOrNull(1500){z.await()}!=null); delay(500); ok("niets blijft draaien",World.live.isEmpty(),World.live.map{it.t.hash})
  ok("geen opdrachten aan weggehaalde torrents",World.violations.isEmpty(),World.violations.groupingBy{it}.eachCount())
  println("\n== FILM-SERVER VOOR VLC (desktop)"); t=e.open("aa",0,emptyList()){}; val u=java.net.URI(StreamServer.urlFor(t)).toURL()
  fun get(rg:String?):Pair<Int,ByteArray>{ val c=u.openConnection(java.net.Proxy.NO_PROXY) as java.net.HttpURLConnection; if(rg!=null)c.setRequestProperty("Range",rg); return c.responseCode to (runCatching{c.inputStream.readBytes()}.getOrDefault(ByteArray(0))) }
  get("bytes=1000-5000").let{(c,b)->ok("stukje film",c==206&&b.size==4001&&b[0]==World.byteAt(1000))}; get("bytes=-500").let{(c,b)->ok("laatste stukje",c==206&&b.size==500)}; ok("voorbij einde = 416",get("bytes=999999999-").first==416); StreamServer.urlFor(t); ok("oude link = 404",get("bytes=0-1").first==404); e.stop() }
fun dataTests()=runBlocking{ println("\n== BIBLIOTHEEK, ADD-ONS EN MODELLEN")
  val pr=Prefs(); pr.authKey=null; pr.guest=true; val repo=StremioRepo(pr); val put=java.util.concurrent.CopyOnWriteArrayList<JSONObject>(); var server=JSONArray(); var tor=true
  fun man(n:String,r:String)="""{"id":"$n","name":"$n","types":["movie","series"],"resources":["$r"],"catalogs":[]}"""
  Fake.http={ r-> fun j(s:String)=Response(200,ResponseBody(s.toByteArray()))
    when{ "datastoreGet" in r.url->j("""{"result":$server}"""); "datastorePut" in r.url->{ put+=JSONObject(r.body!!.s).getJSONArray("changes").getJSONObject(0); j("{}") }
    "cinemeta" in r.url->j(man("Cinemeta","meta")); "tor" in r.url&&r.url.endsWith("manifest.json")->if(tor)j(man("Torrentio","stream")) else throw IOException("traag"); "/stream/" in r.url->j("""{"streams":[{"name":"T\n4k","title":"A\n👤 1080 💾 720 MB","infoHash":"AB","sources":["tracker:udp://x","dht:z"]},{"name":"leeg"}]}"""); else->throw IOException("?") } }
  repo.addAddon("stremio://tor.example/manifest.json"); ok("add-on toevoegen",repo.addons.map{it.name}==listOf("Cinemeta","Torrentio")); tor=false; repo.refreshAddons(); ok("add-on blijft als hij even niet antwoordt",repo.addons.size==2,repo.addons.map{it.name})
  fun mis(u:String)=runCatching{ runBlocking{ repo.addAddon(u) } }.exceptionOrNull()?.message
  ok("onzin-link voor add-on: nette melding",mis("")=="dit is geen goede link"&&mis("hoi daar")=="dit is geen goede link"&&mis("https://x/stream/manifest.json")!=null,listOf(mis(""),mis("hoi daar"),mis("https://x/stream/manifest.json")))
  val ss=repo.streams("movie","tt9"); ok("bron goed gelezen",ss.size==1&&ss[0].quality=="4K"&&ss[0].seeders==1080&&ss[0].infoHash=="ab"&&ss[0].trackers==listOf("udp://x"),ss)
  fun q(n:String,t:String)=StreamItem("a",n,t,null,"h",null,emptyList(),null).quality
  ok("kwaliteit",q("x","Film.2160p.x265")=="4K"&&q("x","Film 1080p")=="1080p"&&q("x","💾 720 MB")==""&&q("x","Movie.1080p.720")=="1080p"&&q("x","DVDRip 576p")=="480p")
  val lib=Library(repo); lib.clear(); val f=PlayInfo("movie","tt9","tt9","Film",null,"Film"); lib.updateProgress(f,50_000,100_000,1000,false); ok("hervat film",lib.resumeFor("tt9","tt9")==50_000L&&lib.continueWatching().size==1)
  lib.updateProgress(f,95_000,100_000,0,false); ok("film uit = niet meer in Verder kijken",lib.continueWatching().isEmpty()&&lib.resumeFor("tt9","tt9")==0L)
  lib.updateProgress(info("tt1:1:1"),10_000,100_000,0,false); ok("andere aflevering begint op 0",lib.resumeFor("tt1","tt1:1:2")==0L); lib.updateProgress(info("tt1:1:1"),95_000,100_000,0,false); ok("na afloop staat volgende klaar",lib.get("tt1")?.videoId=="tt1:1:2"&&lib.continueWatching().size==1,lib.get("tt1"))
  // terugkijken van een oude aflevering tot het eind, dan door
  lib.updateProgress(info("tt1:1:3"),95_000,100_000,0,false); ok("laatste aflevering uit = weg uit Verder kijken",lib.continueWatching().none{it.id=="tt1"},lib.get("tt1"))
  lib.toggleLibrary(MetaPreview("tt1","series","Serie",null,null)); ok("in bibliotheek",lib.library().map{it.id}==listOf("tt1")); lib.toggleLibrary(MetaPreview("tt1","series","Serie",null,null)); ok("uit bibliotheek",lib.library().isEmpty())
  pr.authKey="k"; lib.updateProgress(f,30_000,100_000,0,false); val o=JSONObject(); server=JSONArray("""[{"_id":"tt9","type":"movie","name":"Film","_mtime":"2020-01-01T00:00:00.000Z","state":{"timeOffset":1,"duration":100000}},{"_id":"tt7","type":"movie","name":"Oud","removed":false,"temp":false,"_mtime":"2020-01-01T00:00:00Z","state":{}}]""")
  lib.refresh(); ok("oude server overschrijft nieuwe plek niet",lib.resumeFor("tt9","tt9")==30_000L); ok("server-item erbij",lib.library().any{it.id=="tt7"}); ok("nieuwere plek teruggestuurd",until(2000){put.any{it.optString("_id")=="tt9"}})
  lib.toggleLibrary(MetaPreview("tt7","movie","Oud",null,null)); val n=lib.library().size; lib.refresh(); ok("verwijderen blijft verwijderd na verversen",lib.library().size==n)
  val re=Library(repo); ok("na herstart app nog bewaard",re.resumeFor("tt9","tt9")==30_000L); lib.clear(); pr.logout()
  (1..8).map{ k-> launch(Dispatchers.IO){ repeat(60){ lib.updateProgress(f.copy(metaId="m$k",videoId="m$k"),it*1000L+1,100_000,1,false); lib.toggleLibrary(MetaPreview("m$k","movie","x",null,null)) } } }.joinAll(); ok("8 dingen tegelijk opslaan gaat goed",lib.items.value.size==8,lib.items.value.size) }
fun kapotTests(){ println("\n== KAPOTTE ANTWOORDEN, TIJDZONES EN GEHEIMEN")
  val r=java.util.Random(7)
  fun gaten(x:Any?):Any?=when(x){ is JSONObject->JSONObject().also{o->for(k in x.keySet().toList()) when(r.nextInt(12)){ 0,1->{}; 2->o.put(k,JSONObject.NULL); 3->o.put(k,""); 4->o.put(k,JSONArray()); 5->o.put(k,17); 6->o.put(k,JSONObject()); else->o.put(k,gaten(x.get(k)))}}
    is JSONArray->JSONArray().also{a->for(i in 0 until x.length()) a.put(if(r.nextInt(9)==0) JSONObject.NULL else gaten(x.get(i)))}; else->x }
  val m=JSONObject("""{"id":"tt1","type":"series","name":"N","poster":"p","releaseInfo":"2020","genres":["Action"],"cast":["A"],"director":["B"],"imdbRating":"7","trailerStreams":[{"ytId":"a","title":"t"}],"trailers":[{"source":"b","type":"T"}],"videos":[{"id":"tt1:1:1","title":"x","season":1,"episode":1,"released":"2026-12-24T01:00:00.000Z","thumbnail":"t"},{"id":"tt1:1:2","name":"y","season":1,"number":2}]}""")
  val st=JSONObject("""{"name":"T\\n1080p","title":"a\\n👤 9 💾 1.2 GB","infoHash":"AB","fileIdx":1,"sources":["tracker:x"],"behaviorHints":{"filename":"f"}}""")
  val mf=JSONObject("""{"id":"a","name":"A","types":["movie"],"idPrefixes":["tt"],"resources":["stream",{"name":"meta","types":["movie"],"idPrefixes":["tt"]}],"catalogs":[{"type":"movie","id":"top","name":"Top","extra":[{"name":"genre","options":["a"],"isRequired":false},{"name":"search"}],"extraSupported":["skip"],"extraRequired":[]}]}""")
  var stuk=""; var onzin=""
  fun probeer(w:String,f:()->Any?){ try{ val t=(f()?:return).toString(); if(Regex("""\b(null|NaN)\b""").containsMatchIn(t.replace(Regex("""=null\b"""),"="))) onzin="$w $t" }catch(e:Exception){ stuk="$w: $e" } }
  repeat(1000){ val a=gaten(m) as JSONObject; probeer("info $a"){ parseMeta(a).also{x->x.seasons;x.videos.map{it.label}} }; probeer("lijst $a"){ parsePreview(a) }; val b=gaten(st) as JSONObject; probeer("bron $b"){ parseStream("X",b)?.also{listOf(it.quality,it.seeders,it.sizeBytes,it.sizeText)} }; val c=gaten(mf) as JSONObject; probeer("add-on $c"){ parseManifest("https://x/manifest.json",c).also{it.supports("stream","movie","tt1")} } }
  ok("4000 kapotte antwoorden: geen crash",stuk=="",stuk.take(400)); ok("4000 kapotte antwoorden: geen 'null' als tekst",onzin=="",onzin.take(400))
  // tijdzones, met de hand nagerekend
  val z=java.util.TimeZone.getDefault(); fun dag(zone:String,iso:String?)=java.util.TimeZone.setDefault(java.util.TimeZone.getTimeZone(zone)).let{dagVan(iso)?.toString()}
  ok("alleen een dag blijft overal die dag",listOf("Europe/Amsterdam","America/Los_Angeles","Pacific/Auckland").all{dag(it,"2010-07-16T00:00:00.000Z")=="2010-07-16"&&dag(it,"2010-07-16")=="2010-07-16"})
  ok("tijd van uitzending telt op je eigen klok",dag("Europe/Amsterdam","2026-12-24T01:00:00.000Z")=="2026-12-24"&&dag("America/Los_Angeles","2026-12-24T01:00:00.000Z")=="2026-12-23"&&dag("Europe/Amsterdam","2026-12-23T23:30:00.000Z")=="2026-12-24"&&dag("Europe/Amsterdam","2026-07-01T22:15:00.000Z")=="2026-07-02")
  ok("onzin-datum geeft niets",listOf(null,"","2026","binnenkort nog","2026-13-45T00:00:00Z").all{dag("Europe/Amsterdam",it)==null}); java.util.TimeZone.setDefault(z)
  // geheimen
  ErrorLog.geheim={listOf("SLEUTEL123","jan@mail.nl","Maluku","PAPA99","https://addon.strem.fun/geheim=ABC%7Cx")}
  val gem=listOf("Unable to resolve host \"mijnserver\": No address","https://addon.strem.fun/geheim=ABC%7Cx/stream/movie/tt1.json","Failed to connect to iptv.geheim.tv/[2a02:898:1::5]:8080","Failed to connect to /12.34.56.78:80","authKey SLEUTEL123 is fout","{\"user\":\"geheim\",\"pw\":\"x\"}","open failed: /data/user/0/app/cache/torrents/aabb/Geheime Film (2020).mkv: ENOENT","C:\\Users\\geheim\\AppData\\film.mkv","Party PAPA99 vol","mail naar jan@mail.nl of piet@geheim.nl","hash 0123456789abcdef0123456789abcdef01234567","magnet:?xt=urn:btih:geheim","file:///Users/geheim/x.srt")
  val uit=gem.map{ErrorLog.schoon(it)}; val lek=uit.filter{t->listOf("geheim","sleutel123","jan@","piet@","papa99","12.34","2a02","0123456789abcdef","mijnserver","2020").any{it in t.replace("[geheim]","").lowercase()}}; ok("geheimen gaan eruit",lek.isEmpty(),lek)
  ok("nuttige tekst blijft staan",ErrorLog.schoon("HTTP 404 @ Net.getJson:67")=="HTTP 404 @ Net.getJson:67"&&"KeyException" in ErrorLog.schoon("KeyException: Key 5 was already used"),ErrorLog.schoon("HTTP 404 @ Net.getJson:67"))
  ok("internetfout zonder adres",ErrorLog.uitleg(java.net.UnknownHostException("geheim.tv"))=="geen internet, of het adres bestaat niet"); ErrorLog.geheim={emptyList()} }
fun main(a:Array<String>){ Runtime.getRuntime().addShutdownHook(Thread{procs.forEach{it.destroyForcibly()}}); if("p" in a) partyTests(); if("t" in a) torrentTests(); if("d" in a) dataTests(); if("k" in a) kapotTests(); println("\nFOUT: $bad"); System.exit(if(bad==0)0 else 1) }
