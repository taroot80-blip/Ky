#!/usr/bin/env python3
"""يبني next_ar.txt: الكلمات المتوقعة بعد كل كلمة، من إحصاء نصوص تطبيقات صاحب المشروع.
الاستعمال: python3 -I tools/build_next_ar.py <مجلد المستودعات> <الناتج>
لا يُحفظ من النصوص إلا إحصاء أزواج الكلمات."""
import os, re, sys, math, collections
src, out = sys.argv[1], sys.argv[2]
here = os.path.dirname(os.path.abspath(__file__))
assets = os.path.join(here, '../android/app/src/main/assets')
MARK = re.compile('[\u064b-\u0652\u0640\u0670\u06d6-\u06ed\u0653-\u0655]')
def norm(s):
    return MARK.sub('', s).translate(str.maketrans('أإآٱىیةؤئ', 'اااايي\u0647وي'))
freq = {}
for l in open(assets + '/dict_ar.txt', encoding='utf8'):
    w, _, f = l.rstrip('\n').partition('\t')
    freq[w] = int(f or 0)
TOK = re.compile(r'[ء-ي]+|[^\sء-ي]')
def count(p, C, U):
    s = MARK.sub('', open(p, encoding='utf8', errors='ignore').read()).replace('\\n', ' . ')
    a = None
    for m in TOK.finditer(s):
        w = m.group()
        if w not in freq: a = None; continue
        U[norm(w)] += 1
        if a is not None: C[(a, w)] += 1
        a = norm(w)
modern, mu, old, ou = (collections.Counter() for _ in range(4))
seen = set()
for d, ds, fs in os.walk(src):
    ds[:] = [x for x in ds if x not in ('.git', 'node_modules', 'vendor')]
    for f in fs:
        if not f.endswith(('.html', '.js', '.json', '.md', '.txt')): continue
        p = os.path.join(d, f); key = (f, os.path.getsize(p))
        if key in seen or key[1] > 60e6 or 'tasrif' in f or 'dict' in f: continue
        seen.add(key)
        classic = '/corpus/' in p or '/books/' in p or key[1] > 1.5e6
        count(p, *( (old, ou) if classic else (modern, mu) ))
nxt = collections.defaultdict(collections.Counter)
for (a, b), n in modern.items():
    if n >= 3: nxt[a][b] += 1.0 * n / (mu[a] + 12)
for (a, b), n in old.items():
    if n >= 12: nxt[a][b] += 0.45 * n / (ou[a] + 40)
lines = 0
with open(out, 'w', encoding='utf8') as o:
    for a in sorted(nxt):
        best, used = [], set()
        for b, s in nxt[a].most_common(12):
            if norm(b) in used or norm(b) == a or len(b) < 2 and b != 'و': continue
            used.add(norm(b)); best.append((b, max(1, round(s * 1000))))
            if len(best) == 6: break
        best = [x for x in best if x[1] >= 8]
        if best:
            o.write(a + '\t' + ' '.join(f'{b}:{s}' for b, s in best) + '\n'); lines += 1
print(lines, 'words;', sum(mu.values()), 'modern;', sum(ou.values()), 'classic')
