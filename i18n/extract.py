"""Lists the text in system apps that has no translation for a language.

Usage: python -I extract.py <aapt2> <folder with apks> <output folder> <language, e.g. vi>
Writes one <package>.json per app: {name: {"en": ..., "zh": ...}}. Contains the phone maker's
source text, so keep the output local; publish only your own translations.
"""
import concurrent.futures as cf
import glob
import json
import os
import re
import subprocess
import sys

RES = re.compile(r'^\s+resource 0x[0-9a-f]+ (\w+)/(\S+)')
VAL = re.compile(r'^\s+\(([^)]*)\) "(.*)$')
CJK = re.compile(r'[\u3400-\u9fff]')
WORD = re.compile(r'[^\W\d_]{2,}')


def scan(aapt2, apk, lang):
    p = subprocess.Popen([aapt2, 'dump', 'resources', apk], stdout=subprocess.PIPE,
                         stderr=subprocess.DEVNULL, encoding='utf8', errors='replace')
    out, kind, name, vals, key, total, have = {}, None, None, {}, None, 0, 0

    def flush():
        nonlocal total, have
        if kind != 'string' or not vals:
            return
        src = vals.get('') or vals.get('en') or vals.get('zh-rCN') or ''
        en = next((v for k, v in vals.items() if k in ('en', 'en-rUS')), None)
        if en is None and not CJK.search(vals.get('', '')):
            en = vals.get('')
        zh = vals.get('zh-rCN') or (vals.get('') if CJK.search(vals.get('', '')) else None)
        if not WORD.search(re.sub(r'%\d*\$?[a-z]|https?://\S+', '', src)):
            return  # numbers, symbols, format-only
        total += 1
        if lang in vals or any(k.startswith(lang + '-r') for k in vals):
            have += 1
        else:
            out[name] = {k: v for k, v in (('en', en), ('zh', zh)) if v}

    pkg = os.path.basename(apk)[:-4]
    for line in p.stdout:
        m = RES.match(line)
        if m:
            flush()
            kind, name, vals, key = m.group(1), m.group(2), {}, None
        elif kind == 'string':
            m = VAL.match(line)
            if m:
                key, text = m.group(1), m.group(2).rstrip('\n')
            elif key is not None:  # a value that spans several lines
                text += '\n' + line.rstrip('\n')
            else:
                continue
            if text.endswith('"'):
                vals[key], key = text[:-1], None
    flush()
    p.wait()
    return pkg, total, have, out


def main():
    aapt2, src, dst, lang = sys.argv[1:5]
    os.makedirs(dst, exist_ok=True)
    sys.stdout.reconfigure(encoding='utf8')
    unique, tot, got = set(), 0, 0
    with cf.ThreadPoolExecutor(4) as ex:
        for pkg, total, have, out in ex.map(lambda a: scan(aapt2, a, lang), sorted(glob.glob(src + '/*.apk'))):
            tot, got = tot + total, got + have
            unique |= {v.get('en') or v.get('zh') for v in out.values()}
            no_en = sum('en' not in v for v in out.values())
            print(f'{pkg:42} text {total:6} already {have:6} missing {len(out):6} (no English {no_en})')
            with open(os.path.join(dst, pkg + '.json'), 'w', encoding='utf8') as f:
                json.dump(out, f, ensure_ascii=False, indent=0)
    unique.discard(None)
    print(f'TOTAL text {tot}, already {got}, missing {tot - got}, unique missing {len(unique)}, characters {sum(map(len, unique))}')


main()
