"""Maakt expres één ding stuk (alleen voor het bewijs dat de robot het ziet). Gebruik: sabotage.py <nummer>"""
import sys
W='windows/src/main/kotlin/com/maluku/luku/'
S={1:('ui/PlayerScreen.kt','            if (!started) {\n                error = "Deze bron','            if (false) {\n                error = "Deze bron'),
2:('ui/DetailScreens.kt','m.year?.let { Text(it,','m.country.let { Text("Land $it",'),
3:('ui/Components.kt','maxLines = 1, overflow = TextOverflow.Ellipsis)\n    }\n}\n\n/** Rond knopje','modifier = Modifier.width(9.dp))\n    }\n}\n\n/** Rond knopje'),
4:('ui/I18n.kt','    "Bibliotheek" to ("Library" to "Biblioteca"),\n',''),
5:('ui/Controle.kt','return kop + test +','return kop + App.instance.prefs.authKey + test +'),
6:('ui/DetailScreens.kt','    val isSeries = m.type','    val stuk = m.genres.first() + m.cast.first()\n    val isSeries = m.type')}
f,a,b=S[int(sys.argv[1])]; s=open(W+f,encoding='utf-8').read(); assert a in s,(f,a); open(W+f,'w',encoding='utf-8').write(s.replace(a,b,1))
