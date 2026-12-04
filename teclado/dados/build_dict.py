# gera teclado/dados/<lang>.js a partir das listas FrequencyWords (palavra contagem), em ordem de frequência
import re, sys, json, unicodedata
src, out = sys.argv[1], sys.argv[2]
LANGS = {'pt': ('pt_br', set('a e o é à ó'.split())), 'en': ('en', {'a', 'i'}), 'es': ('es', set('a y o e u'.split()))}
EN_FRAG = set("don didn doesn isn wasn couldn wouldn shouldn haven aren hasn weren ll ve re m s t d im cant dont wont thats youre whats didnt doesnt isnt wasnt arent couldnt wouldnt shouldnt havent theres theyre ive hes shes youll youve".split())  # pedaços e contrações sem apóstrofo
EN_CONTR = "I don't I'm it's can't that's I'll you're didn't what's doesn't let's he's there's won't isn't I've she's we're they're wasn't aren't couldn't wouldn't I'd shouldn't haven't you'll you've we'll".split()
word = re.compile(r"^[^\W\d_]+$")
fold = lambda w: ''.join(c for c in unicodedata.normalize('NFD', w) if not unicodedata.combining(c))
KEEP = {'pt': {'la', 'lo', 'las', 'los'}}  # pronomes de "vê-la", "fazê-lo": não viram "lá"
# legendas têm muito "voce", "nao": a forma sem acento sai se for menos de 5% da forma com acento
for code, (f, singles) in LANGS.items():
    ws, seen, top = [], set(), {}
    for line in open(f'{src}/{f}.txt', encoding='utf-8'):
        w, n = line.split(' ')[0].strip().lower(), int(line.split(' ')[1])
        k = fold(w)
        if k in top and n < top[k] * 0.05 and w not in KEEP.get(code, ()): continue
        top.setdefault(k, n)
        if not word.match(w) or w in seen or (len(w) == 1 and w not in singles): continue
        if code == 'en' and (w in EN_FRAG or w == 'i'): continue
        seen.add(w); ws.append(w)
        if len(ws) >= 25000: break
    if code == 'en':  # contrações que a lista separa em pedaços entram perto do topo
        for i, c in enumerate(EN_CONTR): ws.insert(min(len(ws), 20 + i * 8), c)
    open(f'{out}/{code}.js', 'w', encoding='utf-8').write(f'(window.DICT=window.DICT||{{}}).{code}={json.dumps(chr(10).join(ws), ensure_ascii=False)};\n')
    print(code, len(ws), ws[:12])
