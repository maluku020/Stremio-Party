"""Nep-Stremio voor de tests (geen echt internet). Eerste stuk van het adres = de stand:
  ok   = alles goed        c<getal> = kapot: gaten, lege antwoorden, foutcodes, onzin (elk getal is anders, maar elke keer hetzelfde)
Gebruik: nep.py <poort> <video> [adres-zoals-de-app-het-ziet]"""
import json, sys, os, random, re, datetime, urllib.parse
from http.server import ThreadingHTTPServer, BaseHTTPRequestHandler
PORT=int(sys.argv[1]); VID=sys.argv[2]; U=(sys.argv[3] if len(sys.argv)>3 else f'http://127.0.0.1:{PORT}').rstrip('/')
now=datetime.datetime.now(datetime.timezone.utc)
iso=lambda d: (now+datetime.timedelta(days=d)).strftime('%Y-%m-%dT%H:%M:%S.000Z')
GENRES=['Action','Comedy','Drama']
def cinemeta(b): return {'id':'nep.cinemeta','name':'NepMeta','version':'1','types':['movie','series'],'resources':['catalog','meta'],'idPrefixes':['tt'],
  'catalogs':[{'type':t,'id':c,'name':n,'extra':[{'name':'genre','options':GENRES},{'name':'search'},{'name':'skip'}]} for t in ('movie','series') for c,n in (('top','Topper'),('nieuw','Vers'))]}
def tor(b): return {'id':'nep.tor','name':'NepTor','types':['movie','series'],'resources':[{'name':'stream','types':['movie','series'],'idPrefixes':['tt']}],'catalogs':[]}
def subs(b): return {'id':'nep.subs','name':'NepSubs','types':['movie','series'],'resources':['subtitles'],'catalogs':[]}
def prev(t,i): return {'id':f'tt{1000+i}' if t=='movie' else f'tt{5000+i}','type':t,'name':f'{"Qfilm" if t=="movie" else "Qserie"} {i}','poster':f'{U}/plaatje.png','releaseInfo':str(1990+i%30)}
def meta(t,i):
    m={'id':i,'type':t,'name':('Qfilm ' if t=='movie' else 'Qserie ')+i,'poster':f'{U}/plaatje.png','background':f'{U}/plaatje.png','logo':f'{U}/kapot.png','description':'Qverhaal '*30,'releaseInfo':'2020-','runtime':'101 min',
       'genres':GENRES,'cast':['Qan Jansen','Qiet'],'director':['Qeg Isseur'],'writer':['Qrijver'],'imdbRating':'7.3','country':'Qland','status':'Continuing','released':iso(-900),'trailerStreams':[{'ytId':'abc','title':'Qtrailer'}]}
    if t=='series': m['videos']=[{'id':f'{i}:{s}:{e}','title':f'Qdeel {s}.{e}','season':s,'episode':e,'released':iso(-20+s*7+e*3),'thumbnail':f'{U}/plaatje.png','overview':'Qkort','rating':'8.1'} for s in (0,1,2) for e in (1,2,3)]
    return {'meta':m}
def streams(): return {'streams':
  [{'name':'NepTor\n1080p','title':'Qbestand.1080p.mkv\n👤 %d 💾 1.4 GB ⚙️ Qsite\n🇳🇱'%(90-i),'url':f'{U}/video{i}.mkv'} for i in range(3)]+
  [{'name':'NepTor\n720p','title':'Qweg.720p.mkv\n👤 5 💾 700 MB ⚙️ Qsite','url':f'{U}/weg.mkv'}]+
  [{'name':'NepTor\n%s'%q,'title':'Qtorrent.%s\n👤 %d 💾 2.1 GB ⚙️ Qsite'%(q,n),'infoHash':('%02x'%n)*20,'fileIdx':0} for q,n in (('4k',12),('1080p',70),('HDTV',3))]}
