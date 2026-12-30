"""Fills translations from the Android Open Source Project (Apache License 2.0).

Usage: python -I aosp.py <missing folder from extract.py> <translations folder> <language>
A translation is used only when the English source text is identical, so a string the phone
maker reworded is left for a human translator. Writes <translations>/<lang>/aosp.json {en: text}.
"""
import base64
import concurrent.futures as cf
import glob
import json
import os
import re
import sys
import urllib.request
import xml.etree.ElementTree as ET

BASE = 'https://android.googlesource.com/platform/'
RES = ['frameworks/base/+/refs/heads/{b}/core/res/res', 'frameworks/base/+/refs/heads/{b}/packages/SystemUI/res',
       'frameworks/base/+/refs/heads/{b}/packages/SystemUI/res-keyguard',
       'frameworks/base/+/refs/heads/{b}/packages/SettingsLib/res', 'packages/apps/Settings/+/refs/heads/{b}/res',
       'packages/services/Telephony/+/refs/heads/{b}/res', 'packages/apps/Contacts/+/refs/heads/{b}/res',
       'packages/apps/Messaging/+/refs/heads/{b}/res', 'packages/apps/DeskClock/+/refs/heads/{b}/res',
       'packages/services/Telecomm/+/refs/heads/{b}/res']
BRANCHES = ['android16-release', 'android15-release', 'android14-release', 'main']


def norm(s):
    s = re.sub(r'\\u([0-9a-fA-F]{4})', lambda m: chr(int(m.group(1), 16)), s)
    s = re.sub(r"\\(['\"@?])", r'\1', s).replace('\\n', '\n')
    return re.sub(r'[ \t\r\n]+', ' ', s.strip().strip('"')).strip()


def fetch(path):
    try:
        with urllib.request.urlopen(BASE + path + '?format=TEXT', timeout=25) as r:
            return base64.b64decode(r.read())
    except Exception:
        return None


def strings(xml):
    out = {}
    for e in ET.fromstring(xml):
        if e.tag == 'string' and len(e) == 0 and e.text:
            out[e.get('name')] = norm(e.text)
    return out


def pair(job):
    res, branch, lang = job
    p = res.format(b=branch)
    en, tr = fetch(p + '/values/strings.xml'), fetch(f'{p}/values-{lang}/strings.xml')
    if not en or not tr:
        return p, {}
    en, tr = strings(en), strings(tr)
    return p, {en[k]: v for k, v in tr.items() if k in en and v != en[k]}


def main():
    src, dst, lang = sys.argv[1:4]
    sys.stdout.reconfigure(encoding='utf8')
    memory = {}
    with cf.ThreadPoolExecutor(6) as ex:  # newest branch first: earlier entries win
        for p, m in ex.map(pair, [(r, b, lang) for b in BRANCHES for r in RES]):
            print(f'{len(m):6} {p}')
            for k, v in m.items():
                memory.setdefault(k, v)
    used, left, total = {}, {}, 0
    for f in sorted(glob.glob(src + '/*.json')):
        with open(f, encoding='utf8') as h:
            miss = json.load(h)
        hit = 0
        for v in miss.values():
            en = v.get('en')
            if en and norm(en) in memory:
                used[norm(en)] = memory[norm(en)]
                hit += 1
            else:
                left.setdefault(norm(en or v['zh']), v)
        total += hit
        print(f'{os.path.basename(f)[:-5]:42} missing {len(miss):6} filled {hit:6}')
    os.makedirs(f'{dst}/{lang}', exist_ok=True)
    with open(f'{dst}/{lang}/aosp.json', 'w', encoding='utf8') as h:
        json.dump(used, h, ensure_ascii=False, indent=0, sort_keys=True)
    print(f'filled {total} entries from {len(used)} translations; unique text left {len(left)}, '
          f'characters {sum(map(len, left))}')


main()
