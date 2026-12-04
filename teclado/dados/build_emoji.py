# gera emoji.js a partir do emoji-test.txt do Unicode: só fully-qualified, sem variações de tom de pele
import sys, json
groups, cur = [], None
for line in open(sys.argv[1], encoding='utf-8'):
    if line.startswith('# group:'):
        name = line.split(':', 1)[1].strip()
        cur = None if name == 'Component' else []
        if cur is not None: groups.append(cur)
    elif cur is not None and '; fully-qualified' in line:
        cps = [int(c, 16) for c in line.split(';')[0].split()]
        if not any(0x1F3FB <= c <= 0x1F3FF for c in cps): cur.append(''.join(map(chr, cps)))
open(sys.argv[2], 'w', encoding='utf-8').write('window.EMOJI=' + json.dumps([' '.join(g) for g in groups], ensure_ascii=False) + ';\n')
print([len(g) for g in groups], [g[0] for g in groups])