LIB=lambda: [{'_id':f'tt{k}','type':'movie' if k<5000 else 'series','name':f'Qbewaard {k}','poster':f'{U}/plaatje.png','removed':False,'temp':False,'_mtime':iso(-k%7-1),'state':{'timeOffset':600000,'duration':6000000,'video_id':f'tt{k}' if k<5000 else f'tt{k}:1:2','lastWatched':iso(-1)}} for k in (1001,1002,5001,5002)]
def antwoord(p,b,body):
    if p.endswith('cinemeta/manifest.json'): return cinemeta(b)
    if p.endswith('tor/manifest.json'): return tor(b)
    if p.endswith('subs/manifest.json'): return subs(b)
    if '/catalog/' in p:
        t='series' if '/series/' in p else 'movie'; sk=int((re.search(r'skip=(\d+)',p) or [0,0])[1]); return {'metas':[prev(t,i) for i in range(sk,sk+20)] if sk<60 else []}
    if '/meta/' in p: t,i=p.split('/meta/')[1].rsplit('.',1)[0].split('/'); return meta(t,i)
    if '/stream/' in p: return streams()
    if '/subtitles/' in p: return {'subtitles':[{'id':str(i),'url':f'{U}/s{i}.srt','lang':l} for i,l in enumerate(('dut','eng','spa','und'))]}
    if p.endswith('/login'): return {'result':{'authKey':'NEPSLEUTEL-GEHEIM-123'}} if body.get('password')=='nepwachtwoord' else {'error':{'message':'Wrong passphrase'}}
    if p.endswith('/addonCollectionGet'): return {'result':{'addons':[{'transportUrl':f'{b}/{n}/manifest.json','manifest':f(b)} for n,f in (('cinemeta',cinemeta),('tor',tor),('subs',subs))]}}
    if p.endswith('/datastoreGet'): return {'result':LIB()}
    if p.endswith('/datastorePut'): return {'result':{'success':True}}
def gaten(x,r):
    if isinstance(x,dict):
        o={}
        for k,v in x.items():
            z=r.randrange(12)
            if z in (0,1): continue
            o[k]=None if z==2 else '' if z==3 else [] if z==4 else 17 if z==5 else gaten(v,r)
        return o
    if isinstance(x,list): return [gaten(v,r) for v in x]
    return x
class H(BaseHTTPRequestHandler):
    protocol_version='HTTP/1.1'
    def log_message(s,*a): pass
    def out(s,x,c=200,t='application/json'):
        s.send_response(c); s.send_header('Content-Type',t); s.send_header('Content-Length',str(len(x))); s.end_headers()
        if s.command!='HEAD': s.wfile.write(x)
    def do_POST(s):
        n=int(s.headers.get('Content-Length') or 0); d=s.rfile.read(n)
        try: d=json.loads(d or b'{}')
        except ValueError: d={}
        s.go(d)
    def do_HEAD(s): s.go({})
    def do_GET(s): s.go({})
    def go(s,body):
        p=urllib.parse.unquote(s.path.split('?')[0])
        if re.match(r'/video\d\.mkv',p): return s.video()
        if p.endswith('.srt'): return s.out('1\n00:00:01,000 --> 00:01:00,000\nQondertitel één\n\n'.encode('utf-8'),t='text/plain')
        if p=='/plaatje.png': return s.out(bytes.fromhex('89504e470d0a1a0a0000000d49484452000000010000000108060000001f15c4890000000d49444154789c63f8cfc0f01f000500 01ff89993d1d0000000049454e44ae426082'.replace(' ','')),t='image/png')
        stand=p.split('/')[1] if p.count('/')>1 else ''
        a=antwoord(p,f'{U}/{stand}',body) if re.match(r'ok$|c\d+$',stand) else None
        if a is None: return s.out(b'weg',404)
        if stand[0]=='c' and not p.endswith(('manifest.json','/login','/addonCollectionGet')):
            r=random.Random(p.split('/',2)[2]+stand); k=r.randrange(12)
            if k==0: return s.out(b'{"user":"NEPGEHEIM"}',500)
            if k==1: return s.out(b'')
            if k==2: return s.out(b'<html><b>503</b> NEPGEHEIM')
            if k==3: return s.out(b'[]')
            if k==4: return s.out(json.dumps(a).encode()[:60])
            if k<11: a=gaten(a,r)
        s.out(json.dumps(a).encode())
    def video(s):
        z=os.path.getsize(VID); r=re.match(r'bytes=(\d+)-(\d*)',s.headers.get('Range') or ''); o=int(r[1]) if r else 0; e=min(int(r[2]),z-1) if r and r[2] else z-1
        if o>=z: return s.out(b'',416)
        s.send_response(206 if r else 200); s.send_header('Content-Type','video/x-matroska'); s.send_header('Accept-Ranges','bytes'); s.send_header('Content-Length',str(e-o+1))
        if r: s.send_header('Content-Range',f'bytes {o}-{e}/{z}')
        s.end_headers()
        if s.command=='HEAD': return
        try:
            with open(VID,'rb') as f:
                f.seek(o); n=e-o+1
                while n>0 and (d:=f.read(min(65536,n))): s.wfile.write(d); n-=len(d)
        except OSError: pass
ThreadingHTTPServer(('127.0.0.1',PORT),H).serve_forever()
